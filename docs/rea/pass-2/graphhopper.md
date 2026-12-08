# REA Pass 2 — Deep Pass: GraphHopper

- **Candidate:** GraphHopper — https://github.com/graphhopper/graphhopper
- **Checked:** master HEAD `4a0064b41ef0bebb212bd1e14f35f451d6ddf94d`, 2026-12-07T16:03:53Z ("avoid models: car entry penalty only on entering restricted area, hgv-only restrictions via per-km penalty only (#3451)"); 6,844 stars; pushed 2026-12-07T16:03:57Z. All reads direct via `gh api` (contents + code search, which worked — no 403 in this pass).
- **License: Apache-2.0 — REUSABLE CODE with attribution.** Read from `LICENSE.txt` file text (Apache License Version 2.0, January 2004). `NOTICE.md`: "GraphHopper licensed under the Apache license, Version 2.0. Copyright 2012–2026 GraphHopper GmbH." Third-party bits in core are permissive (SLF4J MIT, hppc Apache, Lucene snippets Apache, libwebp BSD-3-Clause, JTS EDL, Jackson Apache). Metro is also Apache-2.0 — same-license reuse, no friction; keep header + notice + state changes. Every IDEAS-ONLY verdict below is an architectural-fit call, not a license call.
- **Pass-1 rank was #10 ("transfer walks"). That rank is wrong on the evidence below** — the `reader-gtfs` transit engine + fare package alone put GraphHopper in the top half by surface coverage. Provisional re-rank for synthesis: ~#4–5 (behind OBA/OTP, ahead of the map-only candidates). Final rank is the coordinator's call.
- **Metro paths below verified** against the live master tree (`rea-pass-2/metro-tree-9685075.txt`, master 9685075).

## 1. Foot routing model — REUSABLE CODE (values + rules); the class itself IDEAS-ONLY as-is

- **What it is.** The `foot` profile is a complete tunable walk model, not a single speed constant:
  - `core/src/main/resources/com/graphhopper/custom_models/foot.json` — priority rules: `!foot_access || hike_rating >= 2` → 0; else `foot_priority`; `foot_road_access == USE_SIDEPATH` → ×0.5; `NO` → 0; mapped sidewalk on either side rescues an avoided road ×1.1; `mtb_rating > 3` → ×0.7; ferry → ×0.5. Speed rules: ferry → `ferry_speed`, else `foot_average_speed`.
  - `core/src/main/java/com/graphhopper/routing/util/parsers/FootAverageSpeedParser.java` (read in full, 53 lines): `MEAN_SPEED = 5` km/h, `SLOW_SPEED = 2` km/h; `highway=steps` → `MEAN_SPEED - 2` = 3 km/h; `sac_scale=hiking` → 5, other sac_scale → 2; ferries/piers/platforms handled separately. Encoded values used: `foot_access, foot_average_speed, foot_priority, foot_road_access, sidewalk, hike_rating, average_slope, country, road_class, ferry_speed` (`config-example.yml`). Foot is NOT CH-prepared by default (flexible mode) — `config-example.yml` comment: "By default foot and bike are without CH preparation as this requires less resources."
- **Metro gap it closes.** Metro's walks are NOT road-network walks at all. `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt:272-273` — `nearestStops(request.origin, request.maxWalkMeters, ...)` is a straight-line radius search; walk legs are fully determined by distance, with no street network, no steps penalty, no sidewalk/priority logic. Transfer walks inherit the same radius assumption.
- **Verdict.** REUSABLE CODE for the values + rules (5/3/2 km/h, sidewalk ×1.1, sidepath ×0.5, steps penalty) — port them into Metro's own walk-time computation with attribution to GraphHopper. The parser class itself is IDEAS-ONLY as a vendoring candidate: it is tied to GraphHopper's `TagParser`/`EncodedValue`/`EdgeIntAccess` machinery and does not drop into KMP `commonMain`; a clean-room port of the numbers and rules is more practical than vendoring the class.
- **Touch:** `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt` (walk-leg time computation), `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/TransferConfidenceScorer.kt` (buffer realism — its 5/2-min comfortable/tight buffers are currently asserted against radius walks, not street-network walks).

## 2. Embeddable JVM engine — REUSABLE CODE (JVM/Android only); IDEAS-ONLY for commonMain

- **What it is.** `core/src/main/java/com/graphhopper/GraphHopper.java` is the embeddable API: `setOSMFile(String)` (line 342), `setGraphHopperLocation(String)` (325), `load()` (1211), `route(GHRequest)` (1464, delegates to `createRouter().route(request)`), `close()` (1683). `core` is plain Java — no Android-specific module in-repo.
- **Verdict.** REUSABLE CODE on JVM/Android targets only: the `GraphHopper` class + `GHRequest`/`GHResponse` could sit behind Metro's `RoutingProvider` seam (`core/atlas-contracts/.../RoutingProvider.kt`, `core/atlas-routing/.../HybridRoutingProvider.kt`) as a second local engine. IDEAS-ONLY for `commonMain` as a whole: a Java library cannot run on WasmJs, so any use needs an `expect`/`actual` split (JVM/Android real, WasmJs remote-service or absent) — that split is a design decision, not a copy. Also unexamined: graph-import cost on device (OSM PBF → graph is heavy; shipping a prebuilt graph is a separate problem) and the on-device storage size for a Twin Cities extract. Both are open questions, not verdicts.
- **Touch:** `core/atlas-contracts/.../RoutingProvider.kt`, `core/atlas-routing/.../HybridRoutingProvider.kt`.

## 3. `reader-gtfs` transit engine — IDEAS-ONLY (whole engine); fare package UNREAD

- **What it is.** `reader-gtfs/` is a first-class module (listed in the parent `pom.xml` modules alongside `core`, `web`, `navigation`). Actively maintained: latest commits 2026-10-30 ("Tarjan: minor cleanup"), 2026-08-26, 2026-07-23. Contents (`reader-gtfs/src/main/java/com/graphhopper/gtfs/`): `GraphHopperGtfs.java`, `GtfsReader.java`, `GtfsStorage.java`, `PtRouter.java`, `PtRouterImpl.java`, `PtRouterFreeWalkImpl.java`, `PtRouterTripBasedImpl.java`, `MultiCriteriaLabelSetting.java`, `Transfers.java`, `Trips.java`, `TripBasedRouter.java`, `RealtimeFeed.java`, `GraphExplorer.java`, `PtLocationSnapper.java`, plus `analysis/` and `fare/` subpackages. This is a complete second transit-routing reference beside OTP: trip-based + free-walk PT routing, realtime-feed application, and a fare engine.
- **Fare package** (`reader-gtfs/.../gtfs/fare/`, listed not read): `Amount.java`, `FareAssignment.java`, `Fares.java`, `OriginDestinationRule.java`, `RouteRule.java`, `SanitizedFareRule.java`, `Ticket.java`, `TicketPurchase.java`, `TicketPurchaseScoreCalculator.java`, `Trip.java`, `ZoneRule.java`. A full fare-rule engine — the D6 reference OTP's `FareService` was not. **Not read in detail: no reuse verdict on individual fare classes yet; they are Apache-2.0, so a small self-contained class could be a REUSABLE candidate after a closer read.**
- **Verdict.** IDEAS-ONLY for the engine as a whole: it is Java-server-shaped (GTFS import → in-memory PT graph → label-setting search) and does not drop into KMP `commonMain`; its value for Metro is as a design reference for ADR-008 Phase B (trip-based vs RAPTOR rounds — `PtRouterTripBasedImpl` vs `PtRouterImpl`), for `RealtimeFeed` (how GTFS-RT is applied to a schedule — compare with Metro's `PollingGtfsRealtimeClient.kt` + `PortableFeedDecoder.kt`), and for D6 (fare-rule shapes). A closer read of `PtRouterTripBasedImpl` vs OTP's `DefaultRangeRaptorWorker` is the highest-value follow-up.
- **Touch:** `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt` (Phase B design), `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt` (RT application), D6 (no Metro fare file exists yet — verified gap).

## 4. Navigation module + Android SDK — IDEAS-ONLY

- **What it is.** `navigation/` (`README.md`, `pom.xml`, `src/`) is "the server side part of a mobile navigation application" — it returns JSON consumable by the separate [Android Navigation SDK](https://github.com/graphhopper/graphhopper-navigation-android), with an example app in `graphhopper-navigation-example`. Maps to Metro's GO/arrival surface.
- **Verdict.** IDEAS-ONLY: borrow the navigation JSON contract shape (what a mobile nav client needs per step: next maneuver, distance, ETA, off-route detection) for Metro's `ArrivalCue.kt` / `ArrivalGate.kt` and the rider-navigation UI. Do not copy the server module — Metro is on-device, not client/server.
- **Touch:** `app/src/main/java/com/intellitrip/ArrivalCue.kt`, `app/src/main/java/com/intellitrip/ArrivalGate.kt` (verify `RiderNavigation.kt` path against the tree before citing — pass 1 listed it as unexamined).

## 5. PMTiles corroboration — note only

- `NOTICE.md` lists "libwebp from Google for PMTiles (BSD-3-Clause)" — GraphHopper serves PMTiles. Corroborates Metro's `core/atlas-offline/src/commonMain/kotlin/com/intellitrip/offline/PmtilesFormat.kt`: PMTiles is a live format in the routing world too, not just Metro's offline stack. No code involved; no verdict needed.

## Not read / unverified

- `map-matching/` module (GPS-to-road snapping) — listed, not read; possible reference for Metro's location handling (`location/AndroidLocationProvider.kt`), marked UNREAD, not a finding.
- Fare-package internals (`fare/*.java`) — listed, not read; reuse verdict pending a closer read.
- Whether `core` runs on Android in practice (no Android module in-repo; the Android surface is the separate navigation SDK). Core is plain Java with `java.nio` usage — assessed as Android-capable, NOT runtime-verified.
- On-device graph-import cost and Twin Cities extract size — open questions, not verdicts.
- WasmJs: a Java library cannot run there — architectural fact, stated not tested.
- No code was copied anywhere in this pass.
