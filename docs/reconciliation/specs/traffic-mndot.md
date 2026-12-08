> Status: STILL OPEN — needs Glenn's D10 call; MnDOT API research first.

# SPEC — Traffic (MnDOT) — new capability, decision D10

## Audit finding (C13)
- **Traffic does not exist in code:** zero `traffic` hits in any `.kt`. Every traffic claim is docs-only:
  - `DATA_SOURCES.md:47-48` — MnDOT traffic planned
  - `PROVIDER_CONTRACTS.md:79-81` — `TrafficProvider` (future) stub
  - `ADR-008.md`, `ARCHITECTURE.md`, master plan DEC-009 / MP-10 — future
- **Weather is live** (NWS + RainViewer provisional) — this corrects the standing "live weather and traffic" brief: traffic is no, weather is yes.
- **Decision D10:** traffic is a new capability, not a fix. No plan was filed for it in the audit. Build only on Glenn's explicit call.

## Fix shape
1. **Research first:** find the official MnDOT developer API (the docs say to research the official API first — do not use an unofficial scraper). Record: base URL, auth model (API key? none?), rate limits, licensing/terms, data format (incidents, speeds, closures).
2. **Implement `TrafficProvider`** per the `PROVIDER_CONTRACTS.md:79-81` signatures — `incidents(bounds)`, `speeds(bounds)` (verify the exact signatures in the file; the stub is the contract).
3. **Renderer:** traffic layer on the map (incidents as markers, speeds as coloured segments) — MapLibre layer, consistent with the existing weather/overlay layering.
4. **UI:** traffic toggle / legend; no traffic data = no traffic UI (fail silent gracefully, never a crash or a stale layer).
5. **Offline:** traffic is inherently live — on offline, the layer hides with a clear "traffic unavailable offline" state (do not show a stale traffic layer as if live).

## Files to touch
- New provider module (e.g. `core/atlas-traffic/` or inside the existing provider layer — decide per `ARCHITECTURE.md`).
- `PROVIDER_CONTRACTS.md` (stub → real contract).
- Renderer layer (find the existing weather layer; traffic sits beside it).
- UI toggle/legend.
- Docs: `DATA_SOURCES.md`, `ADR-008.md`, master plan DEC-009 / MP-10 status.

## Acceptance criteria
1. Incidents + speeds render on the map for the current bounds.
2. API key / licensing / rate limits documented; no key hard-coded in the repo.
3. Offline → traffic layer hidden with an explicit unavailable state.
4. No regression on the live weather layer.
5. Existing tests pass.

## Verification
- Provider parsing: JVM/host-testable (fixture responses).
- **Device-only:** map rendering, toggle, legend, offline behaviour — all need a real device/emulator with MapLibre. Record results per the device-verification checklist (`device-verification-checklists.md`).

## Dependencies / sequencing
- **Requires Glenn's D10 call** (build traffic vs stay weather-only).
- Requires the MnDOT API research (step 1) before any code — if no usable official API exists, report that and stop.
- Independent of all correctness plans (A–V); can land any time after D10.
