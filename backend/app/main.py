import asyncio
import contextlib
import logging
import time
from contextlib import asynccontextmanager

import httpx
from fastapi import Depends, FastAPI, Header, HTTPException

from app import blocklist, bot, config, db, heartbeat, pairing, report, urlcheck
from app.models import BlocklistDelta, CheckUrlReq, Event, PairReq, PairStatus, UrlVerdict, WeeklyReport
from app.notifier import Notifier, TelegramNotifier, notify_device

logger = logging.getLogger(__name__)


async def get_device_id(x_device_id: str | None = Header(None)) -> str:
    """Require non-empty X-Device-Id header on device endpoints."""
    if not x_device_id or not x_device_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-Device-Id header")
    return x_device_id.strip()


def create_app(
    db_path: str,
    notifier: Notifier | None = None,
    start_background: bool = True,
    http_client: httpx.AsyncClient | None = None,
    bot_token: str | None = None,
) -> FastAPI:
    """Create the FastAPI application with initialized SQLite storage."""
    conn = db.connect(db_path)
    db.init(conn)
    blocklist.load_seed_if_empty(conn)
    owns_http_client = http_client is None
    client = http_client or httpx.AsyncClient(timeout=5, follow_redirects=False)
    token = config.BOT_TOKEN if bot_token is None else bot_token.strip()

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

    @app.post("/pair")
    async def post_pair(req: PairReq, dev: str = Depends(get_device_id)) -> dict[str, bool]:
        pairing.register_code(conn, dev, req.code)
        return {"ok": True}

    @app.get("/pair/status", response_model=PairStatus)
    async def get_pair_status(dev: str = Depends(get_device_id)) -> PairStatus:
        return pairing.pair_status(conn, dev)

    @app.post("/events")
    async def post_events(event: Event, dev: str = Depends(get_device_id)) -> dict[str, bool]:
        cur = conn.execute(
            """
            INSERT OR IGNORE INTO events
                (id, device_id, time, type, severity, title, detail, phone, url, pkg)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            (
                event.id,
                dev,
                event.time,
                event.type.value,
                event.severity.value,
                event.title,
                event.detail,
                event.phone,
                event.url,
                event.pkg,
            ),
        )
        conn.commit()
        if cur.rowcount == 1:
            await notify_device(conn, notifier, dev, event)
        return {"ok": True}

    @app.post("/check-url", response_model=UrlVerdict)
    async def post_check_url(req: CheckUrlReq, _dev: str = Depends(get_device_id)) -> UrlVerdict:
        return await urlcheck.check_url(conn, req.url, client)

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


app = create_app(config.DB_PATH, TelegramNotifier(config.BOT_TOKEN))
