"""从 Web 入口巡检首页和网关，隔离联调时附加统计快照检查。"""
from __future__ import annotations

import argparse
from http.client import HTTPConnection, HTTPException, HTTPSConnection
import json
import sys
from urllib.parse import urlsplit


def check_response(path: str, body: bytes) -> bool:
    """识别错误页和业务错误，避免仅凭 HTTP 200 判定服务健康。"""
    if path == "/":
        return b"<html" in body.lower()
    if path == "/api/v1/ping":
        return body.strip() == b"pong"
    result = json.loads(body)
    if not isinstance(result, dict) or type(result.get("code")) is not int or result["code"] != 0:
        return False
    data = result.get("data")
    return isinstance(data, dict) and data.get("state") in ("not_generated", "ready")


def probe(origin: str, stage2: bool) -> int:
    """分别检查各路径的原始状态码，不跟随重定向或打印响应正文。"""
    url = urlsplit(origin)
    if (url.scheme not in ("http", "https") or not url.hostname or url.username is not None
            or url.path not in ("", "/") or url.query or url.fragment):
        raise ValueError("入口应为仅含协议、主机和可选端口的 HTTP(S) 地址")
    client = HTTPSConnection if url.scheme == "https" else HTTPConnection
    paths = ["/", "/api/v1/ping"]
    if stage2:
        paths.append("/api/v1/stats/overview?field=SYNTHETIC")
    failed = False
    for path in paths:
        connection = client(url.hostname, url.port, timeout=15)
        try:
            connection.request("GET", path)
            response = connection.getresponse()
            ok = response.status == 200 and check_response(path, response.read())
            print(f"{'PASS' if ok else 'FAIL'} {path} HTTP {response.status}")
            failed |= not ok
        except (HTTPException, OSError, ValueError) as error:
            print(f"FAIL {path} {type(error).__name__}", file=sys.stderr)
            failed = True
        finally:
            connection.close()
    return int(failed)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("origin", nargs="?", default="http://127.0.0.1:18080")
    parser.add_argument("--stage2", action="store_true", help="检查隔离环境的合成统计响应")
    args = parser.parse_args()
    try:
        sys.exit(probe(args.origin, args.stage2))
    except ValueError as error:
        parser.error(str(error))
