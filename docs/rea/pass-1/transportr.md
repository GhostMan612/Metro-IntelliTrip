# REA Pass 1 — Transportr (grote/Transportr) for Metro-IntelliTrip

Research only. No code copied into any repo, no PR opened, nothing built.
All Transportr source read live via the GitHub API (`gh api …/contents/…`,
base64-decoded) on 2026-12-07. No clone, no git, no decompile. Metro paths
checked against `~/workspace/metro-intellitrip-docs/rea-tree-master.txt`
(master `9685075a8f2de3fb1d9dc9ce984135671c3111c0`, verified via API).

## 0. Target verification (live)

| Fact | Value (verified) |
|---|---|
| Repo | `grote/Transportr` — "Free Public Transport Assistant without Ads or Tracking" |
| Default branch | `master` |
| Last push | `2026-10-30T18:25:13Z` |
| Stars | 1,175 |
| Version | 2.2.7, versionCode 131 (`app/build.gradle`) |
| Stack | Kotlin 2.2.21, Views + ViewBinding (not Compose), LiveData + `AsyncTaskLoader`, Dagger 2, Room v1, MapLibre Android SDK 12.0.1, OkHttp 5.4.0; minSdk 24, compile/targetSdk 36; applicationId `de.grobox.liberario` |
| Topics | `android-app`, `map`, `public-transportation` |

## 1. License verdict — IDEAS-ONLY (with one narrow exception)

**Transportr license, read from the file itself** (not the API field):
`LICENSE` via `gh api repos/grote/Transportr/contents/LICENSE` — 35,147 bytes,
base64-decoded in full. It is the verbatim **GNU General Public License v3.0**
("Version 3, 29 June 2007", Copyright (C) 2007 Free Software Foundation).
Every source file carries the same header: *"either version 3 of the License,
or (at your option) any later version"* — i.e. **GPL-3.0-or-later**. F-Droid
independently lists it as GPL-3.0-or-later. The API `license.key: gpl-3.0`
agrees, but the file text is what was relied on.

**Metro license, read the same way:** `GhostMan612/Metro-IntelliTrip`
`LICENSE` opens "Apache License, Version 2.0, January 2004" — **Apache-2.0**.

**Consequence:** GPL-3.0-or-later is strong copyleft. Copying Transportr code
into the Apache-2.0 Metro repo and distributing the result would require the
combined work to be distributed under GPL-3.0 (GPL §5c), with corresponding
source, i.e. effectively relicensing Metro — a Glenn decision, out of scope
for this pass, and not assumed. **Therefore every pattern below is
IDEAS-ONLY — reimplement from the description in Metro's own code — except
§7.1.**

**One exception — genuinely reusable code:** `app/src/main/java/de/grobox/
transportr/ui/LceAnimator.java` is **not** GPL. Its header is the Hannes
Dorfmann 2015 **Apache License 2.0** notice. That single file (a
Loading-Content-Error view animator, §7.1) is license-compatible with Metro
and could be vendored verbatim with its attribution/notice intact. It is the
only Transportr file found with a non-GPL header in the files read.

**Unverified dependency — public-transport-enabler (PTE):** Transportr does
almost no provider work itself; it delegates to
`com.gitlab.opentransitmap:public-transport-enabler:09b90d37bfe452f7845f73aac256fd7eb2ae978a`
(JitPack, `app/build.gradle`). PTE's own license was **not verified live**:
`gitlab.com` is blocked by policy in this environment (`browser.open` failed)
and web search did not state it. Do not assume PTE is GPL, Apache, or anything
else. Separately, a comment on Transportr issue #1003 notes the GitLab PTE
fork "is not being updated" — a maintenance risk if PTE were ever considered
(Metro should not: it has its own GTFS/OTP stack). Any future PTE reuse needs
its license read from its own repo first.

**Stack mismatch (independent of license):** Transportr is Views/LiveData/
`AsyncTaskLoader` (loaders are deprecated Android); Metro is Compose + KMP.
Even a permissive license would not make Transportr UI code portable — only
the interaction patterns transfer.

---

## 2. Pattern 1 — Provider abstraction (multi-agency seam)

### How Transportr does it

Transportr's real provider layer is PTE, not its own code. Its own shell is
three pieces:

- **Registry — `app/src/main/java/de/grobox/transportr/networks/TransportNetworks.kt`.**
  One giant hardcoded `arrayOf(Continent(… Country(… TransportNetwork(…))))`
  — continents → countries → networks. Each entry carries a `NetworkId`
  (PTE enum), string/logo resources, a `Status` (`ALPHA` / `BETA` / `STABLE`),
  and a `factory: () -> NetworkProvider` lambda (e.g. `{ BvgProvider("{…aid…}") }`,
  `{ DbProvider() }`). No plugin loading, no config file, no discovery.
- **Handle — `…/networks/TransportNetwork.kt`** (`data class TransportNetwork`,
  `@Immutable`). Holds `id: NetworkId`, resource ids, `status`, and the
  factory. The provider is created lazily and held in a `SoftReference`:
  `val networkProvider: NetworkProvider by lazy { … factory.invoke() … }`,
  so an unused provider can be GC'd and recreated. `hasGoodLineNames()` and
  `getDescription()` are display helpers on the same class.
- **Selection + history — `…/networks/TransportNetworkManager.kt`** (`class
  TransportNetworkManager`). Holds `MutableLiveData<TransportNetwork?>` for
  the current network plus slots 2 and 3 as a most-recently-used history
  (`transportNetwork2/3`). `setTransportNetwork()` persists the id via
  `SettingsManager` (`NETWORK_ID_1/2/3` string prefs) and rotates 1→2→3.
  Switching network re-points every query because repositories take
  `network.networkProvider` at construction.
- **Capability gating —** `DirectionsViewModel` computes
  `viaSupported = network.networkProvider.hasCapabilities(
  NetworkProvider.Capability.TRIPS_VIA)` and hides the via field when the
  provider lacks it. Queries go through PTE's `NetworkProvider` interface:
  `queryTrips(…)`, `queryMoreTrips(context, later)`, `queryDepartures(…)`,
  `queryNearbyLocations(…)`, `suggestLocations(…)` — one interface, ~100+
  provider implementations behind it, each a hand-written scraper/client.
- **Picker —** `…/networks/PickTransportNetworkActivity.kt` (continent →
  country → network list with logos and ALPHA/BETA badges).

### Metro mapping

Metro already has the better version of this seam, and does not need
Transportr's registry:

- `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/RoutingProvider.kt`
  — `interface RoutingProvider { val providerId: String; suspend fun plan(request: TripPlanRequest): ProviderResult<List<JourneyOption>> }`.
- `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/HybridRoutingProvider.kt`
  + `OpenTripPlannerRoutingProvider.kt` (OTP adapter, `providerId =
  "open-trip-planner"`) + `StaticNetworkPlanner.kt` (local first) — hybrid
  topology per ADR-007.
- `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/RealtimeProviders.kt`
  — `TransitRealtimeProvider` / `TripUpdateProvider` /
  `ServiceAlertProvider`, all `Flow<ProviderResult<T>>`.
- `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/ProviderContracts.kt`
  + `docs/PROVIDER_CONTRACTS.md` + `docs/ADR/008-provider-contracts.md` —
  `ProviderResult` with `StaleSuccess` / `Unavailable` / `RateLimited` /
  `PartialResult` and `FreshnessMetadata` (sourceTimestamp, fetchedAt,
  providerId). Feed-scoped keys (ADR-011) already give Metro multi-feed
  safety, which Transportr's `NetworkId` enum cannot express.
- `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Agency.kt`
  — Metro models agencies as data, not as code.

### Verdict: IDEAS-ONLY

Borrowable ideas (reimplement, do not copy): (a) an explicit maturity badge
on a provider (`ALPHA/BETA/STABLE`) surfaced in the picker — Metro has no
provider-maturity signal; (b) capability gating — hide/​disable a UI affordance
when the active provider lacks the capability, instead of letting it fail
(Metro's analogue would be gating the via/step-free controls per provider);
(c) the 3-slot MRU history for provider switching — only relevant if Metro
ever becomes multi-agency, which it is not today. The hardcoded
continent/country registry itself is the wrong shape for Metro (single
agency, feed-scoped keys) and must not be imitated.

Metro files touched (if pursued): `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/RoutingProvider.kt`,
`core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/ProviderContracts.kt`,
`docs/PROVIDER_CONTRACTS.md`, `docs/ADR/008-provider-contracts.md`.

---

## 3. Pattern 2 — Trip planning UX (query form, results, itinerary detail)

### How Transportr does it

**Query form — `…/trips/search/DirectionsFragment.kt` (+ `DirectionsActivity.kt`).**
Three `LocationView` fields: From / Via / To. Via is collapsed behind an
expand icon (`isExpanded` toggle) and only shown when the provider supports
it. Around the fields: a swap button (disabled/greyed at 0.5 alpha when both
fields empty), a favourite-star toggle for the current query, a
time/date chip (tap → `TimeDateFragment` picker for depart-at/arrive-by;
long-press resets to "now"), and a products icon (tap → `ProductDialogFragment`,
a mode filter: high-speed/regional/suburban/subway/tram/bus/ferry/cablecar/
on-demand). Picking a location, changing time, or changing products
immediately re-runs the search — there is no separate "Search" button.
A 30-second `CountDownTimer` ticks `timeUpdate` so relative times refresh.
Home/work are first-class: each `LocationView` is fed the home, work, and
favourite locations and offers them inline; deep links
`transportr://home|work|favorite` pre-fill the form.

**Query object — `…/trips/TripQuery.kt`** (`class TripQuery`): `from`,
`via?`, `to`, `date`, `departure: Boolean` (default true), `products:
Set<Product>` (default: all). Thin, serialisable intent — the whole form
state in one value.

**Execution — `…/trips/search/DirectionsViewModel.kt` + `TripsRepository.kt`.**
`search()` builds a `TripQuery` and calls `TripsRepository.search()`, which
interrupts any in-flight query thread, calls
`networkProvider.queryTrips(from, via, to, date, departure,
TripOptions(products, optimize, walkSpeed, null, null))` on a worker thread
(`optimize` and `walkSpeed` come from `SettingsManager` prefs), and posts
results to `LiveData<Set<Trip>>`. On success it also persists the endpoints
as favourite locations and stores the search (see §5). Errors are typed:
PTE status `AMBIGUOUS / TOO_CLOSE / UNKNOWN_FROM / UNKNOWN_VIA / UNKNOWN_TO /
UNRESOLVABLE_ADDRESS`, plus a separate branch for no-internet vs socket
timeout vs other exceptions. **Paging is context-based, not offset-based:**
the result carries a `QueryTripsContext`; `searchMore(later)` calls
`queryMoreTrips(context, later)`, and `QueryMoreState` (`EARLIER / LATER /
BOTH / NONE`) is derived from `context.canQueryEarlier()/canQueryLater()`.

**Results list — `…/trips/search/TripsFragment.kt` + `TripViewHolder.kt`.**
A `SwipyRefreshLayout` in BOTH directions: pull-down = earlier trips,
pull-up = later trips, enabled/disabled per `QueryMoreState` (and disabled
while the app bar is collapsed). States are Loading / Content / Error via
`LceAnimator` (§7.1); the error view has a retry button that re-runs
`search()`; a provider error shows a distinct message with a link to the
PTE project. Each row (`TripViewHolder.bind`): relative time ("in 12 min",
"now", hidden when >99 min away — see `DateUtils.formatRelativeTime`),
first departure time + delay, last arrival time + delay, from/to names,
one line-chip per leg (public leg = line label in line colour; individual
leg = a walk chip), a warning icon if any leg/line carries a message,
duration, and fare (adult standard fare only, `TripUtils.getStandardFare()`),
hidden when no fare. Untravelable trips show "not travelable" instead of a
relative time. Tap → detail.

**Itinerary detail — `…/trips/detail/TripDetailFragment.kt`,
`LegViewHolder.kt`, `TripDetailViewModel.kt`, `TripReloader.kt`,
`TripUtils.kt`.** A bottom sheet over a map (`SheetState` BOTTOM / MIDDLE /
EXPANDED): tapping a leg zooms the map to that leg's polyline
(`leg.path → LatLngBounds`) and drops the sheet to MIDDLE; tapping a
location zooms to it. Each leg row: endpoint circles (end vs middle
markers), a line-coloured vertical bar, line chip + destination (or line
name when the network has good line names), departure/arrival times +
delays, **platforms** (`departurePosition` / `arrivalPosition`), duration,
and an expandable intermediate-stops list ("3 stops" plural string; tap to
expand a nested `RecyclerView` of `StopAdapter`). Leg/line messages render
as HTML. **Walking legs are first-class:** `bindIndividual()` greys out
delays, uses the walking colour, and shows distance in metres as the line
destination ("450 m"); `TripUtils.legToString()` renders a walk leg as
"🚶 Walk 450 m for 5 min" in share text. Overflow menu: **share trip as
plain text** (subject + per-leg lines + fare note) and **add to calendar**
(`ACTION_INSERT` event with begin/end/title/location, toast if no calendar
app). `TripReloader` re-queries the same from/via/to at the trip's original
departure time when the user pulls to refresh the detail.

### Metro mapping — the biggest gap in this pass

Metro's routing *engine* is ahead of Transportr (local RAPTOR-style static
planner + OTP hybrid, `TransferConfidenceScorer`, `TransferIntelligenceService`,
`core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`:
`TripPlanRequest(origin, destination, departAt?, arriveBy?, maxTransfers?,
walkSpeedMetersPerSecond = 1.35, maxWalkMeters = 2_000.0, stepFree = false)`,
`JourneyOption(id, legs, transfers, departure, arrival)`,
sealed `Leg` with `WalkLeg` (incl. `isStraightLine` honesty flag) and
`Transit`). But **Metro has no itinerary UI at all in the verified tree**:
no results-list file and no trip-detail file exist — grep over
`rea-tree-master.txt` for `TripDetail|Itinerary|TripResult|JourneyDetail`
returns nothing. The closest existing UI is
`app/src/main/java/com/intellitrip/ui/RiderNavigation.kt`,
`app/src/main/java/com/intellitrip/ui/SecondaryScreens.kt` (Saved stops /
recent places), `app/src/main/java/com/intellitrip/ui/MapChrome.kt`,
`app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt`, and
`app/src/main/java/com/intellitrip/ui/PlanningTimeControls.kt` (+
`app/src/main/java/com/intellitrip/PlanningTime.kt`). Any results/detail UI
would be a **new file**, not an edit — the touch points below are integration
points, not the feature itself.

Metro also lacks two Transportr affordances that the tree confirms absent:
**share-trip-as-text / add-to-calendar export** (tree grep for
`Share|Calendar|Export` matches only `ServiceCalendar.kt`) and a **via /
intermediate-stop** concept in the query form (Metro's `TripPlanRequest`
has origin/destination only — no via; Transportr's via is provider-gated).

### Verdict: IDEAS-ONLY

Concrete borrows, in priority order: (1) the per-leg row grammar — coloured
line bar + endpoint circles + platform + expandable intermediate stops +
walk leg rendered as distance, not as a fake transit leg; (2) context-based
earlier/later paging (`QueryMoreState` EARLIER/LATER/BOTH/NONE) instead of
offset paging, with the swipe direction wired to it; (3) the typed error
taxonomy (ambiguous / too-close / unknown-from/via/to / no-internet /
timeout) with a retry button on the error state, rather than a generic
failure; (4) the `TripQuery` one-value form state (Metro's `TripPlanRequest`
already plays this role — add an optional via to it, provider-gated);
(5) share-as-text + add-to-calendar from the detail screen — small,
self-contained, high rider value; (6) the 30-second relative-time tick.

Metro files touched: new itinerary UI (no existing file — integrate with
`app/src/main/java/com/intellitrip/ui/RiderNavigation.kt`,
`app/src/main/java/com/intellitrip/ui/MapChrome.kt`,
`app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt`); domain
`core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`;
routing `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/HybridRoutingProvider.kt`
(for earlier/later paging support).

---

## 4. Pattern 3 — Departures board (live departures, favourites, no-data/stale)

### How Transportr does it

- **Board — `…/departures/DeparturesActivity.java`** (`MAX_DEPARTURES = 12`,
  `SAFETY_MARGIN = 6`). A `LoaderManager` + `DeparturesLoader`
  (`AsyncTaskLoader`) calls `np.queryDepartures(stationId, date,
  maxDepartures, false)` — one shot per station, no polling. A
  `CountDownTimer` ticks every 30 s and calls `adapter.notifyDataSetChanged()`
  so relative times ("in 4 min") age without a network call. Swipe in BOTH
  directions pages time: down = later (from the item 6-before-last, requesting
  12+6), up = earlier (from earliest minus the current span). A
  `TimeDateFragment` (toolbar clock action) re-queries for an arbitrary date.
- **Row — `…/departures/DepartureViewHolder.kt`.** Planned vs predicted time
  kept separate: relative time from the predicted time when present, absolute
  time shown too, delay rendered as `"(+3 min)"` in the delay colour, line
  chip + line name, destination, platform/position (hidden when absent),
  message line (hidden when absent). If neither planned nor predicted time
  exists it throws — no silent row.
- **Ordering — `…/departures/DepartureAdapter.java`.** A `SortedList`
  sorted by departure time with `equals`-based dedup, so re-fetched pages
  merge without duplicates.
- **No-data / error — `DeparturesActivity.onLoadFinished`.** Success requires
  status `OK` *and* a non-empty list; otherwise the error view shows
  `error_departures`, or `error_no_internet` when offline, with a retry
  button; on a paging failure (not the initial load) it shows a Toast and
  keeps the old list. **There is no staleness concept:** a successful
  response is shown as-is with no fetched-at timestamp, no age, no
  "stale" badge — if the provider returns old data, the board presents it
  as current. (The 30 s timer only re-renders relative times.)
- **Favourites —** there is no "favourite departure board". Favourites are
  *trips* and *locations*: `…/favorites/trips/FavoriteTripsFragment.java`
  (abstract; Home / Work / Trip rows), `FavoriteTripType`, `StoredSearch`
  (Room), `SavedSearchesFragment.kt` (the home screen: saved searches +
  home/work pickers). A favourite trip re-runs the query on tap. A station's
  board is reached from a location/stop, not from a favourites list.

### Metro mapping — Metro is ahead on correctness, behind on two affordances

Metro's board, read live:

- `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` — `Departure`
  carries provenance as data: `DepartureStatus` (`SCHEDULED / LIVE /
  SKIPPED / CANCELED`), `isLive`, `vehicleReporting`, `vehicleUpdatedAt`,
  `predictionAgeSeconds`, `isApproximate`, `headwayMinutes`, `distanceMeters`
  / `walkMinutes`, and a TalkBack sentence (`accessibilityLabel()`). The
  header comment states the rule Transportr violates: "a fabricated ETA is
  worse than no ETA".
- `app/src/main/java/com/intellitrip/DepartureRealtime.kt` — pure, strict
  resolver: trip/stop/date match, `MAX_PREDICTION_AGE_SECONDS = 120`,
  vehicle-position-only never yields a prediction, SKIPPED/CANCELED explicit,
  delay propagation from earlier stops only. Every rejection → `null` →
  rendered as Schedule.
- `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt`
  + `ConditionalFetch.kt` — real polling with conditional fetch, which
  Transportr's one-shot loader lacks.
- `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt` — saved stops
  (feed-scoped `(feedId, stopId)` identity, atomic write + backup generation,
  fully offline-usable, no login). This is Metro's answer to "favourite
  board": a saved stop opens its board. It exceeds Transportr's
  favourites on durability (atomicity) but has no Home/Work special
  locations and no saved *trips* (Transportr's `StoredSearch`).

Gaps Transportr exposes in Metro (from the files read): (a) **no
arbitrary-time departures query** — Transportr's toolbar clock action
re-queries a board for any date/time; no counterpart was found in the Metro
files read; (b) **no earlier/later paging** of a board (Transportr's
safety-margin overlap paging); (c) **relative times are computed once at
build time** (`minutesUntil`, "computed once at build time and never
negative") — Transportr's 30-second re-render tick is the cheap fix for
a board going stale on screen. (If Metro already ticks elsewhere, (c) is
moot — it was not found in the files read.)

### Verdict: IDEAS-ONLY

Borrow: the 30 s re-render tick; the earlier/later paging with overlap
margin; the arbitrary-time re-query; the planned-vs-predicted split row
(Metro already models this more strictly — keep Metro's model, borrow only
the row layout: relative + absolute + coloured delay + platform + message).
Do **not** borrow the absence of staleness handling — Metro's
`ProviderResult.StaleSuccess` + `FreshnessMetadata`
(`docs/PROVIDER_CONTRACTS.md`) is the correct model and Transportr has none.

Metro files touched: `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`,
`app/src/main/java/com/intellitrip/DepartureRealtime.kt`,
`app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`,
`core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/RealtimeProviders.kt`.

---

## 5. Pattern 4 — Location / nearby stops & permissions UX

### How Transportr does it

- **Location model — `…/locations/WrapLocation.java`.** A serialisable wrapper
  over PTE's `Location` with a `WrapType` (`NORMAL` / `GPS`), `LocationType`
  (STATION / ADDRESS / POI / COORD / ANY), 1E6 integer coords, a "Null Island
  is not a valid location" guard, `getDrawable()` per type (GPS / station /
  address icons), `getName()` (coord → formatted coord string, else
  `uniqueShortName()`), and `isSamePlace()` (coarse ~100 m grid equality).
  The GPS pseudo-location is a first-class value: it can sit in the From
  field, and `DirectionsViewModel.swapFromAndToLocations()` refuses to swap
  it into To (GPS is From-only; the To is cleared instead).
- **Autocomplete — `…/locations/LocationView.kt` (+ `SuggestLocationsTask.java`,
  `SuggestLocationsFilter.java`).** A `LocationView` (custom `LinearLayout`)
  per field: typing past a threshold waits 300 ms (`AUTO_COMPLETION_DELAY`)
  then calls PTE `suggestLocations`; favourites, home, and work are injected
  into the same dropdown. No local index — every keystroke round-trips to the
  provider.
- **Nearby stops — `…/locations/NearbyLocationsLoader.java`** (STATION type
  only, `queryNearbyLocations(types, location, maxDistance, 0)`) and
  **`…/map/NearbyStationsDrawer.kt`.** Markers use a per-product icon
  (train/subway/tram/bus…), dedup by location, zoom-to-bounds over the new
  markers; tapping a marker returns its `WrapLocation` and opens its
  departures board. `MapFragment.kt` / `GpsMapFragment.kt` host this.
- **Position — `…/map/PositionController.kt`.** A three-state model,
  `PositionState { DENIED, DISABLED, ENABLED }`, seeded from the permission
  check + `LocationManagerCompat.isLocationEnabled()` at construction.
  Subscribes to GPS + NETWORK providers (1 s / 0 m), keeps only a *better*
  fix via `isBetterPosition()` (ported from the Android docs: ±2 min
  significantly newer/older, 200 m accuracy threshold, same-provider
  preference; `FIX_EXPIRY` 5 s), and reverse-geocodes each fix into a
  `WrapLocation` exposed as `positionName` (`MediatorLiveData`). Location
  updates are demand-driven: `NotifyingLiveData` starts/stops provider
  updates on activation.
- **Permissions UX — weak spot.** The GPS button in `DirectionsFragment`
  checks `ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION` and, if not
  granted, shows a **Toast** (`permission_denied_gps`) — it does not
  request the permission, explain why, or deep-link to settings. (Whether
  `GpsMapFragment` requests at runtime was not verified — the map path was
  not fully read.) The three-state model is good; the denial handling at
  the form is not.

### Metro mapping

- `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/LocationProvider.kt`
  — `interface LocationProvider { fun positions(): Flow<UserLocation>; fun hasPermission(): Boolean }`.
  Contract comment: "Silence from `positions` is legitimate: it means
  permission was denied or no provider is enabled, and callers must not
  treat it as an error." Seeded with the best last-known fix.
- `app/src/main/java/com/intellitrip/location/AndroidLocationProvider.kt`
  (Android implementation), `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/UserLocation.kt`,
  `app/src/main/java/com/intellitrip/WalkEstimate.kt`,
  `app/src/main/java/com/intellitrip/ui/MapCanvas.kt` (MapLibre host, owns no
  business logic; pushes `AppState` snapshots into `TransitRenderPipeline`),
  `app/src/main/java/com/intellitrip/ui/MapChrome.kt` (Compose chrome incl.
  `MyLocation` action), `app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt`.

### Verdict: IDEAS-ONLY

Borrow: (a) the **three-state position model** (DENIED / DISABLED / ENABLED)
as a UI seam — Metro's contract exposes only a `hasPermission()` boolean,
so "permission granted but location services off" and "permission denied"
collapse into the same silence; a `LocationState` enum would let the UI say
which one and what to do; (b) **nearby-stops-on-map with product icons and
tap-to-board** — Metro's `MapCanvas`/`TransitRenderPipeline` renders stops,
but whether a tapped stop opens its departures board was not established in
the files read (flagged below as to-verify); (c) the GPS-as-a-location-value
idea (a "Current location" pseudo-entry in the origin field) and the
swap-guard for it; (d) the 300 ms debounce on autocomplete (Metro has no
autocomplete UI yet — its static GTFS data could serve suggestions locally,
which would beat Transportr's network round-trip per keystroke). Do **not**
borrow the toast-and-give-up denial path.

Metro files touched: `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/LocationProvider.kt`,
`app/src/main/java/com/intellitrip/location/AndroidLocationProvider.kt`,
`app/src/main/java/com/intellitrip/ui/MapCanvas.kt`,
`app/src/main/java/com/intellitrip/ui/MapChrome.kt`,
`app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt`.

---

## 6. Pattern 5 — Offline behaviour / caching

### How Transportr does it — essentially none

- **Room — `…/data/Db.java`.** Version 1, four entities only:
  `FavoriteLocation`, `HomeLocation`, `WorkLocation`, `StoredSearch`.
  It persists favourites, home/work, and saved searches — **no trips, no
  departures, no tiles, no feed data**. There is no offline trip planning,
  no cached board, no stale-data serving.
- **No offline map.** Basemap is MapLibre with online tiles (JawgMaps,
  thanked in the README for free vector tiles). No MBTiles/PMTiles path
  exists in the tree.
- **Error path is the offline UX:** `TripsRepository` maps "no internet"
  to `R.string.error_no_internet`; `DeparturesActivity` does the same.
  Nothing is shown from cache because nothing is cached.
- **What persists:** `SettingsManager.kt` (SharedPreferences) — preferred
  products, walk speed, optimise mode, theme/language, the three network
  ids, onboarding flags (`LOCATION_ONBOARDING`, `TRIP_DETAIL_ONBOARDING`).
  Preferences are the whole offline story: `app/src/main/res/xml/preferences.xml`
  defines optimise (`pref_key_optimize`) and walk-speed
  (`pref_key_walk_speed`) list preferences, consumed as PTE
  `NetworkProvider.Optimize` / `WalkSpeed` in every `TripOptions`.

### Metro mapping — Metro is far ahead

- `core/atlas-offline/src/commonMain/kotlin/com/intellitrip/offline/OfflineBasemapStore.kt`
  — installed PMTiles v3 / MBTiles package lifecycle (host-validated,
  magic-bytes fallback), `InstallResult { Installed | Rejected }`.
- `core/atlas-offline/src/commonMain/kotlin/com/intellitrip/offline/BasemapPolicy.kt`
  — `BasemapAvailability { OnlineOnly | OfflineAvailable |
  OfflineOnlyMissing }`: a missing offline package degrades **loudly**,
  never a blank canvas. Transportr has no equivalent.
- `core/atlas-gtfs-static/src/commonMain/kotlin/com/intellitrip/gtfs/StaticFeedBinaryCache.kt`,
  `StaticFeedSnapshotStore.kt`, `StaticFeedRefresher.kt`,
  `core/atlas-offline/src/commonMain/kotlin/com/intellitrip/offline/StalenessModel.kt`,
  `OfflineRegistry.kt`, `OfflineFileStore.kt` — on-device GTFS + staleness
  model; `StaticNetworkPlanner` plans offline-first. Transportr cannot plan
  offline at all.
- `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt` — saved stops
  usable with no network and no login (atomic write + backup generation),
  which exceeds Transportr's Room favourites on durability.

### Verdict: IDEAS-ONLY (and the lesson is negative)

Nothing to borrow for offline/caching — Transportr has no cache to study.
The one transferable observation is the *minimal durable set*: home, work,
favourites, saved searches, and routing prefs are the only things that need
to survive offline, and Metro already persists the equivalents. Do not
imitate the "error string is the offline UX" pattern; Metro's
`StaleSuccess` + `FreshnessMetadata` (`docs/PROVIDER_CONTRACTS.md`) is the
right model.

Metro files touched (for reference only — no change proposed):
`core/atlas-offline/src/commonMain/kotlin/com/intellitrip/offline/OfflineBasemapStore.kt`,
`core/atlas-offline/src/commonMain/kotlin/com/intellitrip/offline/BasemapPolicy.kt`.

---

## 7. Pattern 6 — Accessibility (wheelchair / step-free)

### How Transportr does it — it doesn't

- **Code search for `wheelchair`, `step-free`, `stepFree`, `barrierFree`
  across the repo returned zero hits** (search API, before it rate-limited;
  the zero is corroborated by reading the query path: `TripsRepository`
  builds `TripOptions(products, optimize, walkSpeed, null, null)` — the
  trailing nulls are unexamined PTE parameters, not a step-free flag in
  Transportr's own code).
- The only `accessible` hit in the repo is `…/ui/BasePopupMenu.java:59`,
  `field.setAccessible(true)` — **Java reflection accessibility, not
  user accessibility**. No `contentDescription` audit was performed; the
  app's general TalkBack support was not assessed beyond noting that
  `DirectionsFragment` sets tooltip text on its icon buttons
  (`TooltipCompat.setTooltipText`).
- What exists instead: walk-speed preference (SLOW/NORMAL/FAST via PTE
  `WalkSpeed`) and optimise mode (`Optimize.LEAST_DURATION` etc.) in
  `SettingsManager` / `preferences.xml`, and a product/mode filter. Those
  are comfort preferences, not step-free routing — a slow walker and a
  wheelchair user are different constraints, and Transportr conflates them
  into one speed knob.

### Metro mapping — Metro is ahead; do not regress

- `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`
  — `TripPlanRequest.stepFree: Boolean = false`: the static planner never
  offers a trip with `wheelchairAccessible == 2` and never boards/alights/
  transfers at a stop with `wheelchairBoarding == 2`; `0`/unknown is never
  a ban and never a badge; the OTP provider honours it with
  `&wheelchair=true` on the plan URL.
- `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` —
  `Departure.isWheelchairAccessible` (only `1` is positive evidence; a
  stop marked unboardable vetoes the badge; an `ACCESSIBILITY_ISSUE`
  service alert vetoes it and its headline replaces the badge in the row
  and in the TalkBack sentence from `accessibilityLabel()`).

### Verdict: IDEAS-ONLY (nothing to take)

There is no wheelchair/step-free pattern in Transportr to borrow. Record
this as a confirmed gap in the *reference app*, not in Metro. The only
adjacent idea — a walk-speed preference wired into every query — Metro
already has as `TripPlanRequest.walkSpeedMetersPerSecond` (default 1.35)
and `maxWalkMeters` (2,000).

Metro files touched: none (no change proposed). Reference:
`core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`,
`app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`.

---

## 8. Additional patterns worth noting

### 8.1 Loading-Content-Error animator — REUSABLE CODE (the exception)

`…/ui/LceAnimator.java` (`public class LceAnimator`, Hannes Dorfmann 2015,
**Apache-2.0** header — see §1). Three static transitions over
`(loadingView, contentView, errorView)`: `showLoading` (instant, no
animation — "sometimes loading things is pretty fast"), `showContent`
(750 ms fade + vertical translate), `showErrorView` (750 ms fade-in of the
error view). Used identically in `TripsFragment` and `DeparturesActivity`,
so every async screen has the same three states with a retry button on the
error state. Metro's Compose UI can either vendor this file (Android Views
only — it manipulates `View` visibility/alpha) or, more likely, reimplement
its 3-state grammar (`Loading | Content | Error+retry`, no animation on the
fast path) in Compose. The *pattern* is IDEAS-ONLY for Compose; the *file*
is REUSABLE CODE for any Views code. Metro touch point (if the grammar is
adopted): `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` consumers
and any future itinerary UI.

### 8.2 Relative-time rendering — IDEAS-ONLY

`…/utils/DateUtils.kt`, `formatRelativeTime(context, date, max = 99)`:
returns a `(relativeTime, visibility)` pair — "now" at 0 min, "in X min" /
"X min ago" within ±99 min, a full date when not today, hidden otherwise.
Every time-bearing row (`TripViewHolder`, `DepartureViewHolder`,
`TripDetailFragment`) renders **both** a relative and an absolute time, and
the 30 s tick keeps the relative one honest. Metro's `Departure.wait`
("Due" / "N min", computed once at build time) is the same idea with a
stale-on-screen risk — see §4(c). Metro touch:
`app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`,
`app/src/main/java/com/intellitrip/ui/Formatting.kt` (exists in tree; not
read — verify before claiming a gap in formatting).

### 8.3 Favourites model: Home / Work / Trip — IDEAS-ONLY

`FavoriteTripType { HOME, WORK, TRIP }`, `HomeLocation` / `WorkLocation` as
separate Room entities with picker dialogs (`HomePickerDialogFragment`,
`WorkPickerDialogFragment`), and `SavedSearchesFragment` as the home screen
(saved searches + home/work shortcuts). The deep links
(`transportr://home|work|favorite`) make a favourite one tap from anywhere.
Metro has saved *stops* (`SavedPlacesStore`) but no Home/Work special
locations and no saved *trips* (`StoredSearch`). If Metro adds a home screen,
this is the shape — but note Transportr's favourites are stored as
provider-location ids, so they break if the provider changes; Metro's
feed-scoped `(feedId, stopId)` keys are the more durable version. Metro
touch: `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`,
`app/src/main/java/com/intellitrip/ui/SecondaryScreens.kt`.

### 8.4 Share trip / add to calendar — IDEAS-ONLY

`…/trips/detail/TripUtils.kt` (`share()` → `ACTION_SEND` plain text with
per-leg lines, product emoji, walk distances; `intoCalendar()` →
`ACTION_INSERT` calendar event with begin/end/title/location, toast on
`ActivityNotFoundException`). Small, self-contained, no backend. Metro has
no equivalent (tree grep confirms no share/calendar-export file). Metro
touch: future itinerary UI (no existing file) — see §3.

### 8.5 Product/mode filter + optimise + walk speed as query inputs — IDEAS-ONLY

`ProductDialogFragment` (mode multi-select persisted per product in
`SettingsManager.setPreferredProducts()`), optimise and walk-speed list
preferences, all folded into every `TripOptions`. Metro's `TripPlanRequest`
already carries `walkSpeedMetersPerSecond` / `maxWalkMeters` but has no
mode filter and no optimise mode — both would be new fields on
`TripPlanRequest` + UI in `PlanningTimeControls.kt` /
`app/src/main/java/com/intellitrip/ui/PlanningTimeControls.kt`. Metro touch:
`core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`,
`app/src/main/java/com/intellitrip/ui/PlanningTimeControls.kt`.

---

## 9. Gaps in Metro that Transportr exposes (summary)

| # | Gap in Metro (from files read) | Transportr evidence | Metro touch file |
|---|---|---|---|
| 1 | **No itinerary results list / trip-detail UI.** Routing engine exists; no screen renders `JourneyOption` legs, transfers, platforms, intermediate stops, or walk legs. | `TripsFragment` + `TripViewHolder`; `TripDetailFragment` + `LegViewHolder` | New UI; integrate `app/src/main/java/com/intellitrip/ui/RiderNavigation.kt`, `app/src/main/java/com/intellitrip/ui/MapChrome.kt`, `app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt` |
| 2 | **No share-trip / add-to-calendar export.** | `TripUtils.share()` / `intoCalendar()` | Future itinerary UI (§3) |
| 3 | **No via point in trip planning.** `TripPlanRequest` is origin/destination only. | `TripQuery.via`, provider-gated via field | `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt` |
| 4 | **No earlier/later paging of trips or boards; no arbitrary-time board query.** | `QueryMoreState` + `queryMoreTrips`; departures time picker + safety-margin paging | `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/HybridRoutingProvider.kt`, `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` |
| 5 | **Relative board times computed once; no re-render tick.** `minutesUntil` is build-time. | 30 s `CountDownTimer` → `notifyDataSetChanged()` | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` |
| 6 | **Location state is a boolean.** `hasPermission()` collapses denied vs location-off into silence. | `PositionState { DENIED, DISABLED, ENABLED }` | `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/LocationProvider.kt` |
| 7 | **No Home/Work special locations; no saved trips.** Saved stops only. | `FavoriteTripType`, `HomeLocation`/`WorkLocation`, `StoredSearch` | `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`, `app/src/main/java/com/intellitrip/ui/SecondaryScreens.kt` |
| 8 | **No mode filter / optimise mode on trip requests.** | `ProductDialogFragment`, `Optimize`/`WalkSpeed` prefs | `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`, `app/src/main/java/com/intellitrip/ui/PlanningTimeControls.kt` |

Areas where **Metro is ahead and Transportr offers nothing**: offline
basemaps + offline-first static planning (§6), realtime correctness and
staleness modelling (§4), step-free routing and the wheelchair badge (§7),
feed-scoped provider contracts (§2), durable saved places (§4).

## 10. What could not be verified live

1. **PTE's license.** `gitlab.com` is blocked by policy in this environment
   (`browser.open` on `https://gitlab.com/opentransitmap/public-transport-enabler`
   failed at the policy layer); web search did not state PTE's license.
   PTE is a separate work from Transportr — its terms must be read from its
   own repo before any reuse is considered. This does not affect the
   Transportr verdict (GPL-3.0-or-later stands on its own file text).
2. **GitHub code search rate-limited.** `search/code` returned HTTP 403
   rate-limit at ~14:27 UTC after the `wheelchair/accessible/step-free/
   barrierFree/offline/cache/Room` queries. The zero-hit accessibility
   result is therefore corroborated two ways (search + reading the query
   path and `TripOptions` call), but a repo-wide text grep was not possible;
   a stray mention in a string resource or comment could exist unobserved.
   The substantive claim — no step-free feature in planning or display —
   rests on the code path, not on the search alone.
3. **Not fully read:** `GpsMapFragment.kt` (whether it requests location
   permission at runtime — the form path only toasts on denial),
   `MapFragment.kt` / `MapViewModel.kt` (map-side nearby-stops wiring beyond
   `NearbyStationsDrawer`), `SettingsFragment.kt` internals (prefs confirmed
   via `preferences.xml` + `SettingsManager` instead),
   `TripReloader.kt` (described from its call site + name only),
   `SavedSearchesFragment.kt` (home-screen composition beyond its class
   role). Metro side: `Formatting.kt`, `ExploreScreen.kt`,
   `RiderNavigation.kt` internals, and whether a tapped map stop already
   opens a departures board (so gap §9 rows 4–6 are "not found in the files
   read", not proven absent repo-wide).
4. **No runtime check.** Nothing was built, installed, or run (per task).
   All behaviour claims are from source reads, including the 30 s timers,
   the swipe directions, and the LCE transitions.

## 11. Sources (all read live via `gh api`, master)

Transportr (`grote/Transportr`, `master`, pushed 2026-10-30): `LICENSE`;
`app/build.gradle`; `settings.gradle`; `app/src/main/res/xml/preferences.xml`;
`networks/TransportNetwork.kt`, `TransportNetworks.kt`,
`TransportNetworkManager.kt`; `trips/TripQuery.kt`,
`trips/search/DirectionsFragment.kt`, `DirectionsViewModel.kt`,
`TripsFragment.kt`, `TripsRepository.kt`, `TripViewHolder.kt`;
`trips/detail/LegViewHolder.kt`, `TripDetailFragment.kt`,
`TripDetailViewModel.kt`, `TripUtils.kt`; `departures/DeparturesActivity.java`,
`DeparturesLoader.java`, `DepartureAdapter.java`, `DepartureViewHolder.kt`;
`locations/WrapLocation.java`, `LocationView.kt`, `NearbyLocationsLoader.java`;
`map/PositionController.kt`, `NearbyStationsDrawer.kt`;
`settings/SettingsManager.kt`; `data/Db.java`; `ui/LceAnimator.java`,
`ui/BasePopupMenu.java` (line 59); `utils/DateUtils.kt`
(`formatRelativeTime`); `favorites/trips/FavoriteTripsFragment.java`
(head). Tree via `git/trees/master?recursive=1` (932 entries).

Metro (`GhostMan612/Metro-IntelliTrip`, master `9685075a8f2de3fb1d9dc9ce984135671c3111c0`,
verified via API): `LICENSE` (Apache-2.0 head); `ui/DepartureBoard.kt`
(head), `ui/MapCanvas.kt` (head), `ui/MapChrome.kt` (head),
`ui/SecondaryScreens.kt` (head), `ui/SavedPlacesStore.kt` (head);
`DepartureRealtime.kt` (head); `contracts/RoutingProvider.kt`,
`contracts/RealtimeProviders.kt`, `contracts/LocationProvider.kt`;
`routing/OpenTripPlannerRoutingProvider.kt` (head),
`routing/StaticNetworkPlanner.kt` (head); `domain/Journey.kt` (head);
`offline/OfflineBasemapStore.kt` (head), `offline/BasemapPolicy.kt`;
`docs/PROVIDER_CONTRACTS.md` (head). All Metro paths above verified present
in `rea-tree-master.txt` (341 lines).
