> Status: SPEC-ONLY — ideas-only behavioral spec from Navitia (AGPL-3.0). No decision
> settled, no code. Clean-room behavior only: **no Navitia source was pasted or
> translated into this file** — the model below is described from observed
> behavior (periods, effect names, display rule), for re-implementation in
> Metro's own code.

# SPEC — Disruption model (Navitia behavioral spec, ideas-only)

Distilled 8 Dec 2026 from `docs/rea/rea-pass-3-2026-12-08.md` +
`docs/rea/pass-3/navitia.md` (Navitia `hove-io/navitia`, `dev` at `10b603f2`,
27 Nov 2026, **AGPL-3.0** — read from `COPYING`; the brief's `Kisio/Navitia`
404s, the project moved to Hove). Navitia is a C++ server (kraken) + Python
API (jormungandr), not an embeddable library — there is nothing to link even
if the license allowed it.

## Why this exists

Navitia's disruption model is the most complete of any candidate in REA
passes 1–3. Metro's `ServiceAlert` today has no severity/effect/status
fields (pass 1), and its trip-level CANCELED handling is dead (audit
finding). This spec records the Navitia behavior Metro can re-implement
from scratch, so the alert and cancellation work has a shape to follow
when Glenn calls it.

## The three periods

Confusing these is the classic bug. A disruption carries three distinct
periods:

| Period | Meaning |
|---|---|
| Production period | Global to a coverage; validity of the coverage's data; cannot exceed one year. |
| Publication period | When the disruption may be *displayed* to the traveller. The creator may not want it known before a date (too uncertain, secret). |
| Application periods | When the disruption is *active* (the cancelled base-schedule period). |

**Display rule:** an impact is shown iff **`now` is inside the publication
period AND the action period intersects the application periods**. For
journey planning ("contextual APIs"), the action period is the period the
user will actually be in the vehicle — so a disruption is shown on a journey
only if it overlaps the rider's ride, not merely because it exists that day.

**Status** depends only on `now`: `active` if `now` is inside an application
period, `future` if an application period is after `now`, `past` otherwise.

**The publication period is the missing half of Metro's alert work.** Pass 1's
OBA copy gave Metro active-window filtering (`active_period`); Navitia adds
the second window — *when the rider may be told*. GTFS-RT `ServiceAlert` has
no publication concept, but Metro's own alert surfacing can: an alert whose
`active_period` starts tomorrow should not alarm today's departures, and an
alert published early for a planned closure should show as "future", not
"active".

## The Effect enum — a severity taxonomy for ServiceAlert

Navitia's `Effect` enum (nine values) is a ready-made severity taxonomy for
Metro's `ServiceAlert`, which today has no effect/severity fields.
Re-implement from the behavior, do not copy the C++:

- `NO_SERVICE`
- `REDUCED_SERVICE`
- `SIGNIFICANT_DELAYS`
- `DETOUR`
- `ADDITIONAL_SERVICE`
- `MODIFIED_SERVICE`
- `OTHER_EFFECT`
- `UNKNOWN_EFFECT` — the explicit default, not a null
- `STOP_MOVED`

## stay_in as a first-class connection type

Navitia's `ConnectionType` includes `stay_in`: a "stay in the vehicle across
a transfer" is a typed connection in the data model, not a special case in
the UI. This corroborates Metro's stay-seated model — a connection type, with
the RAPTOR comparing stay-on-board against re-boarding when scanning —
exactly what R5 does in its frequency scan and what Metro's parser fix does
(#77, transfer types 4/5 identity + trip ids).

## Disruptions rewrite the schedule, not just annotate it

Navitia applies disruptions to the routing data by rewriting vehicle-journey
validity patterns (`ImpactedVJ` + new validity pattern + impacted stop-time
ranks). This is the strong form of GTFS-RT trip-cancellation handling,
relevant to Metro's dead trip-level CANCELED handling (audit finding): a
cancelled trip should remove the vehicle journey from the pattern, not
merely flag the alert.

## What Metro takes (ideas-only)

1. **Publication period + active/future/past status** for alert surfacing.
2. **The `Effect` enum** as the alert severity taxonomy.
3. **`stay_in` as a connection type** — already the shape Metro's stay-seated
   fix uses; Navitia corroborates it as the right model.
4. **Disruptions rewrite the schedule** — the strong form of trip-cancellation
   handling.

## Limits

- **AGPL-3.0 — ideas-only, no exceptions.** Any verbatim copy (or close
  translation) into Metro would make that code an AGPL derivative. The
  findings above are behavioral specs.
- **C++ server, not embeddable.** Kraken + jormungandr + tyr/chaos is a
  multi-service deployment; nothing in it runs on Android or in KMP
  `commonMain`.
- **Not read in pass 3:** the full RAPTOR implementation, the jormungandr
  journey-response disruption attachment code, and the chaos input format.
  The disruption model above rests on `message.h` + the disruptions-periods
  RFC + the API file inventory, sufficient for a behavioral spec but not a
  line-by-line port guide.

## Acceptance criteria (when built, per Glenn's call)

1. An alert whose `active_period` starts tomorrow does not surface on
   today's departures; a planned closure published early shows as "future",
   not "active".
2. `ServiceAlert` carries an effect/severity drawn from the nine-value
   taxonomy, with `UNKNOWN_EFFECT` as the explicit default.
3. A trip-level CANCELED removes the vehicle journey from the pattern
   (validity-pattern rewrite), not merely an alert flag.
4. No Navitia source in the repo — behavioral re-implementation only.

## Dependencies / sequencing

- **No decision settled.** Build is Glenn's call; this spec is the shape
  if he says build.
- Related: pass-1 OBA alert work (#80 active-window filtering, #103
  `Alert.cause` decoding); audit trip-level CANCELED finding.
