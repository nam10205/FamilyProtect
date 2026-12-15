import base64
import json

import httpx
from fastapi.testclient import TestClient

from app.ai_assistant import GeminiAiProvider, SlidingWindowRateLimiter, VerificationAiService
from app.main import create_app


def _register_headers(client: TestClient, device_id: str = "dev-ai-1") -> dict[str, str]:
    resp = client.post(
        "/auth/device/register",
        headers={"X-Device-Id": device_id},
        json={"deviceSecret": "super-secret-device-key-123456"},
    )
    assert resp.status_code == 200
    token = resp.json()["accessToken"]
    return {"X-Device-Id": device_id, "Authorization": f"Bearer {token}"}


def test_ai_verification_brief_scrubs_pii_uses_header_key_and_strips_approval(tmp_path):
    captured_requests: list[tuple[httpx.Request, dict]] = []

    def gemini_transport(request: httpx.Request) -> httpx.Response:
        body = json.loads(request.content.decode("utf-8"))
        captured_requests.append((request, body))
        llm_json = {
            "scenario": "FAMILY_IMPERSONATION",
            "claimedIdentity": "Minh",
            "claimedRelation": "Con trai",
            "requestedAction": "Chuyển tiền vào tài khoản người lạ",
            "amountHint": "15 triệu",
            "asksThirdPartyRecipient": True,
            "manipulationTactics": ["Đổi số mới", "Thúc giục chuyển gấp"],
            "visualForgeryCues": [],
            "plainSummaryForSenior": "Tin nhắn tự xưng Minh đổi số. Tuyệt đối không an toàn để chuyển tiền khi chưa gọi số cũ.",
            "suggestedCallScript": "Con có vừa nhắn đổi số nhờ mẹ chuyển 15 triệu không?",
            "supporterBrief": "Nghi giả danh Minh hỏi chuyển 15 triệu sang STK lạ.",
        }
        return httpx.Response(
            200,
            json={
                "candidates": [
                    {"content": {"parts": [{"text": json.dumps(llm_json, ensure_ascii=False)}]}}
                ]
            },
        )

    gemini_http = httpx.AsyncClient(transport=httpx.MockTransport(gemini_transport))
    provider = GeminiAiProvider(api_key="test-gemini-key", model_name="gemini-2.5-flash", http_client=gemini_http)
    ai_service = VerificationAiService(provider=provider, rate_limiter=SlidingWindowRateLimiter(max_requests=10))

    app = create_app(
        str(tmp_path / "ai_test.db"),
        start_background=False,
        require_auth=True,
        signing_secret="phase3-ai-signing-secret-12345",
        ai_service=ai_service,
    )

    with TestClient(app) as client:
        headers = _register_headers(client)
        resp = client.post(
            "/ai/verification-brief",
            headers=headers,
            json={
                "text": "Me oi con Minh day, gui gap 15 trieu vao STK 19034567890123 va doc OTP 654321 link https://evil.xyz/token=abc",
                "familyHints": ["Minh 0912345678", "Con trai", "Lan"],
                "language": "vi",
            },
        )
        assert resp.status_code == 200
        data = resp.json()
        assert data["status"] == "AI_ENHANCED"
        assert data["scenario"] == "FAMILY_IMPERSONATION"
        assert data["claimedIdentity"] == "Minh"
        assert data["asksThirdPartyRecipient"] is True
        assert "an toàn để chuyển" not in data["plainSummaryForSenior"].lower()

        assert len(captured_requests) == 1
        req_sent, sent_body = captured_requests[0]
        assert req_sent.headers.get("x-goog-api-key") == "test-gemini-key"
        assert "test-gemini-key" not in str(req_sent.url)
        prompt_text = sent_body["contents"][0]["parts"][0]["text"]
        assert "19034567890123" not in prompt_text
        assert "654321" not in prompt_text
        assert "0912345678" not in prompt_text
        assert "token=abc" not in prompt_text
        assert "[STK]" in prompt_text
        assert "[OTP]" in prompt_text


def test_ai_fallback_on_missing_key_or_provider_error_and_rate_limit(tmp_path):
    # 1. Unconfigured provider returns 200 FALLBACK_LOCAL cleanly
    unconfigured = VerificationAiService(provider=None, rate_limiter=SlidingWindowRateLimiter(max_requests=10))
    app_no_key = create_app(
        str(tmp_path / "ai_nokey.db"),
        start_background=False,
        require_auth=True,
        signing_secret="phase3-ai-nokey-secret-12345",
        ai_service=unconfigured,
    )
    with TestClient(app_no_key) as client:
        headers = _register_headers(client, "dev-nokey")
        resp = client.post(
            "/ai/verification-brief",
            headers=headers,
            json={"text": "Chuyen tien gap", "language": "vi"},
        )
        assert resp.status_code == 200
        assert resp.json()["status"] == "FALLBACK_LOCAL"
        assert resp.json()["fallbackReason"] == "AI_NOT_CONFIGURED"

    # 2. HTTP 500 from Gemini + rate limit 429
    def failing_transport(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(500, json={"error": "upstream error"})

    failing_http = httpx.AsyncClient(transport=httpx.MockTransport(failing_transport))
    provider = GeminiAiProvider(api_key="test-key", http_client=failing_http)
    limited_service = VerificationAiService(provider=provider, rate_limiter=SlidingWindowRateLimiter(max_requests=2))
    app_fail = create_app(
        str(tmp_path / "ai_fail.db"),
        start_background=False,
        require_auth=True,
        signing_secret="phase3-ai-fail-secret-12345",
        ai_service=limited_service,
    )
    with TestClient(app_fail) as client:
        headers = _register_headers(client, "dev-fail")
        r1 = client.post("/ai/verification-brief", headers=headers, json={"text": "Tin nhan la"})
        assert r1.status_code == 200
        assert r1.json()["status"] == "FALLBACK_LOCAL"
        r2 = client.post("/ai/verification-brief", headers=headers, json={"text": "Tin nhan la 2"})
        assert r2.status_code == 200
        r3 = client.post("/ai/verification-brief", headers=headers, json={"text": "Tin nhan la 3"})
        assert r3.status_code == 429


def test_ai_analyze_screenshot_vision_and_validation(tmp_path):
    captured_parts: list[list[dict]] = []

    def vision_transport(request: httpx.Request) -> httpx.Response:
        body = json.loads(request.content.decode("utf-8"))
        captured_parts.append(body["contents"][0]["parts"])
        llm_json = {
            "scenario": "AUTHORITY_PRESSURE",
            "claimedIdentity": "Cơ quan Công an",
            "claimedRelation": "",
            "requestedAction": "Cài đặt ứng dụng VNeID giả và chuyển tiền tạm giữ",
            "amountHint": None,
            "asksThirdPartyRecipient": True,
            "manipulationTactics": ["Đe dọa lệnh bắt tạm giam"],
            "visualForgeryCues": ["Dấu đỏ ghép trên văn bản chụp màn hình", "Sai thể thức công văn"],
            "plainSummaryForSenior": "Ảnh chụp giả danh lệnh công an để hù dọa. Cơ quan nhà nước không gửi lệnh bắt qua Zalo.",
            "suggestedCallScript": "Bác vừa nhận ảnh lệnh công an gửi qua mạng, con kiểm tra giúp bác nhé?",
            "supporterBrief": "Bố/mẹ nhận ảnh công văn giả danh công an — cần xác minh ngay.",
        }
        return httpx.Response(
            200,
            json={"candidates": [{"content": {"parts": [{"text": json.dumps(llm_json, ensure_ascii=False)}]}}]},
        )

    vision_http = httpx.AsyncClient(transport=httpx.MockTransport(vision_transport))
    provider = GeminiAiProvider(api_key="vision-key", http_client=vision_http)
    ai_service = VerificationAiService(provider=provider)
    app = create_app(
        str(tmp_path / "ai_vision.db"),
        start_background=False,
        require_auth=True,
        signing_secret="phase3-ai-vision-secret-12345",
        ai_service=ai_service,
    )
    fake_png_b64 = base64.b64encode(b"\x89PNG\r\n\x1a\n" + b"0" * 64).decode("ascii")

    with TestClient(app) as client:
        headers = _register_headers(client, "dev-vision")
        bad_mime = client.post(
            "/ai/analyze-screenshot",
            headers=headers,
            json={"imageBase64": fake_png_b64, "mimeType": "image/svg+xml"},
        )
        assert bad_mime.status_code == 400

        ok_resp = client.post(
            "/ai/analyze-screenshot",
            headers=headers,
            json={
                "imageBase64": fake_png_b64,
                "mimeType": "image/png",
                "ocrFallbackText": "LENH BAT TAM GIAM OTP 999888",
                "familyHints": ["Minh"],
                "language": "vi",
            },
        )
        assert ok_resp.status_code == 200
        data = ok_resp.json()
        assert data["status"] == "AI_ENHANCED"
        assert data["scenario"] == "AUTHORITY_PRESSURE"
        assert len(data["visualForgeryCues"]) == 2
        assert len(captured_parts) == 1
        assert captured_parts[0][1]["inlineData"]["mimeType"] == "image/png"
        assert "999888" not in captured_parts[0][0]["text"]
