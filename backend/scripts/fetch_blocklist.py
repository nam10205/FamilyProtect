import argparse
import sys
from pathlib import Path
from urllib.parse import urlparse

import httpx

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from app import db  # noqa: E402
from app.blocklist import (  # noqa: E402
    add_domains,
    current_version,
    load_seed_if_empty,
    normalize,
)

HOSTSVN_URL = "https://raw.githubusercontent.com/bigdargon/hostsVN/master/option/domain.txt"
OPENPHISH_URL = "https://openphish.com/feed.txt"


def _parse_domain_line(line: str) -> str | None:
    text = line.split("#", 1)[0].strip()
    if not text:
        return None
    parts = text.split()
    candidate = parts[-1] if len(parts) > 1 else parts[0]
    return normalize(candidate)


def _parse_url_line(line: str) -> str | None:
    text = line.strip()
    if not text or text.startswith("#"):
        return None
    host = urlparse(text).hostname or ""
    return normalize(host)


def fetch_domains(limit: int) -> list[str]:
    sources = [
        ("hostsVN", HOSTSVN_URL, _parse_domain_line),
        ("OpenPhish", OPENPHISH_URL, _parse_url_line),
    ]
    seen: set[str] = set()
    collected: list[str] = []

    with httpx.Client(timeout=15, follow_redirects=True) as client:
        for name, url, parser in sources:
            try:
                resp = client.get(url)
                resp.raise_for_status()
            except Exception as exc:
                print(f"[WARN] Không tải được nguồn {name} ({url}): {exc}", file=sys.stderr)
                continue

            for line in resp.text.splitlines():
                domain = parser(line)
                if domain and domain not in seen:
                    seen.add(domain)
                    collected.append(domain)
                    if len(collected) >= limit:
                        return collected
    return collected


def main() -> None:
    parser = argparse.ArgumentParser(description="Fetch open blocklist feeds into SQLite.")
    parser.add_argument("--db", default="fp.db", help="Path to SQLite database")
    parser.add_argument("--limit", type=int, default=5000, help="Max new domains to collect")
    args = parser.parse_args()

    conn = db.connect(args.db)
    try:
        db.init(conn)
        load_seed_if_empty(conn)
        existing = {
            r["domain"] for r in conn.execute("SELECT domain FROM blocklist WHERE removed = 0").fetchall()
        }
        fetched = fetch_domains(args.limit + len(existing))
        new_domains = [d for d in fetched if d not in existing][: args.limit]
        next_ver = current_version(conn) + 1
        added = add_domains(conn, new_domains, version=next_ver) if new_domains else 0
        print(f"Added {added} domains (version {current_version(conn)})")
    finally:
        conn.close()


if __name__ == "__main__":
    main()
