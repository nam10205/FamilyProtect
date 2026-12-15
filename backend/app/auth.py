import base64
import hashlib
import hmac
import json
import secrets
import sqlite3
import time
from dataclasses import dataclass


@dataclass(frozen=True)
class AuthPrincipal:
    device_id: str
    user_id: str | None
    token_version: int
    issued_at: int
    expires_at: int


def _b64url_encode(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def _b64url_decode(raw: str) -> bytes:
    padding = "=" * (-len(raw) % 4)
    return base64.urlsafe_b64decode(raw + padding)


def hash_device_secret(secret: str) -> str:
    salt = secrets.token_hex(16)
    digest = hashlib.sha256(f"{salt}:{secret}".encode("utf-8")).hexdigest()
    return f"{salt}${digest}"


def verify_device_secret(secret: str, stored_hash: str) -> bool:
    if "$" not in stored_hash:
        return False
    salt, expected = stored_hash.split("$", 1)
    actual = hashlib.sha256(f"{salt}:{secret}".encode("utf-8")).hexdigest()
    return hmac.compare_digest(actual, expected)


def issue_bearer_token(
    device_id: str,
    token_version: int,
    signing_secret: str,
    user_id: str | None = None,
    ttl_sec: int = 86400,
    now: int | None = None,
) -> tuple[str, int]:
    ts = int(time.time()) if now is None else int(now)
    exp = ts + int(ttl_sec)
    header = _b64url_encode(json.dumps({"alg": "HS256", "typ": "FPT"}, separators=(",", ":")).encode("utf-8"))
    payload_obj: dict[str, object] = {
        "sub": device_id,
        "tv": int(token_version),
        "iat": ts,
        "exp": exp,
    }
    if user_id:
        payload_obj["uid"] = user_id
    payload = _b64url_encode(json.dumps(payload_obj, separators=(",", ":")).encode("utf-8"))
    signing_input = f"{header}.{payload}".encode("ascii")
    sig = _b64url_encode(hmac.new(signing_secret.encode("utf-8"), signing_input, hashlib.sha256).digest())
    return f"{header}.{payload}.{sig}", exp


def register_or_authenticate_device(
    conn: sqlite3.Connection,
    device_id: str,
    device_secret: str,
    signing_secret: str,
    user_id: str | None = None,
    ttl_sec: int = 86400,
    now: int | None = None,
) -> tuple[str, int, int]:
    """
    Bind or verify a high-entropy device secret before issuing a signed bearer token.
    Prevents spoofing an already-registered deviceId by requiring the original secret.
    Returns `(access_token, expires_at_sec, token_version)`.
    """
    clean_dev = device_id.strip()
    clean_secret = device_secret.strip()
    if not clean_dev:
        raise ValueError("MISSING_DEVICE_ID")
    if len(clean_secret) < 16:
        raise ValueError("DEVICE_SECRET_TOO_SHORT")

    clean_uid = user_id.strip() if user_id and user_id.strip() else None

    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")

    row = conn.execute(
        "SELECT device_secret_hash, COALESCE(token_version, 1) AS tv, user_id FROM devices WHERE id = ?",
        (clean_dev,),
    ).fetchone()

    if row is None:
        secret_hash = hash_device_secret(clean_secret)
        tv = 1
        conn.execute(
            "INSERT INTO devices (id, device_secret_hash, token_version, user_id) VALUES (?, ?, ?, ?)",
            (clean_dev, secret_hash, tv, clean_uid),
        )
        effective_uid = clean_uid
    else:
        existing_hash = row["device_secret_hash"]
        tv = int(row["tv"] or 1)
        if existing_hash:
            if not verify_device_secret(clean_secret, existing_hash):
                conn.rollback()
                raise PermissionError("DEVICE_SECRET_MISMATCH")
        else:
            # First-time auth upgrade for a legacy device created prior to token hardening
            existing_hash = hash_device_secret(clean_secret)
            conn.execute(
                "UPDATE devices SET device_secret_hash = ?, token_version = ? WHERE id = ?",
                (existing_hash, tv, clean_dev),
            )
        effective_uid = clean_uid or row["user_id"]
        if clean_uid and clean_uid != row["user_id"]:
            conn.execute("UPDATE devices SET user_id = ? WHERE id = ?", (clean_uid, clean_dev))

    conn.commit()
    token, exp = issue_bearer_token(
        device_id=clean_dev,
        token_version=tv,
        signing_secret=signing_secret,
        user_id=effective_uid,
        ttl_sec=ttl_sec,
        now=now,
    )
    return token, exp, tv


def verify_bearer_token(
    conn: sqlite3.Connection,
    token: str,
    signing_secret: str,
    now: int | None = None,
) -> AuthPrincipal:
    parts = token.strip().split(".")
    if len(parts) != 3:
        raise PermissionError("MALFORMED_TOKEN")
    header_b64, payload_b64, sig_b64 = parts
    signing_input = f"{header_b64}.{payload_b64}".encode("ascii")
    expected_sig = _b64url_encode(
        hmac.new(signing_secret.encode("utf-8"), signing_input, hashlib.sha256).digest()
    )
    if not hmac.compare_digest(sig_b64, expected_sig):
        raise PermissionError("INVALID_TOKEN_SIGNATURE")

    try:
        payload = json.loads(_b64url_decode(payload_b64).decode("utf-8"))
    except Exception as exc:
        raise PermissionError("INVALID_TOKEN_PAYLOAD") from exc

    device_id = str(payload.get("sub") or "").strip()
    exp = int(payload.get("exp") or 0)
    iat = int(payload.get("iat") or 0)
    tv = int(payload.get("tv") or 0)
    user_id = payload.get("uid")
    if not device_id or exp <= 0 or tv <= 0:
        raise PermissionError("INVALID_TOKEN_CLAIMS")

    ts = int(time.time()) if now is None else int(now)
    if ts > exp:
        raise PermissionError("TOKEN_EXPIRED")

    row = conn.execute(
        "SELECT COALESCE(token_version, 1) AS tv, device_secret_hash FROM devices WHERE id = ?",
        (device_id,),
    ).fetchone()
    if row is None or not row["device_secret_hash"]:
        raise PermissionError("UNKNOWN_OR_UNREGISTERED_DEVICE")
    if int(row["tv"] or 1) != tv:
        raise PermissionError("TOKEN_REVOKED")

    return AuthPrincipal(
        device_id=device_id,
        user_id=str(user_id) if user_id else None,
        token_version=tv,
        issued_at=iat,
        expires_at=exp,
    )


def revoke_device_tokens(conn: sqlite3.Connection, device_id: str) -> int:
    """Increment token_version to immediately invalidate all issued bearer tokens for device_id."""
    if not conn.in_transaction:
        conn.execute("BEGIN IMMEDIATE")
    conn.execute(
        "UPDATE devices SET token_version = COALESCE(token_version, 1) + 1 WHERE id = ?",
        (device_id,),
    )
    row = conn.execute(
        "SELECT COALESCE(token_version, 1) AS tv FROM devices WHERE id = ?",
        (device_id,),
    ).fetchone()
    conn.commit()
    return int(row["tv"]) if row is not None else 1
