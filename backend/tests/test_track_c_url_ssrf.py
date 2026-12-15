import httpx

from app.urlcheck import check_url


async def test_dns_rebinding_and_credentials_ssrf_blocked(conn):
    called_urls: list[str] = []

    def handler(req: httpx.Request) -> httpx.Response:
        called_urls.append(str(req.url))
        return httpx.Response(200)

    client = httpx.AsyncClient(transport=httpx.MockTransport(handler))

    # 1. Domain resolving to loopback IP (DNS rebinding) MUST be blocked BEFORE network call
    v_loop = await check_url(
        conn,
        "https://rebind-local.example/steal",
        client,
        dns_resolver=lambda _host: ["127.0.0.1"],
    )
    assert v_loop.analysisStatus == "partial"
    assert v_loop.redirectStatus == "blocked_internal"
    assert "redirect_expansion" not in v_loop.checksPerformed
    assert "redirect_expansion_blocked_internal" in v_loop.checksUnavailable
    assert called_urls == []

    # 2. Domain resolving to IPv4-mapped IPv6 private address (::ffff:10.0.0.5) MUST be blocked
    v_v6 = await check_url(
        conn,
        "https://rebind-v6.example/steal",
        client,
        dns_resolver=lambda _host: ["::ffff:10.0.0.5"],
    )
    assert v_v6.redirectStatus == "blocked_internal"
    assert called_urls == []

    # 3. Embedded userinfo credentials in URL rejected
    v_creds = await check_url(
        conn,
        "https://user:pass@evil-bank.example/",
        client,
        dns_resolver=lambda _host: ["93.184.216.34"],
    )
    assert v_creds.redirectStatus == "blocked_internal"
    assert called_urls == []


async def test_redirect_timeout_returns_partial_and_flags_shortlink(conn):
    def timeout_handler(req: httpx.Request) -> httpx.Response:
        raise httpx.ReadTimeout("slow", request=req)

    client = httpx.AsyncClient(transport=httpx.MockTransport(timeout_handler))
    verdict = await check_url(
        conn,
        "https://bit.ly/timeout-case",
        client,
        dns_resolver=lambda _host: ["93.184.216.34"],
    )
    assert verdict.analysisStatus == "partial"
    assert verdict.redirectStatus == "timeout"
    assert "redirect_expansion" not in verdict.checksPerformed
    assert "redirect_expansion_timeout" in verdict.checksUnavailable
    # Must NOT claim no_known_sign for an unexpanded shortened URL
    assert verdict.riskLevel == "needs_verification"
    assert "unexpanded_shortlink" in verdict.signals
