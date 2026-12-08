# As Above, So Below. As Within, So Without.
# The Future Dictates the Past and the Past is Always Present.
"""Unit tests for emit_qa_run (QA D15, schema v1.2). Stdlib only."""

import json
import sys
import tempfile
import unittest
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import emit_qa_run as qa


def make_suite(status="pass", name="SuiteA", total=4, passed=4, failed=0, skipped=0, duration_ms=100):
    return {
        "name": name,
        "status": status,
        "total": total,
        "passed": passed,
        "failed": failed,
        "skipped": skipped,
        "duration_ms": duration_ms,
    }


def make_receipt(**overrides):
    suites = overrides.pop("suites", [make_suite()])
    flaky = overrides.pop("flaky_tests", [])
    quarantined = overrides.pop("quarantined_tests", [])
    receipt = qa.assemble_receipt(
        suites=suites,
        flaky_tests=flaky,
        quarantined_tests=quarantined,
        trigger=overrides.pop("trigger", "local"),
        workflow_run_id=overrides.pop("workflow_run_id", None),
        notes=overrides.pop("notes", ""),
        timestamp=overrides.pop("timestamp", datetime(2026, 12, 6, 12, 0, 0, tzinfo=timezone.utc)),
        repo=overrides.pop("repo", "GhostMan612/Metro-IntelliTrip"),
        branch=overrides.pop("branch", "master"),
        commit_sha=overrides.pop("commit_sha", "f26be7263b0b52300dbb324bc947e1cca723946b"),
        environment=overrides.pop(
            "environment", {"os": "Linux", "jdk": "21", "gradle": "8.10"}
        ),
    )
    receipt.update(overrides)
    return receipt


class JUnitParsingTest(unittest.TestCase):
    def test_counts_failures_and_errors_as_failed(self):
        xml = """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.FooTest" tests="5" failures="1" errors="1" skipped="1" time="1.250">
  <testcase classname="com.example.FooTest" name="ok"/>
  <testcase classname="com.example.FooTest" name="bad"/>
  <testcase classname="com.example.FooTest" name="skippedCase"/>
</testsuite>
"""
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "TEST-com.example.FooTest.xml"
            path.write_text(xml, encoding="utf-8")
            suites = qa.parse_junit_xml(path)
        self.assertEqual(len(suites), 1)
        suite = suites[0]
        self.assertEqual(suite["name"], "com.example.FooTest")
        self.assertEqual(suite["total"], 5)
        self.assertEqual(suite["failed"], 2)
        self.assertEqual(suite["skipped"], 1)
        self.assertEqual(suite["passed"], 2)
        self.assertEqual(suite["duration_ms"], 1250)
        self.assertEqual(suite["status"], "fail")

    def test_flaky_and_quarantined_match_by_fqn_and_bare_name(self):
        xml = """<?xml version="1.0"?>
<testsuite name="S" tests="2" failures="0" errors="0" skipped="0" time="0.1">
  <testcase classname="com.example.FooTest" name="flakyOne"/>
  <testcase classname="com.example.FooTest" name="quarOne"/>
</testsuite>
"""
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "TEST-S.xml"
            path.write_text(xml, encoding="utf-8")
            suites = qa.parse_junit_xml(
                path,
                flaky_tests=["com.example.FooTest.flakyOne"],
                quarantined_tests=["quarOne"],
            )
        self.assertEqual(suites[0]["status"], "quarantined")

    def test_discover_suites_under_build_test_results(self):
        xml = '<testsuite name="Discovered" tests="1" failures="0" errors="0" skipped="0" time="0.01"/>'
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            report_dir = root / "core" / "mod" / "build" / "test-results" / "jvmTest"
            report_dir.mkdir(parents=True)
            (report_dir / "TEST-Discovered.xml").write_text(xml, encoding="utf-8")
            suites = qa.discover_suites(root)
        self.assertEqual([s["name"] for s in suites], ["Discovered"])


class DedupTest(unittest.TestCase):
    def _write_variant(self, root, variant, xml):
        report_dir = root / "app" / "build" / "test-results" / variant
        report_dir.mkdir(parents=True)
        (report_dir / "TEST-com.example.FooTest.xml").write_text(xml, encoding="utf-8")

    def test_two_variant_xmls_collapse_to_one(self):
        debug_xml = (
            '<testsuite name="com.example.FooTest" tests="4" failures="0" '
            'errors="0" skipped="0" time="0.054"/>'
        )
        release_xml = (
            '<testsuite name="com.example.FooTest" tests="4" failures="0" '
            'errors="0" skipped="0" time="0.076"/>'
        )
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_variant(root, "testDebugUnitTest", debug_xml)
            self._write_variant(root, "testReleaseUnitTest", release_xml)
            suites = qa.discover_suites(root)
        self.assertEqual(len(suites), 1)
        self.assertEqual(suites[0]["name"], "com.example.FooTest")
        self.assertEqual(suites[0]["total"], 4)
        self.assertEqual(suites[0]["status"], "pass")

    def test_duration_is_not_doubled(self):
        debug_xml = (
            '<testsuite name="com.example.FooTest" tests="4" failures="0" '
            'errors="0" skipped="0" time="0.054"/>'
        )
        release_xml = (
            '<testsuite name="com.example.FooTest" tests="4" failures="0" '
            'errors="0" skipped="0" time="0.076"/>'
        )
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_variant(root, "testDebugUnitTest", debug_xml)
            self._write_variant(root, "testReleaseUnitTest", release_xml)
            suites = qa.discover_suites(root)
        # max(54, 76), not 54 + 76 = 130.
        self.assertEqual(suites[0]["duration_ms"], 76)

    def test_failing_variant_wins_the_status(self):
        debug_xml = (
            '<testsuite name="com.example.FooTest" tests="4" failures="0" '
            'errors="0" skipped="0" time="0.054"/>'
        )
        release_xml = (
            '<testsuite name="com.example.FooTest" tests="4" failures="1" '
            'errors="0" skipped="0" time="0.076"/>'
        )
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_variant(root, "testDebugUnitTest", debug_xml)
            self._write_variant(root, "testReleaseUnitTest", release_xml)
            suites = qa.discover_suites(root)
        self.assertEqual(len(suites), 1)
        self.assertEqual(suites[0]["status"], "fail")
        self.assertEqual(suites[0]["failed"], 1)
        self.assertEqual(suites[0]["passed"], 3)

    def test_validator_rejects_duplicate_suite_names(self):
        receipt = make_receipt(
            suites=[make_suite(name="SuiteA"), make_suite(name="SuiteA")]
        )
        errors = qa.validate_receipt_data(receipt)
        self.assertTrue(
            any("duplicate suite name: SuiteA" in e for e in errors), errors
        )


class RollupTest(unittest.TestCase):
    def test_pass_by_default(self):
        self.assertEqual(qa.rollup_status([make_suite()], [], []), "pass")

    def test_fail_wins_over_everything(self):
        suites = [make_suite(status="fail"), make_suite(status="quarantined", name="B")]
        self.assertEqual(qa.rollup_status(suites, ["t"], ["q"]), "fail")

    def test_quarantined_beats_flaky_via_suite_or_list(self):
        self.assertEqual(qa.rollup_status([make_suite(status="quarantined")], ["t"], []), "quarantined")
        self.assertEqual(qa.rollup_status([make_suite()], [], ["q"]), "quarantined")

    def test_flaky_via_suite_or_list(self):
        self.assertEqual(qa.rollup_status([make_suite(status="flaky")], [], []), "flaky")
        self.assertEqual(qa.rollup_status([make_suite()], ["t"], []), "flaky")


class ValidationTest(unittest.TestCase):
    def test_valid_receipt_passes(self):
        receipt = make_receipt()
        self.assertEqual(qa.validate_receipt_data(receipt), [])
        self.assertEqual(
            qa.validate_receipt_data(receipt, filename="2026-12-06_f26be72.json", in_runs_dir=True),
            [],
        )

    def test_bad_status_enum_rejected(self):
        receipt = make_receipt()
        receipt["status"] = "great"
        errors = qa.validate_receipt_data(receipt)
        self.assertTrue(any("status must be one of" in e for e in errors), errors)

    def test_missing_field_rejected(self):
        receipt = make_receipt()
        del receipt["commit_sha"]
        errors = qa.validate_receipt_data(receipt)
        self.assertTrue(any("missing required field: commit_sha" in e for e in errors), errors)

    def test_wrong_schema_version_rejected(self):
        receipt = make_receipt()
        receipt["schema_version"] = "1.1"
        errors = qa.validate_receipt_data(receipt)
        self.assertTrue(any("schema_version" in e for e in errors), errors)

    def test_negative_and_wrong_type_counts_rejected(self):
        receipt = make_receipt()
        receipt["duration_ms"] = -1
        receipt["suites"][0]["total"] = "four"
        errors = qa.validate_receipt_data(receipt)
        self.assertTrue(any("duration_ms must be >= 0" in e for e in errors), errors)
        self.assertTrue(any("total must be an integer" in e for e in errors), errors)

    def test_bad_filename_in_runs_dir_rejected(self):
        receipt = make_receipt()
        errors = qa.validate_receipt_data(receipt, filename="receipt-final.json", in_runs_dir=True)
        self.assertTrue(any("filename must match" in e for e in errors), errors)

    def test_rollup_mismatch_rejected(self):
        receipt = make_receipt()
        receipt["flaky_tests"] = ["com.example.FooTest.flakyOne"]
        errors = qa.validate_receipt_data(receipt)
        self.assertTrue(any("rollup" in e for e in errors), errors)

    def test_validate_path_over_runs_directory(self):
        receipt = make_receipt()
        with tempfile.TemporaryDirectory() as tmp:
            runs = Path(tmp) / "docs" / "qa" / "runs"
            runs.mkdir(parents=True)
            good = runs / "2026-12-06_f26be72.json"
            good.write_text(json.dumps(receipt), encoding="utf-8")
            errors, count = qa.validate_path(runs)
            self.assertEqual(count, 1)
            self.assertEqual(errors, [])

            bad = runs / "not-a-receipt.json"
            bad.write_text(json.dumps(receipt), encoding="utf-8")
            errors, count = qa.validate_path(runs)
            self.assertEqual(count, 2)
            self.assertTrue(any("filename must match" in e for e in errors), errors)


class AssemblyTest(unittest.TestCase):
    def test_run_id_and_fields(self):
        receipt = make_receipt(workflow_run_id=12345)
        self.assertEqual(receipt["schema_version"], "1.2")
        self.assertEqual(receipt["run_id"], "2026-12-06_f26be72")
        self.assertEqual(receipt["timestamp_utc"], "2026-12-06T12:00:00Z")
        self.assertEqual(receipt["workflow_run_id"], "12345")
        self.assertEqual(receipt["duration_ms"], 100)
        self.assertEqual(receipt["status"], "pass")


if __name__ == "__main__":
    unittest.main()
