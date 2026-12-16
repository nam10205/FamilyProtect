from enum import Enum

from pydantic import BaseModel, ConfigDict, Field


class EventType(str, Enum):
    CALL_BLOCKED = "CALL_BLOCKED"
    CALL_SOS = "CALL_SOS"
    CALL_BURST = "CALL_BURST"
    COMBO_RISK = "COMBO_RISK"
    LINK_BLOCKED = "LINK_BLOCKED"
    QR_RISK = "QR_RISK"
    MSG_SCAM = "MSG_SCAM"
    FAKE_FRIEND = "FAKE_FRIEND"
    APK_RISK = "APK_RISK"
    A11Y_ENABLED = "A11Y_ENABLED"
    HEARTBEAT_LOST = "HEARTBEAT_LOST"
    MONEY_LOST = "MONEY_LOST"
    PROTECTION_OFF = "PROTECTION_OFF"
    TEST = "TEST"


class Severity(str, Enum):
    INFO = "INFO"
    WARN = "WARN"
    DANGER = "DANGER"


class Event(BaseModel):
    model_config = ConfigDict(extra="ignore")

    id: str
    time: int
    type: EventType
    severity: Severity
    title: str
    detail: str = ""
    phone: str | None = None
    url: str | None = None
    pkg: str | None = None


class PairReq(BaseModel):
    code: str = Field(pattern=r"^\d{6}$")


class PairStatus(BaseModel):
    paired: bool
    childName: str | None = None


class CheckUrlReq(BaseModel):
    url: str


class UrlVerdict(BaseModel):
    finalUrl: str
    domain: str
    blocked: bool
    reason: str | None = None


class BlocklistDelta(BaseModel):
    version: int
    add: list[str]
    remove: list[str]


class WeeklyReport(BaseModel):
    linksBlocked: int
    callsFiltered: int
    messagesFlagged: int
    sos: int
