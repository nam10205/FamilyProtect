from app.blocklist import add_domains, delta, normalize, remove_domains


def test_delta_since_version(conn):
    conn.execute("DELETE FROM blocklist")
    conn.commit()
    add_domains(conn, ["a.com", "WWW.B.com."], version=1)
    add_domains(conn, ["c.com"], version=2)
    remove_domains(conn, ["a.com"], version=3)
    assert delta(conn, 0).model_dump() == {"version": 3, "add": ["b.com", "c.com"], "remove": []}
    assert delta(conn, 1).model_dump() == {"version": 3, "add": ["c.com"], "remove": ["a.com"]}
    assert delta(conn, 3).model_dump() == {"version": 3, "add": [], "remove": []}


def test_seed_loaded_on_start(client):
    body = client.get("/blocklist?since=0", headers={"X-Device-Id": "d"}).json()
    assert "vneid-gov.com" in body["add"] and body["version"] >= 1


def test_normalize_rejects_junk():
    assert [normalize(x) for x in ["# x", "", "localhost", "Bad.Top."]] == [None, None, None, "bad.top"]


def test_add_domains_ignores_duplicates_and_counts_accurately(conn):
    conn.execute("DELETE FROM blocklist")
    conn.commit()
    assert add_domains(conn, ["x.com", "WWW.X.com.", "y.com"], version=1) == 2
    assert add_domains(conn, ["x.com", "z.com"], version=2) == 1
    assert delta(conn, 1).model_dump() == {"version": 2, "add": ["z.com"], "remove": []}
