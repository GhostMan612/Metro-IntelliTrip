# REA Pass 2 — Deep Pass: OpenTripPlanner (opentripplanner/OpenTripPlanner)

Research only. No code copied into any repo, no PR opened, nothing built, no
upstream source pasted into this file — patterns are paraphrased in my own
words throughout. Builds on pass 1
(`~/workspace/metro-intellitrip-docs/rea-pass-1/opentripplanner.md`, 466 lines)
and does **not** redo its findings: it closes the items pass 1 explicitly left
open, verifies the three fare-mapper filenames pass 1 could only cite from
search results, and resolves the feed-data questions against the live Metro
Transit feed (read-only public download, §7).

- **OTP revision read:** `dev-2.x` (default branch) at **`a53d9248`**,
  2026-12-07 15:11 UTC — "Merge pull request #8312 … Move
  DirectTransferAnalyzer logic into street module and parallelise it".
  `pom.xml` declares version `2.11.0-SNAPSHOT`. (Pass 1 saw `7dbb775`,
  2026-12-07 12:35 UTC; the branch has moved on since.)
- **Metro revision read:** master `9685075a8f2de3fb1d9dc9ce984135671c3111c0`
  ("docs+contract: ADR-008 STIDX v5 CSR + RAPTOR scope … (#67)"),
  2026-12-07 13:41 UTC. Every Metro path named below was re-verified present
  in the live master tree (recursive tree API, 671 paths) at that SHA.
- **Method:** direct file reads via the GitHub contents API (base64-decoded)
  plus the code-search API, which worked this pass (pass 1's 403 is gone — no
  429/403 encountered; core rate remaining 4,873, search 30 at end of reads).
  Raw files read are kept as evidence under
  `~/workspace/metro-intellitrip-docs/rea-pass-2/src/` (OTP `src/raptor/`,
  `src/gtfs/`, `src/updater/`, `src/repo/`; Metro `src/metro/`). Nothing from
  those files is pasted into this document.

## 1. License re-verified live — LGPL-3.0-or-later, unchanged

- `LICENSE` re-read in full at `a53d9248`: **2,195 bytes**, byte-identical
  size to pass 1, same text — GNU Lesser General Public License v3, "either
  version 3 of the License, or (at your option) any later version"
  (**LGPL-3.0-or-later**). Root still ships `lgpl-3.0.txt`. The incorporated-work
  notices are unchanged (Apache-2.0 parts: Brian Ferris / Google / Codemass /
  Laurent Gregoire / JH Labs; LGPL-2.1-or-later part: Eric Grosso).
- The GitHub API `license` field now returns `spdx_id: null, key: null`
  (pass 1 saw `NOASSERTION`/`other`). The field is still wrong/incomplete;
  the file text governs, as pass 1 established.
- **Verdict unchanged: IDEAS-ONLY for every pattern below.** Copying OTP
  source (or a close translation) into Metro would make that code an LGPL
  derivative inside an Apache-2.0 repo; library-linking is unavailable (OTP is
  a Java server, Metro's planner is KMP `commonMain`); the already-built
  remote-service use over HTTP
  (`core/atlas-routing/.../routing/OpenTripPlannerRoutingProvider.kt`) is
  license-clean. Pass 1 §1 stands in full; nothing in this pass re-opens it.

## 2. RaptorSearchWindowCalculator — now read in full (was listed-only)

File: `raptor/router/.../rangeraptor/transit/RaptorSearchWindowCalculator.java`
(4,677 chars). Wired in by `RaptorConfig.searchWindowCalculator()`, which
feeds it the deployment's tuning parameters.

### What it does, in my own words

- It derives the three Range-RAPTOR inputs — earliest departure time (EDT),
  latest arrival time (LAT), and search-window length — from whichever of them
  the request already fixes, plus two heuristics obtained from a cheap
  one-iteration probe search: a lower bound on in-vehicle time and a lower
  bound on waiting time.
- **Window formula (no window given):** window = round-to-step(
  minimum-window + transit-coefficient × min-transit-time +
  wait-coefficient × min-wait-time), capped at a maximum window. Defaults
  (from the coefficients interface): transit-coefficient 0.5, wait-coefficient
  0.5, minimum window 40 minutes, maximum window 3 hours, rounding step
  10 minutes. The maximum window is the parameter the authors say affects
  response time most.
- **Both EDT and LAT given:** the window is the gap between them minus
  min-transit-time, rounded to the step — with *no* upper cap in this branch.
- **Only LAT given:** EDT is backed off from LAT by (window + min-transit-time
  rounded down to the minute). The symmetric EDT-only case falls out of the
  same arithmetic.
- **Rounding discipline:** transit time is rounded *down* to the whole minute
  before it enters the travel window; the window itself is rounded to the
  *nearest* step multiple. Negative inputs are rejected.
- **Operational note:** the calculator is stateful and explicitly not
  thread-safe — a fresh instance per calculation. It throws if the heuristic
  transit time was never supplied.

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| `RaptorSearchWindowCalculator` + coefficient defaults (0.5 / 0.5 / 40 min / 3 h / 10 min step) | `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt` | IDEAS-ONLY. Metro plans a single departure time today; if Phase B/C ever offers "later departure, earlier arrival" alternatives, this is the established shape: probe once for a transit-time lower bound, then size the window as a linear function of that bound with a floor and a cap. The concrete numbers are Entur-scale tuning, **not** portable to a 467-pattern feed — Metro would re-derive its own coefficients from its own timings. The portable ideas are the formula shape, the floor-plus-cap, and the "round the window, floor the transit time" discipline. No Metro gap: this is a future option, not Phase B scope. |

## 3. Multi-criteria Pareto internals — now read in full (was listed-only)

Files read: `McRangeRaptorWorkerState.java`,
`MultiCriteriaRoutingStrategy.java`, `McStopArrivals.java`,
`ArrivalParetoSetComparatorFactory.java`, `AbstractPatternRide.java`,
`PatternRideC1.java`, `PatternRideC2.java`, `ParetoSet.java`,
`ParetoComparator.java`, `McRaptorRouterResult.java`.

### 3.1 The state machine: markers, not rounds, delimit visibility

The multi-criteria worker keeps, per stop, a Pareto set of arrivals, plus a
*marker* inside each set that divides "old" from "new" arrivals. Only arrivals
after the marker are visible to the next step. The marker advances (never
backwards) at exactly three lifecycle points:

1. **Setup of each Range-RAPTOR outer iteration** — the marker jumps past
   *all* existing arrivals, including transfer arrivals left over from the
   previous iteration's last round, so they are not re-explored. Access paths
   are then added and become the first after-marker arrivals, visible to
   round-1 boarding.
2. **Transits-for-round complete** — the marker advances past the previous
   round's arrivals, then the transit alights cached during this round's
   pattern scan are committed, landing after the marker. The transfer step
   that follows therefore sees *only* this round's transit alights.
3. **Transfers-for-round complete** — cached transfer arrivals are committed
   after the marker, joining the transit alights, so next-round boarding sees
   both.

Transit and transfer arrivals are cached in separate lists during a round and
committed at different moments — this is what prevents a transfer arrival from
being re-transferred in the same round (which would create consecutive
transfer legs). A round is available while any stop has been touched since the
last marker reset (`updateExist` = touched-set non-empty); the worker stops
when nothing new was touched.

### 3.2 The Pareto comparator: three criteria, strict "better in any one"

A stop arrival is compared on **(arrival time, round, generalized cost c1)**.
The dominance check is a disjunction of strict inequalities: left dominates
right in a criterion if it is *strictly* better in arrival time, *or* strictly
fewer rounds, *or* strictly lower cost. Two arrivals that are exactly equal on
all three criteria are duplicates — the set rejects the newcomer. Variants:

- **C2 (second cost dimension):** the comparator adds a fourth criterion
  driven by a caller-supplied dominance function over the custom cost; one
  variant relaxes the c1 comparison (compares against a relaxed value of the
  right-hand cost) whenever the left-hand c2 dominates.
- **On-board criterion:** at stops where a via-connection pass-through is
  possible, the comparator gains a fourth term — arriving on board dominates
  arriving on foot, because an on-board traveller can still walk onward while
  a foot arrival cannot re-board the same vehicle. The comment notes this is
  normally handled by algorithm ordering instead, and only the via case needs
  it in the comparator.

### 3.3 Pattern rides: Pareto over boardings *within* a pattern, before alighting

While scanning one pattern, OTP does not keep a bag of labels per stop (the
original McRAPTOR paper's approach). It keeps a bag of *pattern rides* — the
state of "boarded this trip at this stop, not yet alighted" — and Pareto-filters
that bag as the scan walks down the pattern. Three design choices matter:

- **Alight cost is excluded from ride comparison.** The cost of alighting is
  the same for every ride on the same trip, so it is added later, when the
  ride becomes a stop arrival. This lets rides be eliminated without doing the
  stop-arrival cost computation.
- **The ride vector is (relative cost, trip sort index).** Within one pattern
  and one round, transfers and pattern are constant, so they drop out of the
  comparison. An earlier-departing trip dominates a later one when its cost is
  equal or better. The code carries an explicit correctness note for circular
  patterns with a "tail" (stops only reachable after the loop completes):
  boarding on the second pass is still covered because the earlier trip's
  second pass reaches the tail no later than the later trip's first pass.
- **Relative cost is computed once, at boarding**, from the trip's
  board-time-relative travel duration (the `relativeTravelDuration` contract
  pass 1 read), never updated per stop. The cost at boarding itself is the
  previous arrival's cost plus the boarding cost, with one subtlety: an access
  leg's arrival is time-shifted to the latest feasible arrival (board time
  minus board slack) before its cost is computed, so wait-time cost is not
  double-counted.

`PatternRideC1` carries generalized cost only; `PatternRideC2` adds a second
cost dimension with a relaxed-c1 comparison when c2 dominates. The strategy
also confirms pass 1's constrained-boarding fallback from the multi-criteria
side: constrained search first, fall back to regular boarding when it finds
nothing, never board when the constraint is NOT-ALLOWED; alight slack is
removed at the next boarding when a constrained transfer applies.

### 3.4 The Pareto set itself: array, marker, one-element shortcut

- Elements live in a plain array in insertion order, doubling when full;
  dominated elements are removed by compaction, newcomers append at the end.
  Insertion scans the set once, with a four-outcome dominance result
  (left-dominates / right-dominates / mutual / equal).
- A cached "good element" short-circuits most insertions: if one stored
  element already dominates the newcomer, it is rejected without a scan.
- The set carries the round marker (§3.1): `markAtEndOfSet` moves it past the
  last element; `elementsAfterMarker` iterates the tail. The marker is
  maintained on removal so it never points at a dropped element.
- Result extraction is a thin view over the same state: destination paths,
  plus per-stop best-arrival-time / best-transit-arrival-time /
  fewest-transfers projections. The authors mark the per-stop projection
  methods "slow — do not use during routing".

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| Marker lifecycle (setup / transits-complete / transfers-complete; separate transit vs transfer caches) | `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt` (Phase B RAPTOR) | IDEAS-ONLY. This is the sharpest Phase B design detail in this pass. ADR-008 scopes "rounds over marked patterns"; OTP shows the marker must live *per stop-arrival set*, advance at three distinct points, and be paired with separate commit caches — otherwise transfer arrivals leak into the same round's boarding or get re-transferred. Worth lifting as spec sentences into the Phase B design (not code). |
| 3-criterion comparator (arrival time, round, c1; strict-OR dominance; exact-equal = duplicate) | `StaticNetworkPlanner.kt` (Pareto selection: arrival + transfers + walking) + `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Journey.kt` | IDEAS-ONLY. Metro's Pareto is (arrival, transfers, walking). OTP's comparator is the template for adding a fourth axis (generalized cost) without breaking the existing three: dominance stays a strict-OR over per-criterion "strictly better", and equality on all axes is a duplicate, not a survivor. Note the asymmetry: OTP's round *is* Metro's transfers axis (rounds = transfers + 1), so the vectors align 1:1. |
| Pattern-ride bag with relative cost computed once at boarding | `StaticNetworkPlanner.kt` | IDEAS-ONLY. If Phase B keeps per-pattern ride state, compute the on-trip relative cost once at boarding and exclude alight cost from ride comparison — same argument OTP makes. Also adopt the trip-sort-index dominance rule (earlier departure dominates on equal cost) and its loop-tail justification as a design note; Metro's feed has loop patterns (routes returning to their origin), so the tail case is live, not theoretical. |
| `ParetoSet` mechanics (array + compaction, good-element shortcut, marker) | `StaticNetworkPlanner.kt` | IDEAS-ONLY. The good-element shortcut and the array-with-compaction layout are directly portable to Kotlin (`ArrayList` + marker index) and matter on Metro's scale because the per-stop sets are small — a scan with an early exit beats a tree structure. Do not copy the listener/event machinery (debug/diagnostics hooks); Metro's QA D15 receipts are the diagnostics layer. |
| C2 second cost dimension | `StaticNetworkPlanner.kt` | IDEAS-ONLY, future option only. C2 exists for caller-defined costs (e.g. a separate fare or comfort axis). Metro has no second cost axis today; if D6/D10 ever add one, the relaxed-c1-on-c2-dominance shape is the pattern — do not build it speculatively. |

## 4. Fare mappers — now verified by direct read (pass 1 caveat closed)

All three files read in full at `a53d9248`; pass 1's "reported by search,
not re-verified" caveat is **resolved — all three exist at exactly the paths
pass 1 named**, under `application/src/main/java/org/opentripplanner/gtfs/mapping/`.

### What each mapper does, in my own words

- **`FareProductMapper`** (2,452 chars): builds a fare product from id, name,
  and a money amount in a currency (an unknown currency code throws). Rider
  category and fare medium are optional; a rider category counts as the
  default category exactly when its GTFS default flag equals 1. Mapped
  products are retained in a set so later mappers can look them up by id.
- **`FareLegRuleMapper`** (3,735 chars): a leg rule names a fare product, an
  optional leg-group, network, from/to areas, an optional distance band, and
  optional from/to timeframe groups. Distance type 0 is stop-count based
  (missing minimum defaults to 0, missing maximum to unbounded); **distance
  type 1 throws an IllegalArgumentException** — the whole import fails rather
  than the rule being skipped. A rule naming an *unknown* fare product is
  different: it is dropped and recorded as an import issue, and mapping
  continues. A rule's priority, when present, is carried through.
- **`FareTransferRuleMapper`** (2,751 chars): a transfer rule names optional
  from/to leg groups, optional products, an optional transfer count, and an
  optional time limit. Two behaviours matter: (a) **an empty product id means
  the transfer is free**, per the GTFS-Fares v2 spec — it maps to an empty
  product list, not an error; (b) a *non-empty* product id that matches no
  known product **throws IllegalArgumentException** — unlike the leg-rule
  mapper, which drops and logs. Time-limit types 0–3 map to
  departure-to-arrival, departure-to-departure, arrival-to-departure, and
  arrival-to-arrival; any other value throws.

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| All three fare mappers + their failure semantics | `core/atlas-gtfs-static/src/commonMain/kotlin/com/intellitrip/gtfs/GtfsStaticParser.kt` (would gain fare files) — **no fare code exists in Metro today** | IDEAS-ONLY. Pass 1's layering conclusion stands (fares are a post-search evaluator; see §7). The new, directly-verified detail is the *failure taxonomy* D6 should copy if it ever adopts GTFS-Fares v2: unknown product in a leg rule → drop the rule, log an issue, continue; unknown product in a transfer rule → fail the import; unsupported distance type → fail the import; empty transfer product → free transfer, not an error. That asymmetry (lenient on leg rules, strict on transfer rules) is a deliberate design choice worth preserving, because a bad transfer rule silently mis-prices every multi-leg journey while a bad leg rule only loses one product. And §7 now settles the antecedent: **the live Metro Transit feed ships no fare files at all**, so all three mappers would have nothing to map today. |

## 5. Stale realtime handling — RESOLVED (pass 1: "not found, not disproven")

Pass 1 read four RT files and found no staleness logic. This pass chased it
into the repository layer, and the answer is now definite — OTP **does** have
expiry handling, and it is **service-date based, not feed-age based**.

### What OTP actually does

- **Date-based purge at snapshot commit.** The repository interface exposes
  a purge operation that removes all realtime data valid for a service date
  on or before a supplied date. The lifecycle wrapper calls it at every
  freeze (snapshot publish), keeping today and yesterday and purging anything
  older — but only when a configuration flag enables it, and at most once per
  day (it remembers the last purge date). The implementation drops whole
  per-pattern timetables for purged dates and also forgets any realtime-added
  trip patterns recorded for those dates.
- **Whole-feed revert.** A separate operation clears *all* realtime data for
  one feed id, reverting every trip of that feed to its scheduled timetable
  and pattern. A third operation re-associates one trip with its scheduled
  pattern for one service date, undoing a realtime pattern shift.
- **Snapshot/commit semantics.** Updates go to a single mutable buffer on one
  writer thread; the protective timetable copy happens once per timetable per
  commit batch, not once per update. Commit builds an immutable snapshot
  (re-indexing the changed timetables into the search data — the code notes
  this costs typically ~50 ms, almost all indexing, and that a maximum
  snapshot frequency exists to avoid paying it on every rapid-fire update).
  Request threads only ever see published snapshots.
- **No feed-age staleness anywhere.** A code search for "stale" across the
  updater package returns **zero** hits. No file in the trip-update path
  consults a wall clock, a feed timestamp, or a "minutes since last poll"
  value. OTP trusts the poll cadence plus per-trip updates; expiry is purely
  "this service date is over".

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| Date-based purge (keep today + yesterday, purge older at snapshot commit, config-gated, ≤1/day) + whole-feed `clear` + per-trip revert | `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt` + `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Realtime.kt` + `core/atlas-gtfs-static/src/commonMain/kotlin/com/intellitrip/gtfs/StaticFeedBinaryCache.kt` | IDEAS-ONLY. Two portable ideas: (1) a *date-based* purge is the right shape for Metro's realtime store too — realtime predictions for yesterday's service date are dead data and should be dropped at a day boundary, independently of Metro's 10-minute feed-age rule; (2) a whole-feed revert ("drop all RT for this feed, fall back to schedule") is a cleaner failure mode than per-trip expiry when a poller goes bad. Neither is Phase B scope; both are robustness backlog. |
| (No feed-age check found — confirmed, not merely not-found) | `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/TransferConfidenceScorer.kt` (`staleAfter = 10.minutes` → `SCHEDULED_UNKNOWN`; verified live in the file) | No OTP pattern to map — and now that is a **confirmed** negative, not an open question. Metro's 10-minute rule stands on its own; OTP neither confirms nor contradicts it, because OTP's server-side poller never needs it. The two rules answer different questions (OTP: "is this service date over"; Metro: "is this poll result still fresh") and can coexist. |
| Single-writer buffer + protective copy once per batch + immutable snapshot publish | `PollingGtfsRealtimeClient.kt` + `StaticFeedBinaryCache.kt` (atomic generation pointer) | IDEAS-ONLY, convergence. Metro's atomic generation pointer is the same idea in the static-feed cache; OTP confirms the *batching* detail — copy once per timetable per commit, not once per update — which is the invariant to preserve if Metro ever batches RT application. |

## 6. TripTimesUpdater interpolation — edge cases, read in full

Files read: `TripTimesUpdater.java` (16,369 chars) and all eight files in
`updater/trip/gtfs/interpolation/` (both propagation-type enums, both
interpolator interfaces, the default forward interpolator, the abstract
backward interpolator, and both backward implementations).

### 6.1 Update application order (what happens before interpolation)

- A scheduled trip's times are **never mutated**: the updater builds a
  realtime copy from the scheduled times, applies the patch, and returns a
  patch object (new times + changed pickup/drop-off maps + replaced-stop map).
  The repository does the protective timetable copy (§5).
- Per stop update, in order: headsign / pickup / drop-off / assigned-stop
  changes are recorded only when they differ from scheduled; then the schedule
  relationship decides — `SKIPPED` marks the stop cancelled (pickup and
  drop-off both cancelled); `NO_DATA` marks the stop no-data with delays
  zeroed (GTFS-RT requires no-data stops to carry no times); otherwise
  (`SCHEDULED`, including the default when the field is absent) times are set.
- **Absolute time beats delay.** When an update carries an absolute arrival or
  departure time, that time is used; the delay is consulted only when the
  absolute time is absent. Times are converted to seconds-since-service-day
  using the feed timezone's start-of-service (the same noon-anchored idea
  Metro uses — see pass 1 §6).
- A trip-level update may also carry a new headsign, wheelchair accessibility,
  and vehicle id. Build-time validation rejects non-increasing times.
- **Added/replacement trips** are built from the update's own stop list
  (scheduled time with realtime fallback per stop), with skipped stops
  cancelled and extra calls flagged by diffing the replacement stop list
  against the scheduled pattern — stops the producer omitted are *not* added,
  only stops the producer sent are kept, in the producer's order. Missing
  times on an added trip default to delay 0. Every stop is marked as an exact
  timepoint.

### 6.2 Forward interpolation — the default, and its sharp edges

- **Propagation rule:** the last known delay carries forward to every later
  stop that has no time. The delay is taken from the update, or computed by
  comparing a provided absolute time against the scheduled time.
- **`NO_DATA` stops are filled only *after* the first real update.**
  Before any real update has been seen, no-data stops are left for the
  backward interpolator (the code cites issue #7097 for this split). After
  the first real update, a no-data stop gets its scheduled time — unless the
  scheduled time would be *earlier* than the delayed time of the previous
  stop, in which case it gets the previous stop's time (the minimum delay
  needed to keep times non-decreasing).
- **Arrival is clamped to departure.** When filling an arrival by delay, if
  scheduled-arrival + delay would exceed the stop's departure time, the
  arrival is set to the departure time instead.
- **`SKIPPED` does not stop propagation; `SCHEDULED`/`NO_DATA` do.**
  (Per the GTFS-RT spec note in the code.) But skipped stops get their own
  treatment: when a later real time arrives, the skipped stops *between* the
  previous real stop and this one are filled by **ratio interpolation** —
  real travel time divided by scheduled travel time, applied proportionally to
  each skipped stop's scheduled offsets (with a floor of 1 second on scheduled
  travel time so the ratio never divides by zero). Skipped stops at the *end*
  of the trip, with no later real time, get the last known delay.
- **No-data state propagates forward** (and an `INACCURATE_PREDICTIONS` state
  too, though GTFS has no such value) until a stop with a real state resets it.
- **Nothing at all provided:** if the whole update carries no times (it may
  still carry no-data or skipped stops), the scheduled timetable is copied
  verbatim — the trip is effectively "no realtime information".
- **Strict mode exists:** the `NONE` forward mode rejects any update that
  does not specify every arrival/departure through the end of the trip —
  including any update containing no-data or skipped stops without times.
  It is only safe when the feed guarantees complete times.

### 6.3 Backward interpolation — four modes, default is "required + hide"

- **`NONE`:** no backward propagation; updates must specify times from the
  start of the trip or be rejected.
- **`REQUIRED_NO_DATA` (the default):** propagate backwards only as far as
  needed to keep times non-decreasing, and mark every back-filled stop
  `NO_DATA` so the synthetic times are **not exposed through APIs**. The
  fill walks backwards taking the running minimum of (current time, scheduled
  time) — never pushing a time later than scheduled, only earlier, exactly
  enough to keep the sequence increasing.
- **`REQUIRED`:** same minimum-propagation, but the back-filled times *are*
  exposed.
- **`ALWAYS`:** copy the first updated stop's delay backwards over *all*
  earlier stops, whether or not monotonicity requires it, and expose the
  results. The stated assumption: the vehicle held the same delay since the
  start of the trip.
- The `ALWAYS` implementation has one asymmetry worth noting: if the first
  updated stop has only a departure delay (no arrival delay), it copies the
  departure delay into the arrival delay first, then propagates.

### 6.4 What this corrects / adds vs pass 1

- Pass 1 said OTP "also propagates delays backward with a `NO_DATA` option".
  Precise now: backward propagation is a *four-way configuration*, the
  default hides back-filled times behind `NO_DATA`, and the required-modes
  propagate only the minimum needed for monotonicity (running-minimum rule),
  not the full delay.
- Pass 1 noted forward/backward delay interpolation in one line. The edge
  cases above — no-data-only-after-first-update, arrival-clamped-to-departure,
  ratio interpolation for skipped stops, verbatim-scheduled fallback,
  absolute-time-beats-delay — are new, and each is a test case Metro can
  steal for its own RT fusion.

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| Forward interpolation (carry last delay; no-data scheduled-time floor; arrival ≤ departure clamp; skipped-stop ratio interpolation; verbatim fallback) | `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Realtime.kt` + `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt` + `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/StopTimeInterpolation.kt` | IDEAS-ONLY. Metro carries delays forward (M9) and interpolates static missing times; OTP's edge-case list is a ready-made test matrix for Metro's RT fusion: (1) a no-data stop *before* the first observed update must not be forward-filled; (2) a filled arrival must never exceed the stop's departure; (3) skipped stops between two real times deserve ratio interpolation, not the last delay; (4) an update with no times at all is "no realtime", not "zero delay". None of these is Phase B scope; all are fusion-hardening backlog. |
| Backward modes (NONE / REQUIRED_NO_DATA default / REQUIRED / ALWAYS; running-minimum rule; NO_DATA hides synthetic times) | `Realtime.kt` + `PollingGtfsRealtimeClient.kt` | IDEAS-ONLY. Metro has no backward propagation (pass 1 noted this as a small asymmetry). OTP refines the decision: *if* Metro ever adds it, `REQUIRED_NO_DATA` is the right default — propagate the minimum needed for monotonicity and flag the synthetic times so the UI never presents them as predictions. That flagging discipline is the portable idea; the mode itself needs a D-decision, not a build. |
| `NONE` strict modes (reject incomplete updates) | `PollingGtfsRealtimeClient.kt` | IDEAS-ONLY, and a warning: strict mode is only safe for a feed that guarantees complete times. Metro Transit's RT feed has not been characterized to that level (see §7 — the RT endpoints were not probed in this pass), so strict mode must not be adopted on speculation. |
| Absolute-time-beats-delay; SKIPPED → cancelled pick/drop; added-trip StopListDiff | `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PortableFeedDecoder.kt` + `RealtimeEntities.kt` | IDEAS-ONLY. The precedence rule (absolute time first, delay only as fallback) is a one-line invariant Metro's decoder should state explicitly if it does not already. The StopListDiff shape (producer's stop list wins; omitted scheduled stops are not re-added) is the correct semantics for Metro's added-trip handling if it ever ingests `ADDED` trip updates. |

## 7. Feed-data questions — RESOLVED against the live feed (read-only)

Pass 1 left four feed questions open. Three are now answered definitively by
a read-only download of the public feed; the fourth (RT content) was not
probed and stays open.

**Exact check performed (2026-12-07 ~20:03 UTC):** `curl` GET of
`https://svc.metrotransit.org/mtgtfs/gtfs.zip` (the URL Metro's own
`docs/DATA_SOURCES.md` publishes; no auth, single request, research
user-agent) — HTTP 200, 15,153,268 bytes, 16 s. Saved as
`~/workspace/metro-intellitrip-docs/rea-pass-2/live-gtfs.zip`,
SHA-256 `6252bee7e63a7f673cba025077f33013aa4fa7c8b618b71c393103c020c7974c`.
Zip entries are dated 2026-12-03; `feed_info.txt` gives feed version
`1796316386`, service period **2026-12-05 → 2027-01-22**, publisher "Metro
Transit / Metropolitan Council".

### 7.1 What the feed contains — 17 files, and the absences are the finding

Present: `agency, calendar, calendar_dates, feed_info, levels,
linked_datasets, notices, notice_assignments, pathways, routes, shapes,
stops, stop_amenities, stop_times, trips, trip_segments, vehicles`.

**Absent — verified by full listing, not by assumption:**

- **No `transfers.txt`.** OTP's entire constrained-transfer machinery
  (§8) therefore has nothing to map in this feed. No type 4/5 rows exist
  because the file does not exist.
- **No `frequencies.txt`.** OTP's frequency materialization (§9) has nothing
  to map either. Every trip in this feed is a scheduled trip.
- **No fare files at all** — no `fare_products.txt`, `fare_leg_rules.txt`,
  `fare_transfer_rules.txt`, `fare_attributes.txt`, or `fare_rules.txt`.
  OTP's three fare mappers (§4) would map zero rows. D6 cannot be fed by
  GTFS-Fares v2 from this feed; any fare work needs another source (or a
  transit-specific table), and the fare-file presence question must be
  re-checked per feed release, since a future release could add them.
- Also absent: `areas.txt`, `fare_media.txt`, `rider_categories.txt`,
  `timeframes.txt` (the GTFS-Fares v2 companions), `locations.geojson`,
  `attributions.txt`, `translations.txt`.

### 7.2 What the feed does contain, quantified

- **Trips: 21,805** — exactly ADR-008's measured count. **Every trip has a
  `block_id`**; 1,125 distinct blocks; **1,089 blocks contain more than one
  trip** (max 110 trips in one block). Interlining is therefore pervasive in
  the data, and OTP's block-derived stay-seated inference (§8.2) is the only
  route to it in this feed.
- **Wheelchair:** all 21,805 trips declare `wheelchair_accessible=1`. Stops:
  7,239 accessible (1), 1,365 not accessible (2), **only 26 unknown (0)**.
  Metro's fail-open policy on unknown (§9 of pass 1) therefore affects just
  26 stops in this feed — the OTP-vs-Metro semantic difference is nearly
  moot in practice today, though it should still be documented as a decision.
- **Pathways: 42 rows** — modes: walkway 32, elevator 4, stairs 4, moving
  sidewalk 2; 40 bidirectional, 2 one-way. **No `traversal_time` column is
  present in the file at all** — pathway traversal time must be derived
  (e.g. from `length` and a walk speed), which matters for Metro's step-free
  pathway work: OTP has no analogue to copy here, since OTP's transfer mesh
  comes from a street graph.
- **Trip columns include** `branch_letter` and `boarding_type`
  (Metro-specific extensions) alongside the standard set.

### 7.3 What remains a live-feed question

- **GTFS-RT content was not probed.** The trip-updates, vehicle-positions,
  and alerts endpoints (`.../mtgtfs/tripupdates.pb` etc., per Metro's
  `docs/DATA_SOURCES.md`) were not fetched: whether Metro Transit's RT
  updates carry absolute times vs delays, whether they include `NO_DATA` /
  `SKIPPED` stops, and whether trip ids ever mismatch (the fuzzy-matching
  question) are all still open. They need a read-only RT capture, not
  speculation.
- **Feed evolution.** The absences above hold for feed version `1796316386`
  (service period ending 2027-01-22). A future release could add
  `transfers.txt`, `frequencies.txt`, or fare files; Metro's parser already
  tolerates all three as optional (§8.3), so a re-check per release is cheap
  and should be part of the feed-refresh validation.

## 8. transfers.txt types 4/5 — OTP handling fully verified; Metro gap confirmed

### 8.1 How OTP treats each transfer type (direct read)

`TransferMapper` (10,383 chars) maps the GTFS `transfer_type` values to an
internal constraint model. In my own words:

- **Type 0 (recommended):** becomes a highest-priority constrained transfer
  (priority cost 100). It is kept as a constraint even though it carries no
  time or seating rule — because its priority differs from the default.
- **Type 1 (guaranteed/timed):** sets the guaranteed flag *and* the priority
  to allowed. Guaranteed transfers ignore board/alight slack and walk time
  entirely at search time (the earliest board time is just the arrival time),
  and their cost is the lowest facilitated cost (20) plus priority cost.
- **Type 2 (minimum time):** carries the `min_transfer_time` as a floor.
  The floor is enforced as "arrival + min-time + transfer slack", and —
  behind a feature flag — can be made *definitive*, overriding the regular
  walk-transfer time instead of taking the max of the two. Normal slack is
  *not* added on top of the min-time. A type-2 row **without** a min-time is
  not a constraint at all: it is dropped as an ignored transfer.
- **Type 3 (not allowed):** priority not-allowed (cost 100,000 — effectively
  infinite). The constrained boarding search refuses to board on it.
- **Type 4 (stay seated):** requires both from- and to-trip ids; a row
  missing either is rejected as an invalid transfer. It creates a
  trip-to-trip constraint from the from-trip's alight position to the
  to-trip's board position. A stay-seated transfer also ignores slack and
  walk time (cost 10, the lowest facilitated cost).
- **Type 5 (stay seated not allowed):** does **not** create a constrained
  transfer — its constraint would be "regular", so it is dropped — but it
  *is* recorded in a separate stay-seated-not-allowed list, which vetoes
  block-derived stay-seated edges for that exact trip pair (§8.2).

Two mapping edge cases: when a trip visits the same stop twice, the mapper
takes the *first* matching stop for boarding and the *last* for alighting;
and boarding search excludes the pattern's last stop while alighting search
excludes its first (a trip cannot be boarded where it ends, nor alighted
where it begins). A transfer row that resolves to no point at all is
rejected as invalid rather than silently kept.

The cost model, for reference (priorities are a separate axis from
generalized cost and must not be mixed with it): stay-seated 10, guaranteed
20, neither 30 — plus the priority cost (preferred 100, recommended 200,
allowed 300, not-allowed 100,000). A non-facilitated transfer also carries
small penalties that make facilitated transfers win ties. One deliberate
limitation, stated in the code: **`maxWaitTime` (how long a guaranteed
vehicle waits) is NOT considered in RAPTOR at all** — OTP relies on realtime
data to propagate the delay onto the connecting trip instead.

### 8.2 Block-derived stay-seated: the mechanism that matters for Metro

Because the live feed has no `transfers.txt` (§7), the explicit type-4
mapping above is inert for Metro Transit. The operative OTP mechanism is
`InterlineProcessor` (10,912 chars), which *derives* stay-seated transfers
from `block_id` at import. In my own words:

- Trips sharing a block id are sorted by first departure time, then chained
  in order: each trip links to the next trip in the same block whose service
  days overlap its own uncovered days. One from-trip can link to several
  to-trips covering different service dates; the chaining stops once all of
  the from-trip's service days are covered, or when the next trip shares the
  from-trip's exact service id.
- Two validity gates, both of which reject or flag bad data instead of
  silently linking: **time continuity** — the from-trip's last departure must
  not be after the to-trip's first arrival (a violation is logged as an
  error and the edge is still recorded as "handled", so it is not retried);
  and **geographic continuity** — the from-trip's last stop and the to-trip's
  first stop must be within a maximum distance (default 200 m); a larger
  gap is recorded as an interlining-teleport issue and *that edge is
  skipped* (other edges in the block are still considered).
- The resulting edge is a trip-to-trip stay-seated constraint from the
  from-trip's last stop to the to-trip's first stop, at allowed priority.
  Type-5 rows veto specific pairs.
- One honest TODO in the code: block semantics for frequency trips are
  undefined, and the author questions whether they should be skipped — the
  code does not currently skip them.

### 8.3 What Metro does today — verified in its own parser

Metro's `GtfsStaticParser.parseTransfers` (master `9685075`, read live) maps
transfer types into a four-value enum
(`RECOMMENDED, TIMED, TRANSFER, NO_TRANSFER`) with this table: 0→RECOMMENDED,
1→TIMED, 2→TRANSFER, 3→NO_TRANSFER, **4→RECOMMENDED, 5→TIMED**, unknown→
RECOMMENDED. Its `Transfer` value holds only from-stop, to-stop, type, and
optional min-transfer-seconds — **no trip ids, no route ids, no stay-seated
flag**. Rows missing either stop id are skipped. `block_id` is parsed onto
each trip (`StaticTransit.kt`) but **nothing in `StaticNetworkPlanner.kt`
reads it** (zero matches for block/interlining/stay-seated; the planner only
uses the transfer type as a `NO_TRANSFER` filter). So:

- **Verified gap:** Metro collapses types 4 and 5 into generic transfer
  types and drops the trip specificity that gives them meaning. If the feed
  ever ships `transfers.txt`, a type-4 row would be planned as an ordinary
  recommended walk transfer (wrong: the rider should stay seated, no walk,
  no slack), and a type-5 row as an ordinary timed transfer (wrong: it is a
  prohibition on staying seated, not a timed connection).
- **Verified gap:** Metro has no block-derived interlining at all, although
  the live feed offers 1,089 multi-trip blocks. Every interlined vehicle
  change is currently planned as an alight + walk + re-board, with slack and
  transfer penalties applied — the exact cost OTP's stay-seated edges remove.

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| `TransferMapper` type table + constraint model (guaranteed/stay-seated ignore slack+walk; min-time floor; not-allowed refuses boarding; type-2-without-min-time dropped; type-5 veto list) | `core/atlas-gtfs-static/src/commonMain/kotlin/com/intellitrip/gtfs/GtfsStaticParser.kt` (`parseTransfers`) + `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/StaticTransit.kt` (`Transfer`, `TransferType`) + `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt` | IDEAS-ONLY. **Fix the collapse first, before any planner work:** extend the parser's type table so 4 and 5 keep their identity (a `STAY_SEATED` / `STAY_SEATED_NOT_ALLOWED` variant, plus from/to trip ids on the value), even while the feed has no `transfers.txt` — the parser shape is the contract, and fixing it now costs nothing while the file is absent. The constraint semantics (facilitated = ignore slack+walk; min-time as a floor, optionally definitive; not-allowed = refuse boarding) belong in the Phase B boarding step, not the scorer. |
| `InterlineProcessor` (block sort + chain by service-day overlap + 200 m teleport gate + time-continuity gate + type-5 veto) | `GtfsStaticParser.kt` (parses `block_id` already) + `StaticNetworkPlanner.kt` | IDEAS-ONLY. **This is the highest-value pattern in this pass for Metro.** The feed's 1,089 multi-trip blocks are otherwise invisible to the planner. The portable design: at index time, sort trips per block by first departure, chain by overlapping service days, emit stay-seated edges last-stop→first-stop, gate each edge on time continuity and a ~200 m geographic check (record teleport violations as feed issues, don't silently link), and let type-5 rows veto pairs. Note the service-day-overlap logic — a naive "next trip in block" link is wrong when trips run on different calendars. Phase B/C scope, not a patch to the current planner. |
| Transfer cost model (stay-seated 10 / guaranteed 20 / neither 30 + priority 100/200/300/100,000; `maxWaitTime` explicitly not used in search) | `StaticNetworkPlanner.kt` (Pareto selection) + `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/TransferConfidenceScorer.kt` | IDEAS-ONLY. The cost ladder is a ready-made tie-breaker for Phase B's Pareto layer: a stay-seated continuation should beat an equal-time walk transfer, and a guaranteed connection should beat an unguaranteed one. The `maxWaitTime` note is a decision to record, not a gap: OTP delegates wait guarantees to realtime propagation, and Metro should do the same rather than inventing a search-time wait model. |

## 9. Frequencies — OTP internals verified; feed has none

`FrequencyEntry` (6,041 chars) and `TripFrequencyBoardSearch` (2,220 chars)
read in full, confirming and sharpening pass 1:

- **Boarding search:** for each frequency entry on the pattern, compute the
  next departure at the board stop; on the first hit, materialize exactly one
  concrete trip (time-shift the template trip times so the vehicle passes the
  board stop at that departure) and return it. No expansion of the frequency
  into trips ever happens.
- **Next-departure arithmetic is deliberately pessimistic for inexact
  frequencies:** when times are not exact, the next departure is computed as
  *request time + full headway* — the reasoning, stated in the code, is that
  you might miss the previous vehicle by one second, so the safe estimate
  assumes a full headway wait. For exact times, it steps through the
  departure grid from the first departure and returns the first slot at or
  after the request time. Both branches clamp to the entry's start/end window
  (offset by the stop's position in the trip) and return "none" past the end.
  The code itself marks the inexact branch "not quite right" twice (edge
  behaviour at window boundaries).
- **Routing slack:** exact frequencies add zero slack; inexact frequencies add
  the *whole headway* as routing slack, with a code comment admitting this is
  defensive and that an average-plus-small-slack would be better where a
  guaranteed time is not required. OTP does not (yet) support the better
  estimate.
- **Timezone caveat:** the time-shift operation adjusts trip times but *not*
  the entry's start/end times, with a TODO in the code asking whether that is
  correct — a live bug question, not a settled behaviour.
- **Reverse search** has a symmetric previous-arrival computation with the
  same inexact pessimism.

### Metro mapping

| OTP element | Metro file (verified in tree) | Verdict / note |
|---|---|---|
| `FrequencyEntry.nextDepartureTime` / `materialize` / `routingSlack` | `core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt` + `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/GtfsServiceTime.kt` | IDEAS-ONLY, and the pass-1 divergence stands, sharpened: OTP materializes one concrete trip per boarding *and* charges a full headway of slack for inexact frequencies — both are weaker than ADR-008's closed-form headway arithmetic with no materialization anywhere. OTP is evidence for the difficulty (its own inexact branch is annotated "not quite right"), not a template. **But the feed question is now closed: the live feed ships no `frequencies.txt`**, so frequency handling is currently dead code in Metro's planner too — it matters only if a future feed release adds it, or for the synthetic `mini_gtfs.zip` fixture (which does carry a frequency trip, 06:00–09:00 at 900 s headway, per Metro's `docs/DATA_SOURCES.md`). The full-headway-slack rule is worth recording as the conservative fallback if Metro ever needs one. |

## 10. What this means for D5 and D6 — without deciding them

- **D5 (RAPTOR, open; Phase A done, Phase B next).** This pass strengthens
  pass 1's corroboration with internals: the marker lifecycle (§3.1) and the
  pattern-ride bag (§3.3) are the two Phase B design details OTP adds beyond
  ADR-008's current text, and the block-derived interlining (§8.2) is the
  highest-value new pattern — it turns 1,089 multi-trip blocks the planner
  currently cannot see into stay-seated edges. The frequency divergence
  stands (§9). Nothing here re-decides D1 or D5's scope.
- **D6 (fares, open).** The layering conclusion stands (fares are a
  post-search evaluator), the mapper failure taxonomy is now verified (§4),
  and the antecedent is settled: **the live feed has no fare files**, so a
  GTFS-Fares v2 implementation would have nothing to map today. D6 must
  either wait for the feed, use another fare source, or define a
  transit-specific table. That is a decision for Glenn, not this pass.
- **D10 (traffic, open).** Nothing in this pass touches traffic; OTP has no
  traffic pattern relevant to Metro's planner (its street routing is out of
  scope for this candidate).

## 11. What stayed unverified

1. **OTP deployment tuning overrides.** The coefficient *defaults* (0.5 /
   0.5 / 40 min / 3 h / 10 min) were read from the interface; the deployment
   configuration that can override them (`TransitRoutingConfig` /
   `RaptorTuningParameters`) was located but its values were not read. The
   defaults are therefore what is reported, not what any particular OTP
   deployment runs.
2. **SIRI realtime interpolation.** `TripTimesUpdater` interpolates "for
   GTFS-RT updates ONLY, not for SIRI updates" (code comment). The SIRI path
   was not read; Metro uses GTFS-RT only, so this is out of scope rather
   than a gap.
3. **GTFS-RT content of Metro Transit's live feed.** Trip updates /
   vehicle positions / alerts endpoints were not probed (§7.3). Whether RT
   updates carry absolute times vs delays, include `NO_DATA`/`SKIPPED`
   stops, or ever mismatch trip ids is still unknown.
4. **Partial reads carried from pass 1.** `DefaultTimetableRepository` was
   read selectively (purge, update, commit/snapshot, clear — via targeted
   extraction, not a full linear read); the remaining RT files pass 1 read
   (`GtfsRealTimeUpdateHandler`, `GtfsRealTimeTripUpdateAdapter`,
   `PollingTripUpdater`, `GenerateTripPatternsOperation`,
   `DefaultTransitDataProviderFilter`, `WheelchairCostCalculator`,
   `FareService`/`FareProduct`/`ItineraryFare`) were not re-read at the new
   HEAD — their pass-1 findings are carried forward, not re-verified at
   `a53d9248`.
5. **Feed evolution.** All feed findings hold for feed version `1796316386`
   (service period 2026-12-05 → 2027-01-22). A later release could add
   `transfers.txt`, `frequencies.txt`, or fare files; the parser tolerates
   all three as optional, but the conclusions in §7–§9 would need a fresh
   listing.
6. **No 429/403 was hit this pass** (code search worked throughout), so no
   verdict is conditional on rate limiting. No finding above rests on a
   directory listing alone: every file cited as "read" was read in full
   except the two items in (1) and (4), which are marked as such.

## 12. Corrections to pass 1 (for the record)

1. **Stale RT: resolved, not open.** Pass 1: "not found, not disproven".
   Now: date-based purge exists (§5); feed-age staleness is confirmed
   absent (zero "stale" hits in the updater package).
2. **Fare mappers: verified.** Pass 1: filenames rested on search results.
   Now: all three read in full at their exact paths (§4).
3. **Search-window calculator + multicriteria internals: read.** Pass 1:
   listed, not read. Now: both read in full (§2–§3).
4. **Transfer types 4/5: quantified + gap confirmed.** Pass 1: Metro had
   "no stay-seated/guaranteed semantics" and the feed question was open.
   Now: OTP's full type table + block inference verified (§8.1–8.2); Metro's
   parser collapse (4→RECOMMENDED, 5→TIMED) verified in its own code (§8.3);
   live feed has no `transfers.txt` but 1,089 multi-trip blocks (§7).
5. **Frequencies: internals sharpened.** Pass 1 described materialization.
   Now: the pessimistic +headway rule, full-headway routing slack, and the
   timezone TODO are verified (§9); and the feed question is closed — the
   live feed ships no `frequencies.txt`.
6. **Wheelchair fail-open, quantified.** Pass 1 noted the semantic
   difference. Now: it affects 26 stops in the live feed (§7.2).
