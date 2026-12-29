"""以临时目录和模拟导出验证日周保留与故障边界。"""
from datetime import date, timedelta
from pathlib import Path
from subprocess import CalledProcessError
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from backup import archive


class RetentionTest(unittest.TestCase):
    def setUp(self) -> None:
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.folder = Path(temp.name)

    @patch("backup.print")
    def test_retention_across_year(self, _print) -> None:
        other = self.folder / "daily-test-xx-xx.sql"
        other.write_bytes(b"manual")
        with patch("backup.subprocess.run") as run:
            run.side_effect = lambda command, stdout, **kwargs: stdout.write(command[0].encode())
            for n in range(40):
                archive(self.folder, date(2026, 12, 1) + timedelta(days=n), [str(n)])
        self.assertEqual(len(list(self.folder.glob("daily-2*"))), 7)
        self.assertEqual(len(list(self.folder.glob("weekly-*"))), 4)
        self.assertEqual((self.folder / "weekly-2027-W01.sql").read_bytes(), b"39")
        self.assertEqual(other.read_bytes(), b"manual")

    @patch("backup.subprocess.run")
    def test_failed_or_empty_backup_keeps_last_good(self, run) -> None:
        daily = self.folder / "daily-2026-12-29.sql"
        daily.write_bytes(b"good")
        with self.assertRaises(ValueError):
            archive(self.folder, date(2026, 12, 29), ["dump"])
        run.side_effect = CalledProcessError(1, ["dump"])
        with self.assertRaises(CalledProcessError):
            archive(self.folder, date(2026, 12, 29), ["dump"])
        self.assertEqual(daily.read_bytes(), b"good")
