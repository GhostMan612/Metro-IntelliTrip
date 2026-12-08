> Provenance: working notes for the Testing & QA masterbook v1.2 (placed as docs/handbooks/testing_qa_master_complete_10pack_masterbook_v1.2.pdf, PR #57); written on the VM, placed in-repo 7 Dec 2026 (closeout); content below this line unchanged.

# Testing & QA Master Handbook — Cheat-Sheet Notes (all 10 packs)

**Source:** `~/workspace/user/files/testing_qa_master_complete_masterbook_4_u7fo.pdf` (v1), `~/workspace/user/files/testing_qa_complete_masterbook_v1_1.pdf` (v1.1), and `~/workspace/user/files/testing_qa_master_complete_masterbook_v1_2_25_jlae.pdf` (v1.2)
**Absorbed:** 2026-12-05 (v1); v1.1 diffed and folded in 2026-12-05; v1.2 diffed and folded in 2026-12-06. Testing & QA reference, 10 packs (21 pages total, all three versions).
**How to use:** handbook content first, then a `→ Glenn` line where it touches his actual code.
"Call it by name" = the exact term/command to use in code and in prompts to coding agents.

## Changelog — 4-pack → 10-pack (5 Dec 2026)

The 4-pack notes were `~/workspace/research_notes/qa-master-handbook-notes.md`
(627 lines, source `qa_master_handbook_5_wxwl.pdf`, 9 pages). This file is the
rewrite in place for the 10-pack expansion (21 pages, 1,597,983 bytes).

- **Pack 1 — Test Pyramid, Unit Tests & Doubles: UNCHANGED** (2 pp., reproduced verbatim).
- **Pack 2 — Integration, Contract, DB/API & Flow Testing: UNCHANGED** (2 pp., reproduced verbatim).
- **Pack 3 — E2E, Compose UI, ADB Device QA & CI Gates: UNCHANGED** (2 pp., reproduced verbatim).
- **Pack 4 — Property-Based Testing, Fuzzing & Mutation Testing: NEW** (2 pp.). Hypothesis, Kotest PBT, shrinking, mutmut/PITest/Stryker, libFuzzer/Atheris.
- **Pack 5 — Snapshot, Visual Regression & Golden-File Testing: NEW** (2 pp.). Paparazzi/Roborazzi, Playwright `toHaveScreenshot`, Flutter `matchesGoldenFile`, syrupy.
- **Pack 6 — Async, Concurrency, Race-Condition & Stress Testing: NEW** (2 pp.). `asyncio.Barrier`, virtual time, TSan/ASan, StrictMode, SQLite WAL soak.
- **Pack 7 — AI, RAG & Agent Evaluation: Golden Sets & Recall@K: NEW** (2 pp.). Golden JSONL, Recall@5/MRR, schema checks, tool-call accuracy, citation grounding, recorded NDJSON replay fixtures.
- **Pack 8 — Performance, Load & Soak Testing: NEW** (2 pp.). k6 p95 thresholds, tracemalloc 10x soak, Macrobenchmark + JankStats, Godot orphan-node check.
- **Pack 9 — Flaky-Test Triage, Coverage Strategy & Quality CI: NEW** (2 pp.). 5 flake root causes + cures, `pytest-randomly`, `--cov-branch`, SHA-pinned CI, quarantine policy, 75–85% meaningful coverage.
- **Pack 10 — QA Strategy Gallery & Master Index: REVISED** (3 pp., printed first). Four-pillar architecture, complete 10-pack index, **20-row superset decoder** (all 13 original Pack 4 rows preserved + 7 new Packs 4–9 rows — a strict superset, no regression, unlike the Graphics book's decoder), 2 new prompt templates. The 4-pack's Top 8 Golden Rules and Templates A–C are **NOT reprinted** — retained below in §10.5/§10.6, still valid.

All verified 4-pack facts still hold unless a correction below says otherwise.
The one count that moved: the Tagger Python suite was 86/86 in the 4-pack
notes and is 64/64 in the current audit-2 state — see the Pack 1 flag.

## Changelog — 10-pack v1 → v1.1 (5 Dec 2026)

**v1.1 source:** `~/workspace/user/files/testing_qa_complete_masterbook_v1_1.pdf`
(1,602,350 bytes, 21 pp, A4, Producer `pypdf`). **Page count verified: 21 —
the same as v1.** The Drive viewer's "21 pages" is NOT an expansion: v1 was
already 21 pp. This is a **patch revision, not an expanded edition** — a full
revised book with the same page count and the same Pack-10-first layout. The
`diff` of the two full text extractions is 43 lines total, and only **ONE
content change site** (plus one typographic re-flow). Nothing was added as an
appendix; no pages were added; no pack was rewritten. Raw extraction diff kept
at `~/workspace/research_notes/qa-v11-diff/v1-v11.diff` (v1 text `v1.txt`,
v1.1 text `v11.txt`).

**Metadata (new):** Title `Testing & QA Master — Complete 10-Pack Masterbook
(v1.1 Patched: QA-M14 & QA-M15)`, Author `Sovereign Engineering Masterbook
Series`. First QA book to carry real Title/Author metadata, and the Title
names the patch scope exactly — QA-M14 + QA-M15, the two open matrix gaps
from the 5 Dec gap analysis. **But the version marker exists ONLY in the
metadata: the strings "v1.1" and "Patched" appear nowhere in the body text.**
A reader holding the printed pages cannot tell this is a revision; the patch
is identifiable only via `pdfinfo` or the filename. Placement must retitle the
PRs "… (v1.1 Patched)" the way the other v1.1 updates were retitled, or the
revision is invisible.

Change sites (numbered for the placement / audit steps):

- **C1 — Pack 9 p.1 bottom, left callout: QA-M14 Rotation & Config-Change
  Resilience — NEW (gap FIXED).** "Assert `ActivityScenario.recreate()` and
  Compose `StateRestorationTester` survive screen rotation, dark-mode flips,
  and process death via `SavedStateHandle` / `rememberSaveable` with zero
  duplicate collectors." All four API names are real AndroidX/Compose APIs
  (`ActivityScenario.recreate()`, `StateRestorationTester`,
  `SavedStateHandle`, `rememberSaveable`); "zero duplicate collectors" is
  the right acceptance criterion (a `recreate()` that re-collects a Flow is
  the classic duplicate-collector bug). Scope: a callout, not a section — no
  example test body, no CI placement, no mention of which screens. It lands
  on Pack 9 (flake triage) rather than Pack 3 (E2E/device), which is an odd
  placement — rotation is a Pack 3 topic. The Pack 10 decoder gains NO new
  row for it (still 20 rows), and Pillar D is unchanged. **Re-verified 5 Dec
  against LexiForge main 20a91db: zero `ActivityScenario` /
  `StateRestorationTester` / `.recreate()` hits — the gap is still open in
  code, and the book now provides the pattern.** The Sensors book's Pack 9
  remains the closest device-QA shape for the run itself.
- **C2 — Pack 9 p.1 bottom, right callout: QA-M15 Physical-Device Result
  Format — NEW (gap FIXED).** "Record every hardware smoke run in a
  versioned table/JSON: `device_model`, `android_api`, `git_sha`,
  `cold_start_ms`, `peak_rss_mb`, and pass/fail evidence so device QA stays
  auditable." That is the format — six fields, versioned, table-or-JSON.
  What it does NOT give: a storage location (in-repo JSON? PR-template
  checkbox? device-results log?), an example JSON document, or a cadence
  beyond "every hardware smoke run". Note the field list has **no timestamp
  and no test/suite name** — a result without a time field is unauditable
  across runs (see D11). **Re-verified 5 Dec against LexiForge main
  20a91db: zero `cold_start_ms` / `device_model` / `peak_rss` hits — no
  device-results log exists yet.**
- **C3 — Pack 9 p.1 flake table: typographic re-flow only — NO CONTENT
  CHANGE.** The 5-row table (Shared State / Wall Clock-TZ / Fixed TCP Ports
  / Blind `sleep()` / Live Network) is byte-identical in content; only
  column widths shifted when the page was re-typeset around the new bottom
  callouts.
- **C4 — Pack 9 p.1 "Quarantine Policy (Zero Broken Windows)" callout —
  DROPPED.** v1's "Fix flakes within 24 hours or quarantine with a tracked
  issue — never let red builds become normal" appears nowhere in v1.1. The
  word "quarantine" survives only in Pack 3 §3.2's flaky-test rule
  ("quarantine with an issue link and SLA") — with **no number attached**.
  The book no longer states a 24-hour SLA anywhere. This is a regression in
  the book, not a fix: the 24h rule is now a workspace rule only (see D13).
  It also weakens the v1 notes' Pack 9 §9.1 Glenn line (PR-B "past that
  window") — the window it cites no longer exists in the book.
- **C5 — Pack 9 p.1 "Test-Data Builders Over Giant Fixtures" callout —
  DROPPED.** v1's `make_user(role="admin")` factory-function pattern for
  fixtures is gone entirely — no replacement anywhere in v1.1. The pattern
  itself is sound (the Tagger's golden fixtures and the hub's factories
  already use it); the book just stopped naming it. Carry it as standing
  practice, not book content (see D14).
- **C6 — Pack 3 §4 YAML starter: still tag-pinned `@v4` — STILL WRONG
  (unchanged).** `actions/checkout@v4` and `actions/upload-artifact@v4` are
  byte-identical in v1.1. The internal contradiction with Pack 9 §2's
  SHA-pinned template stands, resolved in favor of Pack 9 as before. The
  v1.1 patch did not touch it.
- **C7 — `--cov-fail-under=80`: still printed as a hard gate in three
  places — UNCHANGED.** Pack 3 §3.3 gate table, Pack 3 §4 starter, Pack 9
  §2 template all still print 80. Pack 9 §9.3's 75–85% meaningful-branch
  nuance also survives unchanged. The ratchet rule stands exactly as
  written; the book still presents 80 as a drop-in gate in the templates.
- **C8 — Everything else UNCHANGED.** Pack 9 §2 SHA-pinned template
  (both pins still as verified), Pack 9 §3 coverage sanity check, the Pack 10
  20-row decoder (no QA-M14/QA-M15 rows added), the four-pillar
  architecture, the Pack 10 index (still "21 Pages Total"), Packs 1–8
  entire, the Top 8 Golden Rules and Templates A–C (still not reprinted,
  still retained in §10.5/§10.6 below).
- **C9 — No other v1 correction is touched.** TQ-M1 (mutation lens),
  TQ-M12 (golden set / Recall@K), TQ-M13 (tool-call accuracy eval),
  TQ-M15 (coverage measurement) are all Pack 4 / Pack 7 / Pack 9 content
  that v1.1 reproduces verbatim — the book neither fixes nor breaks them.
  The v1 notes' standing corrections (SHA-pin resolution, 80% ratchet,
  Paparazzi 1.3.5 via the Graphics notes, k6 port warning, p95 template
  number) all still stand as written.

**Lens recommendation: DELTA track, not a full re-audit.** Reasons: (1) a
single content change site (two callouts on one page); (2) everything else
byte-identical, including the decoder, the index, and both CI templates;
(3) the two named v1 corrections (Pack 3 `@v4` pins, `--cov-fail-under=80`)
are unchanged, so the book triggers no re-verification of them; (4) the
delta scope is precise — verify the QA-M14 shape against the LexiForge
rotation gap (still open in code at 20a91db), verify the QA-M15 format
against the device-result gap (still open), and record the two dropped
callouts (C4 24h SLA, C5 test-data builders) as regressions to carry as
workspace rules rather than book content.

**Date/version:** v1: NONE PRINTED (bare `pypdf` metadata — no Title, no
Author, no CreationDate/ModDate). v1.1: Title + Author as above; still no
CreationDate/ModDate and no date in the body. Treat all library versions as
undated snapshots — verify Turbine, MockWebServer, Paparazzi, and
`pytest-randomly` availability before adopting (see Flags). The `4_u7fo` in
the v1 filename looks like a batch code, not a version.

**Layout note:** Pack 10 is printed first in file order (pp. 1–3), then Packs
1–3 (the original 4-pack pages, reproduced verbatim), then Packs 4–9 at 2 pp
each — which is why this book is 21 pp. The ASCII wireframe diagrams (Pack 10
four-pillar cards, Pack 1 Fig. 1 pyramid, Pack 2 Fig. 1 hermetic architecture,
Pack 3 Fig. 1 gate pipeline) come out scrambled in text extraction — boxes and
arrows interleave. All prose, tables, code blocks, and templates below were
extracted cleanly; only the diagram geometry is uncertain, and nothing in these
notes depends on it. One Pack 3 §2 code block wraps mid-expression (the Compose
`waitUntil` lambda) — reconstructed from the standard `createComposeRule`
shape, flagged where uncertain. One Pack 9 §2 line wraps mid-flag
(`--cov-fail-under=80` split across lines) — rejoined, verified against the
4-pack's identical flag.

**Overlap boundary with the Git/CI-CD notes:** the Git/CI-CD notes
(`~/workspace/research_notes/git-cicd-master-handbook-notes.md`) own the **CI
machinery** — workflow YAML, `concurrency`, SHA pinning, OIDC, releases, and the
workflow-scope token block (this VM cannot touch `.github/workflows/*`). This
handbook owns the **test side of the same gate** — what the CI jobs run, what
counts as a passing check, and what makes a gate honest. Pack 3 §3–4 here and
Pack 2 of the CI/CD notes describe the same pipeline from opposite ends; read
them together. Do not look for workflow YAML answers here beyond the two
starters (Pack 3 §4, Pack 9 §2), and do not look for test-pattern answers in
the CI/CD notes. **New in the 10-pack:** Pack 9 §2's CI template IS SHA-pinned
(both pins verified real — see Flags), while Pack 3 §4's starter is still
tag-pinned (`@v4`). Within this book, copy Pack 9's template, not Pack 3's
starter, for pinning.

**Overlap boundary with the Kotlin Android notes:** the Kotlin notes
(`~/workspace/research_notes/kotlin-android-master-handbook-notes.md`) own the
language/architecture side (coroutines, Flow, Room, Hilt, WorkManager). This
handbook's Pack 1 (pyramid, doubles) and Pack 2 (Turbine, Room migration tests)
are the fuller testing treatment of the same stack — the Kotlin notes point at
testing, this set teaches it. Cross-reference, don't repeat: `runTest`,
`StandardTestDispatcher`, and `MigrationTestHelper` appear in both; the rules
here govern, the Kotlin notes give the API context. Pack 6's virtual-time and
StrictMode rows are the testing half of the Kotlin notes' Pack 8 (Performance)
and Pack 9 (Testing).

**Overlap boundary with the Docker & DevOps notes:** the Docker notes own
containers. The only shared ground is the `Testcontainers / Port 0` row in Pack 2
§3 (Postgres/Redis dialect bugs, port-collision flakes in parallel CI) — the
Docker notes own the container half, this handbook owns the test-isolation half.

**Overlap boundary with the Android Graphics notes (10-pack):** the Graphics
notes (`~/workspace/research_notes/android-gfx-master-handbook-notes.md`) own
the rendering/measurement side. Their Pack 9 (GPU Profiling & Screenshot QA)
is the measurement twin of this book's Pack 5 (Paparazzi/Roborazzi goldens) and
Pack 8 (Macrobenchmark + JankStats) — the Graphics notes say which version to
pin (Paparazzi stable 1.3.5, Oct 2026; 1.4.0 adds Compose Multiplatform); this
book pins no Paparazzi version at all. Their Pack 4 (JankStats/FrameMetrics)
is the in-app measurement this book's Pack 8 gates on. Do not re-derive
versions here; cite the Graphics notes.

**Overlap boundary with the Dart/Flutter notes (10-pack):** the Dart notes
(`~/workspace/research_notes/dart-flutter-master-handbook-notes.md`) own the
Flutter testing side. Their Pack 9 (Testing, Goldens & Flutter CI) is the
Flutter twin of this book's Pack 5 (goldens — `matchesGoldenFile`, Linux-only
font trap) and Pack 9 (SHA-pinned CI) — and their Pack 4 (DevTools/Impeller
profiling, `traceAction` scroll benchmarks) is the Flutter twin of this book's
Pack 8. Map this book's Pack 3 `testTag` / `waitUntil` to Flutter `Key` /
`pumpAndSettle` when applying it to the Tagger or Recovery-for-All.

**Overlap boundary with the Android Audio notes (10-pack):** the Audio notes
(`~/workspace/research_notes/android-audio-oboe-whisper-master-handbook-notes.md`)
own the audio side. Their Pack 9 (Audio Testing, Latency & CI) is the audio
twin of this book's Pack 6 (concurrency/stress) and Pack 8 (benchmarks/soaks) —
the ADB serial both books hardcode (`ZT4222BMWN`) is Glenn's phone; this book
uses the `$SERIAL` placeholder instead, which is the correct shape. The Audio
book's Pack 7 (whisper.cpp) is the migration spec for the Tagger's B1; this
book's Pack 7 (AI/RAG eval) is the eval harness for whatever B1 becomes.

**Overlap boundary with the Android Sensors notes (10-pack):** the Sensors
notes (`~/workspace/research_notes/android-sensors-gnss-camerax-master-handbook-notes.md`)
own the field/device side. Their Pack 9 (Field Testing & Device QA — JVM +
GPX replay + ADB mock GPS + dual-device smoke) is the field twin of this
book's Pack 3 (ADB smoke gate) — and it IS the G2 test shape for Vision
Engine. This book has no GPX-replay or mock-GPS pattern; cite the Sensors
notes for those.

**Overlap boundary with the Offline KG notes (10-pack):** the KG notes
(`~/workspace/research_notes/offline-kg-sqlite-vec-etl-master-handbook-notes.md`)
own the ETL/RAG-data side. Their Pack 9 (ETL Testing & Golden QA —
idempotency-x2 test, 50-row fixture, NaN/zero-norm guard, Recall@5) is the ETL
twin of this book's Pack 7 (golden JSONL + Recall@5 gate) and Pack 9
(coverage). The KG book owns the ETL rebuild's test shape; this book owns the
retrieval gate that runs on top of it. The hub's missing golden Recall@5 CI
gate is the gap both books name from opposite ends.

**Overlap boundary with the Performance Profiling notes (10-pack):** the Perf
notes (`~/workspace/research_notes/performance-profiling-master-handbook-notes.md`)
own measurement. Their Pack 6 (Python/FastAPI/Async I/O) and Pack 9
(Benchmarks/Load Tests/CI Gates) are the profiling twins of this book's Pack 8
(k6, tracemalloc, Macrobenchmark) — and their k6 example hits port **8787**,
the vault's production REST port, with the standing warning to run load tests
against a test instance, never production. This book's k6 example hits
`127.0.0.1:8000` instead — a generic placeholder, not a correction; the Perf
notes' port warning still stands.

**Overlap boundary with the Python API notes (10-pack):** the Python API notes
(`~/workspace/research_notes/python-api-master-handbook-notes.md`) own the API
side. Their Pack 3 (Testing, uv/ruff, MCP Tools & Production Pitfalls) is the
API twin of this book's Pack 2 (TestClient contracts) and Pack 9 (`uv run
pytest` CI) — and their D10 (pip → uv migration) is the precondition for this
book's Pack 9 template: the hub has no `uv.lock` (pip + `requirements.txt`),
so `uv run pytest` does not run there as written. Their Pack 8 (Ollama
bridges) is the transport this book's Pack 7 replay fixtures record.

**⚠️ BLOCKED HERE — read before acting on Template C (Pack 10 §10.6) or the
Pack 9 §2 YAML:** both write `.github/workflows/*.yml`. **This VM's GitHub API
token CANNOT touch `.github/workflows/*`** (verified 30 Nov 2026). Template C,
the Pack 3 §4 YAML starter, the Pack 9 §2 YAML template, and any adoption of
`concurrency` / `retention-days` / required checks in a live workflow file need
Glenn's browser or a workflow-scope token — same route as the Tagger M7
workflow fix (patch saved at
`~/workspace/tagger-prs/audit-fixes/m7-workflow.patch`, still unpushed). What
*is* usable from here unchanged: writing the tests themselves, running suites,
reading workflow files, verifying CI status on PR heads, and drafting workflow
YAML for Glenn to apply.

---

## Changelog — 10-pack v1.1 → v1.2 (6 Dec 2026)

**v1.2 source:** `~/workspace/user/files/testing_qa_master_complete_masterbook_v1_2_25_jlae.pdf`
(1,601,566 bytes, 21 pp, A4, Producer `pypdf`). **Page count verified: 21 —
the same as v1 and v1.1.** The Drive filename's "v1_2" is real: this is a
**patch revision, not an expanded edition** — a full revised book with the
same page count and the same Pack-10-first layout. The `diff` of the two full
text extractions is 26 lines total, and only **ONE content change site**
(plus one typographic re-flow). Nothing was added as an appendix; no pages
were added; no pack was rewritten. Raw extraction diff kept at
`~/workspace/research_notes/qa-v12-diff/v11-v12.diff` (v1.1 text
`~/workspace/research_notes/qa-v11-diff/v11.txt`, v1.2 text `v12.txt`).

**Metadata (changed):** Title `Testing & QA Master — Complete 10-Pack
Masterbook (v1.2 Patched: Full QA-M14/QA-M15)`, Author `Sovereign
Engineering Masterbook Series`. Still no Subject, no CreationDate/ModDate,
and the version marker exists ONLY in the metadata — "v1.2" / "Patched"
appear nowhere in the body text. **C10 — the title overstates the change:**
"Full QA-M14/QA-M15" implies both callouts were completed, but the diff
shows only the QA-M15 callout changed; QA-M14 is byte-identical to v1.1.
The "Full" applies to M15 only. Placement must retitle the PRs
"… (v1.2 Patched)" the way the v1.1 updates were retitled, or the revision
is invisible.

Change sites (numbered C1–C10 continuing the v1.1 changelog numbering; C1–C9
are the v1.1 items re-verdicted against v1.2, C10 is new):

- **C1 — QA-M14 callout: UNCHANGED in v1.2.** The left callout on Pack 9
  p.1 (`ActivityScenario.recreate()` + `StateRestorationTester`,
  `SavedStateHandle` / `rememberSaveable`, zero duplicate collectors) is
  byte-identical to v1.1 — it appears only as diff context, not as a
  changed line. All v1.1 caveats stand: a callout, not a section; no example
  test body; no CI placement; no named screens; sits on Pack 9 rather than
  Pack 3; the Pack 10 decoder gains NO new row (still 20 rows). The gap is
  still open in code (zero hits on LexiForge main 20a91db, re-verified
  5 Dec).
- **C2 — QA-M15 callout: FIXED in v1.2 — the v1.1 caveats are closed.**
  Pack 9 p.1 bottom, right callout now reads "QA-M15: Physical-Device
  Result Format **(24h Flake SLA)**" and: "Store runs in
  `docs/qa/device_results.json`: {`timestamp_utc`, `suite_name`,
  `device_model`, `android_api`, `git_sha`, `cold_start_ms`, `peak_rss_mb`,
  `status`}. Fix or quarantine flakes within 24 h." Three of the four v1.1
  gaps are closed in one stroke: (a) **storage location specified** —
  `docs/qa/device_results.json`, in-repo; (b) **timestamp added** —
  `timestamp_utc`; (c) **test/suite name added** — `suite_name`. The fourth
  v1.1 gap (no example JSON) is closed too — the field list IS the example,
  printed as a JSON object. Two changes to note against the v1.1 wording:
  "pass/fail evidence" (prose) is now a `"status"` field (no enum given —
  pass/fail/flaky/quarantined is the obvious reading, not stated), and
  "versioned table/JSON" is now a **single accumulating file**, not one
  file per run — that cuts against D11's recommended shape (see D15). No
  cadence beyond "every hardware smoke run" is added, and the callout still
  sits on Pack 9 with no decoder row.
- **C3 — Typographic re-flow only — NO CONTENT CHANGE.** The Pack 9 p.1
  footer line ("Testing & QA Masterbook • Pack 9 … Page 1 of 2") gains a
  trailing space when the page was re-typeset around the revised right
  callout. Same class as v1.1's C3 (flake-table column re-flow).
- **C4 — 24-hour quarantine SLA: PARTIALLY RESTORED in v1.2.** The
  standalone "Quarantine Policy (Zero Broken Windows)" callout is **NOT**
  restored — the strings "Zero Broken Windows" and "Quarantine Policy"
  appear nowhere in v1.2, and the Pack 9 p.1 bottom still holds only the
  QA-M14/QA-M15 callouts. But the 24h number **is back in the book** as the
  last line of the revised QA-M15 callout: "Fix or quarantine flakes
  within 24 h." So the book now states a 24-hour SLA again — but only for
  flakes, inside the device-result context, not as a standalone red-build
  policy. D13 (keep 24h as a standing workspace rule) still stands as the
  authority; the book now corroborates the number for flakes (see D16).
  The Pack 3 §3.2 flaky-test rule ("quarantine with an issue link and SLA",
  no number) is unchanged.
- **C5 — Test-Data Builders: STILL DROPPED in v1.2 — regression stands.**
  Zero hits for "Test-Data Builders" / "test-data builders" / `make_user`
  in the v1.2 extraction. No fixture-factory pattern is named anywhere.
  D14 (keep as standing practice) still stands.
- **C6 — Pack 3 §4 YAML starter: still tag-pinned `@v4` — STILL WRONG
  (unchanged).** `actions/checkout@v4` and `actions/upload-artifact@v4`
  are byte-identical in v1.2. The internal contradiction with Pack 9 §2's
  SHA-pinned template stands, resolved in favor of Pack 9 as before. Two
  patch revisions in a row have now left it untouched.
- **C7 — `--cov-fail-under=80`: still printed as a hard gate in three
  places — UNCHANGED.** Pack 3 §3.3 gate table, Pack 3 §4 starter, Pack 9
  §2 template all still print 80 (verified in the v1.2 extraction:
  `run: uv run pytest -q --randomly-seed=last --cov=app --cov-branch
  --cov-fail-under=80`). Pack 9 §9.3's 75–85% meaningful-branch nuance also
  survives unchanged. The ratchet rule stands exactly as written.
- **C8 — Everything else UNCHANGED.** Pack 9 §2 SHA-pinned template (both
  pins still as verified), Pack 9 §3 coverage sanity check, the Pack 10
  20-row decoder (no QA-M14/QA-M15 rows added), the four-pillar
  architecture, the Pack 10 index (still "21 Pages Total"), Packs 1–8
  entire, the Top 8 Golden Rules and Templates A–C (still not reprinted,
  still retained in §10.5/§10.6 below).
- **C9 — No other v1 correction is touched.** TQ-M1 (mutation lens),
  TQ-M12 (golden set / Recall@K), TQ-M13 (tool-call accuracy eval),
  TQ-M15 (coverage measurement) are all Pack 4 / Pack 7 / Pack 9 content
  that v1.2 reproduces verbatim — the book neither fixes nor breaks them.
  The v1 notes' standing corrections (SHA-pin resolution, 80% ratchet,
  Paparazzi 1.3.5 via the Graphics notes, k6 port warning, p95 template
  number) all still stand as written.
- **C10 — NEW: title overstates the patch scope** (see Metadata above).
  "Full QA-M14/QA-M15" with only M15 changed. Minor, same class as the
  QA v1.1 metadata note — record it so nobody cites the title as evidence
  that M14 was revised.

**Lens recommendation: DELTA track, not a full re-audit.** Reasons: (1) a
single content change site (one callout on one page); (2) everything else
byte-identical, including the decoder, the index, and both CI templates;
(3) the two named v1 corrections (Pack 3 `@v4` pins,
`--cov-fail-under=80`) are unchanged, so the book triggers no
re-verification of them; (4) the delta scope is precise — verify the
revised QA-M15 format against the device-result gap (storage path +
timestamp + suite name now specified; single-file shape vs D11's
one-file-per-run), record C4 as partially restored (24h back for flakes
only), and carry C5 (test-data builders) forward as standing practice.

**Date/version:** v1: NONE PRINTED. v1.1: Title + Author; still no
CreationDate/ModDate and no date in the body. v1.2: Title + Author as
above; still no Subject, no CreationDate/ModDate, no date in the body.
Treat all library versions as undated snapshots — verify Turbine,
MockWebServer, Paparazzi, and `pytest-randomly` availability before
adopting (see Flags). The `25_jlae` in the v1.2 filename looks like a batch
code, not a version — the version lives in the Title metadata only.

---

## Pack 1 — Test Pyramid, Unit Testing & Test Doubles (2 pp.) — UNCHANGED

### 1.1 The pragmatic test pyramid (speed vs. confidence)

~70% millisecond unit tests (pure logic, parsers, validators, state machines),
~20% real integration tests (SQLite/Room, FastAPI, contracts), ~10% high-value
E2E / device smoke flows. An inverted "ice-cream cone" (mostly E2E) becomes slow
and flaky; push edge-case coverage down to fast unit tests.

```
E2E / Device (10%) — real user journeys, slow, expensive
Integration & Contract (20%) — DB, API, Flow: real engines, hermetic
Unit Tests (70%) — pure logic, parsers, state machines (milliseconds)
```

**Call it by name:** `AAA Pattern` (Arrange inputs/fakes → Act on one behavior
→ Assert outcome) · `Tautological Test` (repeats mock setup, can never catch a
bug) · `Parametrized Test` (one assertion function across a table of edge
inputs) · `Test Seam` (constructor/interface boundary letting you swap real I/O
for a fake) · `Virtual Clock (runTest)` · `Regression Test` (written first to
reproduce a bug before fixing it)

→ **Glenn — the pyramid is the shape every Dec 4 audit was implicitly
grading:** the audits kept finding the same inversion — heavy E2E/device-only
verification (Glenn-side Moto G checks) with thin fast unit coverage underneath.
LexiForge's wave-1/2 loops merged on PR-head green because the JVM unit suite
is fast and deterministic; the device checks lag because they sit at the top of
the pyramid. The fix for "device checks are the bottleneck" is not fewer device
checks — it is more 70% — more millisecond tests under them so the device pass
only has to confirm, not discover.

### 1.2 Clean AAA unit tests (Python pytest & Kotlin JUnit)

```python
# Python pytest: parametrized boundary matrix + isolated tmp_path fixture
@pytest.mark.parametrize("raw,expected", [
   ("track_01.mp3", True), ("../escape.mp3", False), ("", False)
])
def test_safe_filename_validator(raw, expected, tmp_path):
   assert is_safe_child(tmp_path, raw) is expected  # Arrange / Act / Assert
```

```kotlin
// Kotlin JUnit: Fake repository beats brittle MockK call-count assertions
@Test fun `saveEntry persists normalized title`() = runTest {
  val repo = FakeMemoirRepo()                      // Arrange (working in-memory fake)
  val vm = EditorViewModel(repo, FakeClock(1000L))
  vm.save(" Morning Walk ")                        // Act
  assertEquals("Morning Walk", repo.latest()?.title) // Assert observable state
}
```

**Prefer fakes over heavy mocks:** a Fake (in-memory repo/store) tests real
behavior and survives refactors. Overusing `verify { mock.foo() }` couples tests
to private call order and creates false security.

**Inject clocks, Random & dispatchers:** never call
`System.currentTimeMillis()`, `Random()`, or `Thread.sleep()` inside business
logic. Pass a `Clock`, fixed seed, or `TestDispatcher` so tests run in 0ms
deterministically.

→ **Glenn — the Tagger's Python suite is already this shape:** the
`@pytest.mark.parametrize` boundary matrix with `"../escape.mp3"` is the
Sentinel filename-safety rule in test form. The pattern to copy into the Dart
side is the Fake-first rule — the Tagger's audit-2 findings (D3 Sentinel saves
bypass `ensureLoaded`, D4 playlists load-then-clobber) are exactly the class of
bug a working in-memory Fake store catches and a mocked DAO hides. If a Tagger
Dart test mocks the store, it cannot catch D3/D4 by construction.

→ **Glenn — LexiForge M16 is the Pack 1 §4 rule in action:** the audit says
the `soundItOut` JVM test is now writable (seams exist — the Dec 2 "unwritable"
position is stale). Pack 1's audit rule is to reject tautological tests and
test-only production hacks: assert observable outputs (audible syllables
produced, TTS calls made), never private helpers, and never add an `if
(isTesting)` branch to production code to make the test pass.

→ **Glenn — count discrepancy, flagged not resolved:** the 4-pack notes said
the Tagger Python suite was 86/86; the current audit-2 state says 64/64. A
grep on 5 Dec counted 116 `def test_` definitions across the 12 files in
`test/python/` — which reconciles with neither number. The suite was not
re-run here (system `python3` on this VM has no `pytest` module; the suite
runs in its own venv/CI). Do not cite any of the three numbers as the current
truth until the suite is run in its venv and the collected-item count is read
off the run. The shape claim (boundary matrix, Fake-first) is unaffected — only
the count is open.

### 1.3 Test doubles & boundary-coverage matrix

| Test double / pattern | How it works | Best use (and audit pitfall) |
|---|---|---|
| Fake | Lightweight working in-memory implementation | Repositories, caches, clocks; reusable across all suites |
| Stub | Returns canned data or throws a fixed error | Simulating HTTP 500, offline timeouts, empty responses |
| Spy | Wraps a real object while recording calls | Legacy seams; avoid spying on the class under test itself |
| Mock | Records & asserts exact outgoing calls | Use ONLY at external side-effect edges (analytics, email send) |
| Boundary Matrix | Parametrized table of edge inputs | Always cover `0`, `-1`, `""`, `null`, max-size, Unicode & `../` |

### 1.4 Deterministic coroutine & timeout testing (zero sleep!)

```kotlin
// Kotlin kotlinx-coroutines-test: advance virtual time instantly (0ms wall clock!)
@Test fun `debounce emits only latest query after 300ms`() = runTest {
  val fakeSearch = FakeSearchEngine()
  val vm = SearchViewModel(fakeSearch, dispatcher =
    StandardTestDispatcher(testScheduler))

  vm.onQuery("fil")
  advanceTimeBy(100)
  vm.onQuery("filament")
  advanceUntilIdle() // fast-forwards virtual clock past 300ms debounce instantly

  assertEquals(listOf("filament"), fakeSearch.executedQueries)
}
```

**Audit Rule — reject tautological tests & test-only production hacks:**
audits immediately flag tests that mock the unit under test (testing the mock
instead of real code) or add `if (isTesting)` branches inside production logic.
Assert observable outputs, state transitions, and failure/cancellation paths —
never private helper methods.

→ **Glenn — this is the rule for the LexiForge M4 fix and the Tagger M1
guard:** M4 (cancellable, serialised LLM generation) is a cancellation-path
test — `runTest` + `advanceUntilIdle` is how you prove cancel actually cancels
without a 30-second real wait (the wave-2 #26 fix hit exactly this: the cancel
test's 30 s MockWebServer delays made `shutdown()` throw; fixed at 2 s delays).
M1 (heavy-op guard never assigned) is a Fake-guard test — assert the guard
exists and is assigned, not that a mock was called. Pack 6 §1 (new in the
10-pack) is the race-test version of the same rule — the barrier-forced
two-contender test is the shape that proves a single-slot guard actually
rejects the second contender.

---

## Pack 2 — Integration, Contract, DB/API & Flow Testing (2 pp.) — UNCHANGED

### 2.1 Hermetic integration architecture (real engines, zero internet)

Integration tests catch the bugs unit tests miss: broken SQL joins, missing JSON
field annotations, HTTP 422/503 serialization mismatches, and race conditions in
reactive streams — all running hermetically on local ephemeral state.

```
Local Harness (tmp_path SQLite, MockWebServer :0) ──▶ Real Wiring (FastAPI / Room DAO, real JSON + SQL)
  ──▶ Assert Contract (status + schema, Turbine flow items) ──▶ Zero Bleed (auto-teardown, order-independent)
```

**Call it by name:** `Hermetic Test` (zero internet, external servers, or
shared DBs) · `Contract Test` (wire format: HTTP status, headers, JSON keys)
· `MockWebServer` (local in-process HTTP server on port 0) · `Cash App Turbine`
(deterministic Flow emission assertions) · `Golden Fixture` (checked-in sample
JSON/audio/media file locking parser compatibility) · `MigrationTestHelper`
(Android Room tool that creates vN DBs and runs `MIGRATION_N_M`)

→ **Glenn — "hermetic" is the word the Dec 4 audits were circling:** every
audit found tests that depend on something outside the test — live Ollama, a
real device, a shared SQLite path, a hardcoded port. The Pack 2 rule is the
fix in one line: real engines, ephemeral state, zero internet. If a test needs
the network or a device to pass, it is not an integration test, it is a manual
check with extra steps.

### 2.2 FastAPI TestClient & OkHttp MockWebServer contracts

```python
# Python FastAPI: real routing + Pydantic validation + isolated tmp_path DB
def test_create_and_reject_invalid_item(tmp_path):
  app.dependency_overrides[get_db] = lambda: open_sqlite(tmp_path / "test.db")
  client = TestClient(app)
  assert client.post("/items", json={"name": "Map"}).status_code == 201
  assert client.post("/items", json={"name": ""}).status_code == 422  # schema guard
```

```kotlin
// Kotlin OkHttp MockWebServer: tests real HTTP headers, JSON parsing & 503 errors
val server = MockWebServer().apply { enqueue(MockResponse().setResponseCode(503)) }
val api = createApiClient(baseUrl = server.url("/").toString())
assertTrue(api.fetchFeed().isFailure)
assertEquals("Bearer tok", server.takeRequest().getHeader("Authorization"))
```

**Never mock SQL or JSON parsers:** mocking a DAO or JSON decoder hides broken
SQLite queries, foreign-key constraint failures, and missing `@SerialName`
fields. Always exercise real SQLite/Room and real serializers.

**Room migrations & golden fixtures:** export Room schemas into `schemas/` and
test v1 → v2 upgrades with `MigrationTestHelper`. Keep golden JSON files under
`test/resources/` to lock API response contracts.

→ **Glenn — Pathfinder God hub/tests/ is already this shape:** `hub/tests/`
(`test_api.py`, `test_agent.py`, `conftest.py`) runs FastAPI TestClient against
real routing. The gap the Dec 4 audit found is not the shape — it is that the
hub suite was not run on the latest head (execution-risk hold on the local
clone; device runs are Glenn-side). Pack 2 does not fix a hold; it says what
the suite must look like when the hold lifts: TestClient + `tmp_path` SQLite
override, no live Ollama.

→ **Glenn — IndiOSINT KYC/death gaps are Pack 2 contract tests:** the Dec 4
audit's KYC/death findings (deny-list gate passing any file over 128 bytes,
`VERIFIED_MAPPED` promote hard-coding null acreage) are 201/422 contract
failures — a TestClient test posting an invalid KYC file and asserting 422, and
a test asserting promote() returns real acreage, would have caught both. The
boundary matrix (Pack 1 §1.3) covers the input side; Pack 2 covers the wire
side. Both were missing.

→ **Glenn — Tagger D3/D4/D6 are Pack 2's "never mock SQL" rule, verbatim:**
D3 (Sentinel saves bypass `ensureLoaded`), D4 (playlists load-then-clobber),
D6 ("FULL VAULT BACKUP" backs up none of the four stores) are all real-store
behaviors a mocked DAO cannot see. The fix pattern is a real Drift/SQLite (or
real JSON-store) test with a `tmp_path` backing file: save, reload, assert the
data survived. No mock in the loop.

→ **Glenn — LexiForge QA-M2 is Pack 2 §2.2, and it is still open:** audit #5
found all 19 StudioDao methods with zero real-SQL coverage — VM persistence
asserted as mock call counts. The fix is exactly this section: a real
`Room.inMemoryDatabaseBuilder` DAO test per method (insert → query → assert
the row), no mocks. Re-verified 5 Dec: zero Turbine hits in the LexiForge
test tree, `androidTest/` still absent, `@Test` count still 239 — the shape of
the gap has not changed since the audit.

→ **Glenn — LexiForge QA-M3 is Pack 2 §2.2's migration half:** `exportSchema`
is still `false`, there is still no `schemas/` directory and no
`MigrationTestHelper` anywhere test-side. The fix order is: flip
`exportSchema` on, commit the v1 schema, write the v1 → v2 migration test.
Until the schema is exported there is nothing for the helper to test against —
the export is the prerequisite, not the test.

### 2.3 Essential integration tools & bugs they catch

| Integration tool | Stack | Real-world bugs it catches |
|---|---|---|
| Room inMemory + MigrationTestHelper | Android / Kotlin | Broken SQL queries, missing indices, crash-on-upgrade schema diffs |
| OkHttp MockWebServer | Android / JVM | Wrong auth headers, timeouts, malformed JSON, HTTP 401/503 paths |
| Cash App Turbine | Kotlin Flow | Dropped emissions, stuck Loading states, duplicate Flow collectors |
| FastAPI TestClient | Python | Pydantic 422 validation gaps, auth middleware bypasses, DB rollbacks |
| Testcontainers / Port 0 | Docker / CI | Postgres/Redis dialect bugs and port-collision flakes in parallel CI |

### 2.4 Reactive StateFlow testing with Cash App Turbine

```kotlin
// Turbine: assert exact StateFlow transitions without flaky delay() calls
@Test fun `loadProfile transitions Loading -> Success`() = runTest {
  val vm = ProfileViewModel(FakeProfileRepo(user = User("Ada")))

  vm.uiState.test {
    assertEquals(UiState.Idle, awaitItem())
    vm.loadProfile()
    assertEquals(UiState.Loading, awaitItem())
    assertEquals(UiState.Success("Ada"), awaitItem())
    cancelAndIgnoreRemainingEvents() // prevents hanging on hot StateFlow
  }
}
```

**Isolation Rule — every integration test must own its own state:** never share
a static SQLite path, hardcoded TCP port (like 8000), or mutable singleton
across tests. Always use `tmp_path`, `inMemoryDatabaseBuilder`, and ephemeral
port 0 so suites pass in any shuffled order (`pytest --randomly`) and never flake
under parallel CI runners.

→ **Glenn — LexiForge K4/K5/K7 are Turbine tests waiting to be written:** K4
(no `SavedStateHandle` anywhere), K5 (sealed `UiState` gap), K7 (lexicon not
reactive — `invalidate()` dead) are all StateFlow-transition assertions. The
Turbine pattern above is the exact shape: `Idle -> Loading -> Success` becomes
`Idle -> Loading -> LexiconReady` with the invalidate path asserted, not
assumed. K7's dead `invalidate()` is precisely what a Turbine test catches — a
test that calls invalidate and awaits the emission that never comes fails loudly
instead of passing silently.

→ **Glenn — LexiForge QA-M1 is this section, and it is still zero:** audit #5
found zero Turbine tests and zero Flow-transition tests for any ViewModel.
Re-verified 5 Dec: zero `turbine` hits anywhere in the LexiForge test tree.
QA-M1 is not "add a Turbine dependency and write one test" — it is the whole
ViewModel layer: every ViewModel needs its `Idle -> Loading -> Success/Error`
timeline asserted. Pack 6 §2 (new) is the same pattern for debounce/cancel
timelines — read them together when writing the suite.

→ **Glenn — Vision Engine F2 is the regression-test rule from Pack 1 §1.1,
applied here:** the Python F2 test pins the dangling-symlink overwrite bug —
the test exists and reproduces the bug. That is the correct first half. The
missing half is the fix. Pack 2's isolation rule is also relevant: F2 is a
filesystem-boundary bug, and the test needs its own `tmp_path` so it never
touches real user photos.

---

## Pack 3 — E2E, Compose UI, ADB Device QA & CI Quality Gates (2 pp.) — UNCHANGED

### 3.1 PR-to-release quality gate pipeline

Run cheap, deterministic checks first so broken PRs fail in seconds; reserve
slower UI, E2E, and physical ADB device smoke tests for merge-ready PRs and
release tags.

```
1. Fast PR (<3m): Lint + Unit Tests, Contract & Cov
2. Build & Sec: lintVitalRelease, R8 + Secret Scan
3. E2E / Device: Compose / Playwright, ADB Launch + Logcat
4. Green Main: Required Checks, Zero Skipped Gates
```

Enforce branch protection on `main` so every PR must pass Stages 1–2
automatically before merge.

**Call it by name:** `Modifier.testTag` (stable Compose semantics hook,
decoupled from visual layout & text) · `waitUntil / Auto-Wait`
(condition-based polling replacing brittle `Thread.sleep`) · `ADB Smoke Gate`
(real-device install, cold launch `am start -W` & zero-crash logcat check) ·
`Coverage Floor` (minimum line/branch gate, `--cov-fail-under`) · `Required
Status Check` (GitHub branch protection blocking merge until CI jobs pass) ·
`Failure Artifacts` (JUnit XML, Playwright traces & screenshots uploaded via
`if: failure()`)

→ **Glenn — this is the pipeline the reconciliation loops already run, named
properly:** LexiForge wave-1/2 and IndiOSINT recursive reconciliation merge
only after CI verified green on the PR head AND MERGEABLE/CLEAN. That is Stages
1–2 + required checks. What the loops do NOT yet have is Stage 3 on the PR
(ADB smoke is Glenn-side, after merge) and Stage 4 honesty (main CI keeps
getting cancelled by the next merge — Glenn's call 4 Dec 19:56 CT: keep merging
on PR-head green, main CI informational only). Pack 3 does not overturn that
call; it names what the call costs — main is never verified green — so the cost
stays visible instead of silent.

→ **Glenn — LexiForge QA-M12 is the missing precondition for this whole
section:** audit #5 found main is NOT branch-protected (API-verified 404).
Every "required check" in this pack presumes branch protection exists; without
it, Stages 1–2 are advisory no matter how honest the CI jobs are. QA-M12 is a
settings change (Glenn's browser — branch protection is not a code change and
not a workflow file), and it gates the value of everything else in Pack 3.
Do not file "CI passed but merge was unprotected" as a test gap — it is a
settings gap.

→ **Glenn — LexiForge QA-M13/M14/M16/M17 are the Stage 3 legs this pack
names and no repo has:** no ADB smoke gate, no device/emulator E2E leg,
rotation zero coverage, no pre-tag device-smoke step. Pack 3 §3.2 is the ADB
smoke shape; Pack 5 §1 (new) is the visual half (fontScale 1.3 + dark mode).
Rotation itself has NO test shape anywhere in this book — no
config-change/rotation test pattern in any of the 10 packs. That is a
remaining gap: the rotation leg needs a source outside this set (the Sensors
book's Pack 9 field-testing shape is the closest — device QA, not rotation
specifically).

→ **v1.1 AMENDMENT (C1): rotation now HAS a book shape** — the QA-M14
callout on Pack 9 p.1: assert `ActivityScenario.recreate()` and Compose
`StateRestorationTester` survive rotation, dark-mode flips, and process
death via `SavedStateHandle` / `rememberSaveable`, with zero duplicate
collectors. It is a callout, not a section: no example test body, no CI
placement, no named screens. Re-verified 5 Dec against LexiForge main
20a91db — zero `ActivityScenario` / `StateRestorationTester` / `.recreate()`
hits, so the gap is still open in code and the book now provides the pattern
(see D12). The Sensors book's Pack 9 remains the closest device-QA shape
for the run itself.

→ **v1.2 (C1): unchanged.** The QA-M14 callout is byte-identical to v1.1
in v1.2 — it appears only as diff context. The v1.2 title's "Full
QA-M14/QA-M15" overstates the change (C10): only M15 was revised.

→ **Glenn — LexiForge QA-M15 is a process gap this book did not solve in
v1** (v1.1 now gives the format — see amendment below): no
recorded device result for 24 of 31 merged PRs (load-bearing: #10 M2/M3
re-run, #26 M4 concurrent-generation run). Pack 3 §3.3 gives the cadence
("Hardware Device QA before every release tag") and Pack 9 §3 (new) gives the
quarantine discipline — but neither gives a device-result recording format.
The fix is a checklist + a place to record it (PR template checkbox, or a
device-results log), not a test. Do not look for it in the test patterns.

→ **v1.1 AMENDMENT (C2): the book now DOES give a device-result recording
format** — the QA-M15 callout on Pack 9 p.1: a versioned table/JSON with
`device_model`, `android_api`, `git_sha`, `cold_start_ms`, `peak_rss_mb`,
and pass/fail evidence. That is the format; the storage location and the
PR-template checkbox are still unwritten (the callout names neither), and
the field list has no timestamp and no test/suite name. Re-verified 5 Dec
against LexiForge main 20a91db — zero `cold_start_ms` / `device_model` /
`peak_rss` hits, so no device-results log exists yet. D11 decides the
format adoption and the storage place.

→ **v1.2 AMENDMENT (C2): the format is now complete.** The revised QA-M15
callout specifies storage (`docs/qa/device_results.json`) and adds
`timestamp_utc` and `suite_name` to the field list, which is now printed
as a JSON object; "pass/fail evidence" becomes a `"status"` field. That
closes D11's two extensions and the storage question — but the shape is a
single accumulating file, not D11's recommended one-file-per-run, and the
`status` enum is unstated (see D15). The callout also now carries the 24h
flake SLA ("Fix or quarantine flakes within 24 h") — see C4.

### 3.2 Compose UI semantics test & physical ADB smoke gate

```kotlin
// 1. Jetpack Compose UI test: stable testTag + waitUntil (zero Thread.sleep!)
@get:Rule val rule = createComposeRule()
@Test fun saveButtonPersistsNote() {
  rule.setContent { EditorScreen(FakeRepo()) }
  rule.onNodeWithTag("title_input").performTextInput("Field Log")
  rule.onNodeWithTag("save_btn").performClick()
  rule.waitUntil(3_000) {
    rule.onAllNodesWithTag("saved_badge").fetchSemanticsNodes().isNotEmpty() }
}
```

```bash
# 2. Physical Android ADB release-APK smoke check (fail if any FATAL crash!)
adb -s "$SERIAL" logcat -c && adb -s "$SERIAL" install -r app-release.apk
adb -s "$SERIAL" shell am start -W -n com.app/.MainActivity
sleep 3 && ! adb -s "$SERIAL" logcat -d -s AndroidRuntime:E | grep -q "FATAL EXCEPTION"
```

**Stable selectors beat brittle text:** use `Modifier.testTag("...")` in Compose
and `getByRole()` / `getByTestId()` in Playwright. Never query by CSS class
names, deep XPath indices, or copy-edited UI strings.

**Flaky-test quarantine rule:** never train your team to smash "Re-run failed
jobs." Fix root causes (sleeps, shared state, clock skew) immediately — or
quarantine with an issue link and SLA so main stays trustworthy.

→ **Glenn — the ADB smoke gate is the Moto G check, scripted:** the LexiForge
PR #1 device checks (orb end-to-end, Sound It Out audibly, single-speak +
pause-stops-TTS regression) and the Recovery Moto G smoke are exactly this
script with the app's real package instead of the placeholder `com.app`. The
`sleep 3` in the script is shell sleep, not test sleep — it does not violate
Golden Rule 2, but it is a fixed wait and will flake on a slow cold start;
`waitUntil` on logcat output would be the honest version. And the placeholder
`com.app/.MainActivity` must be replaced per app before pasting — never run it
verbatim. Substitute Glenn's serial for `$SERIAL` (the Audio and Sensors
books hardcode `ZT4222BMWN`; this book correctly uses the placeholder).

→ **Glenn — Vision Engine Flutter B1–B4 are Pack 3 §3.2 tests:** the audit's
Flutter UI gaps are `testTag` + `waitUntil` gaps. Compose `testTag` in the
handbook maps to Flutter `Key` / `find.byKey` in the Dart/Flutter notes — same
rule, different API: stable hooks, never copy text. Pack 5 §1 (new) adds the
golden half of the same screen: `matchesGoldenFile` on the same `find.byKey`
hooks.

→ **Glenn — Vision G2 is down to the Pack 3 §3.2 leg:** the real-shot
read-only smoke on Glenn's side. The Sensors book's Pack 9 is the fuller G2
test shape (JVM + GPX replay + ADB mock GPS + dual-device smoke); this pack
is the ADB half of it.

### 3.3 CI quality gates: blocking PR vs. release/nightly

| Quality gate | Commands / tools | Cadence & policy |
|---|---|---|
| Static & Lint | `ruff check`, `ktlint`, `./gradlew lintVitalRelease` | Every PR (hard merge blocker) |
| Unit + Coverage | `pytest --cov=src --cov-fail-under=80`, `testDebugUnitTest` | Every PR (fail on drop/regression) |
| Integration / Contract | TestClient, MockWebServer, Room migrations | Every PR (hermetic, zero internet) |
| UI / E2E / ASAN | Compose UI, Playwright E2E, C++ ASAN/UBSAN | PR or nightly (upload traces on fail) |
| Hardware Device QA | Signed release APK install + cold-start + logcat check | Before every release tag / store push |

### 3.4 GitHub Actions required-check CI gate (YAML)

```yaml
# .github/workflows/ci.yml -- fast, honest, artifact-preserving PR gate
concurrency:
  group: ci-${{ github.ref }}
  cancel-in-progress: true
jobs:
  verify:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - run: pytest -q --junitxml=reports/pytest.xml --cov=src --cov-fail-under=80
      - run: ./gradlew testDebugUnitTest lintVitalRelease --no-daemon
      - if: failure()
        uses: actions/upload-artifact@v4
        with: { name: failure-reports, path: "reports/\n**/build/reports/" }
```

**CI Truth Rule — never mask failures with `continue-on-error` or `|| true`:**
a CI gate with `continue-on-error: true` or `|| true` silently ships regressions
while showing a green checkmark. Keep every required check strictly failing on
error, always upload JUnit XML and screenshots on `if: failure()`, and verify
workflow triggers actually cover your target paths.

→ **Glenn — three things to fix before pasting this YAML anywhere:** (1) it
pins actions by tag (`@v4`), which contradicts the Git/CI-CD notes' Pack 3 rule
(full 40-char SHA pins) — use SHA pins per the CI/CD notes. **New in the
10-pack: Pack 9 §2's template is SHA-pinned (both pins verified real — see
Flags), so copy that template, not this starter, for pinning.** **v1.1 did NOT
fix this (C6):** the starter still pins `actions/checkout@v4` and
`actions/upload-artifact@v4` in v1.1, byte-identical. The internal
contradiction stands, resolved in favor of Pack 9 as before. (2) It writes
`.github/workflows/ci.yml`, which this VM's token cannot touch — draft-from-here
/ Glenn-applies-it, same as always. (3) `--cov-fail-under=80` is aspirational:
no repo currently enforces 80% and adopting it would fail most suites on day
one — treat it as a target to ratchet toward, not a drop-in gate. Pack 9 §4
(new) adds the nuance the 4-pack lacked: aim for 75–85% *meaningful branch*
coverage on domain rules, not 100% on boilerplate. And note the
`concurrency: cancel-in-progress: true` in this starter is the same mechanism
behind the Recovery main-CI cancel cascade — it is correct for PR branches and
exactly why main runs keep dying there.

→ **Glenn — `lintVitalRelease` is LexiForge K2 in one command:** the Kotlin
audit found CI never builds a minified release. Adding `lintVitalRelease` to the
PR gate is the first minified build CI ever runs — expect new lint findings the
first time it lands (R8 log stripping, missing rules). That is the point of the
gate, not a reason to skip it. But it also means K2's fix is a CI change
(workflow-scope token needed — Glenn's browser), not a code change.

→ **Glenn — this starter is INSUFFICIENT for LexiForge QA-M11 as the audit
framed it:** QA-M11 needs `lintVitalRelease` AND `assembleRelease` — the
audit's correction is that `lintVitalRelease` does NOT run R8, so a lint-only
gate never proves the minified release builds. This starter runs
`lintVitalRelease` but not `assembleRelease`. When building the QA-M11 gate,
add the assemble step; do not copy this starter verbatim and claim QA-M11 is
closed.

→ **Glenn — TCS and the C++ ASAN/UBSAN row:** the Pack 3 §3.3 gate table lists
C++ ASAN/UBSAN for PR-or-nightly. For Toxic Creationz that is the gate for the
audit's A-M1 (VintageSampler use-after-free race) and A-M2 (heap allocations on
the audio thread every block) — ASAN catches the first, not the second. Do not
let an ASAN-green run claim the audio-thread allocation issue is fixed; it is a
different class of bug and needs the allocation audit, not the sanitizer.
Re-verified 5 Dec: the ASAN option exists (`CMakeLists.txt:14`,
`tcs_core_isolation` at `:121`) but NO workflow enables it — zero ASAN hits in
`.github/workflows/`. Pack 6 §3 (new) adds TSan to the same row; TSan catches
data races, still not heap allocations on the audio thread.

---

## Pack 4 — Property-Based Testing, Fuzzing & Mutation Testing (2 pp.) — NEW

### 4.1 Property-based testing (Python Hypothesis & Kotlin Kotest)

Instead of asserting specific input-output pairs, assert universal invariants
(round-trip equality, idempotency, monotonicity, bounds safety). When a random
input breaks your code, Hypothesis automatically shrinks it to the smallest
possible failing case (e.g. `""` or `"\x00"`).

```python
from hypothesis import given, strategies as st, settings

# Round-trip invariant: serialize -> parse must ALWAYS equal original input
@settings(max_examples=200, derandomize=True)  # derandomize=True keeps CI 100% reproducible!
@given(st.dictionaries(st.text(min_size=1, max_size=24), st.integers(-10**9, 10**9)))
def test_codec_roundtrip_invariant(payload: dict[str, int]):
    encoded = encode_packet(payload)
    assert decode_packet(encoded) == payload
```

```kotlin
// Kotlin property-based test: path sanitizer must NEVER escape root directory
@Test fun sanitizedPathsStayInsideRoot() = runTest {
    checkAll(PropTestConfig(seed = 42L, iterations = 250), Arb.string(0..64)) { rawName ->
        val safe = sanitizeChildPath(rootDir, rawName)
        assertTrue(safe.canonicalFile.path.startsWith(rootDir.canonicalFile.path))
    }
}
```

**Call it by name:** `Property Test` (`@given` + invariant, not examples) ·
`Shrinking` (automatic counterexample minimisation) · `derandomize=True` /
`PropTestConfig(seed = 42L)` (pinned seeds in CI) · `Minimal Failure`
(the shrunk counterexample)

→ **Glenn — the Kotest example is the Sentinel filename rule, generalised:**
`sanitizeChildPath` never escaping root is exactly the Tagger's Sentinel
path-safety invariant (`"../escape.mp3"` in the Pack 1 boundary matrix is one
hand-picked case; this property test generates 250 of them, including the ones
no human would think to write). The Python round-trip invariant is the same
shape for the vault's pack/unpack cycle and the LexiForge ETL's
parse → serialize path. Both APIs check out: `@settings(derandomize=True)` is
real Hypothesis; `checkAll(PropTestConfig(seed, iterations), Arb.string(range))`
is the real Kotest property API shape.

→ **Glenn — zero PBT/mutation tooling exists in any repo today (verified
5 Dec):** zero `hypothesis`/`mutmut`/`pytest-randomly` hits in the Tagger test
tree and the hub (the two `hypothesis` hits in the hub are false positives —
"LocalAgreement-2 hypothesis stabiliser" in `voice.py`, a speech-recognition
term, not the library); zero `kotest`/`checkAll`/`Arb.` hits and zero `pitest`
hits in LexiForge. Pack 4 is adoption everywhere, not description anywhere.
The cheapest first property test in each repo is the round-trip invariant for
whatever that repo serialises: Tagger Sentinel names, vault pack/unpack,
LexiForge ETL parse/serialize, hub FTS5 query build/parse.

### 4.2 Mutation testing: auditing your tests for tautologies

Line coverage only proves code ran — not that your assertions would fail if
the logic broke. Mutation testing (`mutmut` in Python, PITest in Kotlin/Java,
Stryker in TS) flips operators (`>` → `>=`, `True` → `False`) and reports every
surviving mutant your test suite missed.

| Technique | Top tools | Best target code |
|---|---|---|
| Property Testing | Hypothesis (Py), Kotest (Kt), fast-check (TS) | Parsers, serializers, math, pricing, path sanitizers |
| Mutation Testing | mutmut (Py), PITest (JVM), Stryker (TS) | Critical auth guards, state machines, billing rules |
| Coverage Fuzzing | libFuzzer (C++), Atheris (Py) | Binary codecs, ID3/EXIF parsers, network frames |

**Always pin seeds in CI:** pass `derandomize=True` (Hypothesis) or
`PropTestConfig(seed=42L)` (Kotest) in PR gates so CI never fails randomly on
an unrelated PR, and run unseeded nightly fuzz jobs to discover fresh bugs.

**Four high-ROI invariants to test:** 1) Round-trip
(`decode(encode(x)) == x`), 2) Idempotency (`f(f(x)) == f(x)`), 3) Oracle
(fast algo == simple brute-force), 4) Never crash on arbitrary UTF-8 / binary.

**Call it by name:** `Mutation Audit` (mutmut / PITest / Stryker) · `C++
Fuzzer` (`clang++ -fsanitize=fuzzer,address`) · `Surviving Mutant` (a
flipped operator your suite did not catch — the test gap made visible)

→ **Glenn — mutation testing is the audit for the audit:** LexiForge QA-M2
(all 19 StudioDao methods asserted as mock call counts) is exactly what a
mutation run exposes — flip a `>` to `>=` inside a DAO query and the mock
call-count test still passes, because it never ran the query. The mutation
score is the honest version of the coverage number: 239 `@Test`s with an
unknown mutation score is the QA-M2 gap stated differently. Run mutmut/PITest
on the critical guards first (auth guards, Sentinel path safety, the LexiForge
guard/prefetch logic), not on the whole suite at once.

→ **Glenn — the fuzzing row names the Tagger's and Vision's parsers:**
libFuzzer/Atheris target "binary codecs, ID3/EXIF parsers, network frames" —
that is the Tagger's ID3/EXIF handling (B2's neighbourhood) and Vision's
`ExifReader`. A fuzzer feeding arbitrary bytes at the EXIF parser is the test
that finds the crash the boundary matrix misses. No fuzzer exists in any repo
today; the C++ row also covers TCS's audio-thread code, where libFuzzer +
ASan is the shape for the A-M1 class of bug (use-after-free under hostile
input), not for A-M2 (allocations — see Pack 6).

---

## Pack 5 — Snapshot, Visual Regression & Golden-File Testing (2 pp.) — NEW

### 5.1 Zero-emulator UI screenshots (Paparazzi & Playwright)

Functional tests pass even when a button clips off-screen or text turns
white-on-white in dark mode. Pair fast JVM Compose screenshot tests (Paparazzi
or Roborazzi) with Playwright visual diffs for web apps — always testing large
font scales (`1.3f`) and dark mode.

```kotlin
// Android Compose JVM screenshot test (Paparazzi) — zero emulator needed!
@get:Rule val paparazzi = Paparazzi(
    deviceConfig = DeviceConfig.PIXEL_6.copy(fontScale = 1.3f, nightMode = NightMode.NIGHT)
)
@Test fun homeCard_largeFontDarkMode_noOverflow() {
    paparazzi.snapshot { AppTheme(darkTheme = true) { HomeCard(sampleUiState) } }
}
```

```typescript
// Playwright deterministic visual regression test (locks animations & dynamic dates)
test("dashboard renders cleanly on mobile viewport", async ({ page }) => {
  await page.clock.setFixedTime(new Date("2026-06-01T12:00:00Z"));
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/dashboard");
  await expect(page).toHaveScreenshot("dashboard-mobile.png", {
    animations: "disabled",
    maxDiffPixelRatio: 0.01,
  });
});
```

**Call it by name:** `Compose JVM Snap` (Paparazzi / Roborazzi) · `Web Visual
Diff` (`expect(page).toHaveScreenshot()`) · `Flutter Golden`
(`flutter test --update-goldens`) · `Python Snapshots` (pytest + syrupy)

→ **Glenn — the book pins NO Paparazzi version; the Graphics notes do:**
Paparazzi stable 1.3.5 (Oct 2026); 1.4.0 adds Compose Multiplatform. Use
1.3.5 for any new LexiForge screenshot test. The `DeviceConfig.PIXEL_6.copy
(fontScale = 1.3f, nightMode = NightMode.NIGHT)` shape is the real Paparazzi
API. Re-verified 5 Dec: zero Paparazzi/Roborazzi hits in LexiForge — Pack 5
is adoption, and it is the visual half of QA-M13/M14 (device E2E leg):
Paparazzi catches the clipped-button/dark-mode regression in JVM CI before
the Moto G ever sees it. It does not replace the ADB smoke gate (Pack 3 §3.2)
— it shrinks what the smoke gate has to discover.

→ **Glenn — the Playwright example is the Recovery web-shell test shape:**
`page.clock.setFixedTime` + `animations: "disabled"` + `maxDiffPixelRatio:
0.01` is the deterministic triple. Recovery's web shell (BrandZoom blue
`#0B5CFF`, portrait lock) is the repo where a Playwright visual diff lands
first. The 390×844 viewport is a phone viewport — the same shape as the
Moto G smoke, minus the device.

### 5.2 Cross-stack visual & golden-file tooling

| Stack | Recommended tool | Determinism rule |
|---|---|---|
| Android Compose | Paparazzi / Roborazzi | Runs on JVM in seconds; test light + dark + fontScale=1.3 |
| Flutter | `matchesGoldenFile()` | Run on Linux Docker/CI only (macOS vs Linux font anti-aliasing differs!) |
| Web / React | Playwright `toHaveScreenshot` | Freeze clock + animations: "disabled" + mask live counters |
| CLI / API / ETL | syrupy (Py) / Golden JSON | Normalize timestamps/UUIDs before diffing; review diffs in PRs |

**OS Font Rendering Diff Trap:** generating golden PNGs on Windows/macOS and
verifying them on `ubuntu-latest` fails due to subpixel font hinting. Generate
and verify goldens in the same Linux container or CI workflow.

**Never blindly run `--update-snapshots`:** blindly regenerating snapshots
hides real regressions. Treat golden PNG/JSON changes like code in PR review —
inspect the pixel diff image before approving.

**Mask dynamic regions instead of raising tolerance:** never crank
`maxDiffPixelRatio` up to 0.15 just to hide a live timestamp or spinner — that
blinds the test to real UI regressions. Freeze the clock, disable CSS/Compose
animations, and mask only genuine dynamic regions.

→ **Glenn — the Flutter row matches the Dart notes exactly:** the Dart
10-pack's Pack 9 says the same thing — goldens on Linux Docker/CI only,
macOS vs Linux font anti-aliasing differs. Two books agreeing is the signal
to trust it: the Tagger's `matchesGoldenFile` goldens (orb, list) must be
generated and verified in the same Linux CI container, never on a dev Mac.
Zero `syrupy` hits in the Tagger (verified 5 Dec) — the Python snapshot tool
for `test_bridge_golden_fixtures.py` does not exist yet; syrupy is the
adoption that turns those golden fixtures into diff-checked snapshots instead
of hand-asserted files.

→ **Glenn — the golden-file rule is the Vision F2 fix shape, adjacent:**
F2's dangling-symlink bug is a filesystem-boundary bug, and the Dart book's
Pack 7 (atomic `.tmp` + `flush` + `rename()`) is the fix. This pack's
golden-file row is the test half: a golden JSON of rename outcomes
(source → destination, symlink preserved or refused) diffed on every PR
catches the regression the F2 test pins, in the form the reviewer can read.

---

## Pack 6 — Async, Concurrency, Race-Condition & Stress Testing (2 pp.) — NEW

### 6.1 Forcing real races deterministically (asyncio.Barrier)

Calling two async functions sequentially never tests locks or single-slot
guards. Use Python's `asyncio.Barrier(N)` (or Kotlin `CompletableDeferred`)
to park N contenders until all are ready, then release them simultaneously.

```python
import asyncio, pytest

@pytest.mark.asyncio
async def test_single_slot_guard_rejects_parallel_starts():
    barrier = asyncio.Barrier(2)  # Forces both coroutines to enter at the exact same tick!
    results = []

    async def contender(tag: str):
        await barrier.wait()
        results.append(await guard.try_run(tag))

    async with asyncio.TaskGroup() as tg:
        tg.create_task(contender("a"))
        tg.create_task(contender("b"))
    assert results.count("accepted") == 1 and results.count("busy") == 1
```

**Call it by name:** `Race Synchronizer` (`asyncio.Barrier(N)` /
`CountDownLatch`) · `Virtual Clock` (`advanceTimeBy()` / `vi.useFakeTimers()`)
· `Flow Verifier` (Cash App Turbine `.test { awaitItem() }`)

→ **Glenn — Pack 6 §1 is the pre-written M1/M4 race test:** the
single-slot-guard test above (barrier → two contenders → exactly one
`"accepted"`, one `"busy"`) is the test for the Tagger's M1 (heavy-op guard
never assigned — the Dart book's Pack 8 §2 is the guard itself, this is the
test that proves it rejects the second contender) and for LexiForge's M4
(cancellable, serialised LLM generation — the #26 fix's cancel test is the
cancellation half, this is the serialisation half). `guard.try_run(tag)` is
the book's own invented example API, not a library call — the shape is what
transfers, not the name. `asyncio.Barrier` and `TaskGroup` are Python 3.11+;
the hub is 3.12, so the Python half runs there as written. The vault and the
LexiForge ETL are sync code — the Python half does not apply to them; the
Kotlin half (Pack 6 §2) is the LexiForge/Tagger-native version.

### 6.2 Virtual time for coroutines & debounce (zero wall-clock wait)

Never put `Thread.sleep(400)` in a debounce or retry test. Inject a
`TestDispatcher` and jump virtual time forward instantaneously with
`advanceTimeBy()` — running 100 timing tests in under 50 ms.

```kotlin
@Test fun searchDebounce_cancelsStaleQuery() = runTest {
    val vm = SearchViewModel(fakeRepo, StandardTestDispatcher(testScheduler))
    vm.uiState.test {
        assertEquals(UiState.Idle, awaitItem())
        vm.onQueryChange("cat"); advanceTimeBy(100)       // Below 300ms debounce
        vm.onQueryChange("catfish"); advanceTimeBy(350)   // Only "catfish" fires!
        assertEquals(listOf("catfish"), fakeRepo.recordedQueries)
        cancelAndIgnoreRemainingEvents()
    }
}
```

### 6.3 Concurrency sanitizers & stress checks

| Stack | Race / leak detector | What it catches |
|---|---|---|
| C++ / JUCE | `-fsanitize=thread` (TSan) / ASan | Audio-thread data races, mutex inversions, use-after-free |
| Kotlin / Android | `runTest` + Turbine + StrictMode | Unclosed Flows, main-thread disk I/O, leaked scopes |
| Python Async | `PYTHONASYNCIODEBUG=1` | Unawaited coroutines, event-loop callbacks > 100 ms |
| SQLite WAL | Multi-thread `BEGIN IMMEDIATE` soak | SQLITE_BUSY deadlocks & unclosed read cursors |

**Never sleep — poll with condition or barrier:** when testing real IPC or
background threads where virtual time doesn't apply, poll a condition every
20 ms with a hard timeout (e.g. 3s) instead of a blind `sleep(2)`.

**Always clean up background scopes:** in Kotlin `runTest`, pass
`backgroundScope` for infinite collectors so the test finishes cleanly instead
of hanging with `UncompletedCoroutinesError`.

**Call it by name:** `C++ Race Audit` (`-fsanitize=address,undefined` +
TSan) · `WAL Soak` (multi-thread `BEGIN IMMEDIATE`, assert no SQLITE_BUSY)

→ **Glenn — the SQLite WAL soak row is the KG book's claim, test-shaped:**
the KG notes say WAL alone is NOT serialization — the claim needs `BEGIN
IMMEDIATE`. This row is the test that proves it: multi-threaded writers
against the hub's SQLite WAL queue (Pack 7 of the Python API book) asserting
no SQLITE_BUSY deadlocks and no unclosed read cursors. The hub's
`pathfinder_rag.db` (58 MB, 44,620 FTS5 rows) is the database the soak runs
against — in a `tmp_path` copy, never the laptop-only live file.

→ **Glenn — TSan does not catch A-M2, and this pack does not change that:**
Pack 6 §3 adds TSan to the C++ row the 4-pack already had (ASan/UBSan). TSan
catches data races and mutex inversions; A-M2 is heap allocations on the
audio thread every block — a different class of bug, invisible to both
sanitizers. The only detection method remains the one from the TCS 10-pack
(Pack 6 §6.4): drive `applyToBuffer()` with dummy buffers in a headless
`tcs_core_isolation` test and count allocations. Do not let a TSan-green run
claim A-M2 the way an ASan-green run must not.

→ **Glenn — `PYTHONASYNCIODEBUG=1` is the cheap hub check:** unawaited
coroutines and slow event-loop callbacks in the hub's FastAPI app surface as
warnings under this flag — run the hub suite once with it set before writing
any new async test. Zero-cost, no code change.

---

## Pack 7 — AI, RAG & Agent Evaluation: Golden Sets & Recall@K (2 pp.) — NEW

### 7.1 Separating deterministic gates from live LLM evals

Never call a live remote LLM or heavy 7B local model inside a unit test.
Split AI QA into two layers: PR-blocking deterministic gates (retrieval
Recall@5, chunking, Pydantic/Zod tool schemas, mocked SSE streams) and
scheduled/local model evals (prompt accuracy, groundedness, peak RSS).

```
Golden Eval JSONL          Retrieval Gate              Contract & Tool Gate         Budget Check
50–200 real queries + IDs  Recall@5 & MRR (offline)    Zod/Pydantic + MCP args      TTFT, RAM, 0 leaks
```

```python
def eval_recall_at_k(golden_cases: list[dict], search_fn, k: int = 5) -> float:
    hits = 0
    for case in golden_cases:
        top_ids = [r["id"] for r in search_fn(case["query"], limit=k)]
        if any(expected in top_ids for expected in case["expected_ids"]):
            hits += 1
    return hits / max(len(golden_cases), 1)

def test_hybrid_search_meets_recall_gate():
    score = eval_recall_at_k(load_jsonl("tests/golden/queries.jsonl"),
                             vault.hybrid_search, k=5)
    assert score >= 0.85, f"Recall@5 regressed to {score:.2%} (budget >= 85%)"
```

**Call it by name:** `Retrieval Gate` (Golden JSONL + Recall@5 / MRR) ·
`Replay Fixtures` (Recorded NDJSON + MockTransport / MSW) · `Zero
Hallucination` (assert cited IDs ⊆ retrieved IDs) · `Deterministic Seed`
(`temperature: 0, seed: 42` in eval runs)

→ **Glenn — this is the build spec for the hub's missing golden Recall@5 CI
gate:** the hub already computes `recall_at_5` — `benchmark.py:209` and
`:396`/`:405` (base vs hybrid recall + `recall_gain`) over
`SYNTHETIC_BENCHMARK_QUERIES`, with a `GoldenCase` NamedTuple already in the
file. What it does NOT have is the gate Pack 7 describes: no committed golden
JSONL file (zero `*.jsonl` files under `hub/`), a synthetic 10-record corpus
instead of 50–200 real queries, a `FakeBenchEmbedder` instead of the real
EmbeddingGemma-2:270m spine, no 15–20% negative queries, and no CI gate on
the benchmark (zero workflow hits). The shape exists; the gate does not. The
KG book's Pack 9 owns the ETL side of the same gap; this pack owns the
retrieval gate that runs on top of it. Build order: commit the golden JSONL
(real queries + expected IDs + negatives) first, then wire the ≥85% gate into
CI — the metric function is already written.

→ **Glenn — Pack 7 applies to LexiForge's FTS5 search too, not just the
hub:** LexiForge is FTS5-only (MC-M8 — zero vec0 hits repo-wide), but
Recall@5 is a retrieval metric, not a vector metric. A golden JSONL of real
queries against `findRhymes` / `findRootCousins` (expected word IDs in the
top 5) gates the same regressions the perf audit found (PF-M12 slow
`findRhymes`, PF-M15 unbounded `findRootCousins`) — a Recall@5 gate fails
when the ranking changes, a latency gate fails when the query slows. Both
belong in the same PR gate; this pack is the recall half.

### 7.2 Essential AI & RAG metrics (verifiable budgets)

| Metric | What it measures | How to gate |
|---|---|---|
| Recall@5 / MRR | Does the right doc appear in top-5 hybrid hits? | Golden JSONL (50+ queries) on every ETL/index PR |
| Schema Valid % | Does structured output parse cleanly via Pydantic/Zod? | Assert 100% pass on recorded & live model fixtures |
| Tool-Call Accuracy | Did agent pick the right MCP tool & valid args? | InMemoryTransport / stubbed tool runner |
| Citation Grounding | Are cited IDs/URLs actually present in retrieved context? | Programmatic subset check (zero invented IDs) |

**Test negative / out-of-scope queries:** include 15–20% unanswerable or
empty-vault queries in your golden set and assert that the pipeline returns
"not found" / empty hits rather than hallucinating low-similarity noise.

**Record real model streams as fixtures:** capture real Ollama NDJSON or SSE
responses once into `tests/fixtures/*.ndjson` and replay them via
`httpx.MockTransport` or MSW to test parser edge cases (split UTF-8,
disconnects) in 5 ms.

**LLM-as-a-judge belongs in nightly evals, not blocking PRs:** using an LLM
to grade another LLM adds latency, cost, and variance. Keep PR gates 100%
deterministic (Recall@5, Pydantic/Zod schema checks, exact tool-call
assertions) and run rubric-based LLM judges on scheduled nightly runs with
fixed seeds.

→ **Glenn — the citation-grounding row is the IndiOSINT rule, generalised:**
"assert cited IDs ⊆ retrieved IDs" is the programmatic version of the
IndiOSINT audit's fabrication findings — a cited allotment number, patent ID,
or BLM DocID that is not in the retrieved context is an invented ID, and the
subset check catches it without an LLM judge. The same row applies to the
Pathfinder GM's cited rules (the hub's `expected_rule` in the benchmark is
already this shape) and to LexiForge's etymology citations. Zero invented IDs
is a deterministic assertion, not a vibe check.

→ **Glenn — the tool-call accuracy row is the MCP lens, test-shaped:**
"did the agent pick the right MCP tool & valid args" with an
InMemoryTransport / stubbed tool runner is the test for the MC-1 schema
hardening work (ToolSpec schemas + validation suite, building on Glenn's
22:44 call). The 11 ToolSpecs + FastPathRouter are the surface; this row is
how you prove a schema change didn't break tool selection — exact tool-call
assertions on recorded fixtures, no live model in the loop.

---

## Pack 8 — Performance, Load & Soak Testing (2 pp.) — NEW

### 8.1 Scripted API load testing with threshold gates (k6)

A route that passes a 1-user unit test can collapse under 20 concurrent
clients due to SQLite locks or event-loop blocking. Run k6 (or Python Locust)
with explicit thresholds so breaching p95 latency or error rates returns a
non-zero exit code.

```javascript
// k6 HTTP load test with explicit p95 latency & error-rate CI thresholds
import http from "k6/http";
import { check } from "k6";

export const options = {
   vus: 20, duration: "30s",
   thresholds: {
     http_req_failed: ["rate<0.01"],        // < 1% errors
     http_req_duration: ["p(95)<150"],      // p95 budget < 150 ms
   },
};
export default function () {
   const res = http.get("http://127.0.0.1:8000/v1/notes?limit=20");
   check(res, { "status 200": (r) => r.status === 200 });
}
```

**Call it by name:** `HTTP Load Gate` (`k6 run --summary-trend-stats=
"p(95),p(99)"`) · `Android Startup` (Jetpack Macrobenchmark,
`StartupMode.COLD`) · `Soak Pattern` (Warmup → 10x loop → assert flat
RSS/orphans)

→ **Glenn — the example port is a placeholder; the Perf notes' warning is
the rule:** this book's k6 hits `127.0.0.1:8000`. The Perf book's k6 example
hits `127.0.0.1:8787` — the vault's production REST port — with the standing
warning to run load tests against a test instance, never production. The two
books do not contradict each other; the QA book's 8000 is generic, the Perf
book's 8787 is the live hazard. Before pointing k6 at any hub or vault route,
check which port is production and bind the test instance to a different one
(the QA notes' smoke test binds 18787 for exactly this reason). Zero k6 hits
in the vault (`tools/`, `tests/`) and zero in the hub — no load gate exists
anywhere today.

→ **Glenn — the p95<150 ms budget is a template number, not a measured
baseline:** the Perf audit's headline is that every earlier perf finding is
unquantified — zero trace slices, no baselines. Do not adopt 150 ms because
the book prints it. Measure the hub's real p95 first (the book's §8.3 matrix
says the same thing: "record your own baseline on target hardware and gate
against regressions from that measured baseline"), then set the threshold.
The same applies to the 20-VU/30 s shape — it is a starter, not a load model
for Glenn's single-user hub.

### 8.2 Automated memory-leak & soak assertions

Memory leaks rarely show up in a single-call unit test. Warm up caches first,
then execute a 10x repeated workload and assert that net heap growth
(`tracemalloc` in Python, `OBJECT_ORPHAN_NODE_COUNT == 0` in Godot,
LeakCanary on Android) stays flat.

```python
import tracemalloc

def test_batch_etl_has_bounded_memory_growth(tmp_path):
     tracemalloc.start()
     run_etl_batch(tmp_path, count=200)   # Warm up caches/imports
     snap1 = tracemalloc.take_snapshot()
     run_etl_batch(tmp_path, count=2000)  # 10x workload should not retain linear heap
     snap2 = tracemalloc.take_snapshot()
     growth_mb = sum(d.size_diff for d in snap2.compare_to(snap1, "lineno")) / (1024 * 1024)
     tracemalloc.stop()
     assert growth_mb < 15.0, f"Suspected memory leak: +{growth_mb:.1f} MiB growth"
```

### 8.3 Cross-platform performance & soak gate matrix

| Platform | Benchmark / soak tool | Key budget to verify |
|---|---|---|
| HTTP APIs | k6 / Locust | p95 latency, 0% 5xx, stable RSS over 5-min soak |
| Android Apps | Macrobenchmark + JankStats | Cold-start TTID, p95 frame time < 16.67 ms, 0 LeakCanary leaks |
| Godot 4 Games | `Performance.get_monitor()` | 0 orphan nodes across 50 scene reloads; stable draw calls |
| C++ / DSP | Google Benchmark / Catch2 | Audio callback time < 50% buffer period; 0 heap allocs |

**Always treat published numbers as budgets to measure on your hardware:**
never treat generic benchmark ranges as facts about your app. Record your own
baseline on target hardware (e.g. mid-range Android phone or local
workstation) and gate against regressions from that measured baseline.

**Call it by name:** `Python Heap Diff`
(`tracemalloc.take_snapshot().compare_to()`)

→ **Glenn — the ETL soak is the LexiForge ETL test, copy-ready:** the
`test_batch_etl_has_bounded_memory_growth` shape (warmup → snapshot → 10x
→ assert flat) drops straight onto `etl/build_lexicon.py` — run the build
twice against a `tmp_path` output and assert the heap doesn't grow linearly.
The ETL already does `DELETE` + `ANALYZE` + `VACUUM` in its finalize; the
soak proves the build itself doesn't retain the lexicon in memory across
batches. Zero `tracemalloc` hits in the hub or the vault today — the soak
pattern is adoption everywhere.

→ **Glenn — the Godot orphan-node row is the vault/TacPlan soak shape:**
`Performance.get_monitor()` + `OBJECT_ORPHAN_NODE_COUNT == 0` across 50
scene reloads is the real Godot 4 API, and it is the soak for the vault's
asset pipeline (pack/unpack cycles that should not leak nodes). The C++
row (audio callback < 50% of the buffer period, 0 heap allocs) is the TCS
shape — and it is the same 50% budget the TCS 10-pack's Pack 6 uses, so the
two books agree on the number. The Android row (Macrobenchmark COLD +
JankStats + LeakCanary) is the LexiForge shape — it pairs with the Graphics
book's Pack 4 (JankStats) and Pack 9 (Macrobenchmark `FrameTimingMetric`).

---

## Pack 9 — Flaky-Test Triage, Coverage Strategy & Quality CI (2 pp.) — NEW

### 9.1 The 5 root causes of flaky tests & permanent cures

| Flake root cause | Classic symptom | Permanent cure |
|---|---|---|
| Shared State | Passes alone, fails in shuffled order | Use `tmp_path`, fresh in-memory DB, `pytest-randomly` |
| Wall Clock / TZ | Fails at midnight, month-end, or DST | Inject fixed Clock / UTC timezone in constructor |
| Fixed TCP Ports | Address already in use in parallel CI | Bind port 0 (OS ephemeral) or use in-memory ASGI |
| Blind `sleep()` | Passes on fast laptop, fails on busy CI | Use virtual time (`advanceTimeBy`) or condition polling |
| Live Network | Fails when external API rate-limits | Block live sockets (`pytest-socket` / MSW error mode) |

**Call it by name:** `Order Shuffle` (`pytest-randomly` — catches state
leaks) · `Block Live Net` (`pytest-socket` / MSW `onUnhandledRequest`) ·
`Branch Metric` (`--cov-branch` — smarter than line %) · `Supply Chain`
(40-char SHA-pinned CI Actions)

→ **Glenn — Pathfinder PR-B is NOT a flake, and this table is how you
know:** PR-B #71 is open and RED with a *deterministic* Spoke-Unit-Tests
failure on two heads. Every row in this table is a non-determinism cause
(shared state, wall clock, fixed ports, blind sleep, live network). A failure
that reproduces on every run on two different heads matches none of them — it
is a real bug, not a flake, and the flake cures (shuffle, fixed clock, port 0)
do not apply. Do not quarantine PR-B as "flaky" and do not re-run it hoping
for green; the fix is a bug hunt in the spoke unit tests (job logs are 403
unauthenticated from this VM — a signed-in browser read is the next step).
The book's quarantine SLA (§9.3) says fix flakes within 24 hours or
quarantine with a tracked issue — PR-B has been red since 4 Dec 21:07, now
past that window, which is another reason to treat it as a tracked bug with
an issue, not a flake to re-run.

→ **Glenn — the "Shared State" row is the LexiForge test-tree gap in one
line:** passes alone, fails in shuffled order. LexiForge has no
`pytest-randomly` equivalent on the JVM side and no shuffled-order run
configured — the 239 `@Test`s have never been proven order-independent. The
Kotlin equivalent of `pytest-randomly` is not a plugin but the discipline in
Pack 2 §2.4 (fresh `tmp_path`/`inMemoryDB`/port 0 per test) — and the
`--randomly-seed=last` flag in the Pack 9 §2 template only works if the
`pytest-randomly` plugin is installed (it is not stdlib pytest — see Flags).

### 9.2 Honest, SHA-pinned GitHub Actions quality gate

Never mask broken tests with `continue-on-error: true` or `|| true`. Run
tests in randomized order (`pytest-randomly`), measure branch coverage
(`--cov-branch`) on critical logic rather than chasing 100% on boilerplate,
and pin every GitHub Action by immutable 40-char commit SHA.

```yaml
name: quality-gate-ci
on: [push, pull_request]
permissions:
  contents: read
jobs:
  test-matrix:
    runs-on: ubuntu-latest
    steps:
       - uses: actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683 # v4.2.2 (SHA-pinned)
       - name: Run randomized-order unit + integration suite (fail fast, no || true!)
         run: uv run pytest -q --randomly-seed=last --cov=app --cov-branch --cov-fail-under=80
       - name: Upload JUnit XML + coverage report
         if: always()
         uses: actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02 # v4.6.2 (SHA-pinned)
         with: { name: test-reports, path: reports/ }
```

**Quarantine policy (zero broken windows):** a flaky test that devs
habitually click "Re-run" on destroys trust in the entire suite. Fix flakes
within 24 hours or quarantine with a tracked issue — never let red builds
become normal.

**Test-data builders over giant fixtures:** replace brittle 200-line shared
JSON fixtures with small factory functions (`make_user(role="admin")`) that
set sensible defaults and highlight only the field each test cares about.

→ **Glenn — both SHA pins in this template are VERIFIED real (5 Dec):**
`actions/checkout@11bd7190…` is v4.2.2 (confirmed by the Python API notes
and by web search) and `actions/upload-artifact@ea165f8d…` is v4.6.2
(19 Mar 2025, confirmed by web search across multiple independent sources).
This is the first CI template in any handbook that is SHA-pinned as printed —
copy THIS template, not the Pack 3 §4 starter (tag-pinned `@v4`). Two
caveats: (1) v4.6.2 predates the Dec 2025 punycode fix (v7 exists) — the pin
is correct-per-book, not newest; re-resolve before adopting. (2) The template
assumes `uv` (`uv run pytest`) — the hub has no `uv.lock` (pip +
`requirements.txt`), so the command does not run there as written; the
Python API notes' D10 (pip → uv migration) is the precondition. Same for the
vault's CI (also `requirements.txt`). And the template has no `paths:` filter
and no `concurrency: cancel-in-progress` — the same two gaps as the Gradle
book's Pack 9 workflow.

→ **Glenn — the `if: always()` on the upload step is the honest version of
the 4-pack's `if: failure()`:** artifacts upload even when the suite passes,
so a passing run still preserves its JUnit XML and coverage report. That is
the artifact discipline the reconciliation loops need — a green PR head with
no preserved report is unverifiable after the fact. Prefer `always()` for
report uploads, `failure()` for failure-only traces/screenshots.

→ **v1.1 (C4/C5): the two callouts that sat under this template in v1 are
gone.** "Quarantine Policy (Zero Broken Windows)" and "Test-Data Builders
Over Giant Fixtures" were replaced on Pack 9 p.1 by the QA-M14/QA-M15
callouts and appear nowhere else in v1.1. The YAML template itself is
byte-identical. Consequences: the book no longer states the 24-hour
quarantine SLA anywhere (the word "quarantine" survives only in Pack 3
§3.2's flaky-test rule, with no number attached), and the
`make_user(role="admin")` factory-function pattern for fixtures is no longer
named anywhere in the book. Both are losses, not fixes — see Flags and
D13/D14.

### 9.3 Coverage target sanity check (75–85% meaningful vs. 100% vanity)

Aim for high branch coverage on domain rules, parsers, security guards, and
state transitions. Forcing 100% coverage on trivial getters or DI wiring
pushes developers into writing mock-echo tautologies that slow refactors
without catching bugs.

→ **Glenn — this is the ratchet rule the 4-pack's `--cov-fail-under=80`
needed:** 80% line coverage as a day-one gate fails most suites (no repo
enforces it today); 75–85% *branch* coverage on domain rules, measured first
and ratcheted per PR, is the adoptable version. The branch metric matters
because of QA-M2: a DAO method with 100% line coverage from a mock
call-count test has 0% branch coverage of its real SQL — `--cov-branch` on
real-DAO tests is what closes the gap, not a higher line number. Measure
current branch coverage per repo first, set the floor at the current number,
raise it per PR.

→ **v1.1 (C7/C8): §9.3 is unchanged** — the 75–85% meaningful-branch nuance
survives, and `--cov-fail-under=80` is still printed as a hard gate in the
Pack 9 §2 template above it and in Pack 3 §3.3/§3.4. The ratchet rule stands
exactly as written.

---

## Pack 10 — QA Strategy Gallery & Master Index (capstone, 3 pp.) — REVISED

### 10.1 Four-pillar testing & QA architecture

- **A. Fast Deterministic Core (runs in <5s):** Fakes > Mocks + Property
  Tests + Virtual Time + Mutation Audit. Use Packs 1 (Pyramid/Doubles) + 4
  (PBT/Mutation) + 6 (Async).
- **B. Real Boundaries & Visual QA:** In-Memory Room/SQLite + TestClient/MSW
  + Paparazzi/Playwright. Use Packs 2 (Integration/DB) + 5
  (Screenshots/Goldens).
- **C. AI / RAG & Performance Budgets:** Golden Recall@5 + MCP InMemory +
  k6 p95 + tracemalloc Leak Gate. Use Packs 7 (AI/RAG Eval) + 8 (Load/Soak/
  Benchmarks).
- **D. Zero-Flake Device & SHA-Pinned CI:** ADB Cold-Start Smoke + Shuffled
  Order + Branch Cov + SHA CI. Use Packs 3 (E2E/Device) + 9 (Flake Triage &
  Quality CI).

### 10.2 Complete 10-pack masterbook index (21 pages total)

| Pack | Title | Core QA topics | Pages |
|---|---|---|---|
| Pack 10 | QA Strategy Gallery & Master Index | 4 QA pillars, 20-row superset decoder, audit prompts | 3 pp |
| Pack 1 | Test Pyramid, Unit Tests & Doubles | Fakes vs mocks, Clock/Random DI, runTest, parametrize | 2 pp |
| Pack 2 | Integration, Contract, DB & Flows | tmp_path, Room in-memory, MigrationTestHelper, Turbine | 2 pp |
| Pack 3 | E2E, Device Smoke & CI Gates | testTag/waitUntil, honest CI, ADB release cold-start smoke | 2 pp |
| Pack 4 | Property, Fuzzing & Mutation QA | Hypothesis, Kotest PBT, shrinking, mutmut/PITest, libFuzzer | 2 pp |
| Pack 5 | Visual, Snapshot & Golden QA | Paparazzi/Roborazzi, Playwright diffs, Flutter goldens | 2 pp |
| Pack 6 | Async, Concurrency & Race QA | asyncio.Barrier, virtual time, TSan/ASan, StrictMode | 2 pp |
| Pack 7 | AI, RAG & Agent Evaluation | Golden JSONL, Recall@5/MRR, schema checks, replay fixtures | 2 pp |
| Pack 8 | Load, Benchmarks & Leak Soaks | k6 p95 thresholds, tracemalloc, Macrobenchmark, orphans | 2 pp |
| Pack 9 | Flake Triage, Coverage & CI | 5 flake cures, pytest-randomly, branch cov, SHA-pinned CI | 2 pp |

### 10.3 "What Do I Call That?" audit test-gap & CI flakiness superset decoder (20 rows)

Rows 1–13 are the 4-pack decoder, preserved verbatim. Rows 14–20 are new in
the 10-pack. **This decoder is a strict superset — no rows dropped, no rows
generalised away** (unlike the Graphics book's decoder regression, where 7
rows were dropped). When an audit flags a test gap, match the symptom to the
row before writing the fix — the fix pattern is already named.

| Audit test-gap / CI flakiness symptom | Exact pattern / fix | Pack |
|---|---|---|
| Unit tests break on every internal refactor | Replace brittle `verify{}` mocks with a working Fake | 1 |
| Audit flags "tautological test" (tests the mock) | Assert real observable state & outputs, never mock echoes | 1 |
| Tests pass locally but fail at midnight / in CI | Inject Clock & fixed `Random(seed)` via constructor | 1 |
| Coroutine / debounce test takes seconds or flakes | Use `runTest` + `StandardTestDispatcher` + `advanceTimeBy` | 1 |
| Edge-case crashes (`""`, `0`, `../`, Unicode) slip past | Add a `@pytest.mark.parametrize` boundary matrix | 1 |
| Tests pass in order A→B but fail in shuffled order | Use isolated `tmp_path`, `inMemoryDB` & ephemeral port 0 | 2 |
| SQL queries pass mocked tests but crash on device | Test real DAOs with `Room.inMemoryDatabaseBuilder` | 2 |
| App crashes for existing users after DB upgrade | Export Room schemas & run `MigrationTestHelper` | 2 |
| StateFlow test hangs or misses Loading state | Use Cash App Turbine + `cancelAndIgnoreRemainingEvents` | 2 |
| HTTP 422/503 or auth header regression undetected | Add FastAPI TestClient & OkHttp MockWebServer tests | 2 |
| UI test breaks whenever button text or layout shifts | Query by `Modifier.testTag` / `getByTestId` + `waitUntil` | 3 |
| CI shows green checkmark even when tests failed | Remove `continue-on-error: true` / `\|\| true`; require check | 3 |
| Release APK crashes on cold start despite green JVM | Add ADB release install + `am start -W` + logcat check | 3 |
| High line coverage but real logic bugs slip through | Run mutation testing (mutmut / PITest) + property tests | 4 |
| UI clips in dark mode or large font undetected | Add JVM Paparazzi / Playwright `toHaveScreenshot` diffs | 5 |
| Single-slot guard or mutex fails under real load | Force simultaneous entry with `asyncio.Barrier` / TSan | 6 |
| RAG search quality silently degrades after ETL edit | Gate PRs on golden JSONL Recall@5 + negative queries | 7 |
| API slows down or leaks RAM after hours of use | Add k6 p95 threshold gate + tracemalloc 10x soak | 8 |
| Tests hit live internet & flake on rate limits | Enforce pytest-socket / MSW `onUnhandledRequest: error` | 9 |
| Hidden test-order coupling or mutable CI actions | Enable pytest-randomly + 40-char SHA-pinned CI Actions | 9 |

→ **Glenn — the decoder is the triage sheet for the Dec 4–5 audit findings:**
row 7 is Tagger D3/D4/D6 (mocked DAO hides the real-store bug); row 8 is
LexiForge K6 (Studio Room v1, no migration infra) and IndiOSINT's migration
gaps; row 9 is LexiForge K7 (dead `invalidate()`) and QA-M1 (zero Turbine);
row 10 is IndiOSINT KYC/death; row 12 is the honest-CI rule the loops already
follow; row 13 is every Moto G smoke check. The new rows map just as
directly: row 14 is QA-M2 (mock call-count tests surviving a mutation);
row 16 is Tagger M1 / LexiForge M4 (the single-slot guard race); row 17 is
the hub's missing golden Recall@5 gate; row 18 is the Perf audit's
unquantified load/leak findings; row 19 is the hub's live-Ollama test
dependency; row 20 is the Recovery cancel cascade (misread as flakiness) and
the unshuffled LexiForge suite.

### 10.4 Copy-ready AI coding-agent prompt templates (NEW in the 10-pack)

**TEMPLATE 1 — HOSTILE READ-ONLY TEST SUITE & CI GATE AUDIT (Packs 1–9)**
> "Audit this repo's test suite against Packs 1–9: flag tautological mock-echo
> tests, blind sleep() calls, hardcoded wall-clock/port dependencies, missing
> Room/SQLite migration tests, continue-on-error: true or || true CI masks,
> and mutable GitHub Actions tags. Propose concrete Fake replacements,
> Hypothesis/Kotest property invariants, and a SHA-pinned CI quality gate."

**TEMPLATE 2 — DETERMINISTIC AI/RAG EVAL + CONCURRENCY + LEAK SOAK HARNESS
(Packs 6–8)**
> "Add a deterministic AI & performance QA harness to this project: (1) a
> golden JSONL Recall@5 retrieval gate with 20% negative/empty cases, (2)
> recorded NDJSON replay fixtures via MockTransport/MSW, (3) an
> asyncio.Barrier concurrency race test, and (4) a tracemalloc 10x soak test
> asserting bounded heap growth."

→ **Glenn — Template 1 is the prompt for the next LexiForge QA re-audit:**
it names every QA-M finding in one paragraph (tautological mocks = QA-M2,
missing migration tests = QA-M3, CI masks = QA-M12's missing required
checks, mutable tags = the Pack 3 starter's `@v4`). Template 2 is the prompt
for the hub's Pack 7 + Pack 6 + Pack 8 harness in one shot — golden Recall@5
gate, replay fixtures, barrier race test, tracemalloc soak. Use Template 2
for the hub; use Template 1 for LexiForge.

### 10.5 Top 8 Golden Rules — Testing & QA Master (RETAINED from the 4-pack — NOT reprinted in the 10-pack)

1. **Fakes Over Mocks:** use working in-memory fakes so refactors don't shatter
   suites.
2. **Zero Thread.sleep():** always use virtual clocks (`runTest`) or `waitUntil`
   polling.
3. **Own Your State:** every test gets fresh `tmp_path`, `inMemoryDB` & port 0.
4. **Test Real Boundaries:** never mock SQL queries, Room migrations, or JSON
   parsers.
5. **Boundary Matrix First:** always test `""`, `null`, `0`, `-1`, Unicode &
   `../` paths.
6. **Stable UI Hooks:** use `testTag` / `getByTestId` — never fragile CSS or
   copy text.
7. **Honest CI Gates:** ban `continue-on-error: true` and upload artifacts on
   `failure()`.
8. **Smoke Real Hardware:** verify signed release APKs on device via ADB before
   tagging.

### 10.6 Copy-ready prompt templates A–C (RETAINED from the 4-pack — NOT reprinted in the 10-pack)

**TEMPLATE A — CLOSE UNIT TEST GAPS WITHOUT BRITTLE MOCKS (Pack 1)**
> "Audit this module for missing edge-case coverage. Write deterministic AAA
> unit tests using an in-memory Fake repository and injected
> Clock/StandardTestDispatcher (zero Thread.sleep or tautological mocks). Include
> a parametrized boundary matrix covering empty strings, nulls, zero/negative
> numbers, max lengths, and path traversal inputs."

**TEMPLATE B — HERMETIC DB, API CONTRACT & FLOW SUITE (Pack 2)**
> "Add hermetic integration tests with zero internet access: use FastAPI
> TestClient with a tmp_path SQLite override for 201/422/500 contracts, OkHttp
> MockWebServer on port 0 to verify Authorization headers and 503 retries, and
> Cash App Turbine to assert exact Idle -> Loading -> Success StateFlow
> transitions."

**TEMPLATE C — HONEST GITHUB ACTIONS CI GATE & ADB SMOKE CHECK (Pack 3)**
> "Create a GitHub Actions PR gate (.github/workflows/ci.yml) with concurrency
> cancellation, pytest --cov-fail-under=80, and ./gradlew testDebugUnitTest
> lintVitalRelease. Never use continue-on-error: true, upload JUnit XML/reports
> on if: failure(), and add a release ADB smoke script that fails if logcat
> records any FATAL EXCEPTION."

→ **Glenn — Template A is the prompt for the Tagger D3/D4/D6 fixes and the
LexiForge M16 test:** Fake repo + boundary matrix, no mocks. Template B is the
prompt for the IndiOSINT KYC/death contract tests and the Pathfinder hub
contract suite. Template C is the prompt for the K2 `lintVitalRelease` gate —
but it writes a workflow file (blocked from this VM) and sets an 80% coverage
floor no repo meets yet (see Flags). Use A and B freely; use C as a draft for
Glenn to apply, with the floor ratcheted, not imposed. **New in the 10-pack:**
Template C's pinning is now superseded by Pack 9 §2's SHA-pinned template —
if C is ever applied, swap in the Pack 9 pins.

---

## Flags / corrections / things the handbook does NOT cover

- **INTERNAL CONTRADICTION — Pack 3 §4 vs Pack 9 §2 on action pinning,
  resolved in favor of Pack 9.** The 4-pack's Pack 3 §4 starter pins actions
  by tag (`@v4`), contradicting the Git/CI-CD notes' Pack 3 rule (full
  40-char SHA pins). The 10-pack's Pack 9 §2 template IS SHA-pinned — and
  both pins are VERIFIED real (5 Dec, web search): `actions/checkout@
  11bd71901bbe5b1630ceea73d27597364c9af683` = v4.2.2 and `actions/upload-
  artifact@ea165f8d65b6e75b540449e92b4886f43607fa02` = v4.6.2 (19 Mar 2025).
  This is the first CI template in any handbook that is SHA-pinned as
  printed. Copy Pack 9's template, not Pack 3's starter, for pinning. Caveat:
  v4.6.2 predates the Dec 2025 punycode fix (v7 exists) — the pin is
  correct-per-book, not newest; re-resolve before adopting. **v1.1 did NOT
  fix this (C6): the Pack 3 §4 starter still pins `@v4` in v1.1,
  byte-identical. v1.2 did NOT fix this either — still `@v4`,
  byte-identical, two patch revisions running.**
- **Template C, the Pack 3 §4 starter, and the Pack 9 §2 template all write
  `.github/workflows/*.yml`** — blocked from this VM (token scope).
  Draft-from-here / Glenn-applies-it.
- **`--cov-fail-under=80` is aspirational, not a drop-in.** No repo currently
  enforces 80%. Pack 9 §9.3 adds the nuance the 4-pack lacked: aim for
  75–85% *meaningful branch* coverage on domain rules, not 100% on
  boilerplate. Adopt it as a ratchet (measure first, set the floor at current
  coverage, raise it per PR), not as a day-one gate that fails everything.
  **v1.1 unchanged (C7): the 80 gate is still printed in Pack 3 §3.3,
  Pack 3 §4, and Pack 9 §2. v1.2 unchanged: the 80 gate is still printed
  in all three places.**
- **Pack 9 §2 assumes `uv` (`uv run pytest`).** The hub has no `uv.lock`
  (pip + `requirements.txt`); the vault's CI also uses `requirements.txt`.
  The Python API notes' D10 (pip → uv migration) is the precondition. The
  template also has no `paths:` filter and no `concurrency:
  cancel-in-progress` — the same two gaps as the Gradle book's Pack 9
  workflow.
- **`pytest --randomly` (Pack 2 §2.4 isolation rule, Pack 9 §9.1–9.2)
  requires the `pytest-randomly` plugin** — it is not stdlib pytest. Verify
  the plugin is installed before citing shuffled-order passing as evidence.
  Zero hits for it in the Tagger and the hub (verified 5 Dec). There is no
  JVM equivalent plugin named in the book; on the Kotlin side the
  shuffled-order discipline is Pack 2 §2.4 (fresh state per test), not a
  flag.
- **The ADB smoke script's `sleep 3` is shell sleep, not test sleep** — it does
  not violate Golden Rule 2, but it is a fixed wait that will flake on a slow
  cold start. `waitUntil` on logcat output would be the honest version.
- **`com.app/.MainActivity` is a placeholder.** Replace with the real package +
  activity per app before running the smoke script anywhere. Substitute
  Glenn's serial for `$SERIAL` (the Audio and Sensors books hardcode
  `ZT4222BMWN`).
- **Pack 3 §4's starter is INSUFFICIENT for LexiForge QA-M11 as the audit
  framed it:** it runs `lintVitalRelease` but not `assembleRelease`, and the
  audit's correction is that `lintVitalRelease` does NOT run R8. Add the
  assemble step when building the QA-M11 gate.
- **Pack 5 pins no Paparazzi version.** Use 1.3.5 per the Graphics notes
  (stable, Oct 2026); 1.4.0 adds Compose Multiplatform.
- **Pack 8's k6 example port (8000) is a placeholder.** The Perf notes'
  warning stands: their k6 example hits 8787, the vault's production REST
  port — run load tests against a test instance, never production. The QA
  book's 8000 does not correct the Perf book's 8787; it is a different,
  generic example.
- **Pack 8's p95<150 ms budget is a template number, not a measured
  baseline.** The Perf audit's headline is that every earlier perf finding is
  unquantified. Measure first, then set the threshold.
- **Rotation / config-change — FIXED in v1.1 (C1), was a remaining gap in
  v1.** The v1 book had no rotation test pattern anywhere. v1.1 adds the
  QA-M14 callout on Pack 9 p.1 (`ActivityScenario.recreate()` +
  `StateRestorationTester`, `SavedStateHandle` / `rememberSaveable`, zero
  duplicate collectors). Caveats: it is a callout, not a section or a test
  body; it sits on Pack 9 rather than Pack 3; the decoder has no new row
  for it. LexiForge QA-M14 is still open in code (zero hits at main
  20a91db). The Sensors book's Pack 9 remains the closest device-QA shape
  for the run itself.
- **Device-result recording format — FIXED in v1.1 (C2), was a process gap
  in v1.** v1.1 adds the QA-M15 callout on Pack 9 p.1: a versioned
  table/JSON with `device_model`, `android_api`, `git_sha`,
  `cold_start_ms`, `peak_rss_mb`, and pass/fail evidence. Caveats: no
  storage location, no example JSON, no timestamp and no test/suite name in
  the field list (see D11). LexiForge QA-M15 is still open — no
  device-results log exists at main 20a91db. **v1.2 AMENDMENT (C2 FIXED):**
  the revised callout specifies storage (`docs/qa/device_results.json`)
  and adds `timestamp_utc` and `suite_name`; the field list is now printed
  as a JSON object and "pass/fail evidence" becomes a `"status"` field.
  Remaining caveats: single accumulating file vs D11's one-file-per-run
  (see D15), `status` enum unstated, no cadence beyond "every hardware
  smoke run", still no decoder row.
- **v1.1 REGRESSION — the 24-hour quarantine SLA is gone from the book
  (C4).** v1's Pack 9 p.1 callout ("Fix flakes within 24 hours or
  quarantine with a tracked issue") was replaced by the QA-M14/QA-M15
  callouts. "Quarantine" survives only in Pack 3 §3.2's flaky-test rule,
  with no number. Keep 24 hours as a standing workspace rule (D13) — the
  book's silence does not repeal it — but do not cite the book for the
  number anymore. **v1.2 PARTIAL RESTORATION (C4):** the standalone
  "Quarantine Policy (Zero Broken Windows)" callout is NOT restored, but
  the 24h number is back in the book as the last line of the revised
  QA-M15 callout ("Fix or quarantine flakes within 24 h") — for flakes
  only, not as a red-build policy. D13 still stands as the authority; the
  book now corroborates the 24h number for flakes (see D16).
- **v1.1 REGRESSION — test-data builders are gone from the book (C5).**
  v1's `make_user(role="admin")` factory-function callout was replaced by
  the QA-M14/QA-M15 callouts; no fixture-factory pattern is named anywhere
  in v1.1. The pattern is sound and already in use (Tagger golden fixtures,
  hub factories); carry it as standing practice (D14). **v1.2: still
  dropped — zero hits in the v1.2 extraction. Regression stands.**
- **v1.1 version marker is metadata-only.** "v1.1" / "Patched" appear in
  the PDF Title, nowhere in the body. A printed copy is indistinguishable
  from v1. Placement must retitle the PRs "… (v1.1 Patched)". **v1.2
  same:** "v1.2" / "Patched" appear in the Title only, nowhere in the
  body; placement must retitle the PRs "… (v1.2 Patched)". Note the v1.2
  title overstates the patch (C10): "Full QA-M14/QA-M15" with only M15
  changed.
- **The Pack 10 decoder has no QA-M14/QA-M15 rows.** The decoder is still
  20 rows, byte-identical to v1. The two new patterns are findable only via
  the Pack 9 p.1 callouts, not via the triage sheet — an audit matching a
  rotation or device-result symptom to a decoder row will not find them
  there. **Still true in v1.2 — no rows added.**
- **No C++ test content beyond gate-table rows.** ASan/UBSan/TSan are named
  for TCS, but there is no JUCE audio-thread test pattern, no `ctest` shape,
  no approval-test pattern for rendered audio. The TCS audio-thread
  allocation bug (A-M2) is not catchable by ASan OR TSan — do not let a
  sanitizer-green run claim it. The only detection method is the TCS 10-pack's
  Pack 6 §6.4 (dummy-buffer drive test counting allocations).
- **Almost no Flutter/Dart test content.** The handbook is Kotlin + Python +
  Compose + Playwright. The one Flutter row is Pack 5 §5.2
  (`matchesGoldenFile`, Linux-only font trap). Flutter widget tests
  (`flutter test`, `find.byKey`, `pumpAndSettle`, `traceAction`) live in the
  Dart/Flutter notes — map Pack 3's `testTag` / `waitUntil` to Flutter `Key` /
  `pumpAndSettle` when applying this set to the Tagger or Recovery-for-All.
- **No device-farm or emulator content.** The ADB smoke gate assumes one
  attached device (`$SERIAL`). The Moto G is the device; there is no matrix,
  no Firebase Test Lab, no emulator shape in this handbook.
- **Tagger Python suite count discrepancy (flagged, not resolved):** the
  4-pack notes said 86/86; the current audit-2 state says 64/64; a grep on
  5 Dec counted 116 `def test_` definitions across the 12 files in
  `test/python/`. No pytest config file exists at the repo root, and system
  `python3` on this VM has no `pytest` module, so the suite was not re-run
  here. Do not cite any of the three numbers as current truth until the suite
  is run in its venv and the collected-item count is read off the run.
- **CORRECTION — IndiOSINT leak-scan gate: the Dec 4 audit claim is stale.**
  The audit said the leak-scan gate "runs nowhere but a local hook." Verified
  5 Dec against current main: `.github/workflows/android.yml` lines 38–49 now
  contain a "Tracked corpus/key index and committed-diff leak gates" step
  running `python tools/leak_scan.py --base "$base" --no-untracked`, and
  `.githooks/pre-commit` runs `tools/leak_scan.py --staged`. The CI leg
  postdates the audit finding (recursive reconciliation). Do not re-file the
  "gate runs nowhere" finding without re-verifying — check whether the step is
  actually a required check and whether it runs on PRs, not just on main.
- **Verification note — the hub's "hypothesis" hits are false positives:**
  the two `hypothesis` hits in the hub are "LocalAgreement-2 hypothesis
  stabiliser" (`voice.py:126`, a speech-recognition term), not the Hypothesis
  PBT library. Zero PBT/mutation tooling in the hub, the Tagger, or LexiForge
  (verified 5 Dec: zero Hypothesis/mutmut/pytest-randomly in Tagger + hub;
  zero Kotest/checkAll/Arb./PITest in LexiForge).
- **No contradictions with the Git/CI-CD notes** on the honest-gate rules
  (both ban `continue-on-error`, both demand failure artifacts, both demand
  `concurrency` cancellation) or with the Kotlin notes on the pyramid (both put
  the weight at the bottom). The only tension was the action-pinning one
  (tag vs. SHA) — resolved WITHIN this book by Pack 9's SHA-pinned template.
- **Decoder is a strict superset (20 rows, all 13 original rows preserved +
  7 new).** Unlike the Graphics book's decoder regression (7 rows dropped),
  nothing was lost here. The 4-pack's Top 8 Golden Rules and Templates A–C
  were not reprinted in the 10-pack but are retained above (§10.5/§10.6) —
  the same retention pattern as the Dart book's gallery.

## Where this applies most (for placement + audit restarts)

This set applies to **every repo** — it is the testing master. Priority order is
by where testing is most load-bearing right now:

1. **Sovereign-LexiForge — first.** QA audit #5 (main 269d193): NOT
   RECONCILED — QA-M1 zero Turbine / zero Flow-transition tests (Pack 2 §2.4
   + Pack 6 §2 are the fix shape; re-verified 5 Dec: zero Turbine hits,
   `androidTest/` absent, `@Test` count 239, 2 CI jobs); QA-M2 all 19
   StudioDao methods zero real-SQL coverage (Pack 2 §2.2 — real in-memory
   DAO tests); QA-M3 no migration infra test-side (Pack 2 §2.2 —
   `exportSchema=false`, no `schemas/`, no MigrationTestHelper); QA-M11 no
   release-variant gate (Pack 3 §3.4 — needs `lintVitalRelease` AND
   `assembleRelease`; the book's starter alone is insufficient); QA-M12 main
   not branch-protected (Pack 3 §3.1 — the precondition for required
   checks); QA-M13/M14/M16/M17 no ADB smoke gate, no device E2E leg,
   rotation zero coverage, no pre-tag device-smoke step (Pack 3 §3.2 +
   Pack 5 §5.1; **v1.1: rotation now has a book shape — Pack 9 p.1 QA-M14
   callout, `ActivityScenario.recreate()` + `StateRestorationTester`; still
   zero hits in code at 20a91db — D12**); QA-M15 no recorded device result
   for 24 of 31 merged PRs (**v1.1: the book now gives the format — Pack 9
   p.1 QA-M15 callout, 6-field versioned table/JSON; storage location still
   undecided — D11**).
   K2 (CI never builds a minified release → Pack 3 gate); K4/K5/K7
   (StateFlow gaps → Pack 2 Turbine); M16 (soundItOut JVM test → Pack 1
   Fake + observable outputs); M4 (cancellation → Pack 1 §1.4 + Pack 6 §1
   barrier race test). JVM unit tests live under `android/app/src/test/`
   (239 `@Test`, 50 pytest passed on main at last check).
2. **Sovereign Tagger — second.** Python suite 64/64 in the current
   audit-2 state (see the count discrepancy flag — 86/86 in the 4-pack
   notes, 116 `def test_` counted by grep); the Dart suite is unverified
   from this VM (device-side); audit-2 fix loop running; D3/D4/D6 are Pack 2's
   "never mock SQL" rule verbatim; M1 (heavy-op guard) is Pack 6 §1's
   barrier race test + the Dart book's Pack 8 guard; M2 Flat Curve is Pack 1's
   "assert observable outputs"; B1 (Whisper) has no pack here — the Audio
   book's Pack 7 is its source, this book's Pack 7 is its eval harness;
   B2 (EXIF grid) is Pack 5's golden-file row adjacent (rotation fix itself
   is the Sensors book's Pack 5). M7 (no CI for non-main-base PRs) is Pack 9
   §9.2's gate shape.
3. **Vision Engine — third.** Python F2 (test pins the dangling-symlink bug
   — regression-test-first, fix still missing; the fix shape is the Dart
   book's Pack 7 atomic rename, the test shape is this book's Pack 5 golden
   files); Flutter B1–B4 are Pack 3 `testTag`/`waitUntil` gaps; G2 is down
   to the one remaining item, the real-shot read-only smoke on Glenn's side
   (Pack 3 §3.2 ADB leg + Sensors Pack 9); `ThumbsDeviceTest.kt` /
   `ExifReader.kt` are Pack 2 real-boundary tests.
4. **Pathfinder God — fourth.** Hub suite (`hub/tests/`: `test_api.py`,
   `test_agent.py`, `conftest.py`) not run on the latest head
   (execution-risk hold); PR-B #71 OPEN and RED — deterministic
   Spoke-Unit-Tests failure on two heads, which Pack 9 §9.1 classifies as a
   real bug, NOT a flake (do not quarantine it as flaky; past the book's 24h
   quarantine SLA — it needs a tracked issue and a bug hunt, with job logs
   read via a signed-in browser); PR #69 does NOT widen chain-eval despite
   its title (D-F12 NOT fixed by #69). Pack 7 is the build spec for the
   hub's missing golden Recall@5 CI gate (metric exists in
   `benchmark.py:209`, no golden JSONL, no CI gate); Pack 6 §6.3's WAL soak
   is the test for the hub's SQLite queue claim; Pack 8 is the load/soak
   shape the Perf audit says is unquantified.
5. **Toxic Creationz Studio — fifth.** C++ ASan/UBSan/TSan gate rows (A-M1
   use-after-free is ASan-catchable; A-M2 audio-thread allocation is not —
   neither sanitizer catches it); no ASan CI job exists (option at
   `CMakeLists.txt:14`, `tcs_core_isolation` at `:121`, zero workflow hits
   — verified 5 Dec); Windows builds; v2.3.0 release shape matches Pack 3's
   release-gate cadence (device QA before every tag); Pack 8 §8.3's C++ row
   (callback < 50% buffer period, 0 heap allocs) is the TCS perf budget.
6. **IndiOSINT — sixth.** Leak-scan gate (see Flags — the audit claim looks
   stale; re-verify); KYC/death gaps are Pack 2 contract tests (201/422);
   2,038 tests, 0 failures, 1 skipped at 8263d50. The recursive
   reconciliation is the live consumer of Pack 3's honest-gate rules and
   Pack 9's SHA-pinned CI. Pack 7 §7.2's citation-grounding row (cited IDs ⊆
   retrieved IDs) is the programmatic version of the fabrication findings.
7. **godot4-asset-vault — seventh.** 227 tests OK, verifier PASS, MCP
   self-test PASSED; reconciliation COMPLETE. Pack 4's round-trip invariant
   is the pack/unpack test shape; Pack 7's tool-call accuracy row is the
   MCP eval shape for the 20-tool server; Pack 8's Godot orphan-node row is
   the soak shape. Zero k6/tracemalloc hits in `tools/` + `tests/` (verified
   5 Dec) — no load/leak gate exists.
8. **Recovery-for-All — eighth.** Flutter Quality Gates workflow is the live
   Pack 3 gate; the main-CI cancel cascade is `concurrency:
   cancel-in-progress` doing exactly what the starter prescribes — Glenn's
   call (4 Dec 19:56 CT) stands: keep merging on PR-head green, main CI
   informational only. Pack 5 §5.1's Playwright visual diff is the web-shell
   test shape; Pack 9 §9.1's flake table is how you tell the cascade
   (cancellation, deterministic) apart from flakiness.
9. **Sovereign Atlas Engine — ninth.** No side chat. Pack 3 §3.2's ADB
   smoke gate is the shape for the audit's G5 device verdict; Pack 5's
   Paparazzi is adjacent for map-rendering screenshots but limited (MapLibre
   rendering is not a Compose snapshot). The Atlas audit's blockers (B2 pack
   directory, C1 terrain source, D1 target SDK) are not test gaps — this book
   does not cover them.

---

## Prior placements (v1, set #35) — for the v1.1 in-place update

v1 placed as **8 draft PRs, all blob-verified** (QA PDF 1,597,983 B):

| Repo | PR | Note |
|---|---|---|
| Sovereign Tagger | #117 | Updated from the 4-pack PR, head 5778ee5 |
| Sovereign-LexiForge | #42 | New draft PR |
| Vision Engine | #35 | New draft PR |
| Pathfinder God | #81 | New draft PR |
| Toxic Creationz Studio | #38 | New draft PR |
| IndiOSINT | #51 | New draft PR |
| godot4-asset-vault | #53 | New draft PR |
| Recovery-for-All | #102 | New draft PR |

Audit lens re-pointed in every placed chat. Short load only: TacPlanShooter
(QA). **Atlas did NOT receive the QA book** (Atlas got Git PR #20 only).
Main heads during the v1 run: Tagger de0942a, Vision 4d08677, Recovery
c867cac, Atlas ec1b005, LexiForge 269d193, Pathfinder 804b345, IndiOSINT
2575092, TCS 3ceeff4, vault aacdbe0.

**v1.1 update (placement step):** swap the PDF in place on all 8 branches,
append a "v1.1 (5 Dec 2026) — Patched (QA-M14 & QA-M15)" README section,
retitle each PR "… (v1.1 Patched)". No new PRs. Then run the **delta track**
(see the v1.1 changelog), not a full re-audit — one content change site, the
rest of the book byte-identical, v1 findings stand as filed.

**v1.2 update (placement step):** swap the PDF in place on all 8 branches,
append a "v1.2 (6 Dec 2026) — Patched (Full QA-M14/QA-M15)" README section,
retitle each PR "… (v1.2 Patched)". No new PRs. Then run the **delta track**
(see the v1.1 → v1.2 changelog), not a full re-audit — one content change
site (the QA-M15 callout), the rest of the book byte-identical, v1/v1.1
findings stand as filed. Use the proven no-fetch method: never run `git
fetch`; work on the already-checked-out branch or plain local checkouts
only. Pathfinder's QA #81 is still unplaced for Wave 4 (three flag trips —
needs Glenn's laptop/browser or a different route); the v1.2 update on #81
waits on that, it does not go around it.

---

## Decisions (v1.1)

The v1 notes carried no numbered decision list (decisions lived in the
→ Glenn lines); D11–D14 below are the first numbered decisions recorded for
this set, continuing the batch numbering.

- **D11 — Adopt the QA-M15 device-result format, and decide where it
  lives.** Adopt the six fields as printed (`device_model`, `android_api`,
  `git_sha`, `cold_start_ms`, `peak_rss_mb`, pass/fail evidence)?
  Recommended: yes, but extend with a **timestamp** (the book's six fields
  have no time field — a result without one is unauditable across runs) and
  a **test/suite name**. Storage place still open: versioned JSON in-repo
  (e.g. `docs/device-results/`) vs a PR-template checkbox vs a
  device-results log. Recommended: versioned JSON in-repo, one file per
  smoke run, so the record survives PR merges.
- **D12 — Adopt the QA-M14 rotation shape for the LexiForge QA-M14 leg.**
  `ActivityScenario.recreate()` + `StateRestorationTester` via
  `SavedStateHandle` / `rememberSaveable`, zero duplicate collectors —
  which screens first (orb? EditorScreen?), and does the shape extend to
  the Tagger/Recovery Flutter rotation leg? Note: the shape is
  Android-native; Flutter rotation needs a `pumpAndSettle` +
  `didChangeDependencies` equivalent, which is NOT in this book — the
  Flutter leg needs a source outside this set (Dart notes Pack 9).
- **D13 — Keep the 24-hour quarantine SLA as a standing workspace rule.**
  v1.1 dropped it from the book (C4). The loops already treat red builds as
  tracked bugs (PR-B is past the window and handled as a bug, not a flake),
  so the rule is live in practice. Recommended: keep 24h; the book's
  silence does not repeal it, but do not cite the book for the number
  anymore.
- **D14 — Keep test-data builders as standing practice.** v1.1 dropped the
  `make_user(role="admin")` factory pattern from the book (C5). The pattern
  is sound and already in use (Tagger golden fixtures, hub factories).
  Recommended: keep; the book just stopped naming it.

## Decisions (v1.2)

Continuing the numbering from D11–D14 (v1.1).

- **D15 — Adopt the v1.2 QA-M15 format exactly as printed, or keep
  D11's one-file-per-run shape?** v1.2 closes D11's two extensions
  (`timestamp_utc`, `suite_name`) and names storage
  (`docs/qa/device_results.json`) — but as a **single accumulating file**,
  not D11's recommended one file per smoke run. A single file grows
  unboundedly and merges poorly across concurrent device runs; one file
  per run survives PR merges cleanly but needs a directory convention
  (`docs/qa/device_results/<timestamp>_<suite>.json`?). Recommended:
  adopt the v1.2 field list verbatim, decide the file shape per repo —
  single file is fine for the LexiForge smoke cadence (one device, few
  runs), one-file-per-run if the hub/vault ever record device results.
  Also decide the `status` enum the book leaves unstated: recommended
  `pass | fail | flaky | quarantined`.
- **D16 — Can the book now be cited for the 24h number?** v1.2 restores
  the 24h SLA only inside the QA-M15 callout ("Fix or quarantine flakes
  within 24 h") — for flakes, in the device-result context. The
  standalone Quarantine Policy callout is still gone, and D13 (workspace
  rule) remains the authority for red builds generally. Recommended: cite
  the book for the 24h **flake** SLA only; keep D13 as the authority for
  the general rule, and do not claim the book restored the Quarantine
  Policy — it did not.
- **D17 — Delta track for the v1.2 lens (not a full re-audit).** One
  content change site (the QA-M15 callout); everything else byte-identical
  to v1.1. Scope: verify the revised M15 format against the device-result
  gap (storage path + timestamp + suite name now specified; single-file
  shape vs D11), record C4 as partially restored (24h back for flakes
  only), carry C5 (test-data builders) forward as standing practice, and
  note C10 (title overstates the patch). v1/v1.1 findings stand as filed.
