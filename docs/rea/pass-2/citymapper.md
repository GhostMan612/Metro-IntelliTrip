# Citymapper — REA Pass 2 detail file (behavioral spec only)

- **Date:** 2026-12-07
- **Repo:** GhostMan612/Metro-IntelliTrip, master `9685075`, Apache-2.0
- **Candidate:** Citymapper, Play package `com.citymapper.app.release`
- **Pass-1 rank:** #9 (ideas-only: multimodal compare, GO, disruption alerts)
- **Scope:** research + report ONLY. Nothing in this file goes into any repo. No code was copied, no branches, no commits, no PRs, nothing built or run.

## 1. Binary, version, clean-room path

- **Binary:** `com.citymapper.app.release.xapk`, 61 MB (XAPK bundle)
- **Version:** 11.57.2, version code 1157110 (from the XAPK's own `manifest.json`)
- **SDK levels:** minSdk 29, targetSdk 36 (same manifest)
- **Contents:** base APK 55 MB (`com.citymapper.app.release.apk`) + 13 config splits (languages ar/de/en/es/fr/it/ja/ko/pt/ru/tr/zh, `armeabi_v7a`, `mdpi`) + icon
- **Permissions (from XAPK manifest):** fine + coarse + background location, activity recognition, foreground-service (location + special-use), post notifications, NFC, read calendar, receive boot completed, billing / check-license, advertising ID. The background-location + activity-recognition + foreground-service combination is consistent with a GO-style trip-following feature that keeps running while the phone is in a pocket.
- **Clean room:** `~/workspace/rea-cleanrooms/metro-intellitrip/citymapper/`
  - `apk/com.citymapper.app.release.xapk`
  - `xapk-extract/` — base APK + config splits, extracted from the XAPK
  - `dex/` — the 6 raw `classes*.dex` files
  - `apktool/` — partial decode (see §2)
  - `decomp.log` — tool run log (jadx + apktool, both exit 137)
- **Minneapolis coverage:** the Play listing names Minneapolis explicitly in its city list and names Metro Transit MN among the agencies whose open data it uses. That is the full extent of the Minneapolis verification in this pass — see §7 for what is *not* verified per-city.

## 2. Tool coverage and gaps — exactly what was and was not inspected

### What exists

| Tool / artefact | Result |
|---|---|
| apktool 3.0.3 | Ran twice; **killed by OOM (exit 137) both times**, mid-run. Partial output only. |
| jadx | **No output at all.** Ran twice (1 GB / 1.2 GB heap, single thread, `--no-res --no-debug-info` on the second run); killed by OOM (exit 137) both times, 0 files. |
| androguard (full dex analysis) | **Timed out** (>180 s on the 6-dex set on this 6 GB VM). Only lightweight raw-byte presence counts completed (see below). |
| Single-dex jadx (`-Xmx800m -j 1`) | **Not attempted.** The layout + decoded-structure + public-docs evidence was sufficient for a behavioral spec, and a further OOM-prone run added risk for little gain. If a later pass needs it, one dex at a time is the only viable shape. |

### What the partial apktool output contains

- Decoded smali for dex 1–4 only: **13,806 files** — `smali/` 4,579 (dex 1), `smali_classes2/` 139, `smali_classes3/` 4,848, `smali_classes4/` 4,240.
- Decoded `res/` — **209 layout files** (`layout/`, plus `layout-land/` and `layout-v31/`), colour/drawing resources, launcher icons. Layout contents were read only for screen structure (which views a screen is made of), never for code.
- The decoded structure shows the app is organised into feature areas including routing / journey details / saved trips, departures, live data, nearby, home sections, commute, offline maps, offline data workers, ticketing, subscriptions, shared-ETA, trip history, Wear OS companion code, and a client SDK area for its own network API. These area names are the evidence for the findings in §4; no class or method content is reproduced here.

### What is MISSING — read this before trusting any finding

1. **No smali at all for `classes5.dex` (8.8 MB) and `classes6.dex` (4.3 MB).** apktool was killed before reaching them. Raw-byte counts show dex 5 is dominated by Wear OS companion references (443 occurrences of the Wear marker vs 17 app-package references) — i.e. the watch-side trip screen almost certainly lives in the undecoded dex 5 — and dex 6 holds a further ~147 app-package references of unknown content. **Anything about Wear OS behaviour or whatever lives in dex 6 is unverified in this pass.**
2. **No `AndroidManifest.xml`, no `apktool.yml`.** apktool died before writing them. Activity/service/receiver structure could not be read from a decoded manifest; the XAPK `manifest.json` (version, SDK levels, permissions) is the only manifest-level source.
3. **No `res/values/` — no `strings.xml`, no `public.xml`.** apktool died during value-resource decoding (the log shows it got as far as "Decoding value resources" / "Decoding file resources" with unresolved resource warnings, then was killed). **No user-visible string text could be read from the binary.** All quoted UI labels in §4 come from the public Play/App Store listings and public Citymapper pages, not from the binary.
4. **`smali_classes2/` is not app code** — it is the Java time-desugaring library only.
5. **The offline-maps area is a shell in the decoded output** — its decoded directory contains only a data-binding mapper file. The real offline-maps implementation is either in the missing dex 5/6 or in a library, so offline behaviour below rests on the Play listing + the offline-data background workers, not on inspected code.
6. **All identifiers are obfuscated** (single-letter package/class names at the top level). Package *directory* names for Citymapper's own features survived; individual class and method names did not. That limits every smali-based finding to "a feature area exists", never "it works this way internally".

### What the raw-byte scans did establish (counts only, no content reproduced)

- **No MapLibre / Mapbox / OSM map-library markers in any of the 6 dex files** (0 occurrences). Google Play Services Maps markers appear in every dex (146 / 16 / 65 / 208 / 2 occurrences across dex 1/3/4/5/6). **Finding: Citymapper renders maps with Google Maps, not MapLibre.** Metro uses MapLibre — the map layer is not borrowable, only the UX on top of it.
- **No GTFS marker in any dex** (0 occurrences across all 6). Combined with the presence of its own network-API client area and API host references, the routing intelligence is server-side: the app asks Citymapper's servers for routes and renders the answer. **Metro's on-device RAPTOR/STIDX design is a deliberate divergence, not a gap** — Citymapper offers no on-device routing engine to learn from, only UX patterns.
- **No weather marker in any dex** (0 occurrences). No weather feature appears in the Play listing either. Treated as "not observed", not as proof of absence (obfuscation could hide it), but there is no positive evidence for a weather surface.
- Protobuf markers are present (consistent with a binary API payload format); that is as far as the byte scan goes.

### Confidence labels used below

- **[VERIFIED — public docs]:** stated in the Play/App Store listing or on Citymapper's own public site.
- **[VERIFIED — partial binary]:** a feature area, layout, drawable, or permission is present in the decoded output or XAPK manifest.
- **[ASSUMED — inferred]:** the most reasonable reading of the above, flagged as inference.
- **[NOT VERIFIED]:** could not be checked from the partial decode or public docs.

## 3. License verdict

**PROPRIETARY — all rights reserved, IDEAS-ONLY. Nothing from Citymapper is copied into any repo, under any license reading.**

- Citymapper is a commercial, closed-source app (free download with paid CLUB subscriptions). There is no LICENSE file in the APK (APKs do not carry one) and no open-source license applies. Glenn's decision B (decomp-REA scope §3) authorises decompilation into a separate clean room for understanding only; the only thing that crosses into this report is the behavioral spec below, in my own words.
- Every finding in §4 is labelled **REIMPLEMENT-FRESH (ideas-only)**: Metro would design and write its own code from the described behaviour. No decompiled source, no string dumps, no method bodies appear in this file.

## 4. Behavioral findings

Each finding maps to the exact Metro file it would touch (verified against `metro-tree-9685075.txt`, master 9685075). Metro file paths are relative to the repo root. "What Metro would build from scratch" is a fresh-implementation sketch, not a copy.

### F1. Multimodal compare is the primary result list — REIMPLEMENT-FRESH

- **What Citymapper does:** the first thing after entering origin/destination is a comparison list of whole travel options across every mode at once — bus, subway, train, ferry, cabs, ride-share, car-share, bike-share, e-scooters, walking — each row showing travel time, cost, and calories side by side, so the rider picks between options rather than being handed one route. Filters refine the list, including "Walk Less" (minimise time outdoors), "Simple" (fewer transfers), and "Step-Free" (see F4). **[VERIFIED — public docs]**
- **Metro gap:** Metro has no itinerary UI at all — the engine exists (`core/atlas-domain/.../domain/Journey.kt`, `core/atlas-routing/.../routing/StaticNetworkPlanner.kt`) but no screen renders a list of alternative itineraries. Pass 1 (Transportr) found the same gap from the other direction. This is the single biggest surface gap in the Metro app, and Citymapper confirms the shape the screen should take: a *comparison* list, not a single-route view.
- **What Metro would build from scratch:** a results screen over `domain/Journey.kt` + `StaticNetworkPlanner.kt` that renders the planner's Pareto set (Metro already computes a 3-axis Pareto: time / transfers / walking) as comparable rows with per-option time, transfer count, and walking distance; filter chips for fewest-transfers and least-walking as the Metro analogues of "Simple" and "Walk Less". New UI integrating `app/src/main/java/com/intellitrip/ui/RiderNavigation.kt`, `app/src/main/java/com/intellitrip/ui/MapChrome.kt`, `app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt`. The *modes* do not transfer — Metro is a single-agency transit app; cabs/ride-share/scooters are out of scope unless Glenn adds them. Only the compare presentation transfers.
- **Touches:** `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`, `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt`, `app/src/main/java/com/intellitrip/ui/RiderNavigation.kt`, `app/src/main/java/com/intellitrip/ui/MapChrome.kt`, `app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt` (new results screen; no such file exists today).

### F2. GO: step-by-step trip following with get-off alert, best exit / best carriage, replan, and a trip receipt — REIMPLEMENT-FRESH

- **What Citymapper does:** after picking a route the rider taps GO and the app switches into a guided mode — turn-by-turn directions for transit, walking, cycling, and scooter legs; the vehicle is followed live on the map; the rider is told which carriage/section to board and which exit to use at the destination station; an alert fires when it is time to get off; if service changes mid-trip the app offers a re-planned route; when the trip ends there is a trip receipt / history entry (the decoded layouts include a start-GO confirmation dialog, a trip receipt screen, and a trip-history overview with a map). GO also mirrors to Wear OS — the watch shows the trip without the phone being taken out. **[VERIFIED — public docs + partial binary]** (GO dialog, receipt, and history layouts present; Wear mirroring from the listing; the replan and get-off mechanics are listing-described, internals **[NOT VERIFIED]** — thresholds, distances, and trigger logic are unobservable in the partial decode.)
- **Metro position:** Metro already owns the pieces but not the flow — `app/src/main/java/com/intellitrip/ui/RiderNavigation.kt`, `app/src/main/java/com/intellitrip/ui/ArrivalCue.kt`, `app/src/main/java/com/intellitrip/ui/ArrivalGate.kt`, `app/src/main/java/com/intellitrip/VehicleFollow.kt`, `app/src/main/java/com/intellitrip/PlanningTime.kt`. The borrowable idea is the *state machine*: plan → GO confirmation → guided following (one leg at a time, with the next action prominent) → get-off cue → trip receipt — plus re-planning as a first-class in-trip action rather than "go back and search again".
- **What Metro would build from scratch:** a GO session state in `RiderNavigation.kt` driven by `VehicleFollow.kt` + `ArrivalCue.kt`/`ArrivalGate.kt`; a get-off cue that fires from live vehicle position + stop proximity (Metro's own GTFS-RT, not Citymapper's); a replan path that re-runs `HybridRoutingProvider.kt` from the rider's current position mid-trip; a trip receipt written as a QA D15-style record (see `docs/qa/SCHEMA.md`) rather than a Citymapper-style history screen. Wear OS mirroring is explicitly out — Metro has no Wear surface and dex 5 (the Citymapper Wear code) is undecoded anyway.
- **Touches:** `app/src/main/java/com/intellitrip/ui/RiderNavigation.kt`, `app/src/main/java/com/intellitrip/ui/ArrivalCue.kt`, `app/src/main/java/com/intellitrip/ui/ArrivalGate.kt`, `app/src/main/java/com/intellitrip/VehicleFollow.kt`, `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/HybridRoutingProvider.kt`, `docs/qa/SCHEMA.md` (receipt shape; no new dependency).

### F3. Line subscriptions + disruption / status alerts + commute notifications — REIMPLEMENT-FRESH

- **What Citymapper does:** a rider can subscribe to a favourite subway/train/bus/ferry line and get automatic disruption, delay, and status alerts for it; the lock screen shows daily updates for the commute — live arrivals plus disruption/delay/status alerts and alternative routes when something changes. Separately, the app holds a morning/evening commute model (home↔work with timed notifications) — the decoded output has commute notification layouts (including modern Android 12+ notification layouts), a "replan home trip" row, and a dedicated disruption view for station status. **[VERIFIED — public docs + partial binary]**
- **Metro gap:** Metro *has* alerts in the data model but surfaces them nowhere in rider UI (pass 1): `ServiceAlert` in `core/atlas-domain/.../domain/RealtimeEntities.kt` has no description/URL/active-window fields, the GTFS-RT mapper drops `active_period`, and the only consumer found in pass 1 was `accessibilityAlerts`. Metro also has no line-subscription concept and no timed commute notifications; `SavedPlacesStore.kt` is a single flat saved list.
- **What Metro would build from scratch:** (a) preserve `active_period` + description + URL through `PollingGtfsRealtimeClient.kt` into `RealtimeEntities.kt`, and render active alerts on the board in `DepartureBoard.kt` via `IntelliTripViewModel.kt` — the OBA active-window filtering pattern from pass 1 is the reference, not Citymapper; (b) a per-line/per-stop subscription stored alongside saved places, checked against the alert feed on each poll, surfaced as a banner + an alternative-route offer (re-run the planner, F1 screen); (c) a commute pair (home/work + usual departure windows) in `SavedPlacesStore.kt` with a notification at the rider's usual time — notifications are a new Metro surface and need Glenn's call on notification permission UX.
- **Touches:** `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt`, `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/RealtimeEntities.kt`, `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt`, `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`. Does **not** settle D5/D6/D10.

### F4. Step-free as a first-class route filter, with entrance and carriage detail — REIMPLEMENT-FRESH

- **What Citymapper does:** "Step-Free" sits alongside the other route filters (not buried in settings): it filters out stations that need stairs/escalators, picks the best accessible entrance for the journey, gives in-station step-free instructions, and suggests the best carriage to board so the rider is closest to the lift or ramp at the destination. Citymapper's own 2024 review says wheelchair-accessible routes exist in 27 cities and counting, with improved screen-reader support. **[VERIFIED — public docs + partial binary]** (step-free drawables and route-summary markers for step-free walking are present in the decoded resources; the filter's position in the UI is listing/third-party described.)
- **Metro position:** Metro already hard-filters on step-free (`TripPlanRequest.stepFree` in `domain/Journey.kt`; `isWheelchairAccessible` only counts `1` as evidence, with a stop veto and an `ACCESSIBILITY_ISSUE` alert veto + TalkBack sentence in `DepartureBoard.kt`). That evidence model is *stricter* than Citymapper's (see §5). What Metro lacks is everything around the filter: no per-boarding accessibility cost gradient (OTP pass-1 finding), no accessible-entrance selection, no in-station step-free guidance, no best-carriage-for-the-lift hint.
- **What Metro would build from scratch:** keep Metro's hard filter and fail-open-on-unknown rule (a deliberate choice; OTP fail-closes and Citymapper's unknown-handling is **[NOT VERIFIED]**); add, as planner cost terms in `StaticNetworkPlanner.kt`, a per-boarding penalty for unknown/non-step-free legs so the Pareto set prefers step-free without silently dropping the only option late at night; add entrance selection only if the static feed carries it — Metro Transit's GTFS `pathways.txt` / stop entrances are the data question, and it is **[NOT VERIFIED]** whether the feed has them. Best-carriage is a *display* idea (which end of the train is near the lift) that Metro could render from static station data without any Citymapper logic.
- **Caveat (important):** step-free coverage is per-city and Citymapper's own count is 27 cities. **Whether Minneapolis is one of them is [NOT VERIFIED]** — do not assume Citymapper's step-free works for Metro Transit. Metro's step-free must be built from Metro Transit's own feed data regardless.
- **Touches:** `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`, `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt`, `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`. Phase-B-sized; needs the unknown-cost decision before building (same open point as pass 1, finding 9).

### F5. Live departures + vehicle tracking on the map; scheduled vs live kept visibly separate — REIMPLEMENT-FRESH

- **What Citymapper does:** live wait times and ETAs; the approaching bus/train is followed on a real-time map; rail departure lists are split into past vs future with a divider, and scheduled bus/metro departures have their own list layouts distinct from live ones. **[VERIFIED — public docs + partial binary]** (past/future divider and scheduled-departure layouts present in the decoded resources.)
- **Metro position:** Metro is ahead on correctness (see §5) but behind on presentation — `VehicleFollow.kt` exists yet the board does not show the vehicle moving on the map, and Metro has no past/future split in its departure list.
- **What Metro would build from scratch:** render the followed vehicle on `MapCanvas.kt` from `VehicleFollow.kt` (Metro's own GTFS-RT vehicle positions); add a past/future divider to `DepartureBoard.kt` so departed services drop below a line instead of vanishing or lingering; keep Metro's provenance labels — Citymapper's listing never mentions staleness, and no staleness surfacing was observable in the partial resources (**[NOT VERIFIED]** either way — do not copy an absence).
- **Touches:** `app/src/main/java/com/intellitrip/VehicleFollow.kt`, `app/src/main/java/com/intellitrip/ui/MapCanvas.kt`, `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, `app/src/main/java/com/intellitrip/DepartureRealtime.kt`.

### F6. Cost shown per option; fares as a post-search layer; in-app tickets exist in some cities — REIMPLEMENT-FRESH (display only; ticketing out of scope)

- **What Citymapper does:** every compared option displays its cost alongside time and calories; cab fares can be compared and a ride hailed in-app; in some cities tickets/passes can be bought in the app (the decoded output has a large ticketing area: catalog, basket, payment, validation, wallet tickets); the app itself is free with a CLUB subscription (store listings: CLUB $1.49/month or $9.99/year, CLUB+ $99.99/year, 7-day trial). **[VERIFIED — public docs + partial binary]** (ticketing area and subscription area present; which cities sell tickets and what CLUB gates are **[NOT VERIFIED]** — the binary's strings are unreadable and dex 5/6 are missing.)
- **Metro position:** Metro has **zero** fare code — a tree-wide grep for "fare" returns nothing. D6 (GTFS-Fares v2) is open. This finding does **not** settle D6; it only confirms the layering that pass 1 already found in OTP: fares attach to finished itineraries, never to the search.
- **What Metro would build from scratch:** if D6 goes ahead, a post-search fare evaluator over finished `Journey` objects (one day pass covering two legs must be charged once, not twice — the OTP `uniqueInstanceId` dedup idea from pass 1), rendered as a per-option cost row on the F1 compare screen. In-app ticket *purchase* is not proposed: Metro Transit ticketing (Go-To card) is a separate agency system, there is no evidence Citymapper sells Metro Transit tickets in Minneapolis, and purchase would need Glenn's decision plus an agency agreement. CLUB-style subscription gating has no Metro analogue and is not proposed.
- **Touches:** no Metro file exists yet for fares (verified gap). When D6 is decided, a new module alongside `core/atlas-domain/.../domain/Journey.kt` + the F1 results screen. **D6 stays open.**

### F7. Traffic as a map layer and a per-leg annotation — REIMPLEMENT-FRESH (overlay only; D10 stays open)

- **What Citymapper does:** a traffic toggle on the map and a traffic row inside journey legs (the decoded layouts include a map traffic toggle and a leg-traffic list item; traffic drawables for the toggle states are present). **[VERIFIED — partial binary]** Whether the traffic data comes from Google Maps, Citymapper's own feed, or a third party is **[NOT VERIFIED]**.
- **Metro position:** no traffic code exists in the tree, and no traffic spec file appears in the tree listing (pass 1 cited `specs/traffic-mndot.md`; that path was not found in `metro-tree-9685075.txt` in this pass — treat as unverified). D10 (traffic/MnDOT) is open.
- **What Metro would build from scratch:** traffic only as an overlay/leg annotation on the map and the F1 results screen — never as a routing input — until D10 is decided. The borrowable idea is the *restraint*: traffic is a toggleable layer with a per-leg note, not a re-router. Any MnDOT feed work is a D10 decision, not a consequence of this finding.
- **Touches:** `app/src/main/java/com/intellitrip/ui/MapCanvas.kt`, `app/src/main/java/com/intellitrip/ui/MapChrome.kt` (toggle), F1 results screen (leg annotation). **D10 stays open.**

### F8. Walk routing with profiles — Fast vs Main Roads, hill avoidance, best entrance — REIMPLEMENT-FRESH

- **What Citymapper does (its own public walk-routing write-up):** a walk router built on OpenStreetMap plus its own data layers (road types, surfaces, pedestrian areas, accessibility, station info, elevation). Riders can pick walk profiles — "Fast" (quickest) or "Main Roads" (main roads only, for safety after dark); the router avoids steep hills using elevation data, prefers pedestrian zones, converts calories, and picks the best station entrance for the specific journey. **[VERIFIED — public docs]**
- **Metro position:** `app/src/main/java/com/intellitrip/WalkEstimate.kt` exists for walk legs; there is no walk-profile choice and no hill/pedestrian preference.
- **What Metro would build from scratch:** a walk-profile option on the planner request (`domain/Journey.kt` — e.g. fastest vs main-roads vs fewest-steps) applied inside `StaticNetworkPlanner.kt` transfer walks, reusing Metro's own map data. Value in Minneapolis is low for hill avoidance (flat city, short transfer walks — same judgement pass 1 made about BRouter's elevation awareness) and higher for "Main Roads after dark" and "fewest steps" as a step-free adjunct (F4). Calorie display is a trivially borrowable row on the F1 screen; it is cosmetic and should not be prioritised above F1–F3.
- **Touches:** `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`, `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt`, `app/src/main/java/com/intellitrip/WalkEstimate.kt`.

### F9. Saved places, search, share-trip / share-ETA, trip history, add-to-calendar — REIMPLEMENT-FRESH

- **What Citymapper does:** Home, Work, and go-to stops/stations are saved for one-tap planning; search has autofill and recents; a trip can be shared (the decoded output has share-trip drawables, a shared-journey list item, and a share-ETA area that shares live trip progress with another person); trip history keeps past trips with a map and a receipt; journeys can be added to the calendar (calendar drawables and a calendar permission are present). **[VERIFIED — public docs + partial binary]**
- **Metro position:** `SavedPlacesStore.kt` is a single flat saved list (pass 1) — no Home/Work distinction, no recents, no custom names, no route favourites; Metro has no stop search at all (pass 1, OBA finding 5); no sharing; no trip history.
- **What Metro would build from scratch:** Home/Work slots + recents (earned by use-count, once per session — the OBA pattern from pass 1) in `SavedPlacesStore.kt`; a stop/station search UI over the on-device static index (Metro's STIDX makes this cheap — no server needed, unlike Citymapper); share-as-text of a planned journey (route, times, ~ marker preserved) from the F1 screen; add-to-calendar as a share target. **Share-ETA with live location is spec-only and needs Glenn's call** — it is live-location sharing with another person, a privacy decision, not an engineering default. Trip history can reuse the QA receipt shape (`docs/qa/SCHEMA.md`) rather than a new store.
- **Touches:** `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`, `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, F1 results screen (share/calendar actions), `docs/qa/SCHEMA.md` (history/receipt shape).

### F10. Offline is static maps + background refresh, not an offline router — REIMPLEMENT-FRESH (banner pattern only)

- **What Citymapper does:** offline access is to official static maps — the Play listing names the NYC subway map, Manhattan/Brooklyn/Queens bus maps, DC Metro map, Muni Metro map, "and more". The binary has an offline-maps area, an offline bar UI, and background workers for offline-data update and cleanup. Routing itself needs the server (§2: no on-device GTFS). **[VERIFIED — public docs + partial binary]** Which cities' static maps ship offline, and whether Minneapolis is among them, is **[NOT VERIFIED]** — the listing names only NYC/DC/SF maps.
- **Metro position:** Metro is far ahead — `core/atlas-offline/.../OfflineBasemapStore.kt`, `BasemapPolicy.kt` (loud `OfflineOnlyMissing` degradation), `PmtilesFormat.kt`, plus `StaticFeedBinaryCache.kt` / `StaticFeedSnapshotStore.kt` / `StalenessModel.kt` and the offline-first `StaticNetworkPlanner`. Citymapper's offline is weaker in kind, not just degree.
- **What Metro would build from scratch:** nothing structural. The only borrowable item is the *offline bar* as a persistent, non-modal banner pattern — Metro already has the degradation signal in `BasemapPolicy.kt`; Citymapper confirms the UX shape (a slim bar, not a blocking dialog) for the case where the map is offline but the trip data is cached. The background update/cleanup worker shape is also already Metro's (`StaticFeedRefresher.kt`).
- **Touches:** `core/atlas-offline/src/commonMain/kotlin/com/intellitrip/offline/BasemapPolicy.kt`, `app/src/main/java/com/intellitrip/ui/MapChrome.kt` (banner placement). No new offline capability is proposed.

### F11. Personalisation: commute cards, "For Kids" route option — REIMPLEMENT-FRESH (commute only; kids option noted, not proposed)

- **What Citymapper does:** the home screen is personalised around the commute (morning/evening commute cards, replan-home-trip rows); a recent "For Kids" route option (with a children's-media tie-in) prioritises shorter walks, step-free access, and pram-friendly stations in 40+ US/UK/Australian cities. **[VERIFIED — public docs + partial binary]** (commute cards/layouts present; the kids option is from public reporting, **[NOT VERIFIED]** in the binary.)
- **Metro position:** `ScopePresets.kt` and `PlanningTime.kt` / `PlanningTimeControls.kt` exist for planning-time presets; there is no commute-pair concept.
- **What Metro would build from scratch:** the commute pair from F3 (home/work + usual windows) driving a home-screen card in `ExploreScreen.kt` ("usual 7:40 departure, next bus in 12 min, no disruption") — the same data as F3, surfaced proactively. The "For Kids" option is **not** proposed for Metro: it is a brand partnership feature, and its routing content (shorter walks + step-free) is already covered by F1 filters + F4.
- **Touches:** `app/src/main/java/com/intellitrip/ui/ExploreScreen.kt`, `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`, `app/src/main/java/com/intellitrip/PlanningTime.kt`.

## 5. What Metro already does better

1. **Offline-first transit, not offline maps.** Metro plans routes on-device from its own static index (STIDX) and renders offline vector basemaps (MBTiles/PMTiles). Citymapper's offline is static agency maps and its routing needs its servers. In a dead zone Metro still plans; Citymapper (on the evidence available) does not.
2. **Staleness and provenance as data.** Metro has ETag conditional fetch (`core/atlas-gtfs-realtime/.../ConditionalFetch.kt`), a 120 s TTL, `StaleSuccess`, and board-level provenance (LIVE / SCHEDULED / SKIPPED / CANCELED, `predictionAgeSeconds`, `isApproximate`, the "~" marker) in `DepartureRealtime.kt` / `DepartureBoard.kt`. No staleness surfacing was observable anywhere in the Citymapper material inspected — and Citymapper's listing never claims it. (Absence of evidence, not proof — but Metro's explicitness here is a real edge, corroborated by pass 1 against Transportr and OBA.)
3. **Wheelchair evidence discipline.** Metro only treats `1` as evidence of accessibility, vetoes on stop inaccessibility, and speaks it via TalkBack. Citymapper's step-free is a filter whose unknown-handling and Minneapolis availability are both unverified.
4. **Weather.** Metro has NWS alerts + RainViewer radar (`core/atlas-weather/...`, `WeatherProviders.kt`, `NwsWeatherAlertProvider.kt`, `RainViewerRadarProvider.kt`, `WeatherLayerComposer.kt`). No weather feature was observed in Citymapper at all (0 markers in the dex byte scan; nothing in the listing).
5. **QA receipts.** Metro records per-run QA receipts (`docs/qa/SCHEMA.md`, `docs/qa/runs/2026-12-07_8edc247.json`, D15). No analogue was observed in Citymapper; its trip receipt is a user-facing history screen, not a verification artefact.
6. **Provider seam.** Metro's `RoutingProvider.kt` / `ProviderContracts.kt` / `HybridRoutingProvider.kt` / `OpenTripPlannerRoutingProvider.kt` already abstract the routing source. Citymapper's routing is a single proprietary server — there is no seam to learn from, and Metro's is the better architecture for a single-agency app that must work offline.

## 6. Ranked steal list (highest value first)

1. **F1 — Multimodal compare list.** The missing screen. New UI over `Journey.kt` + `StaticNetworkPlanner.kt`.
2. **F2 — GO guided mode + get-off cue + replan + receipt.** Metro owns the pieces; Citymapper supplies the state machine.
3. **F3 — Line subscriptions + disruption alerts + commute notifications.** Closes the alerts-surface gap pass 1 found; needs the `active_period` mapper fix first.
4. **F4 — Step-free filter + entrance/carriage detail.** Extends Metro's existing hard filter; entrance data depends on the feed.
5. **F9 — Home/Work + recents + stop search + share-as-text.** Search over the on-device index is cheap for Metro; share-ETA stays spec-only pending Glenn.
6. **F5 — Vehicle-on-map + past/future divider.** Presentation only; Metro's data is already better.
7. **F8 — Walk profiles (Main Roads / fewest steps).** Low value in flat Minneapolis except as a step-free adjunct.
8. **F6 — Per-option cost display (D6 layering only).** No fare code exists; ticketing not proposed.
9. **F7 — Traffic toggle/leg annotation (D10 overlay only).** No routing input until D10 is decided.
10. **F10 — Offline bar banner pattern.** Metro's offline is already stronger; take only the banner shape.

## 7. Gaps no finding answers

- **Minneapolis specifics, all of them.** Step-free availability, live vehicle tracking, disruption subscriptions, ticket purchase, offline static maps, "For Kids" — every one is per-city in Citymapper and none is verified for Minneapolis in this pass. The Play listing proves the city is covered; it proves nothing about which features work there.
- **Poll intervals, freshness thresholds, retry/backoff, and replan trigger logic.** Unobservable: no strings, no jadx, dex 5/6 undecoded. Citymapper's live-data freshness behaviour cannot be compared against Metro's 120 s TTL.
- **GO internals.** Get-off alert distance/time thresholds, voice-instruction behaviour, and the Wear OS trip screen (dex 5 undecoded) are all unverified.
- **What CLUB gates.** Which features are free vs CLUB ($1.49/mo / $9.99/yr / CLUB+ $99.99/yr per store listings) cannot be determined from the binary.
- **Fare data source for Metro Transit.** No evidence Citymapper sells or prices Metro Transit fares; D6 still needs a feed-data check (does the feed ship GTFS-Fares v2; does Go-To map to fare products).
- **Traffic data source.** Google Maps vs own feed vs third party — unverified (F7).
- **Best-carriage / best-exit data source.** Station-layout data provenance is unverified; Metro would need its own source (static station data) regardless.
- **Runtime behaviour.** Nothing was built, installed, or run. All behaviour claims rest on the Play/App Store listings, Citymapper's public pages, the partial apktool decode, and raw-byte presence counts.

## 8. What this does NOT decide

- **D5 (RAPTOR):** Citymapper routes server-side and offers no on-device engine to corroborate or contradict ADR-008. Nothing here touches Phase A/B scope. Phase B design work remains Metro's own.
- **D6 (fares):** only the layering (post-search, per-option cost display). No fare code is proposed and no ticketing is proposed.
- **D10 (traffic):** overlay-only shape. No MnDOT feed work follows from this file.
- **Share-ETA live-location sharing:** spec-only, needs Glenn's call (privacy).
- **Notifications:** the commute-notification idea needs Glenn's call on notification-permission UX.
- **Nothing here is a build order.** No code was copied; building from any finding is gated on Glenn's go, under the standing merge rule.

## 9. Decomp ledger

| Item | Value |
|---|---|
| Binary | `com.citymapper.app.release.xapk` (61 MB), base APK 55 MB + 13 config splits |
| Version | 11.57.2 / version code 1157110; minSdk 29, targetSdk 36 |
| Clean room | `~/workspace/rea-cleanrooms/metro-intellitrip/citymapper/` |
| Tools | apktool 3.0.3 (2 runs, exit 137 OOM, partial: smali dex 1–4 = 13,806 files, 209 layouts, no manifest, no values/strings); jadx (2 runs, exit 137 OOM, 0 files); androguard full analysis timed out (>180 s); raw-byte presence counts only |
| Missing | smali for `classes5.dex` (8.8 MB, Wear-heavy) and `classes6.dex` (4.3 MB); `AndroidManifest.xml`; `apktool.yml`; all `res/values/` including `strings.xml` |
| License verdict | PROPRIETARY, all rights reserved, IDEAS-ONLY |
| Copied into any repo | Nothing. Behavioral spec only, in my own words. |
