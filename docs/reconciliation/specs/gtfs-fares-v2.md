> Status: STILL OPEN — needs Glenn's D6 call; live feed ships no fare files today, so do not build without a feed check first.

# SPEC — GTFS-Fares v2 (audit, decision D6)

## Audit finding
- Zero fare-file hits anywhere in `.kt` / docs. The only fare surface is `Agency.fareUrl` (`GtfsStaticParser.kt:101`, `Agency.kt:9`) — stored, never displayed. The master plan says Fares v2 is a **documented deferral** (`docs/Metro-IntelliTrip-Master-Plan-2026-11-02.md:237`, `PRODUCT_BRIEF.md:18`) — but the same codebase claims fare-aware routing it does not implement:
  - `ADR-007.md:18` — "fares: OTP fare-aware itineraries"
  - `HybridRoutingProvider.kt:20` — "…fare-aware…"
  - `OTP_DEPLOYMENT.md:5` — "fares"
- **Decision D6:** Fares v2 was deferred; the a11y half is Plan L (wheelchair). The decision to build or keep deferred is Glenn's — this spec is the build shape if he says build.

## Fix shape
1. **Parse Fares v2 files** (GTFS-Fares v2): `fare_products.txt`, `fare_leg_rules.txt`, `fare_transfer_rules.txt`, `timeframes.txt` (+ legacy `fare_attributes.txt` only if Metro Transit still ships it — check the live feed first; do not assume).
2. **Integer money only:** amounts in minor units (cents). **NEVER floats** for fare math — the only number is the minor-unit integer.
3. **Model:** `FareLeg` per leg (product, amount_minor, transfer window); `compute_itinerary_fare` sums legs and applies transfer rules (windowed free/cheaper transfers, timeframes).
4. **UI:** show the computed fare per itinerary on the results screen; show "fare unavailable" (not a guessed fare) when no fare data covers the legs.
5. **Correct the false claim:** either implement OTP fare reading (OTP returns fares per itinerary — wire it through `OpenTripPlannerRoutingProvider`) **or** correct the three doc/code claims above to match reality. Do not leave a false "fare-aware" claim standing after this lands.

## Files to touch
- New parser + model in `core/atlas-gtfs-static/` (next to `GtfsStaticParser.kt` / `Agency.kt`).
- Planner: `StaticNetworkPlanner.kt` (attach `FareLeg`s to journeys) — or the fare computation lives in the routing layer per the blueprint decision.
- UI: results screen fare display (find the itinerary card in the app module).
- Docs: `ADR-007.md`, `OTP_DEPLOYMENT.md`, `HybridRoutingProvider.kt` comment, master plan §237.

## Acceptance criteria
1. Fixture with `fare_products.txt` + `fare_leg_rules.txt` + `fare_transfer_rules.txt` → correct cents fare per itinerary; transfer window applied (second leg free/cheaper inside the window, full fare outside).
2. `grep -r "Float\|Double" <fare code>` — zero float/double in fare math (cents only).
3. Itinerary with no fare coverage shows "fare unavailable", never a guessed number.
4. The three false "fare-aware" claims are either implemented (OTP fare read) or corrected in docs/code comments.
5. Existing tests pass.

## Verification
- JVM/host-testable (parser + fare math, fixtures in-code).
- Device-only: fare display on the results screen (readable, correct currency format); TalkBack reads the fare.

## Dependencies / sequencing
- **Requires Glenn's D6 call** (build Fares v2 vs stay fare-URL-only). If D6 = stay deferred, close this as deferred — do not build.
- Live-feed check first: does Metro Transit's `gtfs.zip` actually ship the Fares v2 files? Record the answer in the PR. If the feed ships no fare files, the parser is dead code — do not build it until the feed does.
- Related: Plan L (wheelchair) is the a11y half of D6 — independent, can land first.

## REA pass 3 — gtfs-lib finding (D6 stays open)

Distilled 8 Dec 2026 from `docs/rea/rea-pass-3-2026-12-08.md` +
`docs/rea/pass-3/gtfs-lib.md` (gtfs-lib `conveyal/gtfs-lib`, `dev` at
`b657dfe7`, 21 Nov 2023, BSD-2-Clause). **D6 is NOT settled here** — this is
evidence for Glenn's D6 call.

**The R12 fare engine is NOT buildable on gtfs-lib.** gtfs-lib parses and
validates Fares **v1** only:

- `model/FareAttribute.java` — `fare_id`, `price`, `currency_type`,
  `payment_method`, `transfers`, `transfer_duration`, `agency_id`.
- `model/FareRule.java` — `fare_id`, `route_id`, `origin_id`,
  `destination_id`, `contains_id`.
- `validator/FaresValidator.java` — 26 lines, checks exactly one thing
  (`transfers == 0 && transfer_duration > 0` is a `FARE_TRANSFER_MISMATCH`).

**No fare evaluation anywhere** in the repo (a tree-wide grep for "fare" in
`src/main/java` returns only the model classes, the one thin validator, and
test fixtures). **No Fares-v2 entities at all** — no `FareProduct`,
`FareLegRule`, `FareTransferRule`, or `Timeframe` in the complete `model/`
listing. gtfs-lib cannot parse the files this spec needs.

**Consequence:** the fare engine must be written **fresh in Metro per this
spec** IF D6 approves AND the feed supplies fare data. gtfs-lib's remaining
value is the Fares-v1 loader/validator *shape* as a pattern to follow if the
feed ever ships legacy files; R5's `DCFareCalculator` (MIT, DC-hardcoded) is
useful only as an evaluation *pattern* (classify ride → look up table → sum
legs), not portable code.

**Adoption note:** gtfs-lib is quiet since 2023 (last commit 21 Nov 2023,
last push May 2024) — adopt as a frozen dependency or not at all. It is JVM +
JDBC with no Android/KMP path, and Metro already has its own GTFS parser
(STIDX); adding gtfs-lib would buy a second parser for files the feed does
not ship. **Do NOT adopt as a dependency for the Fares-v2 target.**

**Correction:** the earlier REPO_STATE line saying the fare engine "needs
Conveyal gtfs-lib" was wrong — gtfs-lib supplies no Fares-v2 evaluator.
Corrected in `docs/REPO_STATE.md` with this distill.
