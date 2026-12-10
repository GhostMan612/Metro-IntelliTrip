# Offline Model

## Authoritative local data
- Last accepted static GTFS snapshot once downloaded.
- Cached routes/stops/shapes.
- Cached route plan results where explicitly saved by user.
- App settings and non-sensitive provider metadata.

## Cacheable
- Static GTFS zip and parsed indexes.
- Latest successful vehicle/trip-update snapshots with timestamps.
- Recent radar frames metadata/tiles where permitted.
- Imported PMTiles v3 or Android-host-validated MBTiles basemap archives and their MapLibre style JSON.

## Requires connectivity
- Fresh realtime vehicle positions.
- Trip updates and service alerts freshness.
- Live weather alerts/radar updates.
- Routing requests unless provider supports offline/local routing later.

## Stale-data behavior
- Every realtime payload carries timestamp/age.
- UI marks stale data visibly.
- Do not silently reuse expired realtime positions as current.
- GTFS-Realtime feeds carry a feed-level TTL of 120 s
  (`PollingGtfsRealtimeClient.FEED_TTL_SECONDS`, audit M8): a feed whose
  `FeedMessage.header.timestamp` is older than that — or missing entirely —
  is emitted as `StaleSuccess`, never as fresh `Success`, however fresh the
  HTTP 200 that carried it is. The 120 s matches the per-update prediction
  window (`DepartureRealtime.MAX_PREDICTION_AGE_SECONDS`) and the board's
  live-vehicle window; the render pipeline dims stale vehicles at 90 s, a
  render-layer calibration deliberately not unified here.
- A TripUpdate without its own timestamp takes its age from the feed header,
  never from the local fetch instant (only ~53% of live TripUpdates carry a
  timestamp); when neither carries a timestamp the update is rejected as
  stale. A stale feed therefore stops yielding LIVE predictions after the
  TTL elapses and the board falls back to Schedule.
- ETag / `If-None-Match` conditional polling is implemented (audit T2-m9):
  the polling client stores one validator per feed URL and sends
  `If-None-Match` on subsequent polls. A `304 Not Modified` reaffirms the
  cached decoded snapshot at the poll instant (`freshness.fetchedAt`
  refreshes, so a live feed answering 304 does not decay to
  `StaleSuccess`) without re-decoding; per-entity timestamps inside the
  payload are untouched, so consumers' own aging windows still apply. A
  `200` stores/rotates the validator only after the payload decodes
  (blank/absent ETag clears it); a `304` with no cached snapshot fails
  closed as a fetch error and clears the validator; transport failures
  preserve both cached snapshot and validator for the next poll. On
  wasmJs the browser bridge reads `ETag` via `Headers.get(...)`; when
  CORS does not expose the header the validator stays empty and polling
  gracefully degrades to unconditional polls.
- The board's visible stale treatment of `StaleSuccess` is wired: the
  ViewModel routes stale results through `staleTracker` and
  `syncDeparturesStale()` (Plan O, #47), so a TTL-expired feed is
  surfaced as stale rather than silently read as fresh. Device
  verification of the badge remains on the device checklist.

### WasmJs offline file store durability (W-04 / WO-016)

- `OfflineFileStore` (atlas-offline basemap seam) is synchronous in common
  code, so the wasmJs actual is a write-through cache over IndexedDB:
  reads/writes hit memory immediately with the previous stub's semantics,
  and every mutation also launches an IndexedDB write
  (database `atlas_offline_store`, stores `files`/`dirs`, payloads stored
  natively as `Uint8Array`).
- Hydration boundary: a wasmJs host must `await open()` once at bootstrap
  before reads that depend on a previous browser session; sync reads
  before `open()` see only this session's cache. `awaitDurableWrites()`
  resolves only after each launched transaction's `oncomplete` (never on
  request success alone) and surfaces the first failure — quota rejections
  as `OfflineStoreQuotaException`, with previously committed files intact.
- Failure behavior: corrupt stored records (non-binary values) are skipped
  at load and fail closed as missing files; unavailable/blocked IndexedDB
  degrades to memory-only with a diagnostic log instead of throwing.
- Verification: `OfflineFileStoreWasmTest` runs in real Chrome headless
  (`:core:atlas-offline:wasmJsBrowserTest`, locally and in CI) covering
  reload persistence, overwrite/delete durability, corruption, quota
  mapping, and the memory-only fallback.
- `PlatformFileStore` (atlas-gtfs-static snapshot/index seam) follows the
  same pattern in its wasmJs actual (database `atlas_gtfs_store`): the web
  host calls `open()` before any snapshot read and `awaitDurableWrites()`
  after feed activation; quota failures become a visible status, never a
  crash. Verification: `PlatformFileStoreWasmTest`
  (`:core:atlas-gtfs-static:wasmJsBrowserTest`, locally and in CI) covers
  reload persistence, overwrite/delete/move across reopen, corruption
  fail-closed, quota mapping, and the memory-only fallback.

## Static GTFS refresh
- Run a lightweight conditional check daily using `If-Modified-Since` / `If-None-Match` validators.
- Validators are persisted per feed in `validators.properties` beside the snapshot, written
  through a temporary file and moved into place. A publisher that sends neither validator
  simply gets a full download every time.
- `304 Not Modified`: keep the current snapshot. Validators returned with the 304 replace
  the stored ones, so a rotated ETag still matches later requests.
- `200 OK`: download, then validate (parse + required tables + agency/route/stop consistency) before activation.
- Validators are recorded only after the new snapshot has been activated, so a rejected
  payload can never leave behind an ETag that would suppress the retry meant to replace it.
- Replacement is atomic: only after successful validation, the new snapshot is swapped in and the old one discarded.
- After activation, superseded snapshots are pruned: the active one plus at most one
  recent fallback are kept. A reader that resolved the pointer just before it moved still
  has something valid to open. Failed or interrupted refreshes otherwise leave a full copy
  of the feed on disk that nothing ever reclaims.
- Offline snapshots record `fetchedAt`, feed validity window (`validFrom`/`validTo`), version/hash, and activation/swap metadata so stale or superseded feeds are never silently activated.

## Provider capability checks
- Provider capability checks may detect schema/feed changes.
- Offline snapshots include fetchedAt, feedVersion if known, and expiry policy.

## Degradation
- No realtime: show static network and last-known timestamps.
- No weather provider: hide radar layer, keep transit functional.
- No routing/network: allow saved trips/favorites only; explain routing unavailable.

## Implementation status
- `core/atlas-gtfs-static`: `StaticFeedSnapshotStore` keeps immutable versioned snapshots and swaps the active pointer atomically.
- `core/atlas-offline`: `StalenessModel` (FRESH/STALE/EXPIRED/ABSENT), `OfflineRegistry` (capability report + offline feed loading + live-vehicle gating), `BasemapPolicy` (online / offline package / missing).
- Cached realtime data is retained with its fetch time and is only rendered as live while fresh; otherwise the engine reports realtime unavailable instead of drawing stale positions.
- A cold start discards stop times while reloading a snapshot (`OfflineRegistry.loadStaticFeed` passes a no-op sink). They are already on disk in the snapshot's stop-time index and are read back on demand, so offline reload no longer rebuilds the whole table in memory.
- `OfflineBasemapStore`: installs and tracks PMTiles v3 packages and Android-host-validated MBTiles packages. It validates the PMTiles header or requires validated MBTiles schema/metadata and rejects unknown formats or truncated PMTiles archives. Zoom range and coverage come from archive metadata, not user input or guesswork.
- A package is the archive plus a MapLibre style JSON. The style must be a JSON object at version 8 with `sources` and `layers`, contain the selected format's `pmtiles://` or `mbtiles://` source marker, and stay under 2 MiB. `styleFor(pkg)` binds PMTiles URLs to the installed `file://` archive and MBTiles URLs to a host-provided loopback TileJSON endpoint. MBTiles style validation rejects remote HTTP(S) source, tile, sprite, and glyph URLs; full renderer-level no-network behavior remains unverified.
- Installation is generation-based and atomic at the manifest commit point: the validated archive and style are written under fresh names, both are moved into place, then the manifest is atomically replaced. The previous generation is deleted only after the manifest commits. A crash cannot leave a manifest pointing at a half-written archive.
- No package is **bundled**: shipping a tile extract would mean committing hundreds of megabytes. Packages are user-imported; `HUMAN_ACTIONS.md` documents possible acquisition routes, and `docs/OFFLINE_BASEMAP_LICENSING.md` covers attribution/licence responsibility. The project has not established redistribution rights or verified a licensed fixture.
- The Android host imports a package through the Storage Access Framework (archive + style selected together), stages it in the app cache, hashes it, enforces the 2 GiB archive / 2 MiB style limits, and then calls the store. Import failure leaves the current package active.
- MapLibre Android is pinned to `11.13.5`. PMTiles sources were added in 11.7.0; 13.x requires Vulkan and would change device compatibility. The renderer receives the bound style JSON and calls `setStyle`; the style generation counter forces transit sources/layers to be reinstalled after the load. MBTiles uses the Android host's loopback TileJSON/tile server; actual MapLibre rendering, offline restart, coverage behavior, and device lifecycle still need verification.
- Offline is therefore data-and-basemap capable once a package is imported; without one, `BasemapPolicy.OfflineOnlyMissing` reports the gap rather than showing a blank canvas.
