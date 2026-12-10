> Status: PARTIALLY EXECUTED on physical hardware — 9 Dec 2026 on BLU B160V (Android 14 /
> API 34, master `0e2e735`) and 10 Dec 2026 on primary-target Motorola Moto G (2025)
> (`moto g - 2025`, Android 16 / API 36, master `9dc3283`): the instrumented suite (20/20)
> and cold-launch smoke passed on both devices; the interactive checklists below
> (backgrounding, GPS, audible cue, offline basemap, ride-along) remain manual.

# SPEC — Device-only verification checklists (all plans)

## Evidence log (append-only)

### 2026-12-09 — BLU B160V (Android 14, API 34, arm64-v8a), master `0e2e735`
- `:app:connectedDebugAndroidTest` on the physical device: **20/20 tests passed**
  (`AtlasHostInstrumentedTest` 8, `RiderSurfaceInstrumentedTest` 6,
  `RotationStateInstrumentedTest` 6; 0 skipped, 0 failed).
- Launch smoke: debug APK installed; `com.intellitrip/.MainActivity` is the
  resumed activity, no fatal exception in logcat.
- NOT covered by this run (still manual): Plan O backgrounding/GPS/glide,
  Plan P dimming eyeball, Plan Q offline MBTiles restart, Plan F circulator,
  Plan L TalkBack, Plan R audible/vibration cue, Plan I ride-along, Plan N
  street walk, Plan A DST device clock, splash cold-start eyeball.

### 2026-12-10 — Motorola Moto G (2025) (`moto g - 2025`, Android 16, API 36, arm64-v8a), master `9dc3283`
- Primary target device (`ZT4222BMWN`, `motorola moto g - 2025`, Android 16 / API 36, `arm64-v8a`).
- `:app:connectedDebugAndroidTest` on the physical device: **20/20 tests passed** in 28.23 s
  (`AtlasHostInstrumentedTest` 8, `RiderSurfaceInstrumentedTest` 6,
  `RotationStateInstrumentedTest` 6; 0 skipped, 0 failed).
- Cold-launch smoke: `app-debug.apk` streamed install succeeded; `am start -S -W -n com.intellitrip/.MainActivity`
  returned `Status: ok`, `LaunchState: COLD`, `TotalTime: 4262 ms`, `WaitTime: 4306 ms`;
  `com.intellitrip/.MainActivity` confirmed as `topResumedActivity` / `ResumedActivity`;
  zero `AndroidRuntime:E` / fatal exceptions in logcat.
- QA D15 receipt: `docs/qa/runs/2026-12-10_9dc3283.json` (`status: "pass"`, 97 suites / 892 local tests + Moto G 2025 attestation).
- NOT covered by this run (still manual): Plan O 10-minute backgrounding/GPS/glide,
  Plan P stale dimming eyeball, Plan Q offline MBTiles restart, Plan F circulator,
  Plan L TalkBack, Plan R audible/vibration cue, Plan I ride-along, Plan N
  street walk, Plan A DST device clock. (Splash cold-start eyeball is moot after #120 reverted #82.)


## Why this file exists
No Android SDK/JDK exists on this VM, so no Gradle build or test can run here. CI (GitHub Actions) is the only verification gate for code. But several audit findings can only be **proven** on a device (Moto G 2025, the primary target, or an emulator). Implementing the code is not the same as proving it — these checklists are the proof steps for the local model / Glenn, to run after the code PRs merge.

## Recording results — QA D15 (closeout, primary)
Every QA run produces **one JSON file** at `docs/qa/runs/<date>_<sha>.json` (closeout QA D15; no `docs/qa/` exists yet — the first QA run creates it). Status enum: `pass` | `fail` | `flaky` | `quarantined`. Record each checklist item's result in that file; the checklist below is the *procedure*, the JSON is the *record*. Do not record device results in a `WORK_LOG.md` table (QA-19's acceptance still names one — the closeout path is the target).

## Checklists (one per plan that needs device proof)

### Plan O — lifecycle gate (M15/M16/M17)
- Background polling: leave the app backgrounded 10 min on the device; confirm via logcat / network inspection that **no** GTFS-RT poll fires while backgrounded (M15).
- Background GPS: background the app; confirm via `adb` location/battery stats that GPS stops (`stopFollowing()` is called; M16).
- Glide loop: background the app; confirm the 200 ms glide loop stops (M17).
- Foreground resume: return to the app; confirm polling + GPS + glide resume cleanly, no stale frame.

### Plan P — stale-vehicle predicate (M18)
- Renderer eyeball: force a stale vehicle (feed older than the threshold); confirm the marker visibly dims/greys (or the chosen stale treatment) on the map.
- Fresh vehicle: confirm no dimming when the feed is fresh.
- Frame rate: confirm no visible jank while markers update.

### Plan Q — MBTiles hardening (M19)
- MapLibre rendering: load the MBTiles basemap offline; confirm tiles render at all zoom levels.
- Offline restart: kill the app, disable all network, relaunch; confirm the basemap still loads (no network fallback attempt).
- Coverage: confirm the MBTiles file covers the expected region (no blank areas at the edges).

### Plan F — circulator visual check (M6, stop_sequence)
- Live check on a route that revisits a `stop_id` twice per trip (e.g. circulators 123/125, 277 trips repeat a `stop_id` live): confirm the board shows **two distinct live times** for the two visits, not one merged row.

### Plan L — wheelchair step-free path (M12)
- Toggle: enable the step-free filter; confirm only step-free itineraries are offered.
- Badge: confirm the board badge appears for wheelchair-accessible departures.
- TalkBack: confirm the badge and filter are announced correctly.

### Plan R — arrival-cue latch (T4-m1)
- Audible/vibration: confirm the arrival cue fires once at the stop (latch), not repeatedly, and is audible/vibrates as designed.

### Plan I — downstream delay propagation (M9)
- Ride-along: take a trip with a known downstream delay; confirm the propagated ETA on later stops matches the live feed.

### Plan N — honest walks interim (M14)
- Walk the route: confirm the walk leg is plausible on real streets (no straight line through a barrier / river / highway).

### Plan A — DST anchor (M1)
- Device clock check (optional — JVM fixtures cover the math): on/around a DST Sunday, confirm board times match the published schedule (no 1 h shift).

## General device-check rules
- Device: Moto G (2025) primary target; emulator acceptable where noted.
- Record the device model, OS version, app commit SHA, and date in the QA JSON.
- A checklist item that fails blocks the plan's "verified" status — the code PR can merge on green CI, but the plan is not *proven* until its checklist passes.
