# REA Pass 3 — Navitia (Hove)

- **Date:** 2026-12-08
- **Repo:** `hove-io/navitia`, default branch `dev`
- **Repo location note:** the brief's `Kisio/Navitia` 404s — the project moved. `CanalTP/navitia` redirects to `hove-io/navitia` (Hove is the company formerly Kisio). All reads below are from `hove-io/navitia`.
- **HEAD checked:** `10b603f25af07808fd56460587ab714db8d9e861` (2026-11-27, "feat: stop calling Kraken in schedules with rt-proxy (#4613)"); pushed 2026-12-08; 456 stars
- **License: AGPL-3.0 — IDEAS-ONLY.** Read from the `COPYING` file text live (34,520 bytes — the AGPL-3.0 text; head and tail both verified: "GNU AFFERO GENERAL PUBLIC LICENSE / Version 3, 19 November 2007"). The API `license` field agrees (AGPL-3.0). There is no `LICENSE` file; `COPYING` is the license. **GPL-family guardrail applies: no verbatim copy, clean-room behavioral spec only.** Navitia is also a C++ server (kraken) + Python API layer (jormungandr), not an embeddable library — there is nothing to link even if the license allowed it.
- **What it is:** a full public-transit journey planner: kraken (C++ routing engine with its own RAPTOR), jormungandr (Python REST API), tyr/chaos (disruption input), ed (data import from GTFS/NTFS). Used by French networks and others; the reference implementation for GTFS-RT disruption handling at scale.
- **Method:** direct reads via the GitHub API (contents/tree/code-search). Evidence scratch in this directory: `navitia-message.h`, `navitia-disruptions-rfc.md`.

## Journey patterns

- **Own RAPTOR:** `source/routing/raptor.cpp` (+ `raptor_solution_reader.cpp`, `routing.h/cpp`) — kraken runs its own RAPTOR over vehicle journeys, separate from OTP/MOTIS/R5. Not read in depth in this pass; the disruption and stay-in findings below are the Metro-relevant parts.
- **Stay-in-vehicle is first-class.** `ConnectionType` (`source/type/connection.h:42`):
  ```cpp
  enum class ConnectionType { StopPoint = 0, StopArea, Walking, VJ, Default, stay_in, undefined };
  ```
  A "stay in the vehicle across a transfer" is a typed connection in the data model, not a special case in the UI. It also appears in `routing.h`, `routing.cpp`, `raptor.cpp`, and `raptor_solution_reader.cpp`. This corroborates Metro's stay-seated work (freshly reimplemented in the auto-copy): the correct model is a connection type, and the RAPTOR must compare "stay on board" against "re-board" when scanning — exactly what R5 does in its frequency scan and what Metro's parser fix does.
- **Journey sections** are typed (`public_transport`, `street_network`, `waiting`, `transfer`, `crowding`, `boarding`, `alighting` per the API docs) — the section model Metro's itinerary UI already mirrors.

## Disruption model (the main takeaway)

Navitia's disruption model is the most complete of any candidate in passes 1–3, and it is worth studying as a spec. Three files carry it:

**1. The data model — `source/type/message.h`:**

- `Disruption` struct (line 472): `uri`, `contributor`, `reference` (backoffice title), `rt_level` (default `Adapted`), `publication_period`, `created_at`, `updated_at`, `cause`, location.
- `Impact` struct (line 393): `uri`, `severity` (shared pointer), `messages[]`, `application_periods[]`, `application_patterns`, line/route/network/commercial-mode ids, and a raw pointer back to its parent `Disruption`.
- `Effect` enum (line 58): `NO_SERVICE`, `REDUCED_SERVICE`, `SIGNIFICANT_DELAYS`, `DETOUR`, `ADDITIONAL_SERVICE`, `MODIFIED_SERVICE`, `OTHER_EFFECT`, `UNKNOWN_EFFECT`, `STOP_MOVED`.
- `ImpactedVJ` (line 548): the vehicle journeys an impact touches, with a new validity pattern + impacted stop-time ranks — i.e. disruptions rewrite the schedule, they don't just annotate it.

**2. The period model — `documentation/rfc/disruptions_periods.md` (read in full):**

Three distinct periods, and confusing them is the classic bug:

| Period | Meaning |
|---|---|
| Production period | Global to a coverage; validity of the coverage's data; cannot exceed one year. |
| Publication period | When the disruption may be *displayed* to the traveller. The creator may not want it known before a date (too uncertain, secret). |
| Application periods | When the disruption is *active* (the cancelled base-schedule period). |

Display rule (RFC summary): an impact is shown iff **`now` is inside the publication period AND the action period intersects the application periods**. Status depends only on `now`: `active` if `now` is inside an application period, `future` if an application period is after `now`, `past` otherwise. For journey planning ("contextual APIs"), the action period is the period the user will actually be in the vehicle — so a disruption is shown on a journey only if it overlaps the rider's ride, not merely because it exists that day.

**3. The pipeline — `source/kraken/apply_disruption.cpp`, `fill_disruption_from_database.cpp`, `make_disruption_from_chaos.cpp`; `source/disruption/traffic_reports_api.cpp` / `line_reports_api.cpp`; `source/jormungandr/jormungandr/interfaces/v1/Disruptions.py`:**

Disruptions enter via chaos (the disruption-input service), are applied to kraken's routing data (rewriting vehicle-journey validity patterns), and surface through jormungandr as traffic reports (line-level) and as `disruptions` attached to journey responses. The RT pipeline is server-side machinery Metro does not need — Metro consumes GTFS-RT directly and has no chaos equivalent.

## What Metro can take (ideas-only)

1. **The publication period is the missing half of Metro's alert work.** Pass 1's OBA copy gave Metro active-window filtering (`active_period`); Navitia adds the second window — *when the rider may be told*. GTFS-RT `ServiceAlert` has no publication concept, but Metro's own alert surfacing can: an alert whose `active_period` starts tomorrow should not alarm today's departures, and an alert published early for a planned closure should show as "future", not "active". This maps directly onto the RFC's active/future/past status, which Metro's `ServiceAlert` (no severity/effect/status fields — pass 1) does not have.
2. **The `Effect` enum as a severity taxonomy.** Metro's `ServiceAlert` has no effect/severity fields. Navitia's nine-value enum (with `UNKNOWN_EFFECT` as the explicit default, not a null) is a ready-made taxonomy for the alert UI — reimplement from the behavior, do not copy the C++.
3. **`stay_in` as a connection type.** Already the shape Metro's stay-seated fix uses; Navitia corroborates it as the right model rather than a Metro invention.
4. **Disruptions rewrite the schedule, not just annotate it.** `ImpactedVJ` + new validity pattern is the strong form of GTFS-RT trip cancellation handling — relevant to Metro's dead trip-level CANCELED handling (audit finding): a cancelled trip should remove the vehicle journey from the pattern, not merely flag the alert.

## Limits

- **AGPL-3.0 — ideas-only, no exceptions.** Any verbatim copy (or close translation) into Metro would make that code an AGPL derivative. The findings above are behavioral specs.
- **C++ server, not embeddable.** Kraken + jormungandr + tyr/chaos is a multi-service deployment; nothing in it runs on Android or in KMP `commonMain`.
- **Not read in this pass:** the full RAPTOR implementation, the jormungandr journey-response disruption attachment code, and the chaos input format. The disruption model above rests on `message.h` + the RFC + the API file inventory, which is sufficient for the behavioral spec but not a line-by-line port guide.

## Assumed / untested

- **Assumed:** that jormungandr attaches disruptions to journey sections in the shape the API docs describe (the `Disruptions.py` interface file was listed, not read line by line). The model-level claims (periods, Effect, Impact) are direct reads; the exact JSON shape on a journey response is assumed from the interface inventory.
- **Untested:** nothing built, installed, or run; no Navitia instance was queried. No Minneapolis-specific finding — Navitia has no Twin Cities coverage in this pass and none was claimed.
