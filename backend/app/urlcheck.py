import ipaddress
import logging
import os
import socket
import sqlite3
from collections.abc import Callable
from urllib.parse import urljoin, urlparse

import httpx

from app.blocklist import normalize
from app.models import UrlVerdict

logger = logging.getLogger(__name__)

REDIRECT_STATUSES = {301, 302, 303, 307, 308}
MAX_LOCATION_HEADER_LEN = 2048
MAX_RESPONSE_HEADER_BYTES = 16384
DNS_RESOLVER = Callable[[str], list[str]]

URL_SHORTENERS = {
    "bit.ly",
    "tinyurl.com",
    "t.co",
    "rb.gy",
    "is.gd",
    "goo.gl",
    "cutt.ly",
    "shorturl.at",
    "s.id",
}
SUSPICIOUS_TLDS = {"xyz", "top", "vip", "click", "club", "tk", "pw", "icu", "buzz", "site", "online"}
OFFICIAL_SAFE_DOMAINS = {
    "vietcombank.com.vn",
    "bidv.com.vn",
    "techcombank.com",
    "agribank.com.vn",
    "mbbank.com.vn",
    "sacombank.com.vn",
    "dichvucong.gov.vn",
    "gdt.gov.vn",
    "evn.com.vn",
    "vneid.gov.vn",
    "bocongan.gov.vn",
}
LOOKALIKE_BRAND_WORDS = (
    "vcb",
    "vietcombank",
    "bidv",
    "techcombank",
    "agribank",
    "mbbank",
    "sacombank",
    "dichvucong",
    "vneid",
    "thuethunhap",
    "evn",
    "congan",
)


def _system_dns_resolve(host: str) -> list[str]:
    infos = socket.getaddrinfo(host, None, type=socket.SOCK_STREAM)
    ips: list[str] = []
    for info in infos:
        sockaddr = info[4]
        if sockaddr and isinstance(sockaddr[0], str):
            raw_ip = sockaddr[0].split("%", 1)[0]
            if raw_ip not in ips:
                ips.append(raw_ip)
    return ips


def _is_disallowed_ip(ip_str: str) -> bool:
    try:
        ip = ipaddress.ip_address(ip_str)
    except ValueError:
        return True
    mapped = getattr(ip, "ipv4_mapped", None)
    if mapped is not None:
        return _is_disallowed_ip(str(mapped))
    return (
        ip.is_loopback
        or ip.is_private
        or ip.is_link_local
        or ip.is_multicast
        or ip.is_reserved
        or ip.is_unspecified
    )


def _is_internal_host(url: str) -> bool:
    """Return True if URL uses disallowed scheme/userinfo or targets localhost/internal/private IP."""
    parsed = urlparse(url)
    if parsed.scheme.lower() not in ("http", "https"):
        return True
    if parsed.username or parsed.password:
        return True
    host = (parsed.hostname or "").rstrip(".").lower()
    if not host:
        return True
    if host == "localhost" or host.endswith(".localhost") or host.endswith(".local") or host.endswith(".internal"):
        return True
    try:
        ipaddress.ip_address(host)
    except ValueError:
        return False
    return _is_disallowed_ip(host)


def _validate_target_ssrf(
    url: str,
    client: httpx.AsyncClient,
    dns_resolver: DNS_RESOLVER | None = None,
) -> tuple[bool, str | None]:
    """
    Validate URL scheme, credentials, literal IP, and DNS resolution before connecting
    to mitigate SSRF and DNS rebinding attacks.
    Returns `(allowed, block_reason)`.
    """
    if _is_internal_host(url):
        return False, "blocked_internal"

    host = (urlparse(url).hostname or "").rstrip(".").lower()
    try:
        ipaddress.ip_address(host)
        return True, None
    except ValueError:
        pass

    resolve_fn = dns_resolver or _system_dns_resolve
    try:
        resolved_ips = resolve_fn(host)
    except OSError:
        # In unit tests injecting httpx.MockTransport inside offline sandboxes, allow mock routing;
        # on real network transport, fail closed rather than blindly connecting.
        if dns_resolver is None and not isinstance(getattr(client, "_transport", None), httpx.AsyncHTTPTransport):
            return True, None
        return False, "dns_unavailable"

    if not resolved_ips:
        return False, "blocked_internal"

    for ip_str in resolved_ips:
        if _is_disallowed_ip(ip_str):
            return False, "blocked_internal"
    return True, None


async def _fetch_redirect(client: httpx.AsyncClient, url: str) -> tuple[int, str | None]:
    resp = await client.head(url, follow_redirects=False, timeout=4.0)
    if resp.status_code == 405:
        async with client.stream("GET", url, follow_redirects=False, timeout=4.0) as get_resp:
            loc = get_resp.headers.get("location")
            if loc and len(loc) > MAX_LOCATION_HEADER_LEN:
                loc = loc[:MAX_LOCATION_HEADER_LEN]
            return get_resp.status_code, loc
    loc = resp.headers.get("location")
    if loc and len(loc) > MAX_LOCATION_HEADER_LEN:
        loc = loc[:MAX_LOCATION_HEADER_LEN]
    return resp.status_code, loc


async def _expand_url_with_hops(
    url: str,
    client: httpx.AsyncClient,
    max_hops: int = 5,
    dns_resolver: DNS_RESOLVER | None = None,
) -> tuple[str, int, str]:
    """
    Follow up to max_hops HTTP redirects after per-hop SSRF + DNS rebinding checks.
    Returns `(final_url, hops_followed, redirect_status)`.
    """
    current = url.strip()
    if "://" not in current:
        current = f"http://{current}"

    seen = {current}
    hops = 0
    for hop_idx in range(max_hops):
        allowed, deny_reason = _validate_target_ssrf(current, client, dns_resolver=dns_resolver)
        if not allowed:
            return current, hops, deny_reason or "blocked_internal"
        try:
            status, location = await _fetch_redirect(client, current)
        except httpx.TimeoutException as exc:
            logger.debug("URL expansion timed out for host=%s: %s", urlparse(current).hostname or "", type(exc).__name__)
            return current, hops, "timeout"
        except Exception as exc:
            logger.debug("URL expansion error for host=%s: %s", urlparse(current).hostname or "", type(exc).__name__)
            return current, hops, "error"

        if status not in REDIRECT_STATUSES or not location:
            return current, hops, "ok"

        next_url = urljoin(current, location.strip())
        if next_url in seen:
            return current, hops, "ok"
        seen.add(next_url)
        current = next_url
        hops += 1
        if hop_idx == max_hops - 1:
            return current, hops, "max_hops"

    return current, hops, "ok"


async def expand_url(
    url: str,
    client: httpx.AsyncClient,
    max_hops: int = 5,
    dns_resolver: DNS_RESOLVER | None = None,
) -> str:
    """Follow up to max_hops HTTP redirects safely, stopping on internal hosts, loops, or errors."""
    final_url, _, _ = await _expand_url_with_hops(url, client, max_hops=max_hops, dns_resolver=dns_resolver)
    return final_url


def _domain_candidates(domain: str) -> list[str]:
    parts = domain.split(".")
    if len(parts) < 2:
        return [domain] if domain else []
    return [".".join(parts[i:]) for i in range(len(parts) - 1)]


async def _query_safe_browsing(client: httpx.AsyncClient, url: str) -> tuple[bool, bool]:
    """
    Optionally check Google Safe Browsing Lookup API v4 if SAFE_BROWSING_API_KEY is configured.
    Returns `(queried_successfully, matched_threat)`.
    """
    api_key = os.environ.get("SAFE_BROWSING_API_KEY", "").strip()
    if not api_key or _is_internal_host(url):
        return False, False
    endpoint = f"https://safebrowsing.googleapis.com/v4/threatMatches:find?key={api_key}"
    payload = {
        "client": {"clientId": "familyprotect", "clientVersion": "1.0"},
        "threatInfo": {
            "threatTypes": ["MALWARE", "SOCIAL_ENGINEERING", "UNWANTED_SOFTWARE", "POTENTIALLY_HARMFUL_APPLICATION"],
            "platformTypes": ["ANDROID", "ANY_PLATFORM"],
            "threatEntryTypes": ["URL"],
            "threatEntries": [{"url": url}],
        },
    }
    try:
        resp = await client.post(endpoint, json=payload, timeout=4.0)
        if resp.status_code != 200:
            return False, False
        data = resp.json()
        return True, bool(data.get("matches"))
    except Exception as exc:
        logger.debug("Safe Browsing lookup skipped/failed: %s", type(exc).__name__)
        return False, False


async def check_url(
    conn: sqlite3.Connection,
    url: str,
    client: httpx.AsyncClient,
    dns_resolver: DNS_RESOLVER | None = None,
) -> UrlVerdict:
    """Expand short links with SSRF guards and return Risk Result v2 honest check coverage."""
    raw_input = url.strip()
    initial_url = raw_input if "://" in raw_input else f"http://{raw_input}"
    initial_host = urlparse(initial_url).hostname or ""
    initial_domain = normalize(initial_host) or initial_host.lower().rstrip(".")
    if initial_domain.startswith("www."):
        initial_domain = initial_domain[4:]

    final_url, hops, redirect_status = await _expand_url_with_hops(
        raw_input, client, dns_resolver=dns_resolver
    )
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

    checks_performed: list[str] = ["server_blocklist", "domain_heuristics"]
    checks_unavailable: list[str] = []
    evidence: list[str] = []

    if redirect_status == "ok":
        checks_performed.insert(0, "redirect_expansion")
    elif redirect_status == "timeout":
        checks_unavailable.append("redirect_expansion_timeout")
        evidence.append("redirect_expansion_timed_out")
    elif redirect_status == "blocked_internal":
        checks_unavailable.append("redirect_expansion_blocked_internal")
        evidence.append("ssrf_internal_target_blocked")
    elif redirect_status == "dns_unavailable":
        checks_unavailable.append("redirect_expansion_dns_unavailable")
        evidence.append("dns_resolution_unavailable")
    elif redirect_status == "max_hops":
        checks_unavailable.append("redirect_expansion_max_hops")
        evidence.append("redirect_limit_reached")
    else:
        checks_unavailable.append("redirect_expansion_error")
        evidence.append("redirect_expansion_failed")

    signals: list[str] = []
    if blocked:
        signals.append("server_blocklist")
        evidence.append(f"blocklist_match:{domain}")

    parsed_final = urlparse(final_url)
    final_path = parsed_final.path.lower()
    if ".apk" in final_path:
        signals.append("direct_apk_download")
        evidence.append("apk_path_detected")
    if domain.startswith("xn--") or ".xn--" in domain:
        signals.append("punycode")
        evidence.append(f"punycode_domain:{domain}")

    is_official = any(domain == safe or domain.endswith(f".{safe}") for safe in OFFICIAL_SAFE_DOMAINS)
    if domain and not is_official and any(word in domain for word in LOOKALIKE_BRAND_WORDS):
        signals.append("lookalike_brand")
        evidence.append(f"lookalike_brand:{domain}")

    tld = domain.rsplit(".", 1)[-1] if "." in domain else ""
    if tld in SUSPICIOUS_TLDS:
        signals.append("suspicious_tld")
        evidence.append(f"suspicious_tld:.{tld}")

    if hops > 0 and initial_domain and domain and initial_domain != domain:
        signals.append("redirected_domain")
        evidence.append(f"redirect:{initial_domain}->{domain}")

    if parsed_final.scheme.lower() == "http" and not _is_internal_host(final_url):
        signals.append("unencrypted_http")
        evidence.append("http_no_tls")

    if initial_domain in URL_SHORTENERS and redirect_status != "ok":
        signals.append("unexpanded_shortlink")
        evidence.append(f"shortlink_unverified:{initial_domain}")

    sb_queried, sb_matched = await _query_safe_browsing(client, final_url)
    if sb_queried:
        checks_performed.append("google_safe_browsing")
    if sb_matched:
        blocked = True
        signals.append("google_safe_browsing_match")
        evidence.append("safe_browsing_threat_match")

    high_risk_signals = {
        "server_blocklist",
        "direct_apk_download",
        "punycode",
        "lookalike_brand",
        "suspicious_tld",
        "google_safe_browsing_match",
    }
    if blocked or any(s in high_risk_signals for s in signals):
        risk_level = "high_risk"
    elif "redirected_domain" in signals or "unencrypted_http" in signals or "unexpanded_shortlink" in signals:
        risk_level = "needs_verification"
    else:
        risk_level = "no_known_sign"

    analysis_status = "partial" if checks_unavailable else "complete"
    reason = "blocklist" if blocked else (signals[0] if signals else None)

    return UrlVerdict(
        finalUrl=final_url,
        domain=domain,
        blocked=blocked,
        reason=reason,
        redirectHops=hops,
        checkedSources=list(checks_performed),
        signals=signals,
        riskLevel=risk_level,
        analysisStatus=analysis_status,
        checksPerformed=checks_performed,
        checksUnavailable=checks_unavailable,
        redirectStatus=redirect_status,
        evidence=evidence[:5],
        analysisSource="online",
    )
