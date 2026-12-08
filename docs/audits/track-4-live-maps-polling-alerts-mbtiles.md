> Provenance: audit written 5 Dec 2026 against master 55eb754; verdict NOT RECONCILED — 0 blockers, 23 MAJOR / 42 MINOR. Placed in-repo 7 Dec 2026 (closeout, PR TBD); content below this line unchanged.

# Track 4 — Live Maps / Polling / Alerts / MBTiles (Pack 8 + PR #24 lens)

**Repo:** GhostMan612/Metro-IntelliTrip, local clone `~/workspace/repos/Metro-IntelliTrip`,
checked out on **master 55eb754** (clean, in sync with `origin/master`). Default branch is
**master**, not main.
**Lens:** Transit / GTFS / GTFS-RT & Offline Multimodal Routing 10-pack, Pack 8
(Live Maps & Stop Alerts) + PR #24 review.
**Date:** 5 Dec 2026. **Auditor:** Track 4 (read-only).
**Method:** code + docs reading only. No commit, push, merge, PR, build, or test run was
performed. There is no Android SDK/JDK on this VM, so **no Gradle build or test was run**;
every finding below is a code-reading finding, labelled verified / assumed / untested
accordingly. Device behaviour (actual battery drain, OS background throttling, MapLibre
rendering of MBTiles, audible cue timing) is **untested** throughout.

## Verdicts

| Claim | Verdict | One line |
|---|---|---|
| **C8** — no `repeatOnLifecycle`; ViewModel-owned polling, one-shot `.first()` per refresh, 15 s cadence, backoff to 120 s, `autoRefresh` defaults false, polling not tied to STARTED | **HELD, with two corrections + three new findings** | Core polling description is accurate line-for-line; but lifecycle-aware collection *does* exist for UI state, the Flow's own 10 s loop is dead code via `.first()`, and GPS + the 200 ms map glide loop also run ungated in background. The "get off" alert exists but its one-shot latch is dead code. |
| **C12** — PR #24 validated MBTiles offline basemap; validator thorough; gaps = no tile-format magic check, no attribution/license check, no `integrity_check` | **HELD, with corrections + additions** | All validator checks verified line-by-line; all three gaps confirmed absent. Corrections: absent `scheme` is accepted (not "must be TMS"); the cited store line numbers are stale. Additions: TMS Y-flip is correct and test-proven; tile-server lifecycle/perf gaps; post-install revalidation is magic-bytes-only; PR is MERGEABLE/CLEAN with CI green. |
| **C13** — traffic future/docs-only; weather live | **HELD** | Zero `traffic` hits in any `.kt`; docs hits are all future/contract stubs. NWS alerts + RainViewer radar are constructed in `AtlasHost` and wired to UI. Caveat: RainViewer is PROVISIONAL / research-gated per `docs/DATA_SOURCES.md`. |

**Counts: 5 MAJOR, 15 MINOR.** Sharpest finding: **T4-M4 — the stale-vehicle flag can
almost never fire in production** (`maxOf(fetchedAt, updatedAt)` in
`TransitRenderPipeline.kt:86-87` with `fetchedAt` refreshed every 15 s poll), so a bus
frozen at a stop for 20 minutes renders as a full-colour live vehicle. Its unit test passes
only because the test omits `fetchedAt`.

---

## 1. C8 — Polling & lifecycle (Pack 8 polling rule)

### 1.1 Element-by-element verification

| Element as claimed | Result | Evidence |
|---|---|---|
| Zero `repeatOnLifecycle` hits in `.kt` | **Verified** | `grep -rn repeatOnLifecycle --include="*.kt"` → no hits, repo-wide. |
| Zero `GlobalScope` hits in `.kt` | **Verified** | `grep -rn GlobalScope --include="*.kt"` → no hits. |
| Zero FGS / `ForegroundService` / `startForeground` hits in `.kt` | **Verified** | Case-insensitive grep → no hits. `app/src/main/AndroidManifest.xml` declares **no services at all**, no `FOREGROUND_SERVICE` permission, no `ACCESS_BACKGROUND_LOCATION`. |
| Zero `WorkManager` / `AlarmManager` hits | **Verified** | Grep → no hits. Nothing schedules polling outside the process. |
| ViewModel collects `vehiclePositions().first()` / `tripUpdates().first()` in `viewModelScope.launch` refresh jobs | **Verified** | `IntelliTripViewModel.kt:302-303` (`loadLiveTransit`, one-shot) and `:647-648` (inside `toggleAutoRefresh` loop). |
| 15 s cadence, exponential backoff to 120 s (`backoffMs`, `:640-668`) | **Verified** | `toggleAutoRefresh()` at `:635-670`; `backoffMs(failures)` at `:1215-1216`: `(15_000L * (1L shl failures.coerceIn(0, 3))).coerceAtMost(120_000L)`, doc comment "15 s base, doubling per failure, capped at 120 s". Status text `:642`: "Auto refresh on (every 15s)". `RateLimited` increments failures (`:652-655`). |
| Each refresh takes ONE emission, so the polling Flow's own 10 s loop effectively restarts per refresh | **Verified, sharpened** | `PollingGtfsRealtimeClient.kt: pollIntervalMillis = 10_000, maxBackoffMillis = 120_000` (`:231-232`); `poll()` loop emits then `delay(10 s / backoff)` (`:278-281`). `.first()` cancels the flow after the first emission, so the flow's delay/backoff **never executes** on the app path — the 10 s loop is not "restarted", it is **aborted before its second fetch**. Effective cadence is entirely the ViewModel's 15 s loop. The client-level backoff (10 s → 120 s) is dead code for the app path; only the ViewModel-level backoff (15 s → 120 s) ever engages. |
| `autoRefresh` defaults to `false` | **Verified** | `AppState.autoRefresh: Boolean = false`, `IntelliTripViewModel.kt:92`. Rider toggles it on via `toggleAutoRefresh()` (`MainActivity.kt:287,385`). |
| Polling is not tied to STARTED; once enabled it keeps polling while backgrounded | **Verified** | `refreshJob` is a plain `viewModelScope.launch` (`:643`); cancelled only by toggling off (`:637-638`) or ViewModel clearance. `MainActivity.kt` has no `onStop`/`onPause`/`onDestroy` handling for polling, no `LifecycleEventObserver` for it, no `ProcessLifecycleOwner`. `viewModelScope` survives backgrounding (stopped, not finished). |
| No lifecycle-aware collection anywhere | **WRONG — corrected** | `MainActivity.kt:90` uses `collectAsStateWithLifecycle()` (`import` at `:35`) for `model.state`. Lifecycle-aware collection **does** exist — but only for UI-state delivery (it stops recomposition-driven collection when stopped). It does **not** stop `refreshJob`, `locationJob`, or the map glide loop. The book's rule is still unadopted for polling; the claim overstates the absence. |

### 1.2 What cancels polling when the app backgrounds — nothing (T4-M1, MAJOR)

No code path cancels `refreshJob` on background. The only cancellations are the user
toggling auto-refresh off (`IntelliTripViewModel.kt:637-638`) and `ViewModel.onCleared`
(when the Activity finishes). `MapCanvas`'s lifecycle observer
(`MapCanvas.kt:127-156`) forwards `ON_PAUSE`/`ON_RESUME`/`ON_STOP` to `mapView` only;
it does not touch polling. There is no `repeatOnLifecycle(STARTED)` wrapper anywhere
(zero hits, verified above). **Consequence:** a rider who enables auto-refresh and locks
the phone gets an HTTP GET to `vehiclepositions.pb` + `tripupdates.pb` every 15 s
(60 s → 120 s on failure) indefinitely, plus state updates and recomposition work.
Mitigation (verified): default-off, so this requires an explicit opt-in — the book's
"drains battery overnight" scenario is user-gated, not default-on. Severity stays MAJOR
because the opt-in has no expiry, no background stop, and no warning; the fix is small
(see §5, plan P1).

### 1.3 GPS: activated on tap, never stopped (T4-M2, MAJOR)

- GPS is **not** active at startup: permission is requested only from the locate button
  (`MainActivity.kt:95-110`; `IntelliTripViewModel.kt:1008-1019`, `onLocateMe`).
- `AndroidLocationProvider.positions()` (`AndroidLocationProvider.kt`) registers
  `LocationManager.requestLocationUpdates` at **5 s / 5 m** (`MIN_INTERVAL_MS = 5_000L`,
  `MIN_DISTANCE_M = 5f`) on GPS (fine) or network (coarse) provider, via `callbackFlow`
  with `awaitClose { removeUpdates(listener) }`.
- `locationJob` (`IntelliTripViewModel.kt:1019`) collects that flow. It is cancelled only by
  `stopFollowing()` (`:1058-1061`).
- **`stopFollowing()` has zero callers repo-wide** (grep: only its own declaration).
  No UI button, no lifecycle callback, no timeout calls it. Once the rider taps Locate Me,
  GPS updates are requested until the process dies or the ViewModel is cleared.
- Background behaviour is **untested** on device: the manifest has no
  `ACCESS_BACKGROUND_LOCATION`, so on Android 10+ the OS throttles background location
  delivery — that throttling is the only brake, and it is OS behaviour, not app behaviour.
  The code as written never stops asking. Fix: P1 (same lifecycle gate) + wire a real
  stop (or delete the dead `stopFollowing` API if a stop affordance is not wanted).

### 1.4 The 200 ms map glide loop also runs while backgrounded (T4-M3, MAJOR)

`MapCanvas.kt:194-223` — a second `LaunchedEffect` runs `while (true) { delay(200); … }`,
re-running `pipeline.render()` on `Dispatchers.Default` and pushing GeoJSON to the renderer
at up to the `RenderUpdateThrottle` rate (250 ms minimum interval,
`GeoJsonWriter.kt:136-151`). It is keyed on `renderer/ready/styleGeneration/vehicles/scope`
— **not** on lifecycle. Composition survives backgrounding, so this loop keeps
serializing GeoJSON and calling `active.render(snapshot)` while the app is stopped, even
though `mapView.onPause()` has paused GL rendering. This is pure CPU churn in background
(and a second, independent reason the app does work while backgrounded, besides polling
and GPS). It also never re-checks `state.vehicles.isEmpty()` after starting. Fix: P1.

### 1.5 "Get off" / stop-arrival alert — exists, 100 m, latch is dead (T4-m1, MINOR)

- There **is** an arrival cue, contrary to a "no alert at all" reading: `IntelliTripViewModel.kt:1022-1036`.
  While `locationJob` is active and a journey is selected, each fresh fix is checked against
  the last leg's destination (alight stop for a transit leg, `last.to` for a walk leg);
  `dist < 100` m triggers `ArrivalCue.playIfAllowed(host.context, true)`.
- Differences from the book: **100 m, not 250 m**; **no "2 stops remaining" rule** anywhere
  (zero hits for "stops remaining" / stop-count logic); **no FGS**; **no `GeofencingClient`**
  (the only "geofence" hits are the doc comment at `IntelliTripViewModel.kt:131` and
  `docs/workchains/WO-011-rider-departure-truth.md:32`).
- **The one-shot latch is dead code.** The field `arrivalCuedJourneyId`
  (`IntelliTripViewModel.kt:134`) is documented at `:129-133` as "One audible arrival cue
  per selected journey, not per GPS callback … re-entering the geofence … must not ring
  repeatedly." It is **written** (set to `null` at `:573` and `:1074`) but **never read**
  anywhere in the repo — no `if (arrivalCuedJourneyId …)` guard exists. `ArrivalCue.playIfAllowed`
  (`ui/ArrivalCue.kt:10-27`) has no latch either: it plays a 300 ms tone + 30 ms vibration
  on every call (suppressed only when `enabled == false` — always called with `true` — or
  ringer mode is silent, which suppresses both tone and vibration).
- **Consequence (verified in code, untested on device):** while the rider stands/sits within
  100 m of the destination with location tracking on, the tone+vibrate fires on **every GPS
  fix, i.e. up to every 5 s**, until they leave the radius or kill the app. Rated MINOR, not
  MAJOR: it is bounded (requires Locate Me tapped + a selected journey + being within 100 m),
  silent-mode suppressed, and produces no wrong data — but the doc comment states the exact
  opposite of the behaviour, and the fix is a one-line latch read. Fix: P4.
- Also note: the cue only works while `locationJob` runs, i.e. only after an explicit Locate
  Me tap; a rider who plans a journey without tapping Locate never gets an arrival cue.
  That coupling is undocumented in the UI. (MINOR, same finding.)

### 1.6 C8 verdict

**HELD, with corrections.** Every polling-mechanics element checks out line-for-line
(`:92, :302-303, :635-670, :647-648, :1215-1216`). Two corrections: (a) lifecycle-aware
collection exists for UI state (`MainActivity.kt:90`, `collectAsStateWithLifecycle`) —
the gap is specifically that *polling/jobs* are not lifecycle-bound, not that the codebase
has no lifecycle awareness at all; (b) the Flow's 10 s loop is not "restarted" per refresh,
it is cancelled before its second iteration, making the client-level backoff dead code on
the app path. Three new findings (T4-M1/M2/M3, all MAJOR) widen the background-drain
surface beyond polling: GPS and the glide loop are equally ungated. One MINOR: the
arrival-cue latch is dead code.

---

## 2. Pack 8 map patterns on master

### 2.1 GeoJSON + SymbolLayer — adopted (verified)

- One `GeoJsonSource` per layer, bulk-updated via `GeoJsonWriter`: `MapLibreMapRenderer.kt:215-218`
  (vehicles / clusters / stops / shapes), `:258-259` (routes), `:291-292` (user location),
  `:368` (generic source install). No per-bus Android View markers anywhere.
- Rotated `SymbolLayer` for vehicles: `:444-473` — `iconImage(VEHICLE_ICON)`,
  `iconRotate(coalesce(get("bearing"), 0.0))`, `iconRotationAlignment(MAP)`,
  `iconSize` by vehicle type (RAIL 1.0, else 0.8), `iconAllowOverlap(true)`.
- The book's "single GeoJsonSource + rotated SymbolLayer, 60 FPS" row is satisfied in
  structure. (Frame rate itself is untested — no device run.)

### 2.2 Vehicle interpolation — straight-line lerp, NOT along shapes (T4-m10, MINOR)

`TransitRenderPipeline.interpolate()` (`TransitRenderPipeline.kt:113-141`) lerps latitude
and longitude linearly between the prior and current snapshot positions
(`interpolateCoordinate`, `:138-148`, with dateline-wrap handling). It does **not** project
onto `shapes.txt`. The book's "animate along shapes (straight-line lerps make buses jump
through buildings)" is unadopted. Behaviour note, verified from the code: the fraction is
`(now - vehicle.updatedAt) / delta`, clamped 0..1 — i.e. delayed playback: at poll time the
marker sits at the *prior* position and glides to the just-reported position over `delta`
seconds. Vehicles with no prior snapshot, `delta <= 0`, or `delta > 30 s` (`maxDeltaSeconds`,
`:117`) are not moved. Interpolation applies only in the `INDIVIDUAL` zoom bucket
(`:66-68`); `SIMPLIFIED`/`CLUSTER` show raw positions. No shape-snapping exists anywhere
(`RouteGeometry` trims shapes to the ridden span for the *journey* line, not for vehicle
motion). Fix: P5 (optional, larger).

### 2.3 Stale-vehicle dimming — defeated in production (T4-M4, MAJOR — sharpest finding)

- Pipeline: `staleThresholdSeconds` defaults to **60 s** (`TransitRenderPipeline.kt:20`),
  not the book's 90 s and not the ViewModel's 120 s (see T4-m9). Stale is computed at
  `:83-88`:
  `stale = maxOf(fetchedAt ?: vehicle.updatedAt, vehicle.updatedAt) < snapshotAt - 60 s`.
- `MapCanvas` **always** passes `fetchedAt = state.vehiclesFetchedAt` (`MapCanvas.kt:186`,
  `:215`), which `onVehicles()` refreshes on **every** successful poll — including
  `StaleSuccess` (`IntelliTripViewModel.kt:302-311, 647-653`). Polls run every 15 s while
  auto-refresh is on, so `maxOf(...)` is at most ~15 s old and `stale` is **~never true
  while polling succeeds — regardless of how old the vehicle's own `updatedAt` is**.
- **Consequence:** a vehicle whose GTFS-RT timestamp is 20 minutes old, still present in a
  freshly fetched feed, renders as a full-colour live bus. The book's exact bug ("a
  20-minute-old bus frozen at the stop") is live in production behaviour. The per-vehicle
  timestamp is consulted only through `maxOf`, which lets the fetch time mask it.
- **Test/prod divergence (verified):** `TransitRenderPipelineTest.staleVehiclesAreFlagged`
  (`TransitRenderPipelineTest.kt:91-99`) passes — but its `renderInput()` helper (`:33-39`)
  **omits `fetchedAt`**, leaving it `null`, so the test exercises the `vehicle.updatedAt`
  branch only. In production `fetchedAt` is always set. The test proves the formula, not
  the shipped behaviour.
- Renderer handling (verified): stale does **not** fade opacity. `MapLibreMapRenderer.kt:458-466`
  maps `stale == 1` → icon colour grey `#9CA3AF` (else route colour), and maps
  `interpolated == 1` → `iconOpacity 0.6` (else 1.0). So the repo dims *moving/interpolated*
  vehicles and greys *stale* ones — the opacity-fade-on-stale half of the book is inverted.
  With T4-M4, the grey path is additionally near-unreachable. Fix: P2 (highest priority
  after P1).
- Related, separate window: the ViewModel's `LIVE_VEHICLE_MAX_AGE_SECONDS = 120L`
  (`IntelliTripViewModel.kt:1187`; `isLiveVehicle`, `:1147-1155`) gates only the departures
  board's `liveTrips` set (`:915-919`), **not** map dimming. Two staleness windows (60 s
  render, 120 s board) with different semantics and no shared definition. (T4-m9, MINOR.)

### 2.4 FGS — none (verified)

Zero `ForegroundService` / `startForeground` / `FOREGROUND_SERVICE` hits in `.kt` and in
`AndroidManifest.xml`; no service is declared at all. The book's "short-lived location
FGS" is entirely unadopted — which is consistent with the app never doing background
location *by design*, but inconsistent with the de-facto background GPS/polling in §1.2–1.4
(which run *without* an FGS, i.e. the worst of both: background work with no foreground
service and no lifecycle gate). Fix: P1.

---

## 3. C12 — PR #24 review (Pack 8 lens)

PR #24 "Add validated MBTiles offline basemap support", branch
`feat/mbtiles-offline-basemap`, head `7fb8b22` (verified live via `gh pr view 24`:
**OPEN, MERGEABLE, mergeStateStatus CLEAN**, 19 files changed, **725 insertions /
114 deletions**, single commit `7fb8b22` on master 55eb754, created 2026-11-22).
CI on the head: **pass** — "Build and verify" 7m34s, "Instrumented tests" 5m59s
(run 45051171535). Read via `git show origin/feat/mbtiles-offline-basemap:<path>` and
`git diff master...origin/feat/mbtiles-offline-basemap`; master was never checked out over.

### 3.1 Files the branch touches (all 19 — fix plans must avoid conflicting with these)

| File | Change |
|---|---|
| `app/build.gradle.kts` | Robolectric 4.13 → 4.14.1 (unrelated bump, see T4-m8) |
| `app/src/main/AndroidManifest.xml` | `android:networkSecurityConfig="@xml/network_security_config"` |
| `app/src/main/java/com/intellitrip/AtlasHost.kt` | `MbtilesTileServer` field, `basemapStyle(pkg)`, `removeBasemap(id)` |
| `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` | MBTiles accepted in import; validator call; `host.removeBasemap` / `host.basemapStyle` |
| `app/src/main/java/com/intellitrip/MainActivity.kt` | Comment-only ("PMTiles" → "Basemap archives") |
| `app/src/main/java/com/intellitrip/MbtilesTileServer.kt` | **New, 215 lines** — loopback TileJSON/tile HTTP server |
| `app/src/main/java/com/intellitrip/MbtilesValidator.kt` | **New, 91 lines** — SQLite schema/metadata validator |
| `app/src/main/java/com/intellitrip/ui/MapChrome.kt` | Copy changes for MBTiles |
| `app/src/main/java/com/intellitrip/ui/SecondaryScreens.kt` | Copy changes for MBTiles |
| `app/src/main/res/xml/network_security_config.xml` | **New** — cleartext only for `127.0.0.1` |
| `app/src/test/java/com/intellitrip/MbtilesOfflineTest.kt` | **New, 124 lines** — 4 Robolectric tests |
| `core/atlas-offline/.../BasemapStyleValidator.kt` | `mbtiles://` marker, remote-resource rejection for MBTiles |
| `core/atlas-offline/.../OfflineBasemapStore.kt` | MBTiles install path, 12-field manifest, `styleFor(pkg, tileJsonUrl)` |
| `core/atlas-offline/.../PmtilesFormat.kt` | `BasemapArchiveFormat` enum, `MbtilesMetadata`, MBTILES `ArchiveKind` |
| `core/atlas-offline/.../OfflineBasemapStoreSecurityTest.kt` | 2 new tests, 1 rewritten |
| `docs/OFFLINE_BASEMAP_LICENSING.md` | MBTiles accepted; licence remains importer's responsibility |
| `docs/OFFLINE_MODEL.md` | MBTiles wording; "device lifecycle still need verification" |
| `docs/workchains/README.md` | W-02 / WO-017 status rows updated |
| `docs/workchains/WO-017-offline-basemap-install-render.md` | MBTiles accepted; still BLOCKED on licensed fixture + device proof |

### 3.2 Validator, verified line by line (`MbtilesValidator.kt`, branch, 91 lines)

| Claimed check | Result | Evidence (branch file) |
|---|---|---|
| SQLite open read-only | **Verified** | `SQLiteDatabase.openDatabase(path, null, OPEN_READONLY or NO_LOCALIZED_COLLATORS)`. |
| `metadata` / `tiles` schema checks | **Verified** | `columns()` via `PRAGMA table_info`; requires `metadata{name, value}` and `tiles{zoom_level, tile_column, tile_row, tile_data}`. Missing table → empty column set → `require` fails with schema message. |
| Format in `{pbf, png, jpg, jpeg, webp}` | **Verified** | `SUPPORTED_FORMATS` set; `format = metadata.required("format").lowercase()`; `require(format in SUPPORTED_FORMATS)`. |
| Scheme must be TMS | **Verified with correction** | `require(metadata["scheme"].isNullOrBlank() \|\| metadata["scheme"].equals("tms", true))`. **An absent `scheme` is accepted** (MBTiles default is TMS, so this matches the spec — but the claim as worded, "scheme must be TMS", is imprecise: only a *present non-TMS* scheme is rejected). |
| Zoom 0–24 | **Verified** | `minZoom`/`maxZoom` parsed as int; `require(minZoom in 0..24 && maxZoom in minZoom..24)`. |
| Bounds finite / in-range | **Verified** | `bounds` split on `,`, 4 values, all `Double::isFinite`, lon ±180, lat ±90, `min <= max` both axes. |
| ≥ 1 tile with data | **Verified** | `SELECT tile_data FROM tiles LIMIT 1`; requires `moveToFirst() && !isNull(0)`. |
| Duplicate metadata keys rejected | Verified (bonus, not claimed) | `require(metadata.put(key, value) == null)`. |
| All failures → `Result.Invalid(reason)` | **Verified** | Whole body in `try/catch (Exception)` → `Invalid(error.message …)`. No crash path in the validator itself; a non-SQLite file fails at `openDatabase` and lands in `Invalid`. |

### 3.3 Claimed gaps — all three confirmed absent

| Claimed gap | Result | Evidence |
|---|---|---|
| No tile-format-vs-declared-format check (pbf magic bytes) | **Confirmed absent** | `grep -i "magic\|0x89PNG\|gzip"` over the branch's validator/server/store files: the only magic checks are SQLite/PMTiles header magic in `PmtilesFormat.kt` (archive identification) and `isGzip()` (2-byte `1F 8B`) in `MbtilesTileServer.kt` for `Content-Encoding`. **No PNG (`89 50 4E 47`), JPEG (`FF D8`), WebP (`RIFF…WEBP`), or protobuf/gzip-pbf content check on tile bytes.** A file declaring `format=png` whose tiles are arbitrary bytes installs and is served as `image/png`. |
| No attribution / license check | **Confirmed absent** | Zero `attribution` hits in the branch's validator/server/store/style-validator files. The only attribution handling is doc prose (`docs/OFFLINE_BASEMAP_LICENSING.md`, "Licence and attribution": OSM attribution "keep the string in the style or in the app's map attribution control"; "This project cannot audit an imported archive's provenance"). The style validator does **not** require an `attribution` key — and its own test asserts an attribution-*only* HTTPS link is allowed (`OfflineBasemapStoreSecurityTest.mbtilesStylesRejectEscapedRemoteResourcesButAllowAttributionLinks`). Nothing verifies the archive's `metadata.attribution` value exists or is displayed. |
| No `integrity_check` pragma | **Confirmed absent** | Zero `integrity_check` / `quick_check` hits in the branch (grep over the five branch files + whole-branch grep). Neither `MbtilesValidator` nor `MbtilesTileServer` (which opens the DB per tile request) runs any integrity pragma. A bit-flipped tile payload or a corrupt index page that still parses as SQLite passes validation. |

### 3.4 Additional validator gaps found (not in the claim)

- **No per-tile zoom/row/column range check** (T4-m5): nothing verifies stored `zoom_level`
  values lie within declared `minzoom`/`maxzoom`, or that `tile_row < 2^z`. Out-of-range rows
  simply never render; they are not rejected.
- **No `name` metadata requirement**: MBTiles spec expects `name`; the validator requires
  only `format`, `minzoom`, `maxzoom`, `bounds`. A nameless archive installs fine.
- **Only one tile is sampled**: `LIMIT 1` proves the table is non-empty, not that the
  declared zoom range has any coverage. An archive with one tile at z=0 and `maxzoom=24`
  validates.
- **Minimum size is 1024 bytes** (`MINIMUM_PACKAGE_BYTES`, `OfflineBasemapStore.kt`
  companion) — a 1 KB "archive" with one empty-ish tile passes if the schema checks pass.

### 3.5 TMS Y-flip — correct, and test-proven (verified)

`MbtilesTileServer.route()` serves XYZ from the TileJSON it emits (`"scheme":"xyz"`,
`tiles: […/{z}/{x}/{y}.<format>]`) and flips with `tmsRow = tileCount - 1L - y`
(`tileCount = 1L shl z`), querying `tile_row = tmsRow`. Range checks: `z` within declared
min/max and 0..24 (else 404), `x`/`y` within `[0, 2^z)` (else 400), extension must equal the
declared format (else 404). The Robolectric test `servesTileJsonAndMapsXyzRowsToMbtilesTms`
(`MbtilesOfflineTest.kt`) inserts a tile at `(z=1, x=0, tile_row=1)` and asserts XYZ
`/1/0/0.pbf` returns HTTP 200 with the tile bytes — i.e. XYZ y=0 → TMS row 1. Correct.

### 3.6 Tile URL scheme / server hardening (verified)

- Loopback only: `ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))`, ephemeral port,
  `reuseAddress = false`; `network_security_config.xml` permits cleartext **only** for
  `127.0.0.1` (`base-config cleartextTrafficPermitted="false"`).
- Token auth: per-package 32-hex-char token (`UUID.randomUUID().toString().replace("-", "")`),
  stored in `tokensByPackage`; TileJSON URL is `http://127.0.0.1:<port>/<token>/tilejson.json`;
  `LOCAL_TILEJSON` regex in the store enforces exactly that shape before binding.
- Request parsing: `readRequest` caps headers at 8192 bytes, requires `GET … HTTP/1.1`,
  rejects `..`, `\`, `%`, `?`, `#` in the target. `z`/`x`/`y` parsed as ints with range
  checks; non-ints → 400. Unknown token → 404. All exceptions in `handle()` → 500 with
  empty body. Thread pool: 4 daemon threads, queue 64; `RejectedExecutionException` closes
  the socket with no response (client retries; MapLibre tolerates it — untested on device).
- Content types by declared format (`pbf → application/x-protobuf`, `png/jpeg/webp`
  accordingly); gzip `Content-Encoding` iff the tile bytes start `1F 8B`.

### 3.7 Staging + atomic replace (verified; claim's line numbers are stale)

- `BasemapImport.kt` (master, unchanged by the branch): SAF staging into
  `cacheDir/basemap-import`, streamed copy with **SHA-256** digest (`MessageDigest`),
  **2 GiB ceiling** (`MAX_ARCHIVE_BYTES = 2L*1024*1024*1024`, enforced mid-copy),
  **24 h pruning** (`CACHE_MAX_AGE_MS`, `pruneOldFiles` on every stage), magic-byte kind
  detection (`PMTiles` / `SQLite format 3\0` / JSON `{`). The SHA-256 becomes the install
  id (`IntelliTripViewModel.kt`, `id = archive.sha256`). All as claimed.
- Store install (`OfflineBasemapStore.kt`, **branch**): `.tmp-<generationToken>` staging
  at `:186-187`, `move` into place at `:199-200`, manifest rewrite via
  `$path.tmp-<token>` + `move` at `:333-336`; previous generation deleted only after the
  manifest commits (`:218-226`). Generation-based filenames are `pkg-<sha256[:24]>-<token>.<ext>`
  (`:430`), so no untrusted id reaches the filesystem.
- **Line-number correction:** the claim cites `OfflineBasemapStore.kt:99,166-167,377-380`.
  On master (426 lines) `:166-167` is indeed the `.tmp-$token` staging, but `:99` is inside
  the `install()` doc comment and `:377-380` is `storageNameFor`/`generationToken` — the
  manifest atomic move is actually at master `:301-304` (branch `:333-336`). Substance
  verified; citations drifted.
- Install flow on the branch (`IntelliTripViewModel.kt` diff): MBTiles archives are now
  accepted; `MbtilesValidator.validate(archive.file)` runs **before** the size/style checks,
  and its metadata is passed to `store.install(..., mbtilesMetadata)`; the store refuses
  MBTiles without host-validated metadata (`"MBTiles schema and metadata must be validated
  before installation"`) and re-checks zoom/format/bounds. Error paths surface as
  `InstallResult.Rejected` with a visible reason (UI status line); oversized files throw
  `IOException` at staging ("larger than the 2048 MiB import limit"); non-SQLite files are
  `Kind.UNKNOWN` → "Could not identify …". No crash-on-corrupt-input path was found in the
  import chain (all exceptions caught → `Rejected`/status message). Crash-on-corrupt is
  therefore **not** demonstrated; the live risk is wrong-data-accepted (T4-M5), not a crash.

### 3.8 Branch tests — present, with coverage holes

- `MbtilesOfflineTest.kt` (new, 124 lines, Robolectric): 4 tests — valid metadata/tables;
  missing `tiles` table rejected; malformed bounds rejected; live-socket TileJSON + XYZ→TMS
  test. **Not covered:** corrupt/non-SQLite file; wrong `format` value; out-of-range zoom;
  inverted bounds; empty `tiles` table; oversized archive; tile-server token/path-traversal
  abuse; tile-content/format mismatch; `tileJsonUrl` on an invalid package (returns null —
  untested).
- `OfflineBasemapStoreSecurityTest.kt` (branch): rewritten `mbtilesRequiresHostValidatedMetadata`
  (unvalidated MBTiles rejected), new `mbtilesFormatAndMetadataSurviveManifestRoundTrip`
  (12-field manifest, style bound to loopback TileJSON), new
  `mbtilesStylesRejectEscapedRemoteResourcesButAllowAttributionLinks` (remote `url`/`tiles`/
  `sprite`/`glyphs` rejected, attribution-only link allowed).
- No test runs were possible on this VM (no Android SDK/JDK); the above is a reading of
  the tests, not a pass claim. CI on the PR head passed (see §3 head), which includes these
  tests — but that CI ran 22 Nov 2026 on head `7fb8b22`, not re-run here.

### 3.9 New branch findings

- **T4-m2 — tile server is never closed.** `MbtilesTileServer.close()` has **zero callers**:
  `AtlasHost` holds the server as a field and never closes it; no lifecycle hook exists.
  The `ServerSocket` stays bound for the app process lifetime, and `tileJsonUrl()` re-opens
  the SQLite DB (full `MbtilesValidator.validate`) on **every** style bind, including every
  `refreshBasemapState()` call. Also a fresh `SQLiteDatabase.openDatabase` per **tile
  request** (no pooling) in `route()`. Perf/resource hygiene, MINOR; fix in P3.
- **T4-m3 — post-install MBTiles revalidation is magic-bytes-only.** `styleFor()` (branch
  `OfflineBasemapStore.kt:283-300`) re-checks an installed MBTiles package by reading the
  first header bytes (`PmtilesFormat.kind(prefix) != MBTILES` → null) plus minimum size —
  it does **not** re-run `MbtilesValidator`. A DB whose SQLite header survives but whose
  `metadata`/`tiles` tables were dropped or corrupted after install still binds and serves
  (tile queries then return 404 per tile, i.e. blank map areas rather than an "unavailable"
  report). The PMTiles path, by contrast, revalidates the full header. MINOR (requires
  on-disk tampering of app-private storage, normally inaccessible to other apps), fix in P3.
- **T4-m6 — style remote-resource asymmetry.** MBTiles styles reject remote `url`/`tiles`/
  `sprite`/`glyphs` (branch `BasemapStyleValidator.kt`, `REMOTE_RESOURCE` regex) — but
  PMTiles styles get **no** equivalent check; a PMTiles style can still reference remote
  glyphs/sprites/tiles. The branch's own docs admit "full style-resource isolation" remains
  open (`docs/workchains/WO-017…`, `docs/OFFLINE_MODEL.md`). MINOR, fix in P3.
- **T4-m7 — no maximum size at the store level.** The 2 GiB ceiling lives only in
  `BasemapImport.stage()` (SAF path). `OfflineBasemapStore.install()` enforces only the
  1 KB minimum; a direct store caller (tests, future hosts, Wasm) could install an
  unbounded archive. MINOR.
- **T4-m8 — unrelated Robolectric bump bundled in the PR.** `app/build.gradle.kts`:
  Robolectric 4.13 → 4.14.1. Harmless, but it is scope creep in a basemap PR and it is the
  dependency the new `MbtilesOfflineTest` runs under. MINOR; suggest splitting or noting.
- **T4-m15 — loopback token is the only auth.** Any app on the device can reach
  `127.0.0.1:<port>`; the 32-hex token is unguessable but the port is discoverable
  (`/proc/net/tcp`). Threat model is weak (local apps only, token entropy 128 bit), but
  there is no per-request auth beyond the token and no token rotation on package change
  (`getOrPut` reuses the token per package id). MINOR.
- **Docs honesty (verified, positive):** the branch's own docs do not overclaim —
  `OFFLINE_MODEL.md` says "actual MapLibre rendering, offline restart, coverage behavior,
  and device lifecycle still need verification"; `WO-017` stays BLOCKED on "permitted
  sample/source and offline runtime evidence"; `OFFLINE_BASEMAP_LICENSING.md` states
  "The project has not established redistribution rights or verified a licensed fixture."
  The audit agrees; no doc-drift finding here beyond T4-m12 (below).

### 3.10 C12 verdict

**HELD, with corrections.** The validator is as thorough as claimed (all seven checks
verified), all three probed gaps are genuinely absent, the Y-flip is correct, the SAF/SHA-256/
2 GiB/24 h staging and `.tmp` + atomic-manifest install are verified, and the branch is
MERGEABLE/CLEAN with CI green. Corrections: absent `scheme` is accepted; cited store line
numbers drifted (`:99`/`:377-380` → `:166-167` staging, `:301-304` manifest on master).
New MINOR findings: tile-server lifecycle, magic-only post-install revalidation, style
asymmetry, no store-level max size, bundled Robolectric bump, token-only loopback auth.
One MAJOR (T4-M5): no `integrity_check` and no tile-content magic verification — a corrupt
or format-mismatched archive can install and serve wrong tiles. The PR is reviewable and
close, but T4-M5 + T4-m3 should land before or immediately after merge (see P3); merge
itself remains Glenn's call (D7).

---

## 4. C13 — Traffic (future) / weather (live)

### 4.1 Traffic — verified future/docs-only

- **Zero `traffic` hits in any `.kt` file** (case-insensitive grep over `*.kt`, repo-wide).
  Zero hits in `*.kts` as well.
- Docs hits, all non-implementations:
  - `docs/DATA_SOURCES.md:47-48` — "## Traffic (future) / - MnDOT freeway sensors/traffic
    data: research official developer API before implementation." (as claimed, verbatim).
  - `docs/PROVIDER_CONTRACTS.md:79-81` — `TrafficProvider (future)` contract stub:
    `incidents(bounds)` / `speeds(bounds)` signatures only, no implementation.
  - `docs/ADR/008-provider-contracts.md:3`, `docs/ARCHITECTURE.md:13,19` — provider
    *lists* naming traffic as a future plug-in.
  - `docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md:190,237` — DEC-009 "Weather forecast
    and traffic: build, retire, or defer?" (MP-10); "Build traffic, fares or accessibility-aware
    routing. Those are for DEC-009 or later work."
  - `docs/RENDERING_MODEL.md:18` — "Spatial index/filter for vehicles, stops, alerts,
    traffic" — an aspiration in a model doc, no code behind it.
  - `docs/SECURITY.md:22` — "HTTPS only for provider traffic" — the word "traffic" meaning
    network traffic; false positive.
  - `docs/blueprints/Metro_IntelliTrip_Master_Audit_UIUX_Recovery_Plan_2026-10-11.md:215,408`
    — "optional traffic" listed as a follow-on feature, twice.
- No `TrafficProvider` implementation, no MnDOT client, no traffic layer in the renderer,
  no traffic UI. The standing brief's "live weather and traffic" is wrong on traffic:
  **weather yes, traffic no** (as the handbook notes already corrected).

### 4.2 Weather — verified live, wired end-to-end (not dead code)

- Providers exist: `core/atlas-weather/.../NwsWeatherAlertProvider.kt`,
  `RainViewerRadarProvider.kt`, plus `WeatherLayerComposer.kt`, `WeatherHttpClient.kt`
  (common + `jvmMain`/`wasmJsMain` actuals), and tests (`WeatherProvidersTest.kt`,
  `NwsRegionalQueryTest.kt`).
- Wired in the app: `AtlasHost.kt:135` (`http = WeatherHttpClient.urlConnection()`),
  `:150` (`radar = RainViewerRadarProvider(http, WeatherRequestContext("rainviewer", USER_AGENT))`),
  `:152-154` (`weatherAlerts = NwsWeatherAlertProvider(http, WeatherRequestContext("nws", USER_AGENT))`).
- Called: `IntelliTripViewModel.loadRadar()` and `refreshWeatherAlerts()` (`:502`,
  `host.weatherAlerts.alerts(bounds).first()` — viewport-bounded, after a fix for the
  earlier national-sweep bug documented in the comment at `:493-500`); UI triggers at
  `MainActivity.kt:285-286,386`; radar toggle + alert count in `MapChrome.kt:385,388`;
  layers composed in `MapCanvas.kt:279-288` (`WeatherLayerComposer`, radar + alerts).
- **Caveat (T4-m12, MINOR):** RainViewer is **PROVISIONAL / RESEARCH-GATED** —
  `docs/DATA_SOURCES.md`: "terms, limits, suitability, licensing unconfirmed — see ADR-003.
  Viable for prototype/MVP adapter only, not an unquestioned production dependency."
  Only `radar.past` frames are used; `nowcast` is deliberately dropped. NWS requires an
  identifying `User-Agent`, which is supplied. The radar dependency's licensing is therefore
  live-but-unconfirmed, and the handbook's "weather is live" should carry that qualifier.

### 4.3 C13 verdict

**HELD.** Traffic: zero code, docs-only future. Weather: live and wired end-to-end.
One qualifier: RainViewer's provisional licensing status (T4-m12).

---

## 5. Findings list

### MAJOR (5)

**T4-M1 — Auto-refresh polling never stops when the app backgrounds.**
`IntelliTripViewModel.kt:643` (`refreshJob = viewModelScope.launch { while (isActive) … }`);
no `repeatOnLifecycle(STARTED)`, no `onStop` cancellation, no WorkManager/alarm alternative.
15 s HTTP polls to both RT endpoints continue indefinitely once the rider opts in.
Evidence: §1.1–1.2. Fix: P1.

**T4-M2 — GPS location updates never stop once started.**
`AndroidLocationProvider.kt` (5 s / 5 m `requestLocationUpdates`); `locationJob`
(`IntelliTripViewModel.kt:1019`) cancelled only by `stopFollowing()` (`:1058-1061`), which
has **zero callers repo-wide**; no lifecycle cancellation, no timeout. Evidence: §1.3.
Fix: P1.

**T4-M3 — 200 ms map glide loop runs while backgrounded.**
`MapCanvas.kt:194-223` (`while (true) { delay(200); pipeline.render(…); active.render(…) }`),
throttled to 250 ms by `RenderUpdateThrottle`; not lifecycle-gated; composition survives
backgrounding. CPU + GeoJSON serialization churn with the map paused. Evidence: §1.4.
Fix: P1.

**T4-M4 — Stale-vehicle flag is defeated in production; frozen buses render as live.**
`TransitRenderPipeline.kt:86-87`: `stale = maxOf(fetchedAt ?: updatedAt, updatedAt) <
snapshotAt - 60 s`, with `fetchedAt` refreshed every 15 s poll (`MapCanvas.kt:186,215`;
`IntelliTripViewModel.kt:302-311`). Per-vehicle `updatedAt` age is masked whenever
fetching succeeds. Unit test passes only because it omits `fetchedAt`
(`TransitRenderPipelineTest.kt:33-39,91-99`). Renderer greys stale icons instead of fading
opacity, and dims interpolated (moving) icons to 0.6 — inverted vs the book.
Evidence: §2.3. Fix: P2. **Sharpest finding in this track.**

**T4-M5 — MBTiles accepted without integrity or tile-content verification (PR #24).**
No `PRAGMA integrity_check` / `quick_check` anywhere on the branch; no PNG/JPEG/WebP/
protobuf magic check on tile bytes vs declared `format`. A bit-corrupt or
format-mismatched archive passes `MbtilesValidator` (schema + metadata + one non-null
tile) and is served tile-by-tile as the declared content type. Evidence: §3.3–3.4.
Fix: P3.

### MINOR (15)

**T4-m1 — Arrival-cue one-shot latch is dead code; cue repeats every GPS fix within 100 m.**
`IntelliTripViewModel.kt:130-134` documents a one-shot latch; `arrivalCuedJourneyId` is
written (`:573, :1074`) and never read; `ArrivalCue.playIfAllowed` (`ui/ArrivalCue.kt:10-27`)
has no latch. Tone (300 ms) + vibration (30 ms) fire per fix (up to every 5 s) inside the
radius. Also: cue is 100 m (not the book's 250 m), has no "2 stops remaining" rule, and only
works after a Locate Me tap. Fix: P4.

**T4-m2 — MBTiles loopback tile server is never closed; per-request DB open.**
`MbtilesTileServer.close()` has zero callers; `AtlasHost` never closes it; `ServerSocket`
bound for process lifetime. `route()` opens a fresh `SQLiteDatabase` per tile request;
`tileJsonUrl()` re-runs the full validator on every style bind. Fix: P3.

**T4-m3 — Post-install MBTiles revalidation is magic-bytes-only.**
Branch `OfflineBasemapStore.styleFor()` re-checks only the SQLite header magic + minimum
size; it does not re-run `MbtilesValidator`, unlike the PMTiles path which revalidates the
full header. A post-install corrupted DB still binds (tiles then 404 individually).
Fix: P3.

**T4-m4 — Validator accepts an absent `scheme`.**
Branch `MbtilesValidator.kt`: `isNullOrBlank() || equals("tms")`. Matches the MBTiles
default, but the "scheme must be TMS" claim is imprecise. Calibration only; no fix needed
beyond wording.

**T4-m5 — Validator has no per-tile zoom/row/column or coverage checks.**
No check that stored `zoom_level` ∈ declared range, `tile_row < 2^z`, or that the declared
zoom range has coverage beyond a single `LIMIT 1` tile. No `name` metadata requirement.
Fix: P3 (optional hardening).

**T4-m6 — Style remote-resource rejection applies to MBTiles styles only.**
Branch `BasemapStyleValidator.kt`: `REMOTE_RESOURCE` rejection is gated on
`format == MBTILES`; PMTiles styles can still reference remote glyphs/sprites/tiles.
Branch docs already flag "full style-resource isolation" as open. Fix: P3.

**T4-m7 — No maximum archive size at the store level.**
The 2 GiB ceiling exists only in `BasemapImport.stage()` (SAF path).
`OfflineBasemapStore.install()` enforces only the 1 KB minimum. Fix: P3.

**T4-m8 — Robolectric 4.13 → 4.14.1 bump bundled in PR #24.**
`app/build.gradle.kts`. Harmless scope creep in a basemap PR; split out or note.

**T4-m9 — Two staleness windows, and grey-not-fade.**
Render pipeline 60 s (`TransitRenderPipeline.kt:20`) vs departures-board 120 s
(`IntelliTripViewModel.kt:1187`); different semantics, no shared definition. Renderer maps
stale → grey `#9CA3AF`, interpolated → opacity 0.6 (`MapLibreMapRenderer.kt:458-466`) —
the book's opacity-fade-on-stale is not implemented as written. Fix with P2.

**T4-m10 — Vehicle interpolation is straight-line lerp, not along shapes.**
`TransitRenderPipeline.interpolate()` (`:113-141`) lerps lat/lon between snapshots; the
book's shape-following animation is unadopted (buses can cut across buildings between
polls). Only applied at INDIVIDUAL zoom. Fix: P5 (optional, larger).

**T4-m11 — No "2 stops remaining" alert; cue is distance-only.**
Verified by absence: no stop-count logic anywhere; the only arrival trigger is the 100 m
Haversine check (`IntelliTripViewModel.kt:1033`). Book gap, not a regression.

**T4-m12 — RainViewer radar is live but licensing-unconfirmed (PROVISIONAL).**
`docs/DATA_SOURCES.md` + ADR-003: terms/limits/licensing unconfirmed; MVP/prototype only.
The "weather is live" claim needs the qualifier. No code fix; decision for Glenn (D10
adjacent — traffic/weather scope).

**T4-m13 — C8 claim correction: lifecycle-aware collection exists for UI state.**
`MainActivity.kt:90` `collectAsStateWithLifecycle()` — the gap is that *jobs* aren't
lifecycle-bound, not that the codebase lacks lifecycle awareness. Correction to the
handbook notes, no code fix.

**T4-m14 — C12 claim correction: cited store line numbers drifted.**
`OfflineBasemapStore.kt:99,166-167,377-380` → actual: staging `:166-167` (master) /
`:186-187` (branch); manifest atomic move `:301-304` (master) / `:333-336` (branch);
`:99` is a doc comment, `:377-380` is `storageNameFor`/`generationToken`. Correction to
the notes, no code fix.

**T4-m15 — Loopback tile-server token is the only auth.**
Any on-device app can reach `127.0.0.1:<ephemeral-port>`; security rests on the 32-hex
(128-bit) token, which is never rotated per package (`getOrPut`). Weak threat model
(local apps only); note and optionally rotate on reinstall. Fix: P3 (optional).

---

## 6. Draft plan sketches (per MAJOR fix)

### P1 — Lifecycle-gate all background work (fixes T4-M1, T4-M2, T4-M3)

- **Scope:** one work item; the three background legs share a single gate. Bind
  `refreshJob` + `locationJob` + the MapCanvas glide loop to `STARTED` (book rule:
  `repeatOnLifecycle(Lifecycle.State.STARTED)` for polling; equivalent lifecycle-aware
  collection/cancellation for location and glide). Also wire a real stop for location
  (give `stopFollowing()` a caller — e.g. a "Stop following" affordance and/or
  `ON_STOP` cancellation — or delete it if no stop affordance is wanted).
- **Files to touch:** `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt`
  (refresh/location job lifecycle; `stopFollowing` wiring), `MainActivity.kt` (lifecycle
  owner / `repeatOnLifecycle` host — note: PR #24 touches this file only in a comment, but
  any P1 edit must rebase on/after PR #24), `app/src/main/java/com/intellitrip/ui/MapCanvas.kt`
  (glide-loop lifecycle gate — check `LocalLifecycleOwner` is already in scope there, it is,
  `:18-19,126-127`), `AndroidLocationProvider.kt` (only if a stop/timeout needs provider
  support — likely not). **Do not touch** `PollingGtfsRealtimeClient.kt` (its 10 s loop is
  fine once the collector is lifecycle-bound; `.first()` per refresh stays).
- **Acceptance criteria:** (1) with auto-refresh on, backgrounding the app stops RT HTTP
  traffic within one poll interval (verify by logcat/network inspection on device — no
  request after `ON_STOP`); (2) foregrounding resumes polling without user action;
  (3) tapping Locate Me then backgrounding stops GPS updates (verify via `adb` location
  / battery stats); (4) glide loop issues no `pipeline.render` while stopped (log or
  counter); (5) `stopFollowing()` has a caller or is deleted; (6) existing JVM tests
  unaffected (lifecycle gating is Android-side; add a Robolectric test asserting
  `refreshJob` cancellation on `ON_STOP` if the harness supports it).
- **Verification:** JVM/host-testable in part (job-cancellation logic can be unit-tested
  with a `TestScope`/fake lifecycle); **device-only** for the real proof (background
  network/GPS cessation, battery impact). No Gradle run was possible here.
- **Decision:** feeds D4 (RT freshness / `repeatOnLifecycle` half). Glenn's call.

### P2 — Make stale-vehicle dimming real (fixes T4-M4, T4-m9)

- **Scope:** change the stale predicate so a per-vehicle old `updatedAt` cannot be masked
  by a fresh fetch. Minimal shape: `stale = vehicle.updatedAt < snapshotAt - threshold`
  (drop the `maxOf(fetchedAt, …)`), keeping `fetchedAt` only for the "no fetch at all"
  case (feed-level staleness — e.g. stale if `fetchedAt` itself is older than the
  threshold, which is the frozen-feed case from C3). Unify the threshold: decide one
  number (book 90 s / pipeline 60 s / board 120 s) or document why render and board differ.
  Renderer: implement the book's opacity fade for stale (or document the grey convention
  as the deliberate alternative — but then the "dimming" claim must say grey, not fade).
  Add a regression test that passes `fetchedAt = now` with a 10-minute-old vehicle and
  asserts `stale == true` (the exact case the current test misses).
- **Files to touch:** `core/atlas-map/.../TransitRenderPipeline.kt` (predicate),
  `core/atlas-map/.../RenderModels.kt` (only if the stale signal shape changes),
  `core/atlas-map-android/.../MapLibreMapRenderer.kt` (opacity expression),
  `core/atlas-map/src/commonTest/.../TransitRenderPipelineTest.kt` (regression test with
  `fetchedAt` set), `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (only if
  unifying with the 120 s board window). **No overlap with PR #24 files** (all `core/atlas-map*`
  + tests; PR #24 touches `core/atlas-offline` and `app` basemap files only).
- **Acceptance criteria:** (1) vehicle with `updatedAt = now - 10 min`, `fetchedAt = now`
  → `stale == true`, grey/faded icon; (2) fresh vehicle → `stale == false`, full colour;
  (3) frozen feed (no fetch for > threshold) → all vehicles stale / board falls back to
  Schedule (ties to C3 feed TTL); (4) new unit test pins the `fetchedAt`-set case;
  (5) threshold documented in one place.
- **Verification:** **JVM/host-testable** — `TransitRenderPipeline` is pure Kotlin
  (`commonTest`); the regression test runs on JVM with no device. Renderer opacity
  expression needs a device/emulator eyeball (or Robolectric style assertion if the
  harness supports it). No Gradle run was possible here.

### P3 — Harden the MBTiles path (fixes T4-M5; also T4-m2, T4-m3, T4-m6, T4-m7, T4-m15)

- **Scope:** (a) run `PRAGMA integrity_check` (or `quick_check`) in `MbtilesValidator`
  and reject on any non-`ok` row; (b) verify the first tile's bytes against the declared
  `format` (PNG `89 50 4E 47`, JPEG `FF D8 FF`, WebP `RIFF…WEBP`, pbf gzip `1F 8B` or
  protobuf — sample more than one tile if cheap); (c) re-run the full `MbtilesValidator`
  in `styleFor()` for installed MBTiles packages instead of magic-only; (d) close the
  `MbtilesTileServer` on host teardown (or document process-lifetime ownership) and reuse
  one SQLite connection per archive instead of per-request open; (e) extend the
  remote-resource rejection to PMTiles styles (or document the asymmetry as accepted);
  (f) enforce the 2 GiB ceiling in `OfflineBasemapStore.install()` as well as SAF staging;
  (g) optional: rotate the loopback token on reinstall; split the Robolectric bump out
  of the basemap PR.
- **Files to touch:** **all inside PR #24's file set** — `app/.../MbtilesValidator.kt`,
  `app/.../MbtilesTileServer.kt`, `app/.../AtlasHost.kt` (server lifecycle),
  `core/atlas-offline/.../OfflineBasemapStore.kt` (`styleFor`, `install` max size),
  `core/atlas-offline/.../BasemapStyleValidator.kt` (PMTiles remote check),
  `app/src/test/.../MbtilesOfflineTest.kt` + `OfflineBasemapStoreSecurityTest.kt`
  (corrupt-file, wrong-format, oversized, token-abuse tests). **This plan must be sequenced
  against PR #24: either land as a follow-up commit on the PR branch before merge, or as a
  separate PR rebased on it — do not build it as a parallel branch touching the same files.**
- **Acceptance criteria:** (1) a DB failing `integrity_check` is rejected at import with a
  visible reason; (2) a `format=png` archive whose tiles are not PNG is rejected;
  (3) a post-install corrupted MBTiles package is reported unavailable at startup, not
  bound; (4) tile server closed on host teardown (no leaked `ServerSocket`); (5) new tests
  cover corrupt / wrong-format / oversized / tampered-after-install; (6) no regression in
  the 4 existing `MbtilesOfflineTest` cases.
- **Verification:** **JVM/host-testable** — validator + store tests are Robolectric/JVM
  (`MbtilesOfflineTest` already runs under Robolectric; `integrity_check` via
  `SQLiteDatabase` works there). **Device-only:** actual MapLibre rendering of an MBTiles
  basemap, offline restart, coverage behaviour (already flagged as unverified in the
  branch's own docs). No Gradle run was possible here.

### P4 — Fix the arrival-cue latch (fixes T4-m1)

- **Scope:** read `arrivalCuedJourneyId` in the cue path: set it to the journey id on first
  cue and skip subsequent cues for that journey until `planJourney`/`selectJourney` resets
  it (the reset sites already exist at `:573` and `:1074`). Alternatively move the latch
  into `ArrivalCue` itself. Keep the 100 m threshold unless Glenn wants the book's 250 m
  (calibration decision, not a bug). Consider also gating the cue on "journey selected"
  being visible in the UI, and documenting the Locate-Me dependency.
- **Files to touch:** `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (cue site
  `:1022-1036` + latch field `:134`), `app/src/main/java/com/intellitrip/ui/ArrivalCue.kt`
  (only if the latch moves there). **No overlap with PR #24 files.**
- **Acceptance criteria:** (1) standing within 100 m of the destination produces exactly
  one tone+vibrate per selected journey; (2) selecting a different journey re-arms;
  (3) re-planning re-arms; (4) silent mode still suppresses; (5) unit test with a fake
  clock/location pins the one-shot behaviour.
- **Verification:** **JVM/host-testable** for the latch logic if extracted to a pure
  function; **device-only** for the audible/vibration behaviour. No Gradle run here.

### P5 — Shape-following vehicle animation (fixes T4-m10; optional, larger)

- **Scope:** replace/augment the straight-line lerp in `TransitRenderPipeline.interpolate()`
  with projection onto the vehicle's `shape_id` polyline (nearest-segment projection +
  along-track advance), falling back to lerp when no shape is available. This is the book's
  Pack 8 rule; it is a rendering-quality item, not a correctness bug — sequence after
  P1/P2. Requires the pipeline to receive the shape for each vehicle's trip (plumbing
  through `RenderInput`).
- **Files to touch:** `core/atlas-map/.../TransitRenderPipeline.kt`, `RenderModels.kt`
  (`RenderInput` shape plumbing), `core/atlas-map/src/commonTest/.../TransitRenderPipelineTest.kt`,
  `app/src/main/java/com/intellitrip/ui/MapCanvas.kt` (pass shapes). **No PR #24 overlap.**
- **Acceptance criteria:** (1) a vehicle interpolating along a curved shape stays on the
  polyline (unit test with a bent shape); (2) fallback to lerp when shape missing;
  (3) no frame-rate regression at INDIVIDUAL zoom (device check).
- **Verification:** **JVM/host-testable** (pure-Kotlin pipeline + tests); device-only for
  frame rate. No Gradle run here.

---

## 7. Method & limits

- Read in full first: `~/workspace/research_notes/transit-gtfs-multimodal-routing-master-handbook-notes.md`
  (Pack map, 22-row decoder, C1–C13, D1–D10).
- Repo state at audit time: master 55eb754, clean tree, `git status` clean; PR #24 read via
  `git show origin/feat/mbtiles-offline-basemap:<path>` and `git diff master...origin/feat/mbtiles-offline-basemap`
  (master never checked out over); PR state/CI verified live via `gh pr view 24` /
  `gh pr checks 24` (OPEN, MERGEABLE/CLEAN, 725+/114-, CI pass run 45051171535).
- Greps run repo-wide: `repeatOnLifecycle`, `GlobalScope`, `ForegroundService` /
  `startForeground`, `collectAsStateWithLifecycle`, `WorkManager`/`AlarmManager`,
  `GeofencingClient`/geofenc, `traffic` (`.kt` / `.kts` / `docs/`), `stopFollowing`,
  `integrity_check`/`quick_check`/`attribution`/`license`/`magic` (branch files),
  `stale`/`dim`/`opacity`/`interpolat` (map modules).
- **Not done / not claimed:** no Gradle build, no `jvmTest`, no Robolectric run, no
  connected-device run (no Android SDK/JDK on this VM — per AGENTS.md the build needs
  Android Studio / cmdline tools + JDK 17). No test is claimed passed. Battery impact,
  OS background throttling, MapLibre MBTiles rendering, and audible-cue behaviour are all
  **untested** and labelled as such where they appear. Line numbers are from the files as
  read at 55eb754 (master) and `7fb8b22` (PR #24 branch) on 5 Dec 2026.
- No files outside this report were written. No commits, pushes, merges, or PRs were made.
  Glenn is sole merge authority; D7 (PR #24 merge now vs hold for audit) is his call —
  this track's recommendation: the PR is close and CI-green, but land P3(a)–(c) (integrity
  check, tile-magic check, full post-install revalidation) before or immediately after
  merge, and sequence P1 (lifecycle gating) as the next work item since it covers the
  three background-drain majors together.
