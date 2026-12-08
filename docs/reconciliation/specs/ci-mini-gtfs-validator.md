> Status: LANDED in PR #51 (Plan S CI step — gtfs-validator gate + RealFeed graceful skip, merged 7 Dec 2026). Spec kept as the record of what was built.

# Plan S (M20) — CI half spec: `gtfs-validator` + `RealFeed*` fallback

Status: SPEC ONLY — not implemented in the fixture PR. The change below touches
`.github/workflows/ci.yml`, which this VM's GitHub token cannot edit (verified
30 Nov 2026: the token 404s on tree entries under `.github/workflows/*`).
Applying it needs Glenn's browser or a token with workflow scope.

Related PR (fixture + test half, merged separately):
`test(gtfs): synthetic mini_gtfs.zip fixture + offline suite (audit M20, partial)`,
branch `fix/mini-gtfs-synthetic-fixture`, base `880716d6bc4a4d87d8b7712b37770337ce077fd5`.

## Finding (audit M20, T5-M1)

Consolidated audit
`~/workspace/metro-intellitrip-docs/audit-2026-12-05/transit-gtfs-10pack-audit-2026-12-05.md`
§M20: `ci.yml` fetches `https://svc.metrotransit.org/mtgtfs/gtfs.zip` on every run
with a hard-fail gate, and the two real-feed tests assert feed content (count
floors: routes > 100, stops > 1,000, trips > 1,000, stop times > 10,000) and
wall-clock behaviour (midday journeys > 0, plan < 20 s). A feed outage, bad
publish, service cut, or slow runner fails CI with zero code changed. No
committed fallback fixture, no cached-fixture step, no `schedule:` run to
distinguish "feed changed" from "code broke". Deliberate per C9 — but the
deliberateness is recorded nowhere in the repo (no comment in `ci.yml`, no ADR).

## Current `ci.yml` (base `880716d`, job `build`, verbatim)

```yaml
      - name: Fetch real-feed GTFS fixture
        run: |
          curl -sSf -o gtfs-metro-transit.zip https://svc.metrotransit.org/mtgtfs/gtfs.zip
          test -s gtfs-metro-transit.zip  # a missing/empty fixture must fail the gate
          ls -lh gtfs-metro-transit.zip

      - name: Unit tests and real-feed verification
        run: bash ./gradlew -Dintellitrip.gtfs.fixture="$GITHUB_WORKSPACE/gtfs-metro-transit.zip" test jvmTest --console=plain
```

And `RealFeedSmokeTest.parsesRealMetroTransitFeed()` fails (not skips) when
`CI == "true"` or the fixture property is set and no fixture file is found.
`RealFeedPlanTimeTest` (planner latency on the real feed) has the same shape:
it needs the live fixture to run at all.

## Exact diff for `.github/workflows/ci.yml`

Replace the fetch step with a tolerant download that records success/failure
without failing the job, then gate the live-feed tests on that outcome. The
synthetic suite (`MiniGtfsTest`, committed fixture
`core/atlas-gtfs-static/src/jvmTest/resources/mini_gtfs.zip`) always runs.

```diff
-      - name: Fetch real-feed GTFS fixture
-        run: |
-          curl -sSf -o gtfs-metro-transit.zip https://svc.metrotransit.org/mtgtfs/gtfs.zip
-          test -s gtfs-metro-transit.zip  # a missing/empty fixture must fail the gate
-          ls -lh gtfs-metro-transit.zip
-
-      - name: Unit tests and real-feed verification
-        run: bash ./gradlew -Dintellitrip.gtfs.fixture="$GITHUB_WORKSPACE/gtfs-metro-transit.zip" test jvmTest --console=plain
+      # M20 (Plan S): the live feed is an external dependency, not a code gate.
+      # A failed download must skip the live-feed tests, not fail the build —
+      # the committed synthetic fixture (MiniGtfsTest) is the suite that gates.
+      - name: Fetch real-feed GTFS fixture (best effort)
+        id: fetch-feed
+        run: |
+          if curl -sSf --retry 2 --max-time 120 -o gtfs-metro-transit.zip https://svc.metrotransit.org/mtgtfs/gtfs.zip && test -s gtfs-metro-transit.zip; then
+            echo "available=true" >> "$GITHUB_OUTPUT"
+            ls -lh gtfs-metro-transit.zip
+          else
+            echo "available=false" >> "$GITHUB_OUTPUT"
+            echo "::warning::Live Metro Transit feed unavailable; real-feed tests will be skipped, synthetic suite still gates."
+            rm -f gtfs-metro-transit.zip
+          fi
+
+      # MobilityData gtfs-validator, pinned release. Runs on the committed
+      # synthetic fixture on every run, and on the live feed when downloaded.
+      # Non-blocking (continue-on-error) until the first green run is observed,
+      # then the flag is removed so validator failures gate.
+      - name: Validate GTFS fixtures
+        continue-on-error: true
+        run: |
+          curl -sSfL -o gtfs-validator.jar https://github.com/MobilityData/gtfs-validator/releases/download/v7.1.0/gtfs-validator-7.1.0.jar
+          java -jar gtfs-validator.jar -i core/atlas-gtfs-static/src/jvmTest/resources/mini_gtfs.zip -o build/gtfs-validator/mini
+          if [ "${{ steps.fetch-feed.outputs.available }}" = "true" ]; then
+            java -jar gtfs-validator.jar -i gtfs-metro-transit.zip -o build/gtfs-validator/live
+          fi
+
+      - name: Upload validator reports
+        if: always()
+        uses: actions/upload-artifact@v4
+        with:
+          name: gtfs-validator-reports
+          path: build/gtfs-validator/
+          if-no-files-found: warn
+
+      - name: Unit tests and real-feed verification
+        run: |
+          if [ "${{ steps.fetch-feed.outputs.available }}" = "true" ]; then
+            bash ./gradlew -Dintellitrip.gtfs.fixture="$GITHUB_WORKSPACE/gtfs-metro-transit.zip" test jvmTest --console=plain
+          else
+            bash ./gradlew test jvmTest --console=plain
+          fi
```

Notes on the diff:
- Validator version `v7.1.0` is a pin to replace with the current release at
  apply time; verify the asset name (`gtfs-validator-<version>.jar`) against
  the release page, since MobilityData has renamed the artifact before.
- The validator CLI flags above (`-i` input, `-o` output dir) match the
  v7 CLI; re-check `--help` at apply time.
- `continue-on-error: true` on the validator step is deliberate at first:
  the synthetic fixture was hand-built and has never been through the
  validator. Once a CI log shows the validator green on `mini_gtfs.zip`,
  remove the flag in a follow-up so validator failures gate. Do not remove
  it blind.
- The `RealFeed*` fallback in the workflow (skip when `available=false`) must
  be paired with the test-side change below; the workflow alone is not enough
  because `RealFeedSmokeTest` currently `fail()`s under `CI=true` when no
  fixture is found.

## Test-side change (same PR as the `ci.yml` edit, not the fixture PR)

`core/atlas-gtfs-static/src/jvmTest/kotlin/com/intellitrip/gtfs/RealFeedSmokeTest.kt`
(and `RealFeedPlanTimeTest.kt` in `core/atlas-routing`, same shape): replace the hard `fail()` under
CI with a skip when the fixture is absent, so the suite degrades instead of
redding. The absence must still be loud — a printed `SKIPPED` line plus the
workflow `::warning::` above — but it must not fail the build.

```diff
         val file = fixturePath() ?: run {
-            if (System.getenv("CI") == "true" || System.getProperty("intellitrip.gtfs.fixture") != null) {
-                fail("Real-feed CI gate requires an accessible GTFS fixture; none was found")
-            }
-            println("SKIPPED optional local real-feed verification: no gtfs-metro-transit.zip fixture present")
+            // M20 (Plan S): the live feed is best-effort. When CI could not
+            // download it, skip — the committed synthetic suite (MiniGtfsTest)
+            // is the gate. A missing fixture is a warning in the workflow log,
+            // not a build failure.
+            println("SKIPPED real-feed verification: no gtfs-metro-transit.zip fixture present (live feed unavailable)")
             return
         }
```

Also record the deliberate live-feed dependence: add the one-line comment the
audit notes is missing — either in `ci.yml` above the fetch step (included in
the diff) or as a short ADR. The `ci.yml` comment in the diff covers it;
an ADR is optional.

## Files

- `.github/workflows/ci.yml` (fetch step → tolerant download + validator step + conditional test step)
- `core/atlas-gtfs-static/src/jvmTest/kotlin/com/intellitrip/gtfs/RealFeedSmokeTest.kt` (skip, don't fail)
- `core/atlas-routing/src/jvmTest/kotlin/com/intellitrip/routing/RealFeedPlanTimeTest.kt` (same skip — it hard-fails under `CI=true` with no fixture, same shape as the smoke test)
- No new files. The fixture, `MiniGtfsTest`, and the `docs/DATA_SOURCES.md` note already landed in the fixture PR.

## Acceptance criteria

1. `curl` failure (or a 404/empty body from `svc.metrotransit.org`) no longer fails the whole build job: the fetch step records `available=false`, warns, and the build proceeds.
2. The validator runs on `mini_gtfs.zip` on every run, and on the live feed whenever it was downloaded; both reports are uploaded as the `gtfs-validator-reports` artifact.
3. The synthetic suite (`MiniGtfsTest`) passes offline (fixture property unset, no network) — already true in the fixture PR; this spec must not regress it.
4. With the live feed unavailable, `RealFeedSmokeTest` / `RealFeedPlanTimeTest` print SKIPPED and the job stays green; with it available, they run exactly as before (same count floors, same latency budget).
5. The validator step's `continue-on-error` is removed in a follow-up once CI shows it green on the synthetic fixture — not in this change.

## Verification

- CI log of a run with the live feed reachable: fetch step `available=true`, validator step green on both fixtures, artifact `gtfs-validator-reports` present with `mini/` and `live/` reports, live-feed tests ran.
- CI log of a run with the live feed unreachable (simulate by temporarily pointing the URL at a dead host in a test branch, or by reviewing a real outage run): fetch step warns and records `available=false`, live-feed tests print SKIPPED, job green, validator still green on `mini_gtfs.zip`.
- JVM/host-testable with network disabled: `./gradlew :core:atlas-gtfs-static:jvmTest` with no fixture property passes (synthetic suite only) — this is already the fixture PR's gate.
