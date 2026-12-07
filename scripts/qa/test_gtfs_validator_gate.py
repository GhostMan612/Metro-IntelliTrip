# As Above, So Below. As Within, So Without.
# The Future Dictates the Past and the Past is Always Present.
"""Unit tests for gtfs_validator_gate (M20 / Plan S). Stdlib only."""

import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import gtfs_validator_gate as gate


def write_report(directory, notices):
    path = Path(directory) / "report.json"
    path.write_text(json.dumps({"notices": notices}), encoding="utf-8")
    return path


class ParseReportTest(unittest.TestCase):
    def test_counts_by_severity_and_code(self):
        with tempfile.TemporaryDirectory() as tmp:
            report = write_report(
                tmp,
                [
                    {"code": "missing_required_column", "severity": "ERROR", "totalNotices": 1},
                    {"code": "stops_too_close", "severity": "WARNING", "totalNotices": 2},
                    {"code": "feed_expiration_date30_days", "severity": "WARNING", "totalNotices": 1},
                ],
            )
            counts, per_code = gate.parse_report(report)
        self.assertEqual(counts, {"ERROR": 1, "WARNING": 3, "INFO": 0})
        self.assertEqual(per_code[("ERROR", "missing_required_column")], 1)


class MiniGateTest(unittest.TestCase):
    def test_unallowlisted_error_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            report = write_report(
                tmp, [{"code": "missing_required_column", "severity": "ERROR", "totalNotices": 1}]
            )
            self.assertEqual(gate.main(["--mode", "mini", "--report", str(report)]), 1)

    def test_allowlisted_error_passes(self):
        with tempfile.TemporaryDirectory() as tmp:
            report = write_report(
                tmp, [{"code": "missing_required_column", "severity": "ERROR", "totalNotices": 1}]
            )
            allowlist = Path(tmp) / "allowlist.json"
            allowlist.write_text(
                json.dumps({"allowlisted_error_codes": {"missing_required_column": "intentional"}}),
                encoding="utf-8",
            )
            code = gate.main(
                ["--mode", "mini", "--report", str(report), "--allowlist", str(allowlist)]
            )
        self.assertEqual(code, 0)

    def test_warnings_only_pass_and_summary_written(self):
        with tempfile.TemporaryDirectory() as tmp:
            report = write_report(
                tmp, [{"code": "stops_too_close", "severity": "WARNING", "totalNotices": 1}]
            )
            summary = Path(tmp) / "summary.md"
            code = gate.main(
                ["--mode", "mini", "--report", str(report), "--summary-file", str(summary)]
            )
            self.assertEqual(code, 0)
            self.assertIn("WARNING: 1", summary.read_text(encoding="utf-8"))


class LiveGateTest(unittest.TestCase):
    def test_live_errors_never_fail(self):
        with tempfile.TemporaryDirectory() as tmp:
            report = write_report(
                tmp, [{"code": "some_upstream_error", "severity": "ERROR", "totalNotices": 42}]
            )
            summary = Path(tmp) / "summary.md"
            code = gate.main(
                ["--mode", "live", "--report", str(report), "--summary-file", str(summary)]
            )
            self.assertEqual(code, 0)
            self.assertIn("ERROR: 42", summary.read_text(encoding="utf-8"))

    def test_live_missing_report_never_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            code = gate.main(["--mode", "live", "--report", str(Path(tmp) / "nope.json")])
        self.assertEqual(code, 0)


if __name__ == "__main__":
    unittest.main()
