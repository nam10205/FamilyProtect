import httpx

from app.blocklist import add_domains
from app.main import create_app
from app.urlcheck import check_url, expand_url
from fastapi.testclient import TestClient


def transport(routes):  # routes: {url: (status, location|None)}
    def handler(req):
        st, loc = routes.get(str(req.url), (200, None))
        return httpx.Response(st, headers={"location": loc} if loc else {})

    return httpx.MockTransport(handler)


async def test_follows_redirects_to_scam(conn):
    add_domains(conn, ["vneid-gov.com"], version=1)
    c = httpx.AsyncClient(transport=transport({"https://bit.ly/x": (301, "https://login.vneid-gov.com/a")}))
    v = await check_url(conn, "https://bit.ly/x", c)
    assert v.finalUrl == "https://login.vneid-gov.com/a" and v.domain == "login.vneid-gov.com" and v.blocked


async def test_redirect_loop_stops(conn):
    c = httpx.AsyncClient(
        transport=transport(
            {"http://a.com/": (302, "http://b.com/"), "http://b.com/": (302, "http://a.com/")}
        )
    )
    v = await check_url(conn, "http://a.com/", c)
    assert v.blocked is False


async def test_network_error_is_not_blocked(conn):
    def boom(req):
        raise httpx.ConnectError("x")

    v = await check_url(conn, "bit.ly/y", httpx.AsyncClient(transport=httpx.MockTransport(boom)))
    assert v.finalUrl == "http://bit.ly/y" and v.blocked is False


async def test_head_405_falls_back_to_get(conn):
    add_domains(conn, ["scam.vn"], version=1)

    def handler(req):
        if req.method == "HEAD":
            return httpx.Response(405)
        return httpx.Response(302, headers={"location": "https://scam.vn/login"})

    c = httpx.AsyncClient(transport=httpx.MockTransport(handler))
    v = await check_url(conn, "https://short.link/1", c)
    assert v.finalUrl == "https://scam.vn/login" and v.blocked is True and v.reason == "blocklist"


async def test_max_5_hops_limit(conn):
    routes = {f"http://hop{i}.com/": (302, f"http://hop{i+1}.com/") for i in range(7)}
    c = httpx.AsyncClient(transport=transport(routes))
    v = await check_url(conn, "http://hop0.com/", c)
    assert v.finalUrl == "http://hop5.com/" and v.blocked is False


def test_check_url_endpoint(tmp_path):
    c = httpx.AsyncClient(transport=transport({"https://bit.ly/z": (301, "https://vneid-gov.com/x")}))
    app = create_app(str(tmp_path / "u.db"), start_background=False, http_client=c)
    add_domains(app.state.conn, ["vneid-gov.com"], version=1)
    with TestClient(app) as tc:
        r = tc.post("/check-url", json={"url": "https://bit.ly/z"}, headers={"X-Device-Id": "d1"})
        assert r.status_code == 200
        assert r.json() == {
            "finalUrl": "https://vneid-gov.com/x",
            "domain": "vneid-gov.com",
            "blocked": True,
            "reason": "blocklist",
        }


async def test_ssrf_skips_direct_internal_urls(conn):
    calls: list[str] = []

    def handler(req):
        calls.append(str(req.url))
        return httpx.Response(200)

    c = httpx.AsyncClient(transport=httpx.MockTransport(handler))
    for url in ("http://127.0.0.1/x", "http://169.254.169.254/", "http://localhost:8000/"):
        final = await expand_url(url, c)
        assert final == url
        v = await check_url(conn, url, c)
        assert v.finalUrl == url and v.blocked is False
    assert calls == []


async def test_ssrf_stops_before_redirect_to_private_ip(conn):
    calls: list[str] = []

    def handler(req):
        calls.append(str(req.url))
        if str(req.url) == "https://bit.ly/internal":
            return httpx.Response(302, headers={"location": "http://10.0.0.1/"})
        return httpx.Response(200)

    c = httpx.AsyncClient(transport=httpx.MockTransport(handler))
    v = await check_url(conn, "https://bit.ly/internal", c)
    assert v.finalUrl == "http://10.0.0.1/"
    assert v.blocked is False
    assert calls == ["https://bit.ly/internal"]
