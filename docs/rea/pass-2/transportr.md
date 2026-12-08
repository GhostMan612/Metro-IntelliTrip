# REA Pass 2 — Deep Pass: Transportr (grote/Transportr) for Metro-IntelliTrip

Research only. No builds, commits, pushes, PRs, merges. No code copied into
any repo. All Transportr source read live via the GitHub API (`gh api
…/contents/…`, base64-decoded) on 2026-12-07. Metro paths read live via
`gh api` at master `9685075a8f2de3fb1d9dc9ce984135671c3111c0`.

Builds on `../rea-pass-1/transportr.md` (700 lines). It does **not** redo
pass 1's findings; it reads the files pass 1 explicitly left unread,
re-verifies the license and the code-search claims, resolves the Metro-side
open questions, and narrows pass 1's gap table. Paraphrase only — no
Transportr source is pasted in this file.

## 0. Target verification (live, this pass)

| Fact | Value (verified) |
|---|---|
| Repo | `grote/Transportr` — "Free Public Transport Assistant without Ads or Tracking" |
| Default branch | `master` |
| HEAD checked | `35bbbd6fd7f948f879595d90a4f249118727bbd1` — "Update Android Gradle Plugin, use KSP and fix layouts for edge-to-edge visualization (#1025)", committed 2026-10-30T18:25:12Z |
| Last push | `2026-10-30T18:25:13Z` (unchanged since pass 1 — same HEAD) |
| Stars | 1,175 |
| Tree | 932 entries (`git/trees/master?recursive=1`) |
| Version | 2.2.7, versionCode 131 (pass 1 read of `app/build.gradle`; HEAD unchanged, not re-read) |
| Stack | Kotlin 2.2.21, Views + ViewBinding, LiveData + `AsyncTaskLoader`, Dagger 2, Room v1, MapLibre Android SDK 12.0.1, OkHttp 5.4.0; minSdk 24, compile/targetSdk 36; applicationId `de.grobox.liberario` |

Metro target: `GhostMan612/Metro-IntelliTrip`, master
`9685075a8f2de3fb1d9dc9ce984135671c3111c0`, Apache-2.0 (LICENSE head read
live in pass 1; unchanged).

## 1. License — re-verified live from the file text

`LICENSE` fetched again this pass: **35,147 bytes, blob SHA
`94a9ed024d3859793618152ea559a168bbcbb5e2`** — identical to pass 1. It opens
"GNU GENERAL PUBLIC LICENSE, Version 3, 29 June 2007", Copyright (C) 2007
Free Software Foundation. Verbatim GPL-3.0. Every source file read carries
the "either version 3 of the License, or (at your option) any later version"
header — **GPL-3.0-or-later**. The API `license.key: gpl-3.0` agrees, but the
file text is what was relied on.

**Verdict unchanged: IDEAS-ONLY** for every pattern below, with the one
narrow exception in §1.1. GPL-3.0-or-later is strong copyleft; copying
Transportr code into Apache-2.0 Metro and distributing the result would
require the combined work to be distributed under GPL-3.0 (GPL §5c) — a
Glenn relicensing decision, out of scope, not assumed.

### 1.1 Header scan of every file read this pass

| File | Header |
|---|---|
| `map/GpsMapFragment.kt` | GPL-3.0-or-later |
| `map/MapFragment.kt` | GPL-3.0-or-later |
| `map/MapViewModel.kt` | GPL-3.0-or-later |
| `map/GpsMapViewModel.kt` | GPL-3.0-or-later |
| `map/BaseMapFragment.kt` | GPL-3.0-or-later |
| `map/MapActivity.java` | GPL-3.0-or-later |
| `map/SavedSearchesFragment.kt` | GPL-3.0-or-later |
| `trips/detail/TripReloader.kt` | GPL-3.0-or-later |
| `trips/search/SavedSearchesFragment.kt` | GPL-3.0-or-later |
| `locations/LocationFragment.java` | GPL-3.0-or-later |
| `ui/LceAnimator.java` | **Apache-2.0 (Hannes Dorfmann 2015) — the exception** |

No other non-GPL-licensed file was found among the files read this pass
or in pass 1. The scan covers only files actually opened; it is not a
repo-wide license audit (see §7).

### 1.2 The one exception — restated with a new detail

`ui/LceAnimator.java` (blob `3728fa029a1907070a348a5a2a81c073bfb9e700`,
4,365 chars) still carries the Hannes Dorfmann 2015 Apache-2.0 header and
is the only license-compatible file found. It is the Loading-Content-Error
animator from pass 1 §8.1. New detail from reading it in full: it is **not
dependency-free** — the content transition reads a dimension resource
(`lce_content_view_animation_translate_y`) for the vertical slide, so a
verbatim vendoring would need that one dimension defined in Metro (or the
translate dropped). It is Views-only (manipulates `View` visibility/alpha);
Metro is Compose, so the realistic reuse is still the 3-state grammar
(Loading | Content | Error+retry, no animation on the fast path),
reimplemented in Compose. Vendoring the file itself still needs Glenn's
go; nothing was copied anywhere in this pass.

## 2. PTE license — STILL UNVERIFIED (both routes blocked, exact blocks recorded)

public-transport-enabler (`com.gitlab.opentransitmap:public-transport-enabler`,
JitPack `09b90d37bfe452f7845f73aac256fd7eb2ae978a` per Transportr's
`app/build.gradle`) is the library behind nearly all of Transportr's
provider behaviour. Its license was unverified in pass 1; it remains
unverified after two fresh attempts this pass:

1. **Git clone attempt, 2026-12-07 ~14:04 CST:** `git clone --depth 1
   --filter=blob:none --sparse
   https://gitlab.com/opentransitmap/public-transport-enabler.git` —
   the command required an approval that was **not answered in time**, so
   the clone was not performed (no `pte-check` directory was created).
   **Do not retry the clone unless Glenn asks for it** — the unapproved
   action stays unretried.
2. **Raw LICENSE fetch, 2026-12-07 ~14:20 CST:** `browser.open` on
   `https://gitlab.com/opentransitmap/public-transport-enabler/-/raw/master/LICENSE`
   failed at the policy layer: *"Domain gitlab.com is blocked by policy"*,
   `browser_open source fetch failed without a source HTTP status`. Per the
   runtime instruction on that failure, this request was **not repeated**
   through any other tool or endpoint.

PTE terms stay **UNVERIFIED — do not guess**. This does not affect the
Transportr verdict (GPL-3.0-or-later stands on its own file text), and it
does not matter much for Metro in practice: Metro has its own GTFS/OTP
stack and should not adopt PTE. Any future PTE reuse needs its license
read from its own repo first, from an environment where gitlab.com is
reachable. The pass-1 maintenance note also stands: a comment on
Transportr issue #1003 says the GitLab PTE fork "is not being updated".

## 3. Deep reads — the files pass 1 left unread

### 3.1 `map/GpsMapFragment.kt` — resolves pass 1's open permission question

**Pass 1's open question is answered: yes, the map path requests the
permission at runtime.** The form path (`DirectionsFragment`) only shows a
Toast on denial, but the map path is different:

- On style load, if fine location is not granted it calls the runtime
  permission request (`requestPermissions`, `REQUEST_LOCATION_PERMISSION`);
  on grant it notifies the position controller and re-activates the
  location component. Denial is handled by the result callback, which
  simply does nothing further on denial (no rationale dialog, no
  settings deep-link).
- The GPS floating button is a three-way branch on the position state:
  DENIED → request permission; DISABLED (providers off) → short Toast
  that GPS is off; ENABLED → zoom to the last known fix, or Toast "no
  GPS fix" when there is none. The zoom floor is 14.
- The MapLibre location component is configured with a stale-state
  timeout equal to the position controller's fix-expiry (5 s), compass
  render mode, and the app's own position feed (not the SDK's default
  engine). A stale-fix listener and a camera-tracking listener feed the
  view model (see §3.3).
- The component is enabled/disabled directly from the three-state
  position model, and every new fix is force-pushed into it.

Borrowable, in Metro's terms: the **denial path is split by surface** —
the form toasts, the map requests. Metro already does better than the
form (see §4.5: permission is requested on explicit tap, never at
startup), so the borrow is narrow: the map-side request-on-style-load
(i.e. request when the map surface that needs it first appears) and the
three-way FAB branch with distinct DENIED / DISABLED / ENABLED behaviour.
Metro's `MyLocation` action currently has no DISABLED branch (see §4.5).

Verdict: IDEAS-ONLY. Metro touch:
`app/src/main/java/com/intellitrip/ui/MapChrome.kt` (MyLocation action),
`app/src/main/java/com/intellitrip/ui/MapCanvas.kt`,
`core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/LocationProvider.kt`,
`app/src/main/java/com/intellitrip/location/AndroidLocationProvider.kt`.

### 3.2 `map/MapFragment.kt` + `map/MapViewModel.kt` + `map/MapActivity.java` + `locations/LocationFragment.java` — the full tap-to-board chain

This is the most valuable deep read: the complete interaction grammar
from map tap to departures board.

**Selection model (`MapViewModel`).** One `selectedLocation` live value,
a `markerClicked` one-shot event, a `mapClicked` one-shot event, and a
`findNearbyStations` one-shot event. A single `liveBounds` value is derived
from the favourite locations + home + work + current position
(`switchMap`): it is null unless at least two points exist, in which case
it is the bounding box over all of them. A `transportNetworkWasChanged`
flag forces a re-zoom after a network switch. `geo:` intents are parsed
into a selected location (invalid ones warn + Toast). The view model
extends the saved-searches view model, so the map screen and the
directions screen share the favourites/home/work state.

**Map gestures (`MapFragment`).** Map tap clears focus/keyboard (via
`mapClicked`). Map **long-press selects a location at that point** (a bare
coordinate, no station id). Marker tap has two steps: tapping a nearby-
station marker selects that station; tapping the *already-selected*
marker fires `markerClicked`. On map-ready it primes a nearby-stations
load with a placeholder location; `findNearbyStations` re-loads within
1,000 m of a chosen location. A load failure Toasts "error finding nearby
stations" and still marks the search done. On style load, a fresh start
zooms to the favourites/home/work/position bounds, else to the user's
location. On network change, the nearby-stations loader is destroyed so
stale markers are not re-added.

**Activity wiring (`MapActivity`).** The bottom sheet has three states and
explicit transitions: hidden (clears the search field, resets, swaps the
FABs, peek height 0); collapsed (saved searches visible, peek height
auto); expanded (location detail). Selecting a location swaps the sheet
content to a `LocationFragment` and expands it. `markerClicked` (second
tap on the selected marker) collapses the sheet and puts the location
into the search field. Hiding the sheet re-opens the search dropdown
after a 500 ms delay. The directions FAB starts directions from GPS with
the currently shown location as the destination, if any. First run shows
a changelog dialog; a one-time onboarding prompt targets the bottom
sheet. Debug builds enable StrictMode (detect-all, penalty-log).

**Location detail (`LocationFragment`).** The bottom sheet for a selected
location contains, in order: name/icon/lines (tapping any of them
re-centres the map on the location), a horizontal line-chip list, a
**Departures button — shown only when the location has an id**
(a bare long-pressed coordinate gets no departures button), a Nearby
Stations button (hides itself, shows progress, fires the nearby search),
a Share button (fires a `geo:` intent), and an overflow menu. A bare
coordinate triggers a reverse-geocode to fill in the name. The departures
button opens `DeparturesActivity` with the location attached. This is the
confirmed tap-to-board path: **marker tap → select → bottom sheet →
Departures button → board**. There is no direct marker-tap-to-board; the
sheet is always the intermediate step, and the departures affordance is
gated on the location having a provider id.

Borrowable, in Metro's terms: (a) the two-tap marker grammar (first tap
selects + opens sheet, second tap collapses + fills search) — Metro's
sheet already opens on tap, so the borrow is only the second-tap
behaviour; (b) long-press-to-select-a-coordinate with reverse-geocoded
name and *no* departures button (Metro's sheet has no coordinate-tap
path at all — see §4.1); (c) the fresh-start zoom rule (favourites
bounds, else my location) — Metro's `recenter` is a fixed default view;
(d) the nearby-stations radius load (1,000 m) triggered from the sheet
rather than continuously; (e) gating the departures affordance on the
location having an id, instead of showing a board that cannot load.

Verdict: IDEAS-ONLY. Metro touch:
`app/src/main/java/com/intellitrip/ui/MapCanvas.kt` (tap/long-press
handling — `onMapTap` currently has no long-press equivalent),
`app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt` (sheet states,
second-tap behaviour, coordinate selection),
`app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`selectFeature`,
`recenter`).

### 3.3 `map/GpsMapViewModel.kt` — the GPS FAB state machine

A small interface + implementation, worth reading whole because the
pattern is compact: three states — DISABLED, ENABLED, TRACKING — derived
by a mediator over three inputs: the position state, whether the camera
is tracking, and whether the fix is stale. Any of DENIED / DISABLED /
stale forces DISABLED; ENABLED + not tracking is ENABLED; ENABLED +
tracking is TRACKING. The FAB's icon/background colours follow the
state. Note the asymmetry: a *stale* fix demotes the FAB to DISABLED
visually even though permission is granted — staleness is treated as
unavailability at the control, not just in the data.

Borrowable: the mediator shape itself (three inputs → one control state)
and the stale-demotes-the-control rule. Metro has the inputs scattered
(`userLocation`, `locationDenied`, follow state) but no single derived
control state for its locate button, and no stale-fix signal at all.

Verdict: IDEAS-ONLY. Metro touch:
`app/src/main/java/com/intellitrip/ui/MapChrome.kt`,
`app/src/main/java/com/intellitrip/IntelliTripViewModel.kt`,
`core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/LocationProvider.kt`.

### 3.4 `map/BaseMapFragment.kt` — map host mechanics

- Basemap is **online-only Jawg vector tiles** (style URL + access token),
  confirming pass 1 §6: no MBTiles/PMTiles path, no offline-pack UI.
  Thematic style follows the app theme; a style change forces a full
  style reload, with a workaround that re-applies the style after a theme
  switch.
- An attribution line with a tappable link is always shown.
- **Map padding is retained state, not a one-shot call:** a `MapPadding`
  value (plus a base `mapPadding` dimension) is stored and re-applied on
  every camera update, so sheet-driven padding survives camera moves.
  `animateTo` applies padding, then eases the camera over 1,500 ms, and
  only zooms in when the current zoom is below the target (never zooms
  out to reach a target). `zoomToBounds` has animated and instant
  variants.
- Full MapView lifecycle forwarding (create/start/resume/pause/stop/
  save-instance-state/low-memory/destroy).

Borrowable: the retained-padding pattern (padding as state re-applied per
camera update, so a bottom sheet never loses its map inset) and the
zoom-floor rule in `animateTo`. Metro's `MapCanvas` already reinstalls
layers per style generation (`styleGeneration` bump) and handles lifecycle
forwarding with a glide gate, so the padding pattern is the only new
piece — and only if Metro's sheet-driven camera moves ever lose their
inset.

Verdict: IDEAS-ONLY. Metro touch:
`app/src/main/java/com/intellitrip/ui/MapCanvas.kt`.
Note for the record: the backup manifest (`app/src/main/res/xml/backup.xml`)
excludes the file domain from Auto Backup with the comment that it holds
"only the offline map tiles" — i.e. MapLibre's implicit on-disk tile
cache. That is the SDK's automatic cache directory, not a user-facing
offline-maps feature; there is no download/manage UI for it anywhere in
the code (see §5).

### 3.5 `trips/detail/TripReloader.kt` — re-query + structural re-match

Read in full; the mechanism is more specific than pass 1's call-site
description:

- Reload re-runs the *same* from/via/to query at the trip's original
  departure time **minus 5 seconds** ("use a new date slightly earlier to
  avoid missing the right trip"), on a raw worker thread, with the same
  products/optimise/walk-speed options.
- The reloaded trip is matched **structurally, not by id** — the code
  comment states the trip id is "too generic with some providers" to rely
  on. The match keys, all required to agree: number of changes, leg
  count, planned duration, first public leg's departure time, last public
  leg's arrival time, first and last public leg's line labels; when there
  are no public legs it falls back to first/last departure/arrival times.
- On success the matched trip replaces the displayed one; on any failure
  (non-OK status, no match, exception) it posts an error string that
  appends the provider status name or the exception text.

Borrowable: the re-query-minus-5-seconds rule and the structural-identity
match (transfers + leg count + planned duration + first/last times +
first/last line labels) as the way to re-identify "the same trip" after a
re-plan, since GTFS/OTP trip ids are not guaranteed stable across planner
runs. This is directly relevant to Metro's future itinerary detail
refresh, and to the cross-date/"~" planning work: a re-plan that cannot
find "the same trip" should say so with the provider status attached,
not silently show a different trip.

Verdict: IDEAS-ONLY. Metro touch: future itinerary UI (no existing file)
+ `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/HybridRoutingProvider.kt`
(re-plan entry point) +
`core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt`
(`JourneyOption` identity — today it has an `id`, with no documented
structural-match fallback).

### 3.6 `trips/search/SavedSearchesFragment.kt` and `map/SavedSearchesFragment.kt` — same screen, different tap

Both are thin subclasses of `FavoriteTripsFragment` (home/work pickers +
saved searches list). The difference is exactly one method, and it
matters:

- **Search host:** tapping Home/Work sets the To field to that location
  and immediately runs the search.
- **Map host:** tapping Home/Work opens directions **from GPS (current
  location)** to that location — i.e. "take me home/work from here".

Borrowable: the host-dependent tap — a saved place means "plan from
here" on the map and "plan to here" in the planner. Metro has saved
*stops* (`SavedPlacesStore`) but no Home/Work special locations and no
saved trips, so the whole shape is still future work; when it lands,
the map-host variant (from-GPS) is the one Metro's map-first UI wants.

Verdict: IDEAS-ONLY. Metro touch:
`app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`,
`app/src/main/java/com/intellitrip/ui/SecondaryScreens.kt`.

## 4. Metro side — pass 1's open questions, now resolved

All Metro files below were read live via `gh api` at master
`9685075a8f2de3fb1d9dc9ce984135671c3111c0`.

### 4.1 Tapped map stop DOES open a departures board — CONFIRMED YES

Pass 1 left this open ("whether a tapped stop opens its departures board
was not established in the files read"). It is established now:
`app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt` →
`StopDetailBody` renders the tapped stop's departures **inline in the
bottom sheet** (filtered by feed id + stop id), with distance/walk time
from the user's location and a "Save this stop" button; an empty state
says plainly "No upcoming departures … once the schedule for this area
is downloaded" rather than rendering an empty list. The sheet also
handles the ambiguous case Metro's tap model needs and Transportr's
lacks: `MapSelection.Ambiguous` offers a disambiguation list ("Several
things here") instead of silently picking one feature when a stop and a
vehicle share a pixel. `MapCanvas.onMapTap` resolves the tap against
rendered features and the view model stores it as `mapSelection`
(`IntelliTripViewModel.selectFeature`, lines ~827, ~919, ~968).

**Consequence:** Transportr's tap-to-board chain (§3.2) is not a gap for
Metro — Metro's inline-sheet version is the better shape (no separate
board activity, no id-gating needed because the sheet already knows the
stop). What Metro still lacks, per §3.2, is only the adjacent affordances:
long-press-to-select-a-coordinate, the second-tap collapse, and the
nearby-stations button. Pass 1 gap table row "tap-to-board" is **closed**.

### 4.2 The 30-second re-render tick EXISTS in Metro — pass 1 gap #5 is MOOT

Pass 1 §4(c) said relative board times were "computed once at build
time" and flagged the tick as a borrow "if Metro already ticks elsewhere,
(c) is moot — it was not found in the files read". It does tick elsewhere:
`app/src/main/java/com/intellitrip/ui/ExploreScreen.kt` →
`NearbyDeparturesSheet` runs a `LaunchedEffect` loop that bumps a tick
every 30 s and rebuilds rows with `copy(minutesUntil = …)`, without
refetching, and the loop is cancelled by sheet dismissal via composition
disposal. `Formatting.kt` confirms the `"~"` marker survives reticking
because the copy preserves `isApproximate`. **Pass 1 gap table row 5 is
closed — do not borrow the tick; Metro already has it.** (Whether the
*stop sheet* rows in `MapFeatureSheet.StopDetailBody` retick the same way
was not checked — `StopDetailBody` renders `boardWaitText(d)` directly
with no visible ticker; that is a narrower open question, not the
board-level gap pass 1 stated.)

### 4.3 `Formatting.kt` — read; relative-time rendering exists

`app/src/main/java/com/intellitrip/ui/Formatting.kt` (2,076 chars):
`formatterTime` (24 h `HH:mm`), `journeyHeadline` (departure → arrival ·
minutes), `boardWaitText` (the `"~"` approximate marker), and `legSummary`
(walk legs as "Walk N m" with an explicit "(straight-line)" suffix when
the walk is crow-flies; transit legs as route + delay + times). Pass 1
§8.2's "verify before claiming a gap in formatting" is answered: there is
no formatting gap of the kind Transportr's `formatRelativeTime` would
fill. Metro's relative times are computed from `scheduledTime - now` at
render/tick time, not from a shared relative-time formatter — the only
remaining borrow from Transportr's `DateUtils` is the ±99-minute
visibility rule (hide the relative time when the departure is far away),
which Metro does not apply (rows show a wait however large).

Verdict: IDEAS-ONLY (the ±99 min rule only). Metro touch:
`app/src/main/java/com/intellitrip/ui/Formatting.kt`,
`app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`.

### 4.4 `RiderNavigation.kt` — navigation only, no itinerary UI

Read in full (4,670 chars): an enum of four destinations (Explore, Plan,
Saved, More) and a bottom bar / navigation rail. Explicit TalkBack
wording ("Plan a trip", not "Plan Plan"); only Explore carries a badge,
and only to say the schedule is missing. No itinerary, results-list, or
trip-detail UI lives here or is referenced from here. **Pass 1's biggest
gap stands, narrowed by §4.1:** there is still no results-list screen
(the `ui/` tree has no `PlanScreen`/`TripResults` file — verified against
`metro-tree-9685075.txt`), but a *single-journey* detail already exists
inside the sheet: `MapFeatureSheet.JourneyDetailBody` renders one
`JourneyOption`'s legs in rider language ("Walk N min (M m)"; "Route R,
stop A to stop B, on time/delayed/canceled/scheduled, no live data") with
a "Show on map" action and a stale-journey empty state ("It belonged to
an earlier plan. Run the plan again…"). So the missing piece is precisely
the **results list** (choose among `AppState.journeys`), not the detail
renderer — the detail grammar exists and the list would feed it.

### 4.5 Location state — Metro is further along than pass 1 knew, one state short

`app/src/main/java/com/intellitrip/ui/MapChrome.kt` (38,799 chars) and
`IntelliTripViewModel.onLocateMe` show Metro already distinguishes three
cases in the status line: `locationDenied` → "permission denied";
permission granted but no fix → "tap to locate"; not granted → "permission
needed"; plus a live accuracy readout ("±N m") when a fix exists. The
view model requests permission **on explicit tap only, never at startup**
("a map app that asks for location before the user has touched anything
is the behavior people distrust"), sets `locationDenied` on refusal, and
collects fixes until backgrounding ends the follow (re-tap to resume).
`MapChrome` also offers "My location" as an origin/destination choice in
the planner when a fix exists.

What is still missing, against Transportr's three-state model: there is
**no DISABLED state** — "permission granted but location providers off"
collapses into the same silence as "no fix yet". The contract
(`LocationProvider.hasPermission(): Boolean`) cannot express it, and no
`isLocationEnabled`-style check was found in the files read. Also missing:
a stale-fix signal (Transportr demotes the FAB on staleness, §3.3) and a
TRACKING visual state distinct from ENABLED. **Pass 1 gap table row 6 is
narrowed, not closed:** denied vs not-granted is covered; providers-off
vs no-fix-yet is not.

## 5. Code search — confirming grep (pass 1's rate-limited finding, re-run)

GitHub code search (`search/code`, `repo:grote/Transportr`), run live
this pass. No 403/429 this time; one transient stream error on the first
`accessible` query, retried successfully.

| Term | Hits | `incomplete_results` | What the hits are |
|---|---|---|---|
| `wheelchair` | 0 | false | — |
| `barrierFree` | 0 | false | — |
| `stepFree` | 0 | false | — |
| `step-free` | 0 | false | — |
| `accessible` | 2 | false | `ui/BasePopupMenu.java` (Java reflection `setAccessible(true)` — not user accessibility, as pass 1 found) and `LICENSE` (the word inside the GPL text) |
| `cache` | 3 | false | `ui/LceAnimator.java` (comment: "retrieve data from memory cache"), `app/src/main/res/values-fr/strings.xml` (false positive — French "cachent", "hide"), `.github/workflows/build.yml` |
| `offline` | 3 | false | `app/src/main/res/xml/backup.xml` (comment: the file domain holds "only the offline map tiles" — see §3.4), `values-it/strings.xml` + `values-pt-rBR/strings.xml` (translations of `trip_error_service_down`: "data provider is currently offline") |

**Pass 1's zero-hit accessibility finding is now confirmed by a
completed repo-wide search, not just by reading the query path.**
Transportr has no wheelchair/step-free/barrier-free feature in code,
strings, or comments. The `offline`/`cache` hits likewise confirm pass 1
§6 with one nuance: the backup-manifest comment proves MapLibre's
implicit on-disk tile cache exists, but there is still **no offline
feature in code** — no download, no pack management, no cached-board
serving. The "offline" strings are error text for a down provider, not
an offline mode. Metro stays ahead on offline and accessibility; nothing
to borrow on either axis.

## 6. Pattern verdicts with exact Metro file mappings (this pass only)

New or narrowed verdicts. Pass 1's table (§9) stands except where §4/§7
of this file says otherwise.

| # | Pattern (Transportr, paraphrased) | Verdict | Exact Metro file(s) it would touch |
|---|---|---|---|
| D1 | GPS FAB three-state machine: position state + camera-tracking + fix-staleness mediated into DISABLED / ENABLED / TRACKING; stale fix demotes the control | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/MapChrome.kt`; `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`locationDenied`, follow state); `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/LocationProvider.kt` |
| D2 | Map-side runtime permission request when the map surface first needs it (vs form-side Toast on denial) | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/MapCanvas.kt`; `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`onLocateMe`) |
| D3 | Providers-off (DISABLED) as a distinct location state with its own message, separate from denied and from no-fix-yet | IDEAS-ONLY | `core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/LocationProvider.kt`; `app/src/main/java/com/intellitrip/location/AndroidLocationProvider.kt`; `app/src/main/java/com/intellitrip/ui/MapChrome.kt` |
| D4 | Two-tap marker grammar (tap selects + opens sheet; second tap on the selected marker collapses sheet + fills search) | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt`; `app/src/main/java/com/intellitrip/ui/MapCanvas.kt` (`onMapTap`); `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`selectFeature`) |
| D5 | Long-press map to select a bare coordinate, reverse-geocoded name, departures affordance withheld (no id → no board) | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/MapCanvas.kt` (no long-press hook exists today); `app/src/main/java/com/intellitrip/ui/MapFeatureSheet.kt` |
| D6 | Fresh-start zoom: favourites/home/work/position bounds, else my location | IDEAS-ONLY | `app/src/main/java/com/intellitrip/IntelliTripViewModel.kt` (`recenter`); `app/src/main/java/com/intellitrip/ui/MapCanvas.kt` |
| D7 | Trip re-identification by structural signature (transfers + leg count + planned duration + first/last times + first/last line labels) after re-querying at depart-minus-5-seconds | IDEAS-ONLY | Future itinerary UI (no existing file); `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/HybridRoutingProvider.kt`; `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt` (`JourneyOption` identity) |
| D8 | Saved-place tap means different things per host: planner host sets To + searches; map host plans from GPS to the place | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/SavedPlacesStore.kt`; `app/src/main/java/com/intellitrip/ui/SecondaryScreens.kt` |
| D9 | Map padding held as retained state and re-applied on every camera update, so a sheet never loses its inset; zoom-floor rule (animateTo never zooms out to reach a target) | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/MapCanvas.kt` |
| D10 | Relative-time visibility cap (±99 min: hide the relative time when the departure is far away) | IDEAS-ONLY | `app/src/main/java/com/intellitrip/ui/Formatting.kt`; `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` |
| D11 | LCE 3-state grammar (Loading | Content | Error+retry, instant loading transition) | REUSABLE FILE (Apache-2.0, §1.2) for Views; IDEAS-ONLY grammar for Compose | `app/src/main/java/com/intellitrip/ui/DepartureBoard.kt` consumers; future itinerary UI. Vendoring needs Glenn's go + the one dimension resource. |

Explicitly **not** borrowed (Metro already has the better version, confirmed
this pass): tap-to-board (§4.1 — Metro's inline sheet beats the separate
board activity), the 30 s re-render tick (§4.2 — already exists in
`NearbyDeparturesSheet`), the ambiguous-tap disambiguation list (Metro has
it; Transportr does not), offline behaviour (§5 — Transportr has none),
step-free/accessibility (§5 — Transportr has none).

## 7. Revised gap table (pass 1 §9, updated by this pass)

| Pass 1 # | Status after deep pass |
|---|---|
| 1 — No itinerary results list / trip-detail UI | **Narrowed, still open.** Single-journey detail exists (`MapFeatureSheet.JourneyDetailBody` renders legs in rider language with a stale-journey state). The missing piece is precisely the **results list** over `AppState.journeys` — no `PlanScreen`/`TripResults` file exists in the tree. The TripReloader pattern (D7) is the refresh mechanism that list's detail view would use. |
| 2 — No share-trip / add-to-calendar export | Unchanged, still open. (Not re-examined this pass; pass 1's tree grep stands.) |
| 3 — No via point in trip planning | Unchanged, still open. (Not re-examined this pass.) |
| 4 — No earlier/later paging; no arbitrary-time board query | Unchanged, still open. (Not re-examined this pass.) |
| 5 — Relative board times computed once; no re-render tick | **CLOSED — moot.** The 30 s ticker exists in `NearbyDeparturesSheet` (`ExploreScreen.kt`). Narrower open question: `MapFeatureSheet.StopDetailBody` rows show no visible ticker. |
| 6 — Location state is a boolean | **Narrowed, still open.** Denied / granted-no-fix / not-granted are distinguished in `MapChrome`'s status line and `locationDenied` exists in `AppState`. Missing: the DISABLED (providers-off) state, a stale-fix signal, and a TRACKING visual state (D1, D3). |
| 7 — No Home/Work special locations; no saved trips | Unchanged, still open; deepened by D8 (host-dependent tap semantics to preserve when it lands). |
| 8 — No mode filter / optimise mode | Unchanged, still open. (Not re-examined this pass.) |
| Pass 1 open Q — tapped map stop → departures board? | **CLOSED — yes.** `MapFeatureSheet.StopDetailBody` shows the stop's departures inline (§4.1). |
| Pass 1 open Q — does `GpsMapFragment` request permission at runtime? | **CLOSED — yes.** It requests on style load; denial is a silent no-op (§3.1). |

## 8. What stayed unverified

1. **PTE's license.** Both routes blocked with the exact errors in §2
   (clone: approval not answered in time, not retried per instruction;
   raw fetch: `gitlab.com` blocked by policy). Terms remain UNVERIFIED;
   do not guess. Needs an environment where gitlab.com is reachable, or
   Glenn's go to retry the clone.
2. **Repo-wide license audit of Transportr.** The header scan (§1.1)
   covers the 11 files read across both passes, not all 932 tree entries.
   The GPL-3.0-or-later verdict for the repo rests on the LICENSE file
   text plus the uniform headers in every file opened; a stray
   differently-licensed file elsewhere in the tree cannot be ruled out
   from this pass alone. Only `LceAnimator.java` is claimed as an
   exception.
3. **`StopDetailBody` reticking.** Whether the stop-sheet departure rows
   re-render every 30 s like the Explore sheet does was not established
   (no ticker visible in the file as read). Narrower than pass 1's gap
   #5, which is closed at the board level.
4. **No runtime check.** Nothing was built, installed, or run. All
   behaviour claims are from source reads, including the FAB state
   transitions, the bottom-sheet state machine, and the TripReloader
   match keys.
5. **Pass 1 items not re-examined:** `SettingsFragment.kt` internals,
   share/calendar export absence, via-point absence, earlier/later paging
   absence, mode-filter absence — pass 1's findings on those stand
   unmodified.

## 9. Sources (all read live, 2026-12-07)

Transportr (`grote/Transportr`, master `35bbbd6fd7f948f879595d90a4f249118727bbd1`,
2026-10-30): `LICENSE`; `map/GpsMapFragment.kt`, `map/MapFragment.kt`,
`map/MapViewModel.kt`, `map/GpsMapViewModel.kt`, `map/BaseMapFragment.kt`,
`map/MapActivity.java`, `map/SavedSearchesFragment.kt`,
`trips/detail/TripReloader.kt`, `trips/search/SavedSearchesFragment.kt`,
`locations/LocationFragment.java`, `ui/LceAnimator.java`,
`app/src/main/res/xml/backup.xml`. Tree via `git/trees/master?recursive=1`
(932 entries). Code search via `search/code` (7 queries, all
`incomplete_results: false`).

Metro (`GhostMan612/Metro-IntelliTrip`, master
`9685075a8f2de3fb1d9dc9ce984135671c3111c0`): `ui/Formatting.kt`,
`ui/ExploreScreen.kt`, `ui/RiderNavigation.kt`, `ui/MapCanvas.kt`,
`ui/MapChrome.kt`, `ui/MapFeatureSheet.kt`,
`IntelliTripViewModel.kt` (relevant sections). Paths verified against
`metro-tree-9685075.txt`.

Working files for this pass (evidence, not deliverables):
`~/workspace/metro-intellitrip-docs/rea-pass-2/transportr/` (fetched
Transportr sources, LICENSE text, tree listing) and
`~/workspace/metro-intellitrip-docs/rea-pass-2/metro-{Formatting,RiderNavigation,MapCanvas,MapChrome}.kt`
(Metro sources fetched this pass; `metro-ExploreScreen.kt`,
`metro-MapFeatureSheet.kt`, `metro-IntelliTripViewModel.kt` were already
present from sibling workers).
