import asyncio
import contextlib
import logging
import time
from contextlib import asynccontextmanager

import httpx
from fastapi import Depends, FastAPI, Header, HTTPException

from app import ai_assistant, auth, blocklist, bot, config, db, heartbeat, pairing, privacy, report, support_requests, urlcheck
from app.models import (
    AiScreenshotAnalysisReq,
    AiTextAnalysisReq,
    AiVerificationBriefDto,
    AuthSessionResp,
    BlocklistDelta,
    CheckUrlReq,
    ConsentDto,
    ConsentReq,
    CreateSupportRequestReq,
    DeviceAuthReq,
    DeviceAuthResp,
    EscalateSupportRequestReq,
    Event,
    PairConfirmReq,
    PairReq,
    PairStatus,
    RevokeResp,
    SupporterInboxItemDto,
    SupporterLinkDto,
    SupporterPairClaimReq,
    SupporterParentLinkDto,
    SupporterRespondReq,
    SupportRequestDto,
    UrlVerdict,
    WeeklyReport,
)
from app.notifier import Notifier, TelegramNotifier, notify_device

logger = logging.getLogger(__name__)


def _extract_bearer_token(authorization: str | None) -> str | None:
    if not authorization:
        return None
    parts = authorization.strip().split(None, 1)
    if len(parts) == 2 and parts[0].lower() == "bearer" and parts[1].strip():
        return parts[1].strip()
    raise HTTPException(status_code=401, detail="Invalid Authorization header format")


def create_app(
    db_path: str,
    notifier: Notifier | None = None,
    start_background: bool = True,
    http_client: httpx.AsyncClient | None = None,
    bot_token: str | None = None,
    require_auth: bool = False,
    signing_secret: str | None = None,
    ai_service: ai_assistant.VerificationAiService | None = None,
) -> FastAPI:
    """Create the FastAPI application with initialized SQLite storage and device-token authentication."""
    conn = db.connect(db_path)
    db.init(conn)
    blocklist.load_seed_if_empty(conn)
    owns_http_client = http_client is None
    client = http_client or httpx.AsyncClient(timeout=5, follow_redirects=False)
    token = config.BOT_TOKEN if bot_token is None else bot_token.strip()
    auth_secret = (signing_secret or config.AUTH_SIGNING_SECRET).strip()
    resolved_ai_service = ai_service or ai_assistant.build_default_service(http_client=client)

    async def get_device_id(
        x_device_id: str | None = Header(None),
        authorization: str | None = Header(None),
    ) -> str:
        """
        Authenticate caller via signed Bearer token (binding identity cryptographically).
        Rejects spoofed/mismatched X-Device-Id with 403 and invalid/expired/revoked tokens with 401.
        """
        bearer = _extract_bearer_token(authorization)
        header_dev = x_device_id.strip() if x_device_id and x_device_id.strip() else None

        if bearer is not None:
            try:
                principal = auth.verify_bearer_token(conn, bearer, auth_secret)
            except PermissionError as exc:
                raise HTTPException(status_code=401, detail=str(exc)) from exc
            if header_dev is not None and header_dev != principal.device_id:
                raise HTTPException(status_code=403, detail="DEVICE_ID_TOKEN_MISMATCH")
            return principal.device_id

        if require_auth:
            raise HTTPException(status_code=401, detail="Bearer authentication required")

        if not header_dev:
            raise HTTPException(status_code=400, detail="Missing X-Device-Id header")
        return header_dev

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        hb_task: asyncio.Task | None = None
        tg_app = None
        if start_background:
            hb_task = asyncio.create_task(
                heartbeat.run_heartbeat_loop(conn, notifier, config.HEARTBEAT_TIMEOUT_SEC)
            )
            if token:
                tg_app = bot.build_bot(token, conn)
                await tg_app.initialize()
                await tg_app.start()
                if tg_app.updater is not None:
                    await tg_app.updater.start_polling()
            else:
                logger.warning("TELEGRAM_BOT_TOKEN is empty; running without Telegram polling bot")
        try:
            yield
        finally:
            if tg_app is not None:
                if tg_app.updater is not None and tg_app.updater.running:
                    await tg_app.updater.stop()
                await tg_app.stop()
                await tg_app.shutdown()
            if hb_task is not None:
                hb_task.cancel()
                with contextlib.suppress(asyncio.CancelledError):
                    await hb_task
            if owns_http_client:
                await client.aclose()
            conn.close()

    app = FastAPI(title="FamilyProtect Backend", lifespan=lifespan)
    app.state.conn = conn
    app.state.notifier = notifier

    @app.get("/health")
    async def health() -> dict[str, bool]:
        return {"ok": True}

    @app.post("/auth/device/register", response_model=DeviceAuthResp)
    async def post_register_device(
        req: DeviceAuthReq,
        x_device_id: str | None = Header(None),
    ) -> DeviceAuthResp:
        dev = x_device_id.strip() if x_device_id and x_device_id.strip() else ""
        if not dev:
            raise HTTPException(status_code=400, detail="Missing X-Device-Id header")
        try:
            access_token, exp, tv = auth.register_or_authenticate_device(
                conn=conn,
                device_id=dev,
                device_secret=req.deviceSecret,
                signing_secret=auth_secret,
                user_id=req.userId,
                ttl_sec=config.AUTH_TOKEN_TTL_SEC,
            )
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        except PermissionError as exc:
            raise HTTPException(status_code=403, detail=str(exc)) from exc
        return DeviceAuthResp(accessToken=access_token, deviceId=dev, expiresAt=exp, tokenVersion=tv)

    @app.get("/auth/session", response_model=AuthSessionResp)
    async def get_auth_session(
        x_device_id: str | None = Header(None),
        authorization: str | None = Header(None),
    ) -> AuthSessionResp:
        bearer = _extract_bearer_token(authorization)
        if not bearer:
            raise HTTPException(status_code=401, detail="Bearer authentication required")
        try:
            principal = auth.verify_bearer_token(conn, bearer, auth_secret)
        except PermissionError as exc:
            raise HTTPException(status_code=401, detail=str(exc)) from exc
        header_dev = x_device_id.strip() if x_device_id and x_device_id.strip() else None
        if header_dev is not None and header_dev != principal.device_id:
            raise HTTPException(status_code=403, detail="DEVICE_ID_TOKEN_MISMATCH")
        return AuthSessionResp(
            deviceId=principal.device_id,
            userId=principal.user_id,
            tokenVersion=principal.token_version,
            issuedAt=principal.issued_at,
            expiresAt=principal.expires_at,
        )

    @app.post("/auth/device/revoke-tokens")
    @app.post("/auth/device/sign-out")
    async def post_revoke_device_tokens(dev: str = Depends(get_device_id)) -> dict[str, int | bool]:
        new_tv = auth.revoke_device_tokens(conn, dev)
        return {"ok": True, "tokenVersion": new_tv}

    @app.post("/pair")
    async def post_pair(req: PairReq, dev: str = Depends(get_device_id)) -> dict[str, bool]:
        pairing.register_code(conn, dev, req.code, owner_name=req.ownerName)
        return {"ok": True}

    @app.post("/supporter/pair/claim", response_model=SupporterParentLinkDto)
    async def post_supporter_pair_claim(
        req: SupporterPairClaimReq,
        dev: str = Depends(get_device_id),
    ) -> SupporterParentLinkDto:
        claimed = pairing.claim_code_for_supporter_device(
            conn=conn,
            code=req.code,
            supporter_device_id=dev,
            supporter_name=req.supporterName,
        )
        if claimed is None:
            raise HTTPException(status_code=404, detail="PAIR_CODE_INVALID_OR_EXPIRED")
        return claimed

    @app.get("/supporter/parents", response_model=list[SupporterParentLinkDto])
    async def get_supporter_parents(dev: str = Depends(get_device_id)) -> list[SupporterParentLinkDto]:
        return pairing.list_supporter_parents(conn, dev)

    @app.get("/supporter/requests", response_model=list[SupporterInboxItemDto])
    async def get_supporter_requests(dev: str = Depends(get_device_id)) -> list[SupporterInboxItemDto]:
        return support_requests.list_supporter_inbox(conn, dev)

    @app.post("/supporter/requests/{request_id}/respond", response_model=SupportRequestDto)
    async def post_supporter_respond(
        request_id: str,
        req: SupporterRespondReq,
        dev: str = Depends(get_device_id),
    ) -> SupportRequestDto:
        code, detail, dto = support_requests.respond_from_supporter_device(
            conn=conn,
            supporter_device_id=dev,
            request_id=request_id,
            response_code=req.responseCode,
            note=req.note,
        )
        if code != 200 or dto is None:
            raise HTTPException(status_code=code, detail=detail)
        return dto

    @app.get("/pair/status", response_model=PairStatus)
    async def get_pair_status(dev: str = Depends(get_device_id)) -> PairStatus:
        return pairing.pair_status(conn, dev)

    @app.get("/pair/links", response_model=list[SupporterLinkDto])
    async def get_pair_links(dev: str = Depends(get_device_id)) -> list[SupporterLinkDto]:
        return pairing.list_links(conn, dev)

    @app.post("/pair/confirm", response_model=PairStatus)
    async def post_confirm_pair(
        req: PairConfirmReq | None = None,
        dev: str = Depends(get_device_id),
    ) -> PairStatus:
        pairing.confirm_pending_link(conn, dev, req.chatId if req else None)
        return pairing.pair_status(conn, dev)

    @app.post("/pair/reject")
    async def post_reject_pair(
        req: PairConfirmReq | None = None,
        dev: str = Depends(get_device_id),
    ) -> dict[str, int | bool]:
        rejected = pairing.reject_pending_link(conn, dev, req.chatId if req else None)
        return {"ok": True, "rejected": rejected}

    @app.post("/pair/revoke", response_model=RevokeResp)
    @app.delete("/pair", response_model=RevokeResp)
    async def post_revoke_pair(dev: str = Depends(get_device_id)) -> RevokeResp:
        revoked = pairing.revoke_device_links(conn, dev)
        return RevokeResp(ok=True, revoked=revoked)

    @app.get("/privacy/consent", response_model=ConsentDto)
    async def get_privacy_consent(dev: str = Depends(get_device_id)) -> ConsentDto:
        sa, sh, cv = privacy.get_device_consent_state(conn, dev)
        return ConsentDto(consentVersion=cv, shareAlertsEnabled=sa, shareHelpRequestsEnabled=sh, accepted=True)

    @app.put("/privacy/consent", response_model=ConsentDto)
    async def put_privacy_consent(req: ConsentReq, dev: str = Depends(get_device_id)) -> ConsentDto:
        sa, sh, cv, accepted = privacy.set_device_consent(
            conn, dev, req.shareAlertsEnabled, req.shareHelpRequestsEnabled, req.consentVersion
        )
        return ConsentDto(consentVersion=cv, shareAlertsEnabled=sa, shareHelpRequestsEnabled=sh, accepted=accepted)

    @app.post("/consent")
    async def post_consent(req: ConsentReq, dev: str = Depends(get_device_id)) -> dict[str, int | bool]:
        sa, sh, cv, accepted = privacy.set_device_consent(
            conn, dev, req.shareAlertsEnabled, req.shareHelpRequestsEnabled, req.consentVersion
        )
        return {"ok": True, "consentVersion": cv, "accepted": accepted}

    @app.post("/support-requests", response_model=SupportRequestDto)
    async def post_support_request(
        req: CreateSupportRequestReq,
        dev: str = Depends(get_device_id),
    ) -> SupportRequestDto:
        try:
            return await support_requests.create_support_request(conn, notifier, dev, req)
        except PermissionError as exc:
            raise HTTPException(status_code=403, detail=str(exc)) from exc
        except ValueError as exc:
            raise HTTPException(status_code=409, detail=str(exc)) from exc

    @app.post("/support-requests/{request_id}/retry", response_model=SupportRequestDto)
    async def post_retry_support_request(
        request_id: str,
        dev: str = Depends(get_device_id),
    ) -> SupportRequestDto:
        try:
            dto = await support_requests.retry_support_request(conn, notifier, dev, request_id)
        except PermissionError as exc:
            raise HTTPException(status_code=403, detail=str(exc)) from exc
        except ValueError as exc:
            raise HTTPException(status_code=409, detail=str(exc)) from exc
        if dto is None:
            raise HTTPException(status_code=404, detail="Support request not found")
        return dto

    @app.get("/support-requests", response_model=list[SupportRequestDto])
    async def get_support_requests(dev: str = Depends(get_device_id)) -> list[SupportRequestDto]:
        return support_requests.list_support_requests(conn, dev)

    @app.delete("/support-requests/history")
    async def delete_support_requests_history(dev: str = Depends(get_device_id)) -> dict[str, int | bool]:
        deleted = support_requests.delete_support_history(conn, dev)
        return {"ok": True, "deleted": deleted}

    @app.get("/support-requests/{request_id}", response_model=SupportRequestDto)
    async def get_support_request_by_id(
        request_id: str,
        dev: str = Depends(get_device_id),
    ) -> SupportRequestDto:
        dto = support_requests.get_support_request(conn, dev, request_id)
        if dto is None:
            raise HTTPException(status_code=404, detail="Support request not found")
        return dto

    @app.post("/support-requests/{request_id}/cancel", response_model=SupportRequestDto)
    async def post_cancel_support_request(
        request_id: str,
        dev: str = Depends(get_device_id),
    ) -> SupportRequestDto:
        dto = support_requests.cancel_support_request(conn, dev, request_id)
        if dto is None:
            raise HTTPException(status_code=404, detail="Support request not found")
        return dto

    @app.post("/support-requests/{request_id}/escalate", response_model=SupportRequestDto)
    async def post_escalate_support_request(
        request_id: str,
        req: EscalateSupportRequestReq,
        dev: str = Depends(get_device_id),
    ) -> SupportRequestDto:
        try:
            dto = await support_requests.escalate_support_request(conn, notifier, dev, request_id, req)
        except PermissionError as exc:
            raise HTTPException(status_code=403, detail=str(exc)) from exc
        except ValueError as exc:
            raise HTTPException(status_code=409, detail=str(exc)) from exc
        if dto is None:
            raise HTTPException(status_code=404, detail="Support request not found")
        return dto

    @app.post("/events")
    async def post_events(event: Event, dev: str = Depends(get_device_id)) -> dict[str, bool]:
        share_alerts, _ = privacy.get_device_consent(conn, dev)
        if not share_alerts:
            return {"ok": True}
        safe = privacy.sanitize_event(event)
        cur = conn.execute(
            """
            INSERT OR IGNORE INTO events
                (id, device_id, time, type, severity, title, detail, phone, url, pkg)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                safe.id,
                dev,
                safe.time,
                safe.type.value,
                safe.severity.value,
                safe.title,
                safe.detail,
                safe.phone,
                safe.url,
                safe.pkg,
            ),
        )
        conn.commit()
        if cur.rowcount == 1:
            await notify_device(conn, notifier, dev, safe)
        return {"ok": True}

    @app.post("/check-url", response_model=UrlVerdict)
    async def post_check_url(req: CheckUrlReq, _dev: str = Depends(get_device_id)) -> UrlVerdict:
        return await urlcheck.check_url(conn, req.url, client)

    @app.post("/ai/verification-brief", response_model=AiVerificationBriefDto)
    async def post_ai_verification_brief(
        req: AiTextAnalysisReq,
        dev: str = Depends(get_device_id),
    ) -> AiVerificationBriefDto:
        try:
            return await resolved_ai_service.analyze_text(dev, req)
        except PermissionError as exc:
            raise HTTPException(status_code=429, detail=str(exc)) from exc
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

    @app.post("/ai/analyze-screenshot", response_model=AiVerificationBriefDto)
    async def post_ai_analyze_screenshot(
        req: AiScreenshotAnalysisReq,
        dev: str = Depends(get_device_id),
    ) -> AiVerificationBriefDto:
        try:
            return await resolved_ai_service.analyze_screenshot(dev, req)
        except PermissionError as exc:
            raise HTTPException(status_code=429, detail=str(exc)) from exc
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

    @app.get("/blocklist", response_model=BlocklistDelta)
    async def get_blocklist(since: int = 0, _dev: str = Depends(get_device_id)) -> BlocklistDelta:
        return blocklist.delta(conn, since)

    @app.post("/heartbeat")
    async def post_heartbeat(dev: str = Depends(get_device_id)) -> dict[str, bool]:
        heartbeat.touch(conn, dev, int(time.time()))
        return {"ok": True}

    @app.get("/report/weekly", response_model=WeeklyReport)
    async def get_weekly_report(dev: str = Depends(get_device_id)) -> WeeklyReport:
        return report.weekly(conn, dev, int(time.time()))

    return app


app = create_app(
    config.DB_PATH,
    TelegramNotifier(config.BOT_TOKEN),
    require_auth=config.REQUIRE_AUTH_TOKEN,
)
