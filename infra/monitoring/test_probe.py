"""以本地临时 HTTP 服务验证巡检结果、错误退出和输出边界。"""
from contextlib import redirect_stderr, redirect_stdout
from http.server import BaseHTTPRequestHandler, HTTPServer
from io import StringIO
import threading
import unittest

from probe import probe


class ProbeTest(unittest.TestCase):
    def setUp(self) -> None:
        self.routes = {
            "/": (200, b"<html></html>"),
            "/api/v1/ping": (200, b"pong"),
            "/api/v1/stats/overview?field=SYNTHETIC": (200, b'{"code":0,"data":{"state":"ready"}}'),
        }
        routes = self.routes

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                status, body = routes.get(self.path, (404, b""))
                self.send_response(status)
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, format: str, *args: object) -> None:
                pass

        server = HTTPServer(("127.0.0.1", 0), Handler)
        self.addCleanup(server.server_close)
        worker = threading.Thread(target=server.serve_forever, args=(0.01,))
        worker.start()
        self.addCleanup(worker.join)
        self.addCleanup(server.shutdown)
        self.origin = f"http://127.0.0.1:{server.server_port}"

    def run_probe(self, stage2: bool = True) -> int:
        output = StringIO()
        with redirect_stdout(output), redirect_stderr(output):
            status = probe(self.origin, stage2)
        self.assertNotIn("private-detail", output.getvalue())
        return status

    def test_ready_and_empty_stack(self) -> None:
        self.assertEqual(self.run_probe(), 0)
        self.routes["/api/v1/stats/overview?field=SYNTHETIC"] = (
            200, b'{"code":0,"data":{"state":"not_generated"}}'
        )
        self.assertEqual(self.run_probe(), 0)

    def test_stage2_only_checks_stats(self) -> None:
        path = "/api/v1/stats/overview?field=SYNTHETIC"
        for body in (b'{"code":1,"data":{"state":"ready"}}', b"private-detail",
                     b'{"code":0,"data":{"state":"refresh_failed"}}', b'{"code":0}'):
            with self.subTest(body=body):
                self.routes[path] = (200, body)
                self.assertEqual(self.run_probe(), 1)
                self.assertEqual(self.run_probe(stage2=False), 0)

    def test_gateway_rejects_fallback_and_http_errors(self) -> None:
        for response in ((200, b"<html>private-detail</html>"), (302, b"pong"), (503, b"pong")):
            with self.subTest(response=response):
                self.routes["/api/v1/ping"] = response
                self.assertEqual(self.run_probe(), 1)

    def test_invalid_homepage(self) -> None:
        self.routes["/"] = (200, b"private-detail")
        self.assertEqual(self.run_probe(), 1)

    def test_reject_credentials(self) -> None:
        with self.assertRaises(ValueError):
            probe("http://name:private-detail@localhost", False)
