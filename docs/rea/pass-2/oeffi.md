# REA Pass 2 — Deep Pass: Öffi (candidate #5)

- **Target repo:** GhostMan612/Metro-IntelliTrip, master `9685075` (Apache-2.0; LICENSE text read live 2026-12-07)
- **Candidate:** Öffi (de.schildbach.oeffi) — https://gitlab.com/oeffi/oeffi
- **Version checked:** **v14.0.12** (version code 140012; latest tag in repo; F-Droid lists 14.0.12 as suggested, added Nov 28, 2026, requires Android 8.0+)
- **Commit checked:** `917565c07bc015c9cb54eb628182b889736a2afd`, branch `main`, shallow clone (`--depth 1`) into `~/workspace/metro-intellitrip-docs/rea-pass-2/src/oeffi/`, cloned 2026-12-07
- **Repo readable:** **YES.** Pass 1 could not read the GitLab repo (policy-blocked in that environment) and verified only via F-Droid + changelog. The block is gone: the clone succeeded (slow — ~15 min — but no 429, no auth wall).
- **License (verified live from source):** **GPL-3.0, copyleft.** `oeffi/COPYING` is the verbatim GPLv3 text, and every source-file header states the program may be redistributed "under the terms of the GNU General Public License … either version 3 of the License, or (at your option) any later version" — i.e. **GPL-3.0-or-later per the in-repo headers**. F-Droid's metadata field lists GPL-3.0-only per Pass 1 (this run's F-Droid page fetch did not surface a license line, so the F-Droid side of that discrepancy is unreconfirmed). The discrepancy does not change anything for Metro: under either reading the code is copyleft and **cannot be copied into Apache-2.0 Metro**. The `public-transport-enabler` submodule's `COPYING` is likewise GPLv3.
- **Verdict for every pattern below: IDEAS-ONLY.** Paraphrased patterns only; no Öffi source is pasted in this file.

## Caveat on the provider library

Öffi's transit-provider layer lives in a git submodule, `public-transport-enabler` (path `public-transport-enabler`, `.gitmodules` records branch `oeffi`). A plain clone leaves that directory empty, so it was cloned separately into `~/workspace/metro-intellitrip-docs/rea-pass-2/src/pte/`. Two problems:

- The recorded branch `oeffi` **no longer exists upstream** ("Could not find remote branch oeffi to clone"), so the exact submodule commit pinned by Öffi v14.0.12 could not be retrieved.
- The pte code cited below was therefore read at **master HEAD `52d60eae92e49d8c1062e115ee7cadd6abdce316`** (cloned 2026-12-07), which may differ from the pinned commit. Findings that depend only on the app module (`oeffi/…`) are pinned to `917565c`; findings citing pte DTOs/enums (`NetworkProvider.Accessibility`, `Line.Attr`, `TripOptions`, `Departure`, `QueryTripsResult.Status`) carry this caveat.

## Headline correction to Pass 1: Mapsforge is gone

Pass 1's Mapsforge angle is **stale**. A repo-wide case-insensitive search for "mapsforge" returns **zero hits** in code, Gradle files, XML, or CHANGES. The current map stack is **osmdroid 6.1.20** (`org.osmdroid:osmdroid-android:6.1.20` in `oeffi/build.gradle`; `OeffiMapView extends MapView` from `org.osmdroid.views`). Consequences:

- There is **no offline-basemap pattern to borrow** from current Öffi. No `setTileSource` call exists anywhere; the tile source is osmdroid's library default (online tiles), the tile cache lives under `getCacheDir()/org.osmdroid`, and there is no offline tile download, no `setUseDataConnection(false)`, no MBTiles/PMTiles handling.
- Offline behavior is graceful degradation only: string resources warn that in offline mode departure times are not shown, already-saved trips can still be viewed, and already-downloaded "plans" can still be viewed.
- Metro's `OfflineBasemapStore.kt` / `BasemapPolicy.kt` / `PmtilesFormat.kt` (MBTiles offline) is **ahead** of Öffi here. This is a negative result, recorded, not a gap.
- The nearest thing to offline content is the **Plans** feature (below): downloadable tiled network-plan images, not basemap tiles.

## 1. Departures board — refresh, staleness, alerts

Read directly: `oeffi/src/de/schildbach/oeffi/stations/StationDetailsActivity.java` (686 lines), `QueryDeparturesRunnable.java` (194 lines), pte `Departure` DTO.

### What Öffi does

- **Refresh cadence: once per minute, on the system clock.** `StationDetailsActivity` registers a `BroadcastReceiver` for `ACTION_TIME_TICK` in `onStart()` and re-runs `load()` on every tick; unregistered in `onStop()`. No timer, no polling interval of its own — refresh is tied to the minute boundary while the screen is visible.
- **Up to 200 departures** per query (`MAX_DEPARTURES = 200`).
- **Retry: max 2 tries, linear backoff** — on `IOException` it sleeps `tries` seconds (1 s, then gives up); `MAX_TRIES_ON_IO_PROBLEM = 2`. Distinct error paths for redirect, provider-blocked, internal error, parse failure, and I/O failure, each with its own user-facing status.
- **No staleness indicator.** This is a deliberate contrast with Metro: on failure Öffi keeps the old list on screen (the error status message is only shown when there are no departures at all) and never badges the data as stale. There is no age-of-data display, no TTL, no "last updated" timestamp anywhere in the departures path.
- **Fail-soft, not fail-loud.** A failed refresh leaves previously loaded departures visible and tappable; only a fresh load with zero departures, or an error with no data, swaps in the status view.
- **Predicted vs planned, typographically.** Predicted times render in italics; planned times in roman — for both the relative ("in 5 min") and absolute time, and for the delay figure. Delay is shown as a signed minute offset, e.g. `(+3)`.
- **Platform, by product.** Departure position is labelled "Gleis" (platform) for trains/subway and "Steig" (bay/stand) otherwise — the label is chosen from the line's product type.
- **Capacity icons.** When the provider supplies per-class capacity (1–3), 1st- and 2nd-class occupancy icons are shown per departure.
- **Alert/message display: two-level aggregation.** Each departure row shows a message line when either the departure itself or its line carries a message; the two are joined with a newline into one view. There is no separate alerts banner, no severity level, no service-alert feed — messages are free text attached to departures/lines by the provider.
- **Header groups destinations by line.** The list header shows each serving line with its destinations (e.g. "A → B"), and tapping a departure's destination navigates to that station's board.
- **Attribution.** A source/product disclaimer line under the list names the network and the data product; a tile-copyright line sits under the map.
- **Home-screen widget.** A separate `NearestFavoriteStationWidgetService` shows the nearest favorite station's departures on the home screen, refreshed by `JobScheduler` every **15 minutes** plus an immediate refresh whenever a favorite is added/removed. Stations can be swiped to favorite/ignore in the nearby-stations list; favorites persist via a content provider.

### Metro mapping (all IDEAS-ONLY)

| Öffi pattern | Metro file it would touch |
|---|---|
| Minute-tick refresh while board is visible (complement to polling) | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` |
| Fail-soft: keep last good list on refresh failure; error text only when list is empty | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, `app/src/main/java/com/intellitrip/DepartureRealtime.kt` |
| Italic = predicted, roman = planned; signed `(+N)` delay | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, `core/atlas-domain/.../Realtime.kt`, `core/atlas-domain/.../RealtimeEntities.kt` |
| Per-departure + per-line message joined into one row message | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, `core/atlas-domain/.../RealtimeEntities.kt` |
| Capacity/occupancy icons per departure (if Metro Transit ever exposes it) | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` |
| Product-aware platform label (train platform vs bus bay) | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` |
| 15-min JobScheduler widget for nearest saved stop | NEW widget surface; data from `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt` (no widget exists in the Metro tree at master 9685075) |
| **Gap note (Metro ahead):** Öffi has no staleness badge; Metro's 120 s feed TTL + `StaleSuccess` in `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt` (verified: `FEED_TTL_SECONDS = 120`) is the stronger pattern — do not regress toward Öffi's silent staleness | — |

## 2. Trip planning UX — the itinerary UI Metro does not have

Read directly: `directions/TripsOverviewActivity.java` (376 lines), `TripsGalleryAdapter.java`, `TripDetailsActivity.java` (1,080 lines), `QueryTripsRunnable.java` (268 lines), `DirectionsActivity.java` (options/status paths), pte `TripOptions` / `NetworkProvider` enums.

Metro has **no itinerary UI** — the planner (`core/atlas-routing/.../StaticNetworkPlanner.kt`, 3-axis Pareto) produces journeys (`core/atlas-domain/.../Journey.kt`) with no screen to show them. Öffi's two-screen pattern is the most directly transferable idea set in this pass.

### 2a. Trip overview: a horizontal, time-scaled gallery

- Trips are shown as **vertical columns on a shared time axis** in a horizontally scrolling custom-drawn view (`TripsGalleryAdapter.TripView`, Canvas-drawn, not a RecyclerView of rows). Time maps linearly to vertical position across the visible window.
- Each **public leg is a colored rounded box** filled with the line's official style colors (background/foreground, optional second color as a gradient, shape RECT/CIRCLE/rounded, border when the style has one; low-contrast fills get an outline). The line label is drawn centered on the box, split across two lines when long.
- **Individual (walk/bike/car/transfer) legs are narrow grey boxes** with a mode icon (walk/bike/car) centered in them.
- **Delayed legs get a "ghost" box**: when a public leg is delayed, a box in the delay color is drawn first at the *planned* times, underneath the box at the *predicted* times — planned vs actual visible at a glance.
- **Non-travelable trips get a warning icon** at the top of the column; implausible trips are filtered out before display (duration < 0 or > 5 days removed; untravelable individual legs adjusted).
- **Cancelled times are struck through** (both in the gallery time labels and in the details list).
- **Sort order**: first departure time, then last arrival time, then number of changes.
- **Infinite paging in both directions.** A `QueryTripsContext` supports `canQueryEarlier()` / `canQueryLater()`; scrolling to an end (or tapping the action-bar progress button) fetches more trips in that direction, with a gradient "cannot scroll further" end-cap view when the provider reports no more. The initial cursor is placed at the first trip after now (for departure-time queries) or the last trip (for arrival-time queries).
- **Minute-tick invalidation**: the gallery re-draws on `ACTION_TIME_TICK` so relative times stay current without re-querying.
- **Tapping a trip opens the details screen and records the trip in query history** (serialized into the history content provider with first/last public-leg times).

### 2b. Trip details: leg-by-leg vertical list + synced map

- **Header**: total public-transport duration and number of changes in the action-bar subtitle.
- **Public-leg rows**: line chip, destination with arrow prefix, **wheelchair icon when the line carries `WHEEL_CHAIR_ACCESS`**, bicycle-carriage icon when applicable; destination is tappable to open that station.
- **Expandable intermediate stops**: a toggle expands a leg to show every intermediate stop; collapsed, a single row states the count of intermediate stops and tapping it expands. Passing (non-stopping) stops render greyed with a distinct "pearl" marker; departure/intermediate/passing/arrival stops each have their own timeline-dot style.
- **Per-stop columns that collapse when empty**: date (shown only when the day changes), delay (`(+N)` minutes), and platform — each column is hidden for the whole leg if no stop in that leg has a value.
- **Next-event highlighting**: the first upcoming departure/stop time (within 10 minutes of now) is highlighted, and, when live location is on, the stop nearest the device is highlighted too.
- **Individual-leg rows**: mode icon + text such as "Walk 5 min (350m) to X", with a map button when the arrival has coordinates.
- **Fare table**: when the provider returns fares, a table lists type, name, amount with currency symbol, and units; hidden entirely when no fares are returned. (Metro relevance: fares is open decision **D6 — do not settle**; the pattern is display-only, server-provided fares, no fare computation.)
- **Live tracking toggle**: follows the device GPS, shows device location on the map, re-zooms to the whole trip.
- **Share (short/long text) and add-to-calendar** actions; a footer states the times are realtime; source/product attribution line.
- **Map synced to the list**: the trip path is drawn as a polyline built from stop coordinates (departure → intermediate stops → arrival per leg); tapping a leg on the map selects it and tapping a leg row selects it on the map; the selected leg is visually emphasized.

### 2c. Query options and statuses

- One options object per query: **products** (filter), **optimize** (`LEAST_DURATION` / `LEAST_CHANGES` / `LEAST_WALKING` — single-axis, server-side), **walk speed** (`SLOW` / `NORMAL` / `FAST`), **accessibility** (`NEUTRAL` / `LIMITED` / `BARRIER_FREE`), **flags** (`BIKE`). All persist as SharedPreferences and are echoed in bold in the progress dialog whenever a non-default option is active.
- **From / via / to** with departure-or-arrival time spec; queries are cancellable (progress dialog cancel).
- **Distinct statuses, distinct messages**: `NO_TRIPS`, `AMBIGUOUS` (shows a disambiguation list), `TOO_CLOSE`, `UNRESOLVABLE_ADDRESS`, `SERVICE_DOWN`, `SESSION_EXPIRED` — each produces its own toast/dialog rather than a generic failure. IO retry is the same 2-try linear backoff as departures.
- Note the architectural difference: Öffi's optimization is a **single server-side choice**, while Metro's planner is a client-side 3-axis Pareto over static GTFS. The transferable part is the *options UX* (persisted prefs, echo active options, distinct empty states), not the optimization model. Anything touching RAPTOR is open decision **D5 — do not settle**.

### Metro mapping (all IDEAS-ONLY)

| Öffi pattern | Metro file it would touch |
|---|---|
| Time-scaled trip gallery (columns = trips, boxes = legs, ghost boxes = planned times, warning icon = untravelable) | NEW UI under `app/src/main/java/com/intellitrip/ui/` (e.g. trip-overview/itinerary gallery); data from `core/atlas-domain/.../Journey.kt` + `core/atlas-routing/.../StaticNetworkPlanner.kt` |
| Earlier/later infinite paging via a query context | NEW UI; planner-side paging would touch `core/atlas-routing/.../StaticNetworkPlanner.kt` (RAPTOR D5 open — spec only) |
| Leg-by-leg details: expandable intermediate stops, collapsing date/delay/platform columns, cancelled strike-through, predicted italics | NEW UI under `app/src/main/java/com/intellitrip/ui/`; data from `core/atlas-domain/.../Journey.kt` |
| Next-departure / nearest-stop highlighting; live-track toggle | NEW UI + `app/src/main/java/com/intellitrip/ui/MapCanvas.kt` |
| Trip path polyline on map, list↔map leg selection sync | `app/src/main/java/com/intellitrip/ui/MapCanvas.kt`, `app/src/main/java/com/intellitrip/ui/MapChrome.kt` |
| Persisted query options (optimize / walk speed / accessibility / products) echoed in progress UI; cancellable query | `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt`, `core/atlas-routing/.../StaticNetworkPlanner.kt` |
| Distinct empty/error states (no trips / ambiguous / too close / unresolvable / service down / session expired) | `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt`, NEW itinerary UI |
| Fare table, display-only, hidden when empty | NEW itinerary UI; fares computation is D6 (open — do not settle) |

## 3. Offline maps — negative result (see headline)

- **Map library: osmdroid 6.1.20 (Apache-2.0)**, online tiles by library default; no explicit tile-source selection in code; tile cache under `getCacheDir()/org.osmdroid`; user agent set to the package name. Tile copyright notice is read from the tile source and displayed under every map.
- **Map overlays**: station markers, trip-path polylines, from/via/to pins, device location, tap-to-select leg — all drawn as osmdroid overlays in `OeffiMapView`.
- **No offline basemap feature.** The only downloadable offline content is **Plans**: network/line-plan images fetched by `Downloader` into the cache dir (with thumbnails under `getCacheDir()/thumbs`), listed in a picker, viewable offline, deletable, launchable via home-screen shortcut. Plans are tiled images rendered with a custom tiled-image view — a plan viewer, not a basemap.
- Metro mapping: attribution-from-tile-source is a checkable detail for `app/src/main/java/com/intellitrip/ui/MapCanvas.kt` / `MapChrome.kt` (confirm Metro surfaces its MBTiles attribution); the Plans pattern maps at most loosely to cached offline content alongside `core/atlas-offline/.../OfflineBasemapStore.kt` / `BasemapPolicy.kt` — and only as an idea, since Metro's offline basemap already exceeds Öffi's.

## 4. Wheelchair / accessibility — verified by grep, not assumed

- **No literal "wheelchair" string exists anywhere in the app module.** The feature is the `Accessibility` enum in the provider layer (`NEUTRAL`, `LIMITED`, `BARRIER_FREE`), exposed in preferences as "No constraints / Limited / Barrier free", persisted under `PREFS_KEY_ACCESSIBILITY`, and passed to the provider inside `TripOptions` on every trip query. It is a **server-side constraint**, not client-side routing.
- **Display side**: a leg shows the wheelchair icon when its `Line` carries the `WHEEL_CHAIR_ACCESS` attribute (set by the EFA/Hafas providers from server data; also `BICYCLE_CARRIAGE` for bike carriage). The same icon logic appears in the trip-details leg rows only — not on the departures board.
- **No step-free / elevation / platform-access data** is handled client-side; there is no accessibility handling for stations, no step-free transfer logic, no elevator/escalator data.
- Metro mapping (IDEAS-ONLY): the *UX* pattern — a persisted 3-level accessibility preference, echoed in the query-progress UI, plus a per-leg wheelchair badge sourced from the line — maps to the new itinerary UI and to `core/atlas-routing/.../StaticNetworkPlanner.kt`, where Metro **already has** step-free wheelchair handling in its offline planner. Öffi adds nothing to the routing itself; its contribution is the preference + badge presentation. (Metro's step-free work is its own; Öffi's server-side flag does not transfer to an offline static planner.)

## 5. Other transferable patterns (minor)

- **Error taxonomy as UX**: departures distinguish service-down vs invalid-station; trips distinguish no-trips / ambiguous / too-close / unresolvable-address / service-down / session-expired / provider-blocked / unexpected-redirect. Metro mapping: `core/atlas-domain/.../Realtime.kt`, `core/atlas-gtfs-realtime/.../PollingGtfsRealtimeClient.kt`, `core/atlas-gtfs-realtime/.../ConditionalFetch.kt`.
- **Source/product attribution** on every data surface (departures header, trip details, map copyright). Metro mapping: `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, `MapChrome.kt`.
- **Saved trips viewable offline** (query history persists the last trip per query, serialized). Metro mapping: `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt` and the future itinerary UI.
- **Swipe to favorite/ignore** in the nearby-stations list, with favorites driving the widget. Metro mapping: `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`.
- **Network/region picker**: Öffi supports many transit authorities behind one provider interface (`NetworkProviderFactory`, per-network provider classes). Metro is single-region (Metro Transit) — noted as a non-goal, not a pattern to import.

## What stayed unverified

- **Exact pinned `public-transport-enabler` commit.** The `.gitmodules` branch `oeffi` no longer exists upstream; pte findings are against master HEAD `52d60eae92e49d8c1062e115ee7cadd6abdce316`, not the pinned commit. If a pte enum/DTO cited here changed between the pin and master, the citation is wrong — re-check against the pin if it is ever recovered.
- **Runtime behavior.** Nothing was built or run; no device leg. Refresh cadence, widget timing, and gallery behavior are from static reads, not observed runs.
- **F-Droid license field.** This run's F-Droid page fetch (2026-12-07, v14.0.12 suggested) did not include a license line in the returned text, so the "GPL-3.0-only" F-Droid metadata claim from Pass 1 is unreconfirmed. It is moot for the verdict: the in-repo headers alone establish copyleft.
- **Default tile source identity.** No `setTileSource` call exists, so the tile source is osmdroid's library default by inference, not by an explicit assignment in Öffi code.
- **Plans download format internals** (`PlanActivity`, `TiledImageDrawable`, `ScrollImageView`) were not deep-read; the Plans characterization rests on the picker, the `Downloader` (cache-dir storage), and the offline strings.
- **Play listing** was not checked (F-Droid + repo were sufficient for license/version).

## Sources (direct reads, 2026-12-07)

- `oeffi/COPYING`, `oeffi/CHANGES`, `.gitmodules`, `.git/packed-refs`, `.git/refs/tags/` (tag `v14.0.12`), `oeffi/build.gradle` (osmdroid 6.1.20)
- `oeffi/src/de/schildbach/oeffi/stations/StationDetailsActivity.java`, `QueryDeparturesRunnable.java`, `StationsActivity.java` (partial), `NearestFavoriteStationWidgetService.java` (partial), `Constants.java`
- `oeffi/src/de/schildbach/oeffi/directions/TripsOverviewActivity.java`, `TripsGalleryAdapter.java`, `TripDetailsActivity.java`, `QueryTripsRunnable.java`, `DirectionsActivity.java` (status paths), `OeffiMapView.java` (partial), `Application.java` (`initMaps`)
- `oeffi/src/de/schildbach/oeffi/plans/PlansPickerActivity.java` (partial), `oeffi/src/de/schildbach/oeffi/util/Downloader.java` (partial), `oeffi/res/values/strings.xml` + `values-de/strings.xml` (offline warnings), `oeffi/res/values/directions.xml` (accessibility strings)
- `pte` (master HEAD `52d60eae`): `src/de/schildbach/pte/NetworkProvider.java` (enums `Optimize`/`WalkSpeed`/`Accessibility`/`TripFlag`), `src/de/schildbach/pte/dto/TripOptions.java`, `Departure.java`, `Line.java` (`Attr.WHEEL_CHAIR_ACCESS`), `COPYING`
- F-Droid page for `de.schildbach.oeffi` (fetched 2026-12-07 20:31 UTC): v14.0.12 (140012) suggested, added Nov 28, 2026
- Metro paths verified against `~/workspace/metro-intellitrip-docs/rea-pass-2/metro-tree-9685075.txt` (master 9685075 tree listing); `PollingGtfsRealtimeClient.kt` / `DepartureBoard.kt` saved copies in the same directory for the TTL/staleness contrast.

## Bottom line

Öffi v14.0.12 is **GPL-3.0-or-later per its own headers — IDEAS-ONLY for Apache-2.0 Metro**, unchanged verdict, now grounded in a direct repo read instead of listing evidence. Its best ideas for Metro are the **trip-overview time-scaled gallery** and the **leg-by-leg trip-details screen with expandable stops, collapsing columns, ghost delay boxes, and per-leg wheelchair badges** — i.e. the entire itinerary UI Metro lacks — plus smaller patterns (minute-tick refresh, fail-soft departures, italic-predicted typography, message aggregation, 3-level accessibility preference, distinct query statuses). Its maps story is a **negative result**: Mapsforge is gone, osmdroid online tiles replaced it, and Metro's MBTiles offline basemap is already ahead. No open Metro decision (RAPTOR D5, fares D6, traffic D10) is settled by anything here.
