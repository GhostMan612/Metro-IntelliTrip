# REA Pass 3 — Conveyal gtfs-lib

- **Date:** 2026-12-08
- **Repo:** `conveyal/gtfs-lib`, default branch `dev`
- **HEAD checked:** `b657dfe7d7c75eacfbc165cf37c0c0ff3f8cd23e` (2023-11-21, "Merge pull request #399 from conveyal/add-stoptime-interpolation"); pushed 2024-05-16; 82 stars
- **License: BSD-2-Clause — REUSABLE CODE** (with attribution). Read from the `LICENSE` file text live (1,292 bytes): "Copyright (c) 2015, Conveyal / All rights reserved" + the BSD-2 redistribution conditions. The API `license` field agrees (BSD-2-Clause). Metro is Apache-2.0; BSD-2 code copies into Apache-2.0 with the copyright notice + conditions kept.
- **What it is:** a Java library for loading, validating, and saving GTFS feeds. Design goals from the README (read live): no reflection, imperative style; load feeds bigger than available memory; feed IDs instead of agency IDs; extensive syntax + semantic validation; tolerate and recover from parse errors. Published via JitPack (`com.github.conveyal:gtfs-lib`).
- **Maintenance note (verified):** the last commit is 21 Nov 2023 and the last push is 16 May 2024 — the repo has been quiet for ~2.5 years. R5 still depends on it (`TripSchedule.java` imports `com.conveyal.gtfs.model.Frequency` and `Trip`), so it is not abandoned by its owner, but expect no new features. Treat any adoption as adopting a frozen dependency.
- **Method:** direct reads via the GitHub API (contents/tree). Evidence scratch in this directory: `gtfslib-Fare.java`, `gtfslib-FareAttribute.java`, `gtfslib-FareRule.java`, `gtfslib-FaresValidator.java`, `GTFSFeed.java`.

## What it provides

- **GTFS loading:** `GTFSFeed` (637 lines) holds in-memory entity maps for a whole feed; `loader/` has table readers/writers, field types (time, date, currency, URL, language), reference tracking, and error collection. `GTFSFeed.toSQL(DataSource)` exports a loaded feed to JDBC (`GTFSFeed.java:191`).
- **Validation:** an `error/` taxonomy (`DuplicateKeyError`, `ReferentialIntegrityError`, `TimeParseError`, `MissingColumnError`, …) plus per-domain validators.
- **Patterns:** `PatternBuilder` / `PatternFinder` / `TripPatternKey` — groups trips into patterns (the same concept as R5's `TripPattern` and Metro's STIDX pattern work).
- **GraphQL:** a `graphql/` schema over a loaded feed (feed-level queries, not routing).
- **Frequencies:** `model/Frequency.java` exists — `frequencies.txt` is parsed (this is what R5's `TripSchedule` consumes).

## The fare answer: the R12 fare engine is NOT buildable on gtfs-lib

This is the decisive finding of this candidate, and it is negative.

**What gtfs-lib has for fares — Fares v1 only, parse + validate, no evaluation:**

| File | What it does | Lines read |
|---|---|---|
| `model/Fare.java` | Container joining one `FareAttribute` + a list of `FareRule`s per `fare_id` | 25 |
| `model/FareAttribute.java` | `fare_id`, `price`, `currency_type`, `payment_method`, `transfers` (missing = `UNLIMITED_TRANSFERS` = `Integer.MAX_VALUE`), `transfer_duration`, `agency_id`. Loader + JDBC writer. | 119 |
| `model/FareRule.java` | `fare_id`, `route_id`, `origin_id`, `destination_id`, `contains_id`. Loader checks referential integrity on `fare_id` and appends to the parent `Fare`. | 111 |
| `validator/FaresValidator.java` | One check only: `transfers == 0 && transfer_duration > 0` is a `FARE_TRANSFER_MISMATCH` error. The file's own doc comment says it "currently just checks that the transfers and transfer_duration fields are harmonious." | 26 |

**What it does not have:**

- **No fare evaluation anywhere.** A tree-wide grep for "fare" in `src/main/java` returns only the model classes, the one thin validator, and test fixtures. There is no fare service, no fare calculator, no cheapest-fare selection, no transfer-window evaluation.
- **No GTFS-Fares v2 entities at all.** The `model/` directory has no `FareProduct`, `FareLegRule`, `FareTransferRule`, or `Timeframe` class (verified by full listing). gtfs-lib cannot parse the files Metro's fare spec needs.
- **Metro's spec needs Fares v2.** `docs/reconciliation/specs/gtfs-fares-v2.md` (read live from Metro master) targets `fare_products.txt`, `fare_leg_rules.txt`, `fare_transfer_rules.txt`, `timeframes.txt` (+ legacy `fare_attributes.txt` only if the feed still ships it), with integer-cents money ("NEVER floats for fare math") and a `compute_itinerary_fare` that sums legs and applies transfer rules. gtfs-lib supplies none of the v2 input.
- **The feed has no fare files anyway.** Pass 2 verified the live feed (version `1796316386`) ships no fare files, and Metro's own spec says: "If the feed ships no fare files, the parser is dead code — do not build it until the feed does." So even a Fares-v1 loader has nothing to load today.

**The build shape if D6 ever says build:** the parser + evaluator must be written fresh in Metro per the spec's model (`FareLeg` per leg, `compute_itinerary_fare`, "fare unavailable" never a guessed number). gtfs-lib's role in that build is limited to (a) the Fares-v1 loader/validator *shape* as a pattern to follow if the feed ever ships legacy files, and (b) R5's `DCFareCalculator` (MIT, read in the R5 pass) as the evaluation *pattern* — classify ride, look up fare table, sum legs — not its DC-hardcoded code. Neither Conveyal repo contains a generic GTFS fare evaluator.

## Adoption verdict

- **REUSABLE CODE — the Fares-v1 parse/validate layer, if ever needed.** BSD-2 permits copying with the notice kept. The only realistic trigger is the feed shipping `fare_attributes.txt`/`fare_rules.txt` someday; today there is nothing to load.
- **DO NOT adopt as a dependency for the Fares-v2 target.** It does not parse Fares v2, it does not evaluate fares, it is JVM + JDBC (README: PostgreSQL ≥ 9.6 for persistence; `GTFSFeed.toSQL(DataSource)`) with no Android/KMP path, and it has been quiet since 2023. Metro already has its own GTFS parser (STIDX); adding gtfs-lib would buy a second parser for files the feed does not ship.
- **IDEAS-ONLY — the fare engine itself.** Must be written fresh from Metro's own spec when D6 approves and the feed supplies fare data.

## Assumed / untested

- **Assumed:** the absence of Fares-v2 entities rests on the `model/` directory listing (complete, recursive) — a v2 parser hiding outside `model/` would contradict the package layout; not expected.
- **Untested:** nothing built or run; no gtfs-lib load of the Metro Transit feed was attempted (the feed has no fare files to exercise it with, and Metro's own parser already covers the static load). JitPack availability of a current artifact was not verified — the README's JitPack link is from the repo's own docs, not a live resolution check.
