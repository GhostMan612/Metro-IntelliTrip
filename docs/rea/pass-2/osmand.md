# REA Pass 2 — Deep Pass: OsmAnd (candidate #7)

- **Target (Metro):** GhostMan612/Metro-IntelliTrip, master `9685075`, Apache-2.0.
- **Candidate:** https://github.com/osmandapp/OsmAnd
- **Pass 1 rank:** #7 (6,179 stars, pushed 2026-12-07). Pass 1 did NOT deep-read it; this is the first deep pass.
- **Date of this pass:** 2026-12-07 (America/Chicago).
- **Binding rule, applied throughout:** ALL patterns IDEAS-ONLY. GPLv3 code cannot be copied into Apache-2.0 Metro; artwork under CC-BY-NC-ND 4.0 cannot be reused at all. **No upstream source is pasted in this file** — patterns are paraphrased, with file/line-level pointers so a reader can re-verify against the live repo. No builds, commits, pushes, PRs, or merges were done. Metro paths were verified against the saved master tree `metro-tree-9685075.txt` and, for request defaults, against live `gh api` reads of Metro master.

## 1. License — re-verified live from LICENSE file text

- **Upstream HEAD checked:** `f16205b8c032abc4ff7fd20a9a388fdaa7895d0e`, committed 2026-12-07T19:16:26Z, "Merge pull request #27452 from osmandapp/cleanup/remove-low-value-tests". Repo `pushed_at` 2026-12-07T19:57:55Z; 6,179 stars; default branch `master`.
- **LICENSE file:** blob SHA `54072109bde455fddd9cb03aa4ba55c9983076ae`, 18,882 bytes, read in full via the GitHub contents API. GitHub's API license field reports `Other` / `NOASSERTION` — the API cannot classify this custom multi-license text; the file text itself governs.
- **Verdict: IDEAS-ONLY (hard).**
  - **Code: GPLv3.** "The code in this repository is covered by GPLv3 (for code)", copyright 2010–2026 OsmAnd BV. Covers the Android app, OsmAnd-java, OsmAnd-core, OsmAnd-misc, OsmAnd-tools, OsmAnd-resources.
  - **Artwork / UI design / UX (layouts, icons): CC-BY-NC-ND 4.0.** Non-commercial, no-derivatives — unusable for Metro in any form, including as design reference copied into Metro's UI. Additional restriction in the same file: publishing an application that uses OsmAnd's UI/UX to Google Play, Amazon Market, or the Apple Store requires written permission.
  - **Further splits inside the file (do not cherry-pick):** some artwork is under a proprietary license; generated TTS voice files are proprietary; fonts are Apache 2.0 (Google Fonts); map icons are mostly public domain / CC-0 / CC BY-SA 2.0; Qt integration is LGPL (dynamic linking); some libraries are Apache/BSD/LGPL as listed. OSM data itself is separate (ODbL).
  - **Trap — do not treat as a loophole:** the LICENSE says "All pull requests are accepted under MIT License." That describes the inbound contribution terms; it does not relicense the repository. The code as distributed remains GPLv3. Nothing from this repo may be copied into Metro.
- **Companion repo checked for the routing profile:** the foot-routing profile (`routing.xml`) does not live in `osmandapp/OsmAnd` — it lives in `osmandapp/OsmAnd-resources`, `routing/routing.xml` (blob SHA `54bc501a14fa391965746d4a0af3e10fec02a367`, 151,793 bytes, 3,427 lines). HEAD checked: `47ccd12dac6a9d4748cd18f0a9614843d45f73cb`, 2026-12-07T16:36:02Z, "Merge pull request #1608 from osmandapp/r5.5". Same GPLv3/CC-BY-NC-ND split applies (it is the `OsmAnd-resources` tree named in the LICENSE).

## 2. What was read directly (vs. search-index)

All findings below come from direct file reads via the GitHub contents/trees API at the HEAD above — not from web search. Files read in full or in targeted sections (paraphrased here):

- `OsmAnd-java/src/main/java/net/osmand/router/` — `RoutingConfiguration.java` (557 lines), `GeneralRouter.java` (1,355), `TransportRoutePlanner.java` (857), `TransportRoutingConfiguration.java` (175), `TransportRoutingContext.java` (172), `VehicleRouter.java` (107), `RoutePlannerFrontEnd.java` (943), `BinaryRoutePlanner.java` (1,277), `RoutingContext.java` (1,008), `GpxRouteApproximation.java` (header only).
- `OsmAnd/src/net/osmand/plus/download/` — `DownloadIndexesThread.java` (779), `DownloadValidationManager.java` (277), `OutdatedIndexesCollector.java` (272), `DownloadFileHelper.java` (473), `DownloadService.java` (89), `DownloadOsmandIndexesHelper.java` (grep only), `local/LocalIndexHelper.java` (292). Directory listing of `download/` and `download/local/`.
- `OsmAnd/src/net/osmand/plus/routing/` — `RoutingHelper.java` (1,053), `VoiceRouter.java` (1,008), `data/AnnounceTimeDistances.java` (targeted sections). Directory listing of `routing/`.
- `OsmAnd-resources/routing/routing.xml` — pedestrian profile and its speed/obstacle tables (targeted sections).
- Metro (live master reads + saved tree): `StaticNetworkPlanner.kt`, `TransferConfidenceScorer.kt`, `WalkEstimate.kt`, `OfflineBasemapStore.kt`, `BasemapPolicy.kt`, `ArrivalCue.kt`, `ArrivalGate.kt`, `GeoMath.kt` (walk speed), `Journey.kt` (`TripPlanRequest` defaults).
- GitHub code search returned empty results for this repo in this session; it was not relied on. One `git/trees` call failed once with a TLS handshake timeout (transient, not a 429); the file it concerned (`routing.xml` in-repo) was resolved by the other lookups above. **No HTTP 429 was encountered.**

## 3. Walk routing — how foot routing is computed and costed

OsmAnd foot routing is a time-weighted A* over a compiled OSM street graph (its `.obf` binary map files), driven by a declarative XML profile. Metro has no street network and must never draw a made-up walking route (see `WalkEstimate.kt` header) — so every item below is a calibration or design idea, never a code import.

### 3.1 Pedestrian profile (`routing.xml`, pedestrian profile; OsmAnd-resources)

- **Speeds (km/h): min 2, default 4, max 10.** Default foot speed is therefore ~1.11 m/s. Speeds are clamped into that band per way (see 3.2).
- **Turn behaviour for foot:** sharp-turn and slight-turn penalties are zero; the reverse-direction penalty is 10 s (the generic default is 60 s — the profile comment says turning around on foot costs almost no time); one-way awareness is off; restriction awareness is off.
- **A\* heuristic coefficient 1.2** for the pedestrian profile (generic default 1.0).
- **User parameters (toggles in the profile):** avoid ferries / motorways / tunnels / stairs / unpaved; allow private access; allow via ferrata; use elevation data (default on); relief-smoothness preference (plains vs hills); prefer hiking routes; prefer tactile paving.
- **Access rules:** ways are allowed or forbidden by tag tests, in order — e.g. proposed/under-construction ways, `foot=no`, `access=no`/`private` are excluded; `foot=yes/permissive/designated/destination/official` admitted; railway/public-transport platforms admitted (relevant: platforms are walkable surfaces for a transit rider).

### 3.2 Cost model (`GeneralRouter.java`, `BinaryRoutePlanner.java`, `RoutingConfiguration.java`)

- **Per-segment speed = rule-derived speed × priority factor, clamped to [minSpeed, maxSpeed].** The XML profile supplies a speed factor per way type and a separate priority multiplier; the engine multiplies them and clamps.
- **Surface speed factors (pedestrian):** unpaved surfaces (dirt, earth, gravel, grass, ground, mud, sand, laterite, clay, pebblestone) run at 0.1×; fine gravel 0.4×; steps, footways, paths, pedestrian areas and living streets 1.2×; elevators 1.25×.
- **Obstacle time (seconds added per point):** traffic signals 5 s; unmarked crossings 10 s; uncontrolled crossings 5 s; signalled crossings 30 s; generic crossings 5 s; fords 5 s; railway crossings / level crossings 5 s.
- **Routing obstacles (time penalties or bans):** `foot=no` is a ban; `foot=destination` costs 120 s; `access=private` costs 180 s; `access=destination` costs 120 s. Elevation obstacles from SRTM/ASTER/EU-DEM apply when the elevation option is on.
- **A\* priority:** cost = `heuristicCoefficient × distanceToEnd + distanceFromStart`, where the "distances" are accumulated time costs (segment time + obstacle seconds + transition/turn penalties). Segment time itself is length divided by the rule-derived speed.
- **Supporting knobs:** memory limits (30 MB Java / 256 MB native defaults), tile-load zoom 16, recalculation distance 20 km, direction-point radius 30 m, step approximation 100 m–3 km.

### 3.3 Transit walk legs (`TransportRoutePlanner.java`, `TransportRoutingConfiguration.java`) — the closest analogue to Metro

This is OsmAnd's public-transport router (offline, over OSM transport data — not GTFS). Its walk handling is directly comparable to Metro's transfer walks:

| Parameter | OsmAnd value | Metro value (verified) |
|---|---|---|
| Walk speed, transit context | 1.0 m/s (3.6 km/h) | 1.35 m/s (`GeoMath.WALK_SPEED_METERS_PER_SECOND`; `TripPlanRequest.walkSpeedMetersPerSecond` default 1.35) |
| Walk speed, pure foot routing | ~1.11 m/s (4 km/h default) | same 1.35 m/s (Metro has one pace) |
| Walk radius to first/last stop | 1,500 m (`walkRadius`, code comment queries "3000?") | 2,000 m (`maxWalkMeters` default; `WalkEstimator.MAX_WALKABLE_METERS` 2,000) |
| Walk radius between stops (transfer) | 300 m (`walkChangeRadius`) | no separate radius — same 2,000 m limit applies |
| Max changes (transfers) | 2 (`maxNumberOfChanges`) | default 1 (`maxTransfers ?: 1` in `StaticNetworkPlanner`) |
| Stop dwell allowance | 30 s default (`getStopTime`) | GTFS times; no fixed dwell |
| Boarding allowance | 150 s / 2.5 min default (`getBoardingTime`) | no fixed boarding allowance; `TransferConfidenceScorer` bands at 2 min (tight) / 5 min (comfortable) |
| Change allowance | 240 s / 4 min default (`getChangeTime`) | GTFS `transfers.txt` `minTransferSeconds` + scorer bands |
| Results limit | 50 (`ptLimitResultsByNumber`); optimal-results bound scales as 25 × limit × changes | 5 journeys (`maxJourneys`), 400 candidates, 12 stops per end, 120 two-transfer candidates, 180-min departure window |
| Alt-route walk pruning | drop alternatives whose walk distance exceeds 3× the fastest route's walk (`increaseForAltRoutesWalking`); merge routes whose stops differ by ≤120 m / summed ≤300 m | no walk-based pruning |

All four time allowances (stop / boarding / change / per-route-type speed) are resolved from the routing rules per route type and cached; the walk speed itself can be overridden from router XML attributes. The planner also prunes any transit option whose total time exceeds the all-walk time for the same distance.

### 3.4 Findings → Metro file mappings (IDEAS-ONLY)

- **F1 — Pace comparison, three-way.** OsmAnd uses 1.11 m/s for foot routing but 1.0 m/s for transit walks; Metro uses 1.35 m/s everywhere. Metro's pace is the fastest of the three. *Idea:* record the comparison in the planner's calibration notes; consider whether transfer walks should use a slower, conservative pace than the headline walk estimate. *Touches:* `core/atlas-routing/.../StaticNetworkPlanner.kt`, `core/atlas-domain/.../GeoMath.kt`, `app/.../WalkEstimate.kt`. No change proposed here; RAPTOR D5 is open and must not be settled by this pass.
- **F2 — Separate transfer-walk radius.** OsmAnd caps inter-stop transfer walks at 300 m while allowing 1,500 m access/egress walks. Metro applies one 2,000 m limit to both. *Idea:* split the radius (access/egress vs transfer) as an explicit RAPTOR D5 design question. *Touches:* `core/atlas-domain/.../Journey.kt` (`TripPlanRequest.maxWalkMeters`), `core/atlas-routing/.../StaticNetworkPlanner.kt` (`nearestStops`, transfer expansion).
- **F3 — Walk-baseline pruning.** OsmAnd drops a transit option when walking the whole way is faster, and prunes alternatives at 3× the best walk distance. *Idea:* a "don't offer transit when walking wins" planner rule, plus walk-distance-based alternative pruning, as a candidate for the static planner's candidate filter. *Touches:* `core/atlas-routing/.../StaticNetworkPlanner.kt`.
- **F4 — Fixed boarding/change allowances as calibration cross-check.** OsmAnd's 150 s boarding / 240 s change defaults vs Metro's GTFS `minTransferSeconds` + 2/5-min confidence bands. *Idea:* cross-check Metro's tight/comfortable bands against these fixed allowances when D5 is decided; consider per-mode boarding times (bus vs rail) as a design question. *Touches:* `core/atlas-routing/.../TransferConfidenceScorer.kt`, `core/atlas-routing/.../StaticNetworkPlanner.kt`.
- **F5 — Obstacle/penalty table for walks.** OsmAnd prices crossings (5–30 s), signals, stairs and surface quality into walk time. Metro prices walks as straight-line distance ÷ pace only. *Idea (spec-only, no data source):* a small explicit penalty table for transfer walks is only implementable if Metro ever gains a street/crossing data source; until then it is a documented limitation, not a build item. *Touches:* `core/atlas-routing/.../StaticNetworkPlanner.kt` (transfer-walk costing), `core/atlas-routing/.../TransferConfidenceScorer.kt`.
- **F6 — Walk preferences.** OsmAnd exposes avoid-stairs / avoid-unpaved / prefer-tactile-paving toggles; Metro's step-free handling is a binary gate (audit M12 / Plan L). *Idea:* user-facing walk preferences (notably avoid-stairs) as a future `TripPlanRequest` field. *Touches:* `core/atlas-domain/.../Journey.kt` (`TripPlanRequest`), `core/atlas-routing/.../StaticNetworkPlanner.kt`.
- **F7 — Time-weighted edge cost with priority multiplier.** OsmAnd's per-segment cost (rule speed × priority, clamped) is the general shape of "edge weight = time × preference". *Idea:* if RAPTOR D5 ever weights transfer edges, this is the reference shape. *Touches:* `core/atlas-routing/.../StaticNetworkPlanner.kt`. No code, no formula copied.

## 4. Offline tile / map-file management

OsmAnd's offline unit is a per-region binary map file (`.obf`, plus SQLite tile stores, voice packs, fonts, travel guides), downloaded from OsmAnd's own index, not MBTiles/PMTiles. The management lifecycle is the transferable part; the format is not.

### 4.1 How it works (paraphrased)

- **Catalogue:** `DownloadOsmandIndexesHelper` fetches the server index list over the network; if the fetch fails it falls back to an empty list (plus locally generated TTS voice entries) and sorts it — a failed catalogue fetch degrades to "nothing to offer", not an error state.
- **Pre-flight gate chain** (`DownloadValidationManager`, in order): (1) free-version region check — new maps for a second region are refused on the free tier, but updates to maps already on the device always go through; (2) internet check; (3) free-space check computed as a **delta** (new file size minus the size of the existing file being replaced); only then does the download run. Voice-only assets can bypass the internet check (copied from bundled assets).
- **Resumable download** (`DownloadFileHelper`): uses HTTP `Range` (`bytes=<already-read>-<end>`) and expects HTTP 206 Partial; a non-206/200 response is a failure. Progress is reported to the UI during the transfer.
- **Foreground service + UI events** (`DownloadService`, `DownloadIndexesThread.DownloadEvents`): downloads run under a foreground service while active; the UI is told about list updates, in-progress state, errors, and completion. A queue of items can download in sequence.
- **Replace-after-success:** the old file is only deleted after the new file installs successfully (pending-deletion bookkeeping keyed by target file; a failed item leaves the old file in place and drops its pending deletion).
- **Outdated detection** (`OutdatedIndexesCollector`): compares the server index date for each item against the local file's last-modified date (formatted through the resource manager's date format), preferring the date of the *activated* copy over a merely present copy; items with no local file are not outdated; results are grouped by region and type, with activated-outdated items listed separately.
- **Local inventory scan** (`LocalIndexHelper`): scans the app's data directories per content type (binary maps, SQLite tile stores, voices, fonts, travel guides), building the on-device list from the filesystem — so side-loaded files are discovered, not just ones the app installed.
- **Live/delta updates:** a "live updates" grouping exists in the local-downloads UI (`local/dialogs/LiveGroupItem.java`), but the delta-download path itself was **not traced in this pass** — see §7 (unverified).

### 4.2 Findings → Metro file mappings (IDEAS-ONLY)

- **F8 — Pre-flight space check as a delta.** Metro validates package format before install (`OfflineBasemapStore.install` rejects bad PMTiles headers / bad styles; MBTiles requires host validation) but the space question is separate. *Idea:* add a net-space pre-flight (new size minus replaced-file size) to the install path. *Touches:* `core/atlas-offline/.../OfflineBasemapStore.kt` (`install`), `core/atlas-offline/.../BasemapPolicy.kt`.
- **F9 — Resumable downloads via HTTP Range.** Metro's feed/basemap fetching has no verified resume behaviour in the files read. *Idea:* Range-resume (expect 206, fall back to full re-download) for large offline packages and GTFS archives. *Touches:* `core/atlas-gtfs-static/.../GtfsFeedAcquirer.kt`, `core/atlas-offline/.../OfflineBasemapStore.kt`. (Metro feed-fetch code was not deep-read here; verify current behaviour before speccing.)
- **F10 — Replace-after-success (atomic replacement).** OsmAnd deletes the old map only after the new one is installed — the same guarantee Metro's feed refresher/snapshot store aims at. *Idea:* alignment check, not a change — confirm Metro's basemap install offers the same guarantee (old package stays usable if the new install fails). *Touches:* `core/atlas-offline/.../OfflineBasemapStore.kt`, `core/atlas-gtfs-static/.../StaticFeedRefresher.kt`, `core/atlas-gtfs-static/.../StaticFeedSnapshotStore.kt`.
- **F11 — Date-based staleness with two-tier local dates.** OsmAnd compares server date vs local last-modified, preferring the activated copy's date. *Idea:* a nuance for Metro's staleness model — distinguish "installed and active" from "present on disk" when ageing a package. *Touches:* `core/atlas-offline/.../StalenessModel.kt`, `core/atlas-offline/.../OfflineRegistry.kt`.
- **F12 — Filesystem scan vs manifest.** OsmAnd discovers on-device maps by scanning directories; Metro trusts its manifest (`OfflineBasemapStore.packages()`), and notes a manifest "only proves the package was valid at install time". *Idea:* a scan-based reconciliation (or at least a manifest-vs-disk audit) so manually placed or externally modified packages are noticed. *Touches:* `core/atlas-offline/.../OfflineRegistry.kt`, `core/atlas-offline/.../OfflineBasemapStore.kt`.
- **F13 — Catalogue-fetch failure degrades to empty, not error.** OsmAnd treats an unreachable index as "no updates available". *Idea:* same posture for Metro's feed/basemap catalogue failures — loud in diagnostics (QA D15 receipts), quiet in the rider-facing list. *Touches:* `core/atlas-gtfs-static/.../GtfsFeedAcquirer.kt`, `core/atlas-offline/.../BasemapPolicy.kt` (degraded behaviour is already Metro's stated policy: say the package is missing instead of showing a blank canvas).
- **F14 — Free-tier carve-out pattern (not for Metro's licensing, for its update policy).** OsmAnd always allows updates to already-installed maps even when new-region downloads are gated. *Idea:* the general principle — updates to what the user already has must never be blocked by a quota/gate that governs new acquisitions — is worth stating in Metro's offline policy if any download gating is ever introduced. *Touches:* `core/atlas-offline/.../BasemapPolicy.kt`.

## 5. GPX / track handling

**No mapping to any Metro surface — assessed, not deep-read.**

- The track subsystem (`OsmAnd/src/net/osmand/plus/track/`, ~40 files) covers GPS track recording, track appearance, splitting by interval, statistics cards, and 3D visualisation. The router side has `GpxRouteApproximation` / `GpxPointsMatchApproximation` / `GpxMultiSegmentsApproximation`, which snap a recorded GPX track onto the road graph (map-matching) so a track can be followed as a route.
- Metro has no GPX input, no track recording, no map-matching, and no "follow a recorded track" feature; its journey geometry comes from GTFS shapes and the planner. Nothing here touches a Metro file. Only the directory listing and one file header were read; no deeper GPX read was justified.
- The one adjacent idea is negative: Metro's deliberate rule (never draw a made-up walking route) is the correct counterpart to OsmAnd's track-snapping — if Metro ever accepts a user track, it would need OsmAnd-style snapping against a real network, which it does not have. No action.

## 6. Navigation / arrival UX — only where it maps to Metro's arrival-cue latch

OsmAnd is a turn-by-turn navigator; Metro is a transit rider app with a single arrival cue. Only the arrival-gating mechanics transfer.

### 6.1 How OsmAnd decides "arrived" (`RoutingHelper.java`, `VoiceRouter.java`, `AnnounceTimeDistances.java`)

- **Two-condition gate.** The destination counts as reached only when (a) route progress is within the last few route nodes AND (b) the live position is within the arrival distance of the final point. Intermediate waypoints use the same distance test against the next intermediate point.
- **Arrival distance is speed-derived, not fixed:** `max(positioning tolerance, defaultSpeed × 5 s) × user factor`. For a pedestrian at ~4 km/h that is ~6 m, floored by the positioning tolerance (~12 m per the code comments). Every other announcement radius is likewise time-based: prepare 115 s, turn-in 22 s, off-route 20 s, point-approach 15 s / 60 s, alarms 7 s / 12 s. A "turn now" distance uses a speed-dependent lead time (about 2 s for a pedestrian).
- **One-shot semantics, twice over.** A `routeWasFinished` flag is set when the route finishes and is explicitly reset when a new route starts, with a code comment that this prevents stale "arrived" state leaking into the next session. Separately, the voice router keeps a `playedAndArriveAtTarget` flag so the "and arrive at destination" prompt plays once. Finishing a route clears the current route, exits following mode, notifies listeners, and records the last routing mode.
- **Voice staging:** the final prompt is composed as "go ahead … and arrive at <destination>", with the destination name repeated after motorway tolls (a recorded bug fix) and a distance always attached to the arrival announcement (another recorded fix). Intermediate arrivals get a toast plus a voice "arrived at intermediate point" and the waypoint is removed from the list.
- **Off-route:** the off-route radius is speed × 20 s; leaving it triggers recalculation (`RouteRecalculationHelper`). Metro has no off-route concept (no live street-route following) — no mapping.

### 6.2 Findings → Metro file mappings (IDEAS-ONLY)

- **F15 — Progress-plus-proximity gate (strongest arrival finding).** Metro's `ArrivalGate` fires on proximity alone (100 m + high-accuracy fix + one-shot per journey). A rider passing within 100 m of the destination on an earlier leg — e.g. a loop route, or a transfer stop near the destination — can trip it early. OsmAnd additionally requires being at the end of the route. *Idea:* add a progress condition to `ArrivalGate` (e.g. only arm the cue once the rider is on the final leg / past the final boarding), keeping the 100 m + accuracy + one-shot conditions. *Touches:* `app/src/main/java/com/intellitrip/ArrivalGate.kt`, `app/src/main/java/com/intellitrip/ui/ArrivalCue.kt`, tests `app/src/test/.../ArrivalGateTest.kt`, `ArrivalCueWiringTest.kt`.
- **F16 — Time-based, speed-scaled arrival radius.** OsmAnd's arrival radius is ~5 s of travel at current speed (~6–12 m on foot); Metro's is a fixed 100 m, which at Metro's 1.35 m/s walking pace is ~74 s of walking — far more generous. *Idea:* calibrate the 100 m radius explicitly (is it a "you are in the area" radius or an "you have arrived" radius?), and consider a smaller, speed-scaled radius for the final cue vs the current fixed value. *Touches:* `app/src/main/java/com/intellitrip/ArrivalGate.kt` (`RADIUS_METERS`), `app/src/main/java/com/intellitrip/ui/ArrivalCue.kt`.
- **F17 — Reset-on-new-journey (alignment check).** OsmAnd resets its finished flag when a new route starts so a stale arrival cannot leak across sessions. Metro's one-shot is keyed by journey id (`alreadyCuedJourneyId`), which achieves the same isolation differently. *Idea:* no change — but the OsmAnd reset is a useful negative test case for `ArrivalGateTest` (select a new journey after cueing; the gate must be able to fire again). *Touches:* `app/src/test/.../ArrivalGateTest.kt`.
- **F18 — Voice staging: no mapping.** OsmAnd's composed voice prompts (go-ahead + arrive, repeated destination naming) depend on TTS voice packs that are proprietary-licensed in OsmAnd and on a voice asset pipeline Metro deliberately does not have (`ArrivalCue` is a tone + vibration, no assets). Nothing to port; recorded so the gap is explicit, not overlooked.

## 7. What does NOT map (recorded explicitly)

- **Map rendering.** OsmAnd renders with its own native engine (OsmAnd-core, OpenGL) over its own `.obf` binary vector format. It does not use MapLibre. No pattern maps to `core/atlas-map-android/.../MapLibreMapRenderer.kt`, `app/.../ui/MapCanvas.kt`, or `app/.../ui/MapChrome.kt`. The `.obf` format itself is GPLv3-tied and bound to OsmAnd's toolchain; Metro's MBTiles/PMTiles choice stands.
- **GTFS / realtime fusion.** OsmAnd's transit routing reads offline OSM public-transport data, not GTFS static or GTFS-RT. It has no feed-acquisition, realtime-polling, or schedule/RT fusion surface, so nothing maps to `core/atlas-gtfs-static`, `core/atlas-gtfs-realtime`, or the planner's realtime annotation layer.
- **Fares, traffic.** OsmAnd has no fare model and no traffic layer in the code read. Open Metro decisions D6 (fares) and D10 (traffic) are untouched by this pass, as is RAPTOR D5 (informed, not settled).
- **GPX/track.** See §5 — no Metro surface.

## 8. What stayed unverified

- **Live/delta map updates.** Only the UI grouping item for live updates was seen; the mechanism (incremental `.obf` diffs) was not traced. Do not cite OsmAnd live updates as a verified pattern.
- **DownloadService internals.** The 89-line foreground-service file was fetched but only skimmed; notification/progress details were not verified.
- **Transport stop loading at runtime** (`TransportStopsRouteReader`, tile zoom 15 loading) was noted from configuration (`ZOOM_TO_LOAD_TILES = 15`) but the reader itself was not deep-read; the stop-index comparison in §3.3 is therefore configuration-level only.
- **Full `routing.xml`.** The pedestrian profile, its speed factors, and its obstacle tables were read directly; the remaining ~3,000 lines (car/bicycle/boat profiles, other regions) were not read — out of scope.
- **Metro feed-fetch resume behaviour** (for F9): the Metro files that would settle it (`GtfsFeedAcquirer.kt`, `StaticFeedRefresher.kt`) were not read in this pass; F9 is conditional on that check.
- **One transient TLS handshake timeout** on a single `git/trees` API call (not a 429); the lookup it concerned was resolved through other calls. No rate limiting was hit; no verdict in this file is marked conditional on rate limits.

## 9. Ranked takeaways (for the roll-up)

1. **F15 — progress-plus-proximity arrival gate** (ArrivalGate.kt): OsmAnd requires being at the end of the route *and* near the destination; Metro requires only proximity. The most concrete, smallest hardening idea in this pass.
2. **F2/F3 — transfer-walk geometry**: separate 300 m transfer radius vs 1,500 m access radius, and "walking wins → drop transit" pruning (StaticNetworkPlanner.kt). Both are RAPTOR D5 design inputs, not code.
3. **F1 — pace table**: OsmAnd foot 1.11 m/s, OsmAnd transit-walk 1.0 m/s, Metro 1.35 m/s. Metro is the outlier on the fast side; worth a calibration note.
4. **F4 — boarding/change allowances**: 150 s / 240 s fixed defaults vs Metro's GTFS min-transfer + 2/5-min bands (TransferConfidenceScorer.kt). Calibration cross-check for D5.
5. **F9/F10/F12 — offline lifecycle**: Range-resume, replace-after-success, filesystem-scan reconciliation (OfflineBasemapStore.kt, OfflineRegistry.kt, StalenessModel.kt). F10 is likely already Metro's behaviour — verify, don't assume.
6. **F16 — arrival radius calibration**: 100 m fixed vs ~5 s-of-travel speed-derived. A question for the arrival UX, not an answer.
