import ipaddress
import logging
import sqlite3
from urllib.parse import urljoin, urlparse

import httpx

from app.blocklist import normalize
from app.models import UrlVerdict

logger = logging.getLogger(__name__)

REDIRECT_STATUSES = {301, 302, 303, 307, 308}


async def _fetch_redirect(client: httpx.AsyncClient, url: str) -> tuple[int, str | None]:
    resp = await client.head(url, follow_redirects=False)
    if resp.status_code == 405:
        async with client.stream("GET", url, follow_redirects=False) as get_resp:
            return get_resp.status_code, get_resp.headers.get("location")
    return resp.status_code, resp.headers.get("location")


def _is_internal_host(url: str) -> bool:
    """Return True if URL targets localhost or a loopback/private/link-local/reserved IP literal."""
    host = (urlparse(url).hostname or "").rstrip(".").lower()
    if not host:
        return False
    if host == "localhost" or host.endswith(".localhost"):
        return True
    try:
        ip = ipaddress.ip_address(host)
    except ValueError:
        return False
    return ip.is_loopback or ip.is_private or ip.is_link_local or ip.is_reserved or ip.is_unspecified


async def expand_url(url: str, client: httpx.AsyncClient, max_hops: int = 5) -> str:
    """Follow up to max_hops HTTP redirects using HEAD (fallback GET stream), stopping on internal hosts, loops, or errors."""
    current = url.strip()
    if "://" not in current:
        current = f"http://{current}"

    seen = {current}
    for _ in range(max_hops):
        if _is_internal_host(current):
            break
        try:
            status, location = await _fetch_redirect(client, current)
        except Exception as exc:
            logger.debug("URL expansion stopped for %s: %s", current, exc)
            break

        if status not in REDIRECT_STATUSES or not location:
            break

        next_url = urljoin(current, location.strip())
        if next_url in seen:
            break
        seen.add(next_url)
        current = next_url

    return current


def _domain_candidates(domain: str) -> list[str]:
    parts = domain.split(".")
    if len(parts) < 2:
        return [domain] if domain else []
    return [".".join(parts[i:]) for i in range(len(parts) - 1)]


async def check_url(conn: sqlite3.Connection, url: str, client: httpx.AsyncClient) -> UrlVerdict:
    """Expand short links and check the final domain or any parent domain against the blocklist."""
    final_url = await expand_url(url, client)
    host = urlparse(final_url).hostname or ""
    domain = normalize(host) or host.lower().rstrip(".")
    if domain.startswith("www."):
        domain = domain[4:]

    candidates = _domain_candidates(domain)
    blocked = False
    if candidates:
        placeholders = ",".join("?" for _ in candidates)
        row = conn.execute(
            f"SELECT 1 FROM blocklist WHERE removed = 0 AND domain IN ({placeholders}) LIMIT 1",
            candidates,
        ).fetchone()
        blocked = row is not None

    return UrlVerdict(
        finalUrl=final_url,
        domain=domain,
        blocked=blocked,
        reason="blocklist" if blocked else None,
    )
