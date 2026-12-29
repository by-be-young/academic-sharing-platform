"""验证 Docker Compose 两种输出格式，以及异常退出和阈值边界。"""
from __future__ import annotations

from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
import json
import unittest
from unittest.mock import patch

import containers


class ContainerTests(unittest.TestCase):
    def evaluate(self, health: str = "healthy", *, services: str = "web", array: bool = False,
                 cpu: float | None = None, memory: float | None = None, empty: bool = False) -> int:
        row = {"Name": "demo-web-1", "Service": "web", "State": "running", "Health": health}
        stats = {"Name": row["Name"], "CPUPerc": "120.3%", "MemPerc": "78.5%"}
        responses = [services, json.dumps([row] if array else row), "" if empty else json.dumps(stats)]
        with patch.object(containers, "run", side_effect=responses), redirect_stderr(StringIO()), redirect_stdout(StringIO()):
            return containers.check("stage2", cpu, memory)

    def test_healthy_and_no_healthcheck(self) -> None:
        self.assertEqual(self.evaluate(array=True), 0)
        self.assertEqual(self.evaluate("", cpu=150, memory=90), 0)

    def test_missing_or_unhealthy_service(self) -> None:
        self.assertEqual(self.evaluate("unhealthy"), 1)
        self.assertEqual(self.evaluate(services="web\nes"), 1)
        self.assertEqual(self.evaluate(empty=True), 1)

    def test_cpu_and_memory_alerts(self) -> None:
        self.assertEqual(self.evaluate(cpu=120.3), 1)
        self.assertEqual(self.evaluate(memory=70), 1)
