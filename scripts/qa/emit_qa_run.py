# As Above, So Below. As Within, So Without.
# The Future Dictates the Past and the Past is Always Present.
"""QA D15 receipt emitter/validator (canonical v1.2 schema).

Modes:
  --emit      Aggregate JUnit XML reports found under **/build/test-results/
              and write one canonical QA run receipt JSON.
  --validate  Validate one receipt file, or every *.json in a directory.

Standard library only. See docs/qa/SCHEMA.md for the contract.
"""

import argparse
import json
import os
import platform
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from pathlib import Path

SCHEMA_VERSION = "1.2"
DEFAULT_REPO = "GhostMan612/Metro-IntelliTrip"
STATUSES = ("pass", "fail", "flaky", "quarantined")
TRIGGERS = ("ci", "local")

RUN_ID_RE = re.compile(r"^\d{4}-\d{2}-\d{2}_[0-9a-f]{7,40}$")
FILENAME_RE = re.compile(r"^\d{4}-\d{2}-\d{2}_[0-9a-f]{7,40}\.json$")
SHA_RE = re.compile(r"^[0-9a-fA-F]{7,40}$")
GRADLE_VERSION_RE = re.compile(r"gradle-([0-9][0-9A-Za-z.\-]*)-")

REQUIRED_FIELDS = (
    "schema_version",
    "run_id",
    "timestamp_utc",
    "repo",
    "branch",
    "commit_sha",
    "trigger",
    "workflow_run_id",
    "status",
    "duration_ms",
    "suites",
    "flaky_tests",
    "quarantined_tests",
    "environment",
    "notes",
)


# ---------------------------------------------------------------------------
# Status rollup
# ---------------------------------------------------------------------------

def rollup_status(suites, flaky_tests, quarantined_tests):
    """Canonical v1.2 rollup: fail > quarantined > flaky > pass."""
    if any(s.get("status") == "fail" for s in suites):
        return "fail"
    if quarantined_tests or any(s.get("status") == "quarantined" for s in suites):
        return "quarantined"
    if flaky_tests or any(s.get("status") == "flaky" for s in suites):
        return "flaky"
    return "pass"


# ---------------------------------------------------------------------------
# JUnit XML parsing / discovery
# ---------------------------------------------------------------------------

def _int_attr(element, name):
    raw = element.get(name)
    if raw is None:
        return 0
    try:
        return int(float(raw))
    except ValueError:
        return 0


def _testcase_ids(case):
    name = case.get("name") or ""
    classname = case.get("classname") or ""
    ids = {name}
    if classname and name:
        ids.add(f"{classname}.{name}")
    return ids


def parse_junit_xml(path, flaky_tests=(), quarantined_tests=()):
    """Parse one JUnit XML report into a schema suite object."""
    root = ET.parse(path).getroot()
    # Reports are either a single <testsuite> or wrapped in <testsuites>.
    suites = [root] if root.tag == "testsuite" else list(root.iter("testsuite"))
    flaky_set = set(flaky_tests)
    quarantine_set = set(quarantined_tests)
    parsed = []
    for suite in suites:
        total = _int_attr(suite, "tests")
        failed = _int_attr(suite, "failures") + _int_attr(suite, "errors")
        skipped = _int_attr(suite, "skipped")
        passed = max(0, total - failed - skipped)
        duration_ms = int(round(float(suite.get("time") or 0) * 1000))

        case_ids = set()
        for case in suite.iter("testcase"):
            case_ids |= _testcase_ids(case)

        if failed > 0:
            status = "fail"
        elif case_ids & quarantine_set:
            status = "quarantined"
        elif case_ids & flaky_set:
            status = "flaky"
        else:
            status = "pass"

        parsed.append(
            {
                "name": suite.get("name") or Path(path).stem,
                "status": status,
                "total": total,
                "passed": passed,
                "failed": failed,
                "skipped": skipped,
                "duration_ms": duration_ms,
            }
        )
    return parsed


_STATUS_RANK = {"pass": 0, "flaky": 1, "quarantined": 2, "fail": 3}


def _merge_suite_variants(existing, incoming):
    """Merge a duplicate-name suite report into the kept entry.

    Two variant runs of one suite (e.g. `testDebugUnitTest` +
    `testReleaseUnitTest`) are one suite: worst status wins
    (fail > quarantined > flaky > pass), counts take the max, `passed` is
    recomputed from the merged counts, and duration is the max — never
    summed, so the receipt duration is not double-counted.
    """
    if _STATUS_RANK[incoming["status"]] > _STATUS_RANK[existing["status"]]:
        existing["status"] = incoming["status"]
    existing["total"] = max(existing["total"], incoming["total"])
    existing["failed"] = max(existing["failed"], incoming["failed"])
    existing["skipped"] = max(existing["skipped"], incoming["skipped"])
    existing["passed"] = max(0, existing["total"] - existing["failed"] - existing["skipped"])
    existing["duration_ms"] = max(existing["duration_ms"], incoming["duration_ms"])
    return existing


def discover_suites(root, flaky_tests=(), quarantined_tests=()):
    """Find and parse every JUnit report under **/build/test-results/**/*.xml.

    Two variant runs of one suite are one suite: a `gradlew test` run emits
    both a `testDebugUnitTest` and a `testReleaseUnitTest` report for the
    same suite name (same totals, slightly different durations). Reports
    are grouped by suite name and duplicates merged worst-status-wins
    (fail > quarantined > flaky > pass), with max(total/failed/skipped),
    `passed` recomputed from the merged counts, and duration_ms = max
    (never summed) so the receipt duration is not double-counted.
    """
    root = Path(root)
    by_name = {}
    for xml_path in sorted(root.glob("**/build/test-results/**/*.xml")):
        try:
            parsed = parse_junit_xml(xml_path, flaky_tests, quarantined_tests)
        except ET.ParseError as exc:
            print(f"warning: skipping unparseable report {xml_path}: {exc}", file=sys.stderr)
            continue
        for suite in parsed:
            name = suite["name"]
            if name in by_name:
                _merge_suite_variants(by_name[name], suite)
            else:
                by_name[name] = suite
    suites = list(by_name.values())
    suites.sort(key=lambda s: s["name"])
    return suites


# ---------------------------------------------------------------------------
# Environment / git metadata
# ---------------------------------------------------------------------------

def _run_git(root, *args):
    try:
        out = subprocess.run(
            ["git", *args],
            cwd=str(root),
            capture_output=True,
            text=True,
            timeout=15,
            check=False,
        )
    except (OSError, subprocess.TimeoutExpired):
        return None
    if out.returncode != 0:
        return None
    text = out.stdout.strip()
    return text or None


def derive_repo(root):
    url = _run_git(root, "remote", "get-url", "origin")
    if url:
        cleaned = url.strip().removesuffix(".git")
        match = re.search(r"([\w.\-]+)/([\w.\-]+)$", cleaned)
        if match:
            return f"{match.group(1)}/{match.group(2)}"
    return DEFAULT_REPO


def derive_commit_sha(root):
    sha = os.environ.get("GITHUB_SHA") or _run_git(root, "rev-parse", "HEAD")
    if sha and SHA_RE.match(sha.strip()):
        return sha.strip().lower()
    return None


def derive_branch(root, commit_sha):
    for env_name in ("GITHUB_HEAD_REF", "GITHUB_REF_NAME"):
        value = os.environ.get(env_name)
        if value:
            return value
    branch = _run_git(root, "rev-parse", "--abbrev-ref", "HEAD")
    if branch and branch != "HEAD":
        return branch
    return f"detached-{(commit_sha or 'unknown')[:7]}"


def java_version():
    env_value = os.environ.get("JAVA_VERSION")
    if env_value:
        return env_value
    try:
        out = subprocess.run(
            ["java", "-version"], capture_output=True, text=True, timeout=15, check=False
        )
    except (OSError, subprocess.TimeoutExpired):
        return "unknown"
    first = (out.stderr or out.stdout or "").splitlines()
    if not first:
        return "unknown"
    match = re.search(r'"([^"]+)"', first[0])
    return match.group(1) if match else first[0].strip()


def gradle_version(root):
    props = Path(root) / "gradle" / "wrapper" / "gradle-wrapper.properties"
    try:
        text = props.read_text(encoding="utf-8")
    except OSError:
        return "unknown"
    match = GRADLE_VERSION_RE.search(text)
    return match.group(1) if match else "unknown"


def environment_metadata(root):
    return {
        "os": f"{platform.system()} {platform.release()}".strip() or platform.platform(),
        "jdk": java_version(),
        "gradle": gradle_version(root),
    }


def utc_now():
    return datetime.now(timezone.utc).replace(microsecond=0)


def format_timestamp(moment):
    return moment.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


# ---------------------------------------------------------------------------
# Receipt assembly
# ---------------------------------------------------------------------------

def assemble_receipt(
    *,
    suites,
    flaky_tests,
    quarantined_tests,
    trigger,
    workflow_run_id,
    notes,
    timestamp,
    repo,
    branch,
    commit_sha,
    environment,
):
    short_sha = commit_sha[:7].lower()
    run_id = f"{timestamp.astimezone(timezone.utc).strftime('%Y-%m-%d')}_{short_sha}"
    return {
        "schema_version": SCHEMA_VERSION,
        "run_id": run_id,
        "timestamp_utc": format_timestamp(timestamp),
        "repo": repo,
        "branch": branch,
        "commit_sha": commit_sha.lower(),
        "trigger": trigger,
        "workflow_run_id": str(workflow_run_id) if workflow_run_id is not None else None,
        "status": rollup_status(suites, flaky_tests, quarantined_tests),
        "duration_ms": sum(int(s["duration_ms"]) for s in suites),
        "suites": suites,
        "flaky_tests": list(flaky_tests),
        "quarantined_tests": list(quarantined_tests),
        "environment": environment,
        "notes": notes,
    }


def flatten_flags(values):
    flattened = []
    for value in values or []:
        for part in str(value).split(","):
            part = part.strip()
            if part:
                flattened.append(part)
    return flattened


# ---------------------------------------------------------------------------
# Validation
# ---------------------------------------------------------------------------

def _is_int(value):
    return type(value) is int


def _check_non_negative_int(container, field, label, errors):
    value = container.get(field)
    if not _is_int(value):
        errors.append(f"{label}.{field} must be an integer")
    elif value < 0:
        errors.append(f"{label}.{field} must be >= 0")


def validate_receipt_data(data, *, filename=None, in_runs_dir=False):
    """Return a list of validation error strings (empty means valid)."""
    errors = []
    if not isinstance(data, dict):
        return ["receipt must be a JSON object"]

    for field in REQUIRED_FIELDS:
        if field not in data:
            errors.append(f"missing required field: {field}")

    def need_str(field):
        value = data.get(field)
        if not isinstance(value, str) or not value:
            errors.append(f"{field} must be a non-empty string")
        return value

    if data.get("schema_version") != SCHEMA_VERSION:
        errors.append(f'schema_version must be exactly "{SCHEMA_VERSION}"')

    run_id = need_str("run_id")
    if isinstance(run_id, str) and not RUN_ID_RE.match(run_id):
        errors.append("run_id must match <YYYY-MM-DD>_<short-sha>")

    timestamp = data.get("timestamp_utc")
    if not isinstance(timestamp, str) or not timestamp.endswith("Z"):
        errors.append("timestamp_utc must be an ISO-8601 UTC string ending in Z")
    else:
        try:
            datetime.fromisoformat(timestamp[:-1] + "+00:00")
        except ValueError:
            errors.append("timestamp_utc is not a valid ISO-8601 timestamp")

    need_str("repo")
    need_str("branch")

    commit_sha = data.get("commit_sha")
    if not isinstance(commit_sha, str) or not SHA_RE.match(commit_sha):
        errors.append("commit_sha must be 7-40 hex characters")

    if data.get("trigger") not in TRIGGERS:
        errors.append(f'trigger must be one of {", ".join(TRIGGERS)}')

    workflow_run_id = data.get("workflow_run_id")
    if workflow_run_id is not None and not isinstance(workflow_run_id, str):
        errors.append("workflow_run_id must be a string or null")

    status = data.get("status")
    if status not in STATUSES:
        errors.append(f"status must be one of {', '.join(STATUSES)}")

    _check_non_negative_int(data, "duration_ms", "receipt", errors)

    suites = data.get("suites")
    if not isinstance(suites, list):
        errors.append("suites must be an array")
        suites = []
    for index, suite in enumerate(suites):
        label = f"suites[{index}]"
        if not isinstance(suite, dict):
            errors.append(f"{label} must be an object")
            continue
        if not isinstance(suite.get("name"), str) or not suite.get("name"):
            errors.append(f"{label}.name must be a non-empty string")
        if suite.get("status") not in STATUSES:
            errors.append(f"{label}.status must be one of {', '.join(STATUSES)}")
        for field in ("total", "passed", "failed", "skipped", "duration_ms"):
            _check_non_negative_int(suite, field, label, errors)

    # Defense in depth for hand-written receipts: the emitter dedups by
    # suite name, so a receipt listing the same suite twice is invalid.
    # One grandfathered exception: the historical baseline
    # docs/qa/runs/2026-12-07_8edc247.json was emitted by the pre-dedup
    # emitter and lists 13 suites twice. It is preserved as evidence of
    # the bug and must not be rewritten, so it is exempted by name — and
    # CI validates the whole runs dir (ci.yml "Validate QA receipts"),
    # so without this exemption that step would fail on the baseline
    # itself. Every other receipt, including fresh emits, is rejected.
    if filename != "2026-12-07_8edc247.json":
        seen_names = set()
        for suite in suites:
            if isinstance(suite, dict) and isinstance(suite.get("name"), str) and suite["name"]:
                if suite["name"] in seen_names:
                    errors.append(f"duplicate suite name: {suite['name']}")
                seen_names.add(suite["name"])

    for field in ("flaky_tests", "quarantined_tests"):
        value = data.get(field)
        if not isinstance(value, list) or not all(isinstance(v, str) for v in value):
            errors.append(f"{field} must be an array of strings")

    environment = data.get("environment")
    if not isinstance(environment, dict):
        errors.append("environment must be an object with os/jdk/gradle strings")
    else:
        for field in ("os", "jdk", "gradle"):
            if not isinstance(environment.get(field), str) or not environment.get(field):
                errors.append(f"environment.{field} must be a non-empty string")

    if not isinstance(data.get("notes"), str):
        errors.append("notes must be a string")

    # Rollup consistency with the canonical rule.
    if (
        status in STATUSES
        and isinstance(data.get("flaky_tests"), list)
        and isinstance(data.get("quarantined_tests"), list)
        and all(isinstance(s, dict) and s.get("status") in STATUSES for s in suites)
    ):
        expected = rollup_status(suites, data["flaky_tests"], data["quarantined_tests"])
        if status != expected:
            errors.append(f"status '{status}' does not match rollup '{expected}'")

    if in_runs_dir:
        if filename is None or not FILENAME_RE.match(filename):
            errors.append("filename must match ^\\d{4}-\\d{2}-\\d{2}_[0-9a-f]{7,40}\\.json$")
        else:
            stem = filename[:-5]
            if run_id != stem:
                errors.append("run_id must equal the filename stem")
            sha_part = stem.split("_", 1)[1] if "_" in stem else ""
            if isinstance(commit_sha, str) and not commit_sha.lower().startswith(sha_part):
                errors.append("filename SHA must be a prefix of commit_sha")

    return errors


def validate_file(path):
    path = Path(path)
    in_runs_dir = path.parent.name == "runs"
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except OSError as exc:
        return [f"cannot read file: {exc}"]
    except json.JSONDecodeError as exc:
        return [f"invalid JSON: {exc}"]
    return validate_receipt_data(data, filename=path.name, in_runs_dir=in_runs_dir)


def validate_path(path):
    """Validate a file or a directory of receipts. Returns (errors, count)."""
    path = Path(path)
    errors = []
    if path.is_dir():
        files = sorted(path.glob("*.json"))
        if not files:
            return [f"no *.json receipts found in {path}"], 0
    elif path.is_file():
        files = [path]
    else:
        return [f"path does not exist: {path}"], 0

    for file_path in files:
        for error in validate_file(file_path):
            errors.append(f"{file_path}: {error}")
    return errors, len(files)


# ---------------------------------------------------------------------------
# Emit mode
# ---------------------------------------------------------------------------

def emit_receipt(args):
    root = Path.cwd()
    commit_sha = derive_commit_sha(root)
    if commit_sha is None:
        print(
            "error: could not determine commit SHA (set GITHUB_SHA or run inside a git checkout)",
            file=sys.stderr,
        )
        return 1

    flaky_tests = flatten_flags(args.flaky)
    quarantined_tests = flatten_flags(args.quarantined)
    suites = discover_suites(root, flaky_tests, quarantined_tests)
    if not suites:
        print(
            "warning: no JUnit XML reports discovered under **/build/test-results/**/*.xml",
            file=sys.stderr,
        )

    workflow_run_id = args.workflow_run_id or os.environ.get("GITHUB_RUN_ID")
    receipt = assemble_receipt(
        suites=suites,
        flaky_tests=flaky_tests,
        quarantined_tests=quarantined_tests,
        trigger=args.trigger,
        workflow_run_id=workflow_run_id,
        notes=args.notes,
        timestamp=utc_now(),
        repo=derive_repo(root),
        branch=derive_branch(root, commit_sha),
        commit_sha=commit_sha,
        environment=environment_metadata(root),
    )

    if args.output:
        output_path = Path(args.output)
    elif args.output_dir:
        output_path = Path(args.output_dir) / f"{receipt['run_id']}.json"
    else:
        output_path = root / "docs" / "qa" / "runs" / f"{receipt['run_id']}.json"

    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
    print(output_path)
    return 0


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------

def main(argv=None):
    parser = argparse.ArgumentParser(description="QA D15 receipt emitter/validator (schema v1.2)")
    parser.add_argument("--emit", action="store_true", help="aggregate JUnit reports and write a receipt")
    parser.add_argument("--validate", metavar="PATH", help="validate a receipt file or directory")
    parser.add_argument("--output", metavar="PATH", help="emit: write JSON to this exact path")
    parser.add_argument("--output-dir", metavar="DIR", help="emit: write <run_id>.json into this directory")
    parser.add_argument("--trigger", choices=TRIGGERS, default="local", help="emit: ci or local (default: local)")
    parser.add_argument("--workflow-run-id", default=None, help="emit: CI workflow run id (string)")
    parser.add_argument("--notes", default="", help="emit: free-text notes")
    parser.add_argument("--flaky", action="append", default=[], help="emit: flaky test name (repeatable/comma-separated)")
    parser.add_argument(
        "--quarantined", action="append", default=[], help="emit: quarantined test name (repeatable/comma-separated)"
    )
    args = parser.parse_args(argv)

    if args.emit and args.validate:
        parser.error("--emit and --validate are mutually exclusive")
    if args.output and args.output_dir:
        parser.error("--output and --output-dir are mutually exclusive")

    if args.validate:
        errors, count = validate_path(args.validate)
        if errors:
            for error in errors:
                print(f"error: {error}", file=sys.stderr)
            return 1
        print(f"OK: validated {count} receipt(s)")
        return 0

    if args.emit:
        return emit_receipt(args)

    parser.error("one of --emit or --validate is required")
    return 2


if __name__ == "__main__":
    raise SystemExit(main())
