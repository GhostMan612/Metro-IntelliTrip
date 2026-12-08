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
