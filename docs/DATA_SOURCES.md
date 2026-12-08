# Data Sources (audited starting points)

## Transit — Metro Transit
- Service/data feeds: https://svc.metrotransit.org/
- NexTrip Swagger: https://svc.metrotransit.org/swagger/index.html? — reference-only: no code consumes NexTrip (verified 8 Dec 2026 — zero code hits; docs mentions only).
- Static GTFS: https://svc.metrotransit.org/mtgtfs/gtfs.zip
- GTFS-Flex: https://svc.metrotransit.org/mtgtfs/gtfs-flex.zip — reference-only: no code consumes GTFS-Flex (verified 8 Dec 2026 — zero code hits; docs mentions only).
- GTFS-RT vehicle positions: https://svc.metrotransit.org/mtgtfs/vehiclepositions.pb
- GTFS-RT trip updates: https://svc.metrotransit.org/mtgtfs/tripupdates.pb
- GTFS-RT alerts: https://svc.metrotransit.org/mtgtfs/alerts.pb
- GTFS extensions: https://www.metrotransit.org/resources/gtfs-extensions/
- Public developer info: https://www.metrotransit.org/resources/apps/
- `FeedId` for this feed is a stable logical namespace (e.g. `metro-transit-regional`); it must not be derived from ZIP hash, feed_version, or download date (ADR-011).
- GTFS-Realtime feeds must be explicitly associated with the corresponding static `FeedId`; `FeedEntity.id` is not interchangeable with static `FeedId`, and `VehicleDescriptor.id` may be absent (ADR-011, Phase 02 requirement).
- Static GTFS acquisition uses conditional refresh (`If-Modified-Since`/`If-None-Match`, 304 keep, 200 validate then atomic activation); acquisition is explicit and never runs at app startup.

## Routing
- OpenTripPlanner: https://www.opentripplanner.org/ · https://github.com/opentripplanner/OpenTripPlanner
- Topology decided (ADR-007, `docs/OTP_DEPLOYMENT.md`): hybrid — local `StaticNetworkPlanner` answers first, OTP adapter covers the rest. Remote mode stays local-only by default (privacy/sovereignty/cost unchanged); live OTP verification is a carried item.

## Static GTFS refresh
- Daily lightweight conditional check with `If-Modified-Since` / `Last-Modified`.
- `304` keeps current snapshot; `200` triggers download, validation, then atomic swap (see OFFLINE_MODEL.md).

## Synthetic test fixture — `mini_gtfs.zip` (audit M20, Plan S)
- Committed at `core/atlas-gtfs-static/src/jvmTest/resources/mini_gtfs.zip`: a 20-stop, 2-route synthetic feed (Blue Line 901 + bus 5) with an overnight 23:45 → 25:15 trip, a frequency-based trip (06:00–09:00, 900 s headway), a shared transfer hub, a REMOVED holiday override (S1, 2026-07-03), and ADDED-only service on the 2026 DST transition Sundays (2026-03-08, 2026-11-01). Regenerate with `python3 tools/generate_mini_gtfs.py` — the zip is byte-reproducible (sorted entries, fixed timestamps, DEFLATE-9).
- Loaded by `MiniGtfsTest` from the JVM test classpath; runs fully offline with no network and no `intellitrip.gtfs.fixture` property. It is the gate that keeps working when the live-feed fetch fails.
- CI half of Plan S (complete): a dedicated `gtfs-validator` job in `.github/workflows/ci.yml` runs MobilityData gtfs-validator **9.0.1** (pinned JAR `gtfs-validator-9.0.1-cli.jar`, SHA-256 `59616efa88ea0abe83feb00bc961f925e7ac6ea5629bf5e0ca8a1cc6cc4e2ccb`, cached by version — never a floating `latest`) via `scripts/qa/gtfs_validator_gate.py`.
  - **Gate A (hard, `mini_gtfs.zip`):** fails on any ERROR-severity notice unless its code is allowlisted in `scripts/qa/gtfs_validator_allowlist.json` with rationale. Currently **zero codes allowlisted** — the fixture's one genuine error (missing `feed_publisher_url` column in `feed_info.txt`) was fixed in `tools/generate_mini_gtfs.py`. Remaining WARNINGs are intentional-fixture artifacts (e.g. `stops_too_close` for the co-located transfer hub) and never gate.
  - **Gate B (advisory, live feed):** downloads `https://svc.metrotransit.org/mtgtfs/gtfs.zip` with strict timeouts; download failure logs to `$GITHUB_STEP_SUMMARY` and skips without failing. On success it validates and summarizes ERROR/WARNING/INFO counts to the step summary; upstream agency notices never fail the build. Reports upload as the `gtfs-validator-reports` artifact (14 days).
- `RealFeed*` skip semantics (M20 guardrail): tests skip via JUnit assumption **only** on fetch/transport failure (fixture missing, or `IOException` while reading it) and report as SKIPPED in JUnit XML/QA receipts. Once bytes arrive, ZIP/decode/parsing/assertion failures still fail the test. In CI the fixture-download step in the build job remains the hard acquisition gate before tests run.

## Weather / Radar
- NWS Web API: https://www.weather.gov/documentation/services-web-api
- NWS requires clients to send an identifying `User-Agent` (app name + contact); adapter-configurable, not a fabricated identity.
- NWS radar FAQ/GIS: https://www.weather.gov/radarfaq/ · https://www.weather.gov/gis/cloudgiswebservices
- NOAA MRMS data: https://www.nssl.noaa.gov/projects/mrms/MRMS_data.php
- MRMS QPE ImageServer: https://mapservices.weather.noaa.gov/raster/rest/services/obs/mrms_qpe/ImageServer
- NOAA radar base reflectivity services: https://mapservices.weather.noaa.gov/eventdriven/rest/services/radar/radar_base_reflectivity/MapServer
- IEM NEXRAD composites: https://mesonet.agron.iastate.edu/docs/nexrad_composites/
- IEM RADAR mapserver: https://mesonet.agron.iastate.edu/docs/radmapserver/?
- RainViewer weather maps API: https://www.rainviewer.com/api/weather-maps-api.html
  - Status: PROVISIONAL / RESEARCH-GATED (terms, limits, suitability, licensing unconfirmed — see ADR-003). Viable for prototype/MVP adapter only, not an unquestioned production dependency.
  - Only `radar.past` frames are published. `radar.nowcast` is a model forecast and is
    dropped: beside observed frames it invites a rider to read predicted rain as rain
    that has already fallen. A forecast would need its own provider, layer and wording.
  - `host` and `path` are joined to form the tile template. RainViewer's `path`
    already carries the complete `{z}/{x}/{y}/{color}/{options}` template, so no
    further path segments are appended.

## Basemap / tiles
- CARTO: https://www.carto.com/
- MapLibre: https://github.com/maplibre/maplibre-native

## Traffic (future)
- MnDOT freeway sensors/traffic data: research official developer API before implementation.

## Auth finding
Metro Transit GTFS/GTFS-RT/NexTrip endpoints are currently usable without provisioning a key; provider contracts must still support authentication for future providers.
