# As Above, So Below. As Within, So Without.
# The Future Dictates the Past and the Past is Always Present.
"""M20 / Plan S gtfs-validator report gate (see docs/qa/SCHEMA.md siblings).

Modes:
  --mode mini   Hard gate: fail (exit 1) when report.json contains ERROR
                notices whose code is not in the allowlist.
  --mode live   Advisory: summarize counts (optionally to a step-summary
                file) and never fail on upstream agency notices.

Report format (gtfs-validator 9.x report.json):
  {"notices": [{"code": ..., "severity": "ERROR|WARNING|INFO",
                "totalNotices": int, "sampleNotices": [...]}]}
"""

import argparse
import json
import sys
from pathlib import Path

SEVERITIES = ("ERROR", "WARNING", "INFO")


def load_allowlist(path):
    """Return {code: rationale} for allowlisted ERROR codes."""
    if path is None:
        return {}
    try:
        data = json.loads(Path(path).read_text(encoding="utf-8"))
    except OSError as exc:
        raise SystemExit(f"error: cannot read allowlist {path}: {exc}") from exc
    except json.JSONDecodeError as exc:
        raise SystemExit(f"error: allowlist {path} is not valid JSON: {exc}") from exc

    codes = data.get("allowlisted_error_codes") if isinstance(data, dict) else None
    if isinstance(codes, dict):
        return {str(k): str(v) for k, v in codes.items()}
    if isinstance(codes, list):
        result = {}
        for entry in codes:
            if isinstance(entry, dict) and entry.get("code"):
                result[str(entry["code"])] = str(entry.get("rationale", ""))
        return result
    raise SystemExit(f"error: allowlist {path} must contain an 'allowlisted_error_codes' object")


def parse_report(path):
    """Return (counts_by_severity, per_code) where per_code maps
    (severity, code) -> totalNotices."""
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    counts = {severity: 0 for severity in SEVERITIES}
    per_code = {}
    for notice in data.get("notices", []) or []:
        severity = str(notice.get("severity", "")).upper()
        code = str(notice.get("code", "unknown"))
        total = notice.get("totalNotices")
        total = total if type(total) is int and total >= 0 else 0
        per_code[(severity, code)] = per_code.get((severity, code), 0) + total
        if severity in counts:
            counts[severity] += total
    return counts, per_code


def append_summary(summary_file, lines):
    if not summary_file:
        return
    with open(summary_file, "a", encoding="utf-8") as handle:
        handle.write("\n".join(lines) + "\n")


def run_mini(report_path, allowlist, summary_file):
    try:
        counts, per_code = parse_report(report_path)
    except (OSError, json.JSONDecodeError) as exc:
        print(f"error: cannot parse validator report {report_path}: {exc}", file=sys.stderr)
        return 1

    unallowlisted = {
        code: total
        for (severity, code), total in sorted(per_code.items())
        if severity == "ERROR" and total > 0 and code not in allowlist
    }
    allowed = sorted(
        code for (severity, code) in per_code if severity == "ERROR" and code in allowlist
    )

    lines = [
        "## gtfs-validator (mini_gtfs.zip gate)",
        f"- ERROR: {counts['ERROR']} (allowlisted: {', '.join(allowed) or 'none'})",
        f"- WARNING: {counts['WARNING']}",
        f"- INFO: {counts['INFO']}",
    ]
    for code in allowed:
        lines.append(f"- allowlisted ERROR `{code}`: {allowlist[code]}")

    if unallowlisted:
        for code, total in unallowlisted.items():
            lines.append(f"- UNALLOWLISTED ERROR `{code}`: {total}")
        print("error: mini_gtfs.zip has unallowlisted ERROR notices:", file=sys.stderr)
        for code, total in unallowlisted.items():
            print(f"  {code}: {total}", file=sys.stderr)
        append_summary(summary_file, lines)
        return 1

    print("OK: mini_gtfs.zip has no unallowlisted ERROR notices")
    append_summary(summary_file, lines)
    return 0


def run_live(report_path, summary_file):
    lines = ["## gtfs-validator (live feed)"]
    try:
        counts, _per_code = parse_report(report_path)
    except (OSError, json.JSONDecodeError) as exc:
        lines.append(f"- No usable report ({exc}); live validation is non-blocking.")
        print(f"warning: live report unavailable ({exc}); non-blocking", file=sys.stderr)
        append_summary(summary_file, lines)
        return 0

    lines.extend(
        [
            f"- ERROR: {counts['ERROR']}",
            f"- WARNING: {counts['WARNING']}",
            f"- INFO: {counts['INFO']}",
            "- Upstream agency notices are advisory only and never fail this build.",
        ]
    )
    print(f"live feed: ERROR={counts['ERROR']} WARNING={counts['WARNING']} INFO={counts['INFO']}")
    append_summary(summary_file, lines)
    return 0


def main(argv=None):
    parser = argparse.ArgumentParser(description="M20 gtfs-validator report gate")
    parser.add_argument("--report", required=True, help="path to validator report.json")
    parser.add_argument("--mode", choices=("mini", "live"), required=True)
    parser.add_argument("--allowlist", default=None, help="mini mode: allowlist JSON path")
    parser.add_argument("--summary-file", default=None, help="append a Markdown summary to this file")
    args = parser.parse_args(argv)

    if args.mode == "mini":
        return run_mini(args.report, load_allowlist(args.allowlist), args.summary_file)
    return run_live(args.report, args.summary_file)


if __name__ == "__main__":
    raise SystemExit(main())
