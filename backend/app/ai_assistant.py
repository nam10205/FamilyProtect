import base64
import json
import logging
import re
import time
from collections import defaultdict, deque
from typing import Any, Callable, Protocol

import httpx

from app import config, privacy
from app.models import (
    AiScreenshotAnalysisReq,
    AiTextAnalysisReq,
    AiVerificationBriefDto,
    AiVerificationStatus,
)

logger = logging.getLogger(__name__)

ALLOWED_SCENARIOS = frozenset({
    "FAMILY_IMPERSONATION",
    "AUTHORITY_PRESSURE",
    "BANK_BIOMETRIC_OR_CREDENTIAL",
    "MONEY_OR_VIETQR",
    "EXTERNAL_APP_INSTALL",
    "GENERAL_SUSPICIOUS",
})

ALLOWED_IMAGE_MIME_TYPES = frozenset({
    "image/jpeg",
    "image/png",
    "image/webp",
})

_FORBIDDEN_APPROVAL_RE = re.compile(
    r"(?i)\b(?:an toàn để chuyển(?:\s+tiền)?|cứ chuyển tiền(?: đi)?|đảm bảo an toàn 100%|"
    r"safe to pay|safe to transfer|approve(?:d)? transfer)\b"
)
_DIGIT_STRIP_RE = re.compile(r"\d+")
_JSON_FENCE_RE = re.compile(r"^```(?:json)?\s*|\s*```$", re.IGNORECASE | re.DOTALL)


class AiProvider(Protocol):
    provider_name: str
    model_name: str

    async def generate_json(
        self,
        system_prompt: str,
        user_prompt: str,
        image_b64: str | None = None,
        mime_type: str | None = None,
    ) -> dict[str, Any] | None:
        ...


class SlidingWindowRateLimiter:
    """Per-device in-memory sliding window rate limiter for AI endpoints."""

    def __init__(
        self,
        max_requests: int = 20,
        window_sec: float = 60.0,
        clock: Callable[[], float] | None = None,
    ):
        self.max_requests = max(1, max_requests)
        self.window_sec = max(1.0, window_sec)
        self._clock = clock or time.monotonic
        self._buckets: dict[str, deque[float]] = defaultdict(deque)

    def allow(self, key: str) -> bool:
        now = self._clock()
        bucket = self._buckets[key]
        cutoff = now - self.window_sec
        while bucket and bucket[0] <= cutoff:
            bucket.popleft()
        if len(bucket) >= self.max_requests:
            return False
        bucket.append(now)
        return True


class GeminiAiProvider:
    """Google Gemini REST provider with structured JSON output & optional Vision input."""

    provider_name = "gemini"

    def __init__(
        self,
        api_key: str,
        model_name: str = "gemini-2.5-flash",
        http_client: httpx.AsyncClient | None = None,
        timeout_sec: float = 6.0,
    ):
        self.api_key = api_key.strip()
        self.model_name = model_name.strip() or "gemini-2.5-flash"
        self._http_client = http_client
        self.timeout_sec = timeout_sec

    async def generate_json(
        self,
        system_prompt: str,
        user_prompt: str,
        image_b64: str | None = None,
        mime_type: str | None = None,
    ) -> dict[str, Any] | None:
        if not self.api_key:
            return None

        url = f"https://generativelanguage.googleapis.com/v1beta/models/{self.model_name}:generateContent"
        parts: list[dict[str, Any]] = [{"text": user_prompt}]
        if image_b64 and mime_type:
            parts.append({
                "inlineData": {
                    "mimeType": mime_type,
                    "data": image_b64,
                }
            })

        payload = {
            "systemInstruction": {"parts": [{"text": system_prompt}]},
            "contents": [{"role": "user", "parts": parts}],
            "generationConfig": {
                "temperature": 0.1,
                "responseMimeType": "application/json",
                "maxOutputTokens": 600,
            },
        }
        headers = {
            "Content-Type": "application/json",
            "x-goog-api-key": self.api_key,
        }

        try:
            if self._http_client is not None:
                resp = await self._http_client.post(
                    url,
                    json=payload,
                    headers=headers,
                    timeout=self.timeout_sec,
                )
            else:
                async with httpx.AsyncClient(timeout=self.timeout_sec) as client:
                    resp = await client.post(url, json=payload, headers=headers)
        except Exception as exc:
            logger.warning("Gemini request failed: %s", type(exc).__name__)
            return None

        if resp.status_code != 200:
            logger.warning("Gemini returned HTTP %s", resp.status_code)
            return None

        try:
            body = resp.json()
            candidates = body.get("candidates") or []
            if not candidates:
                return None
            content_parts = (candidates[0].get("content") or {}).get("parts") or []
            raw_text = "".join(str(p.get("text") or "") for p in content_parts).strip()
            if not raw_text:
                return None
            cleaned = _JSON_FENCE_RE.sub("", raw_text).strip()
            parsed = json.loads(cleaned)
            return parsed if isinstance(parsed, dict) else None
        except Exception as exc:
            logger.warning("Failed to parse Gemini JSON output: %s", type(exc).__name__)
            return None


def _sanitize_hints(hints: list[str]) -> list[str]:
    clean: list[str] = []
    seen: set[str] = set()
    for item in hints[:10]:
        stripped = _DIGIT_STRIP_RE.sub("", item).strip()
        stripped = re.sub(r"\s+", " ", stripped)[:30]
        if len(stripped) >= 2 and stripped.lower() not in seen:
            seen.add(stripped.lower())
            clean.append(stripped)
            if len(clean) >= 8:
                break
    return clean


def _guard_text(raw: Any, max_len: int) -> str:
    if not isinstance(raw, str):
        return ""
    text = privacy.redact_sensitive_text(raw, max_len=max_len)
    if _FORBIDDEN_APPROVAL_RE.search(text):
        text = _FORBIDDEN_APPROVAL_RE.sub("cần tự đối chiếu lại trước khi quyết định", text)
    return text[:max_len].strip()


def _guard_list(raw: Any, max_items: int = 3, max_item_len: int = 110) -> list[str]:
    if not isinstance(raw, list):
        return []
    out: list[str] = []
    for item in raw:
        guarded = _guard_text(item, max_item_len)
        if guarded and guarded not in out:
            out.append(guarded)
            if len(out) >= max_items:
                break
    return out


class VerificationAiService:
    """Zero-retention AI verification brief & vision helper with strict fail-closed fallbacks."""

    def __init__(
        self,
        provider: AiProvider | None,
        rate_limiter: SlidingWindowRateLimiter | None = None,
    ):
        self.provider = provider
        self.rate_limiter = rate_limiter or SlidingWindowRateLimiter(
            max_requests=config.AI_RATE_LIMIT_PER_MIN,
            window_sec=60.0,
        )

    def _build_system_prompt(self, language: str, vision: bool) -> str:
        lang_label = "tiếng Việt tự nhiên, ấm áp, cực dễ hiểu cho người lớn tuổi" if language.lower().startswith("vi") else "plain, warm, easy-to-understand English for older adults"
        vision_note = (
            " Inspect visual layout carefully (Zalo chat bubbles, fake police/court warrants or red stamps, banking transfer screens, VietQR overlays) and populate visualForgeryCues."
            if vision
            else " Set visualForgeryCues to []."
        )
        return (
            "You are the Verification Intelligence helper inside FamilyProtect. "
            "Your ONLY job is to help families verify suspicious requests step by step. "
            "NEVER declare a message safe to pay, NEVER approve a money transfer, and NEVER ask for OTPs or passwords. "
            f"Write all user-facing strings in {lang_label}.{vision_note} "
            "Return ONLY valid JSON with keys: "
            "scenario (one of: FAMILY_IMPERSONATION, AUTHORITY_PRESSURE, BANK_BIOMETRIC_OR_CREDENTIAL, MONEY_OR_VIETQR, EXTERNAL_APP_INSTALL, GENERAL_SUSPICIOUS), "
            "claimedIdentity (string), claimedRelation (string), requestedAction (string), "
            "amountHint (string or null), asksThirdPartyRecipient (boolean), "
            "manipulationTactics (array of up to 3 short strings), "
            "visualForgeryCues (array of up to 3 short strings), "
            "plainSummaryForSenior (2 short sentences max), "
            "suggestedCallScript (1 concrete question to ask when calling back the saved number), "
            "supporterBrief (concise 1-2 line summary for a family supporter)."
        )

    def _provider_name(self) -> str:
        return self.provider.provider_name if self.provider is not None else config.AI_PROVIDER

    def _model_name(self) -> str:
        return self.provider.model_name if self.provider is not None else ""

    def _fallback_dto(self, reason: str, latency_ms: int = 0) -> AiVerificationBriefDto:
        return AiVerificationBriefDto(
            status=AiVerificationStatus.FALLBACK_LOCAL,
            provider=self._provider_name(),
            model=self._model_name(),
            latencyMs=latency_ms,
            fallbackReason=reason,
        )

    def _normalize_output(
        self,
        raw: dict[str, Any],
        latency_ms: int,
    ) -> AiVerificationBriefDto:
        scenario_raw = str(raw.get("scenario") or "").strip().upper()
        scenario = scenario_raw if scenario_raw in ALLOWED_SCENARIOS else "GENERAL_SUSPICIOUS"

        amount_raw = raw.get("amountHint")
        amount_hint = _guard_text(amount_raw, 48) if isinstance(amount_raw, str) and amount_raw.strip() else None

        return AiVerificationBriefDto(
            status=AiVerificationStatus.AI_ENHANCED,
            provider=self._provider_name(),
            model=self._model_name(),
            scenario=scenario,
            claimedIdentity=_guard_text(raw.get("claimedIdentity"), 60),
            claimedRelation=_guard_text(raw.get("claimedRelation"), 40),
            requestedAction=_guard_text(raw.get("requestedAction"), 120),
            amountHint=amount_hint,
            asksThirdPartyRecipient=bool(raw.get("asksThirdPartyRecipient", False)),
            manipulationTactics=_guard_list(raw.get("manipulationTactics"), max_items=3, max_item_len=110),
            visualForgeryCues=_guard_list(raw.get("visualForgeryCues"), max_items=3, max_item_len=110),
            plainSummaryForSenior=_guard_text(raw.get("plainSummaryForSenior"), 240),
            suggestedCallScript=_guard_text(raw.get("suggestedCallScript"), 200),
            supporterBrief=_guard_text(raw.get("supporterBrief"), 240),
            latencyMs=max(0, latency_ms),
            fallbackReason=None,
        )

    async def analyze_text(
        self,
        device_id: str,
        req: AiTextAnalysisReq,
    ) -> AiVerificationBriefDto:
        if not self.rate_limiter.allow(device_id):
            raise PermissionError("AI_RATE_LIMITED")

        if self.provider is None:
            return self._fallback_dto("AI_NOT_CONFIGURED")

        redacted_text = privacy.redact_sensitive_text(req.text, max_len=1500)
        if not redacted_text:
            raise ValueError("Empty content after sanitization")

        hints = _sanitize_hints(req.familyHints)
        user_prompt = (
            f"Saved family hints (names/relations only, never phones): {json.dumps(hints, ensure_ascii=False)}\n"
            f"Redacted suspicious content:\n{redacted_text}"
        )

        started = time.monotonic()
        raw_json = await self.provider.generate_json(
            system_prompt=self._build_system_prompt(req.language, vision=False),
            user_prompt=user_prompt,
        )
        elapsed_ms = int((time.monotonic() - started) * 1000)

        if raw_json is None:
            return self._fallback_dto("AI_PROVIDER_UNAVAILABLE", latency_ms=elapsed_ms)

        return self._normalize_output(raw_json, latency_ms=elapsed_ms)

    async def analyze_screenshot(
        self,
        device_id: str,
        req: AiScreenshotAnalysisReq,
    ) -> AiVerificationBriefDto:
        if not self.rate_limiter.allow(device_id):
            raise PermissionError("AI_RATE_LIMITED")

        mime = req.mimeType.strip().lower()
        if mime not in ALLOWED_IMAGE_MIME_TYPES:
            raise ValueError("Unsupported screenshot mimeType")

        try:
            decoded = base64.b64decode(req.imageBase64, validate=True)
        except Exception as exc:
            raise ValueError("Invalid base64 image payload") from exc
        if len(decoded) < 16:
            raise ValueError("Image payload too small")

        if self.provider is None:
            return self._fallback_dto("AI_NOT_CONFIGURED")

        redacted_ocr = privacy.redact_sensitive_text(req.ocrFallbackText, max_len=1500)
        hints = _sanitize_hints(req.familyHints)
        user_prompt = (
            f"Saved family hints (names/relations only, never phones): {json.dumps(hints, ensure_ascii=False)}\n"
            f"OCR text context (redacted): {redacted_ocr or '(none)'}"
        )

        started = time.monotonic()
        raw_json = await self.provider.generate_json(
            system_prompt=self._build_system_prompt(req.language, vision=True),
            user_prompt=user_prompt,
            image_b64=req.imageBase64.strip(),
            mime_type=mime,
        )
        elapsed_ms = int((time.monotonic() - started) * 1000)

        if raw_json is None:
            return self._fallback_dto("AI_PROVIDER_UNAVAILABLE", latency_ms=elapsed_ms)

        return self._normalize_output(raw_json, latency_ms=elapsed_ms)


def build_default_service(http_client: httpx.AsyncClient | None = None) -> VerificationAiService:
    provider: AiProvider | None = None
    if config.AI_PROVIDER == "gemini" and config.GEMINI_API_KEY:
        provider = GeminiAiProvider(
            api_key=config.GEMINI_API_KEY,
            model_name=config.GEMINI_MODEL,
            http_client=http_client,
            timeout_sec=config.AI_TIMEOUT_SEC,
        )
    return VerificationAiService(provider=provider)
