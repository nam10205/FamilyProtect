from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, Header, HTTPException

from app import config, db, pairing
from app.models import Event, PairReq, PairStatus
from app.notifier import Notifier, TelegramNotifier, notify_device


def get_device_id(x_device_id: str | None = Header(None)) -> str:
    """Require non-empty X-Device-Id header on device endpoints."""
    if not x_device_id or not x_device_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-Device-Id header")
    return x_device_id.strip()


def create_app(
    db_path: str,
    notifier: Notifier | None = None,
    start_background: bool = True,
) -> FastAPI:
    """Create the FastAPI application with initialized SQLite storage."""
    conn = db.connect(db_path)
    db.init(conn)

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        try:
            yield
        finally:
            conn.close()

    app = FastAPI(title="FamilyProtect Backend", lifespan=lifespan)
    app.state.conn = conn
    app.state.notifier = notifier

    @app.get("/health")
    def health() -> dict[str, bool]:
        return {"ok": True}

    @app.post("/pair")
    def post_pair(req: PairReq, dev: str = Depends(get_device_id)) -> dict[str, bool]:
        pairing.register_code(conn, dev, req.code)
        return {"ok": True}

    @app.get("/pair/status", response_model=PairStatus)
    def get_pair_status(dev: str = Depends(get_device_id)) -> PairStatus:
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

    @app.post("/heartbeat")
    def heartbeat(_dev: str = Depends(get_device_id)) -> dict[str, bool]:
        return {"ok": True}

    return app


app = create_app(config.DB_PATH, TelegramNotifier(config.BOT_TOKEN))
