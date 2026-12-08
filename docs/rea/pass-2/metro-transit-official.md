# Metro-IntelliTrip REA Pass 2 — Metro Transit Official App (Token Transit white-label)

- **Subject:** Metro Transit (official app), package `org.metrotransit.mt.mobiletickets`, version **4.12.0** (versionCode 7041)
- **Vendor / platform:** Token Transit white-label mobile-ticketing app, published by the Metropolitan Council
- **Metro target:** GhostMan612/Metro-IntelliTrip, `master` 9685075, Apache-2.0 (LICENSE file text verified live in pass 1)
- **Date of this spec:** 7 Dec 2026
- **Pass-1 context:** the official app was checked and dropped in pass 1 as a ticketing baseline ("worth a look for ticketing flows (Metro has no ticketing) but not top 10"); it is a top-12 add for pass 2. Pass 1 cited v4.12.1, 14 Nov 2026; the binary actually examined here is **4.12.0** — see the version note in §1.
- **Status labels used below:** **Verified** = observed in the examined binary/output. **Assumed** = inferred from partial output or public documentation, flagged as such. Nothing in this file is copied source: all behavior is described in plain language. Short user-visible UI labels are quoted where they identify a screen or control.

## 1. Binary, version, clean-room path

- **Clean room:** `~/workspace/rea-cleanrooms/metro-intellitrip/metro-transit-official/`
- **Binary:** `apk/org.metrotransit.mt.mobiletickets@4.12.0.xapk` (XAPK, 38,348,401 bytes; XAPK manifest version 2). Extracted base APK in `xapk-extract/` (`org.metrotransit.mt.mobiletickets.apk`, 37,230,851 bytes) plus 18 locale/density split APKs (`config.en`, `config.es`, `config.vi`, …).
- **Version (verified from the APK manifest and the XAPK manifest):** versionName `4.12.0`, versionCode `7041`, minSdk 23, targetSdk 36, compileSdk 36. App name "Metro Transit".
- **Version discrepancy (recorded, not resolved):** pass 1 cited v4.12.1 dated 14 Nov 2026; the Play listing crawl available during this pass showed an update date of 9 Oct 2026; a third-party store mirror listed 4.11.0 dated 4 Dec 2026. The binary in the clean room is 4.12.0 and is the ground truth for this spec. No newer binary was fetched.
- **Raw dex (verified, `dex/`):** `classes.dex` 11,718,960 bytes; `classes2.dex` 2,040 bytes (Android framework stubs only); `classes3.dex` 8,474,588 bytes; `classes4.dex` 11,378,076 bytes; `classes5.dex` 2,092,860 bytes.

## 2. Tool coverage and gaps

### 2.1 What was inspected

| Source | Status | What it yielded |
|---|---|---|
| `apktool/AndroidManifest.xml` + `apktool/res/` | Decoded (partial — see below) | Full component inventory, permissions, deep links, app strings (593 entries in `res/values/strings.xml`) |
| `dex/classes*.dex` raw string scan (`strings`) | Complete | Host/endpoint inventory; confirmed no GTFS, NexTrip, or Firebase-messaging strings in native code |
| Bundled web app `assets/public/` (Angular/Ionic, Capacitor shell) | Complete — this is where the app logic lives | 79 numbered ES2015 chunks + main bundle (~9.9 MB), `index.html`, `capacitor.config.json`, `capacitor.plugins.json`, i18n string tables in 6 languages, `3rdpartylicenses.txt` |
| `jadx-dex/classes5/` | **Finished**, exit 3, 1,036 Java files, 2 errors (normal noise per the decomp log) | Almost entirely BouncyCastle crypto plus the only two app-own classes: the launcher activity and the generated resource class |
| `jadx-dex/classes3/` | **Still in progress at time of writing** (started 2026-12-07T20:50:57Z; log last written 21:12:52Z; progress ~575 of 2,856 classes, ~20%; 998 `.java` files emitted so far and growing) | Third-party libraries only so far (Stripe, Google Play services, Capacitor, MVRX, Tink, Material). No app-own code seen in it. Findings that rest on this dex are marked **partial** |
| `apktool/smali/`, `smali_classes2/`, `smali_classes3/`, `smali_classes4/` | Present | 6,121 + 12 + 6,534 + 6,289 smali files. Spot-checked package inventories only; no method-level reading was needed because the app logic is in the web bundle |
| Public docs | Checked | Metro Transit app page, Play listing, Token Transit agency page for Metro Transit (fare descriptions, rider/service types, validity windows) |

### 2.2 What is missing or partial — record exactly

- **apktool: PARTIAL, killed by OOM (exit 137) mid-run.** The decoded manifest and resources are present, but 87 resource references are recorded unresolved in `decomp.log`, and **`smali_classes5` does not exist** — baksmaling stopped after `classes4.dex`, so there is no smali output for `classes5.dex` at all. The two whole-APK jadx attempts also died with exit 137 (OOM) with 0 files.
- **jadx: no Java output for `classes.dex` (12 MB), `classes2.dex`, or `classes4.dex` (11 MB).** Per-dex jadx exists only for `classes5` (finished) and `classes3` (still running, ~20% at 21:12 UTC 7 Dec 2026). Any finding that would need `classes.dex` or `classes4.dex` Java is **unverified** in this spec.
- **The gap matters less than it looks.** The app's own code is tiny: the entire native layer is a Capacitor shell whose launcher activity only wires edge-to-edge insets and registers the Stripe plugin. All product behavior lives in the bundled Angular web app (`assets/public/`), which jadx/apktool never touch and which was inspected directly. The un-decompiled dex files are third-party SDKs (Jetpack Compose, Stripe, Play services) by package inventory.
- **Androguard full DEX parse timed out** (180 s wall clock on the large dex files) and was abandoned; the host inventory below rests on a raw `strings` scan instead. That scan can miss obfuscated or split strings — host absence is **assumed**, not proven, for the native dex.
- **No live verification was done:** the app was not installed or run on any device, no network calls were made to any backend, and no server response (fare catalog, ticket payload, account state) was observed. Anything about server behavior is inferred from the client bundle plus public documentation and is labeled **assumed**.
- **No re-run of jadx was attempted** on the missing dex files (per task instruction: do not re-run whole-APK jadx on this 6 GB VM; a single-dex run was not needed because the web bundle already answers the behavioral questions).

## 3. License verdict

**PROPRIETARY — all rights reserved — IDEAS-ONLY. Fixed verdict, no license reading changes it.**

- The app is the Metropolitan Council's official app, built on the proprietary Token Transit platform. No license file, no open-source grant, and no reusable code was found anywhere in the binary.
- The bundled web app does ship a `3rdpartylicenses.txt` listing its JavaScript dependencies (Angular and others, MIT), but that covers the *libraries*, not the app itself, and no library code is proposed for reuse here.
- **Nothing from this app is copied into any repo, under any license reading.** Every finding below is a behavioral pattern to re-implement from scratch in Metro's own code, labeled **REIMPLEMENT-FRESH**.

## 4. Behavioral findings

### 4.0 The one finding that reframes all the others (verified)

**The official app is a ticketing-only app, not a trip planner.** The native layer is a Capacitor (Ionic) WebView shell around a bundled Angular web app. It has **no map, no GTFS static data, no GTFS-RT client, no planner, and no departure board of its own**. Its "Trip Planner", "NexTrip", "Schedules & Maps", and "Rider Alerts" entries are a Tools menu of plain links out to `metrotransit.org` pages (trip-planner, nextrip, schedules-maps, rider-alerts), plus links for Go-To Card, Guaranteed Ride Home, Carpool, other providers, and Text for Safety. The Play listing's "plan your trip, see departures, buy tickets" wording describes the *website links* plus ticketing, not in-app planning or real-time data.

**Consequence for Metro:** the official app is a reference for ticketing UX and fare semantics only. It neither corroborates nor contradicts any of Metro's GTFS-RT, planner, or map assumptions, because it does not implement any of them. Metro's live-feed work has no counterpart here — that is itself the sharpest result of this spec.

### 4.1 Ticketing — the core flow (verified from the web bundle + i18n strings; server details assumed)

- **Catalog is server-driven (verified).** No rider type, service type, fare name, or price appears anywhere in the bundled web app (zero hits for the fare names the public docs list). The app fetches its fare catalog from the Token Transit backend at purchase time. Metro must therefore design its own fare catalog source; there is nothing to copy and no catalog to lift.
- **Purchase flow (verified):** My Tickets → Buy Tickets → select ticket options (rider type, then service type, then fare) → Add to Cart → Cart (adjust quantity, add another fare type, remove a ticket with a confirm prompt) → Confirm Purchase (set payment, agree to terms) → Purchase Now. A "Select From Recent Purchases" shortcut offers quick re-buy of previously bought ticket types.
- **Group purchase (verified):** one cart can hold multiple tickets of multiple types, so one rider can pay for a group. Public docs confirm the same (pay a single fare or multiple fares for a group of riders).
- **Stored vs activated tickets (verified):** the ticket list has two sections, "Stored Tickets" and "Activated Tickets". Purchased tickets sit stored until used; activation is a separate, deliberate step. Activation shows a confirmation screen stating the exact expiry ("If activated now, ticket will expire at …") and an "Activate Ticket(s)" button that can activate more than one at once.
- **Activation timing rule (verified from app strings and public docs):** tickets must be activated before boarding, when the rider sees the vehicle approaching. Activation starts the validity clock; it is not started at purchase.
- **Validity windows (verified from public Token Transit / Metro Transit fare docs; assumed from the client, which carries no durations):** time-based fares are valid for 2.5 hours from activation; All-Day passes are valid until 2 a.m. after activation. The app shows a live countdown ("Time Left", with days / hours / min) and an "Expired" state on the ticket.
- **Ticket display / validation is visual, not scanned (verified).** The display path is a server-rendered ticket document (the client requests it in an HTML form) shown full-screen for the driver or officer to see. There is **no QR code and no barcode anywhere** in the app: zero hits for QR/barcode terms across all web chunks, no camera-scan permission use for tickets, and the public docs say "no need to touch the app to a reader, simply show your ticket to the bus driver or officer." While a ticket is displayed the app raises screen brightness to full and restores the previous brightness when the rider leaves the screen (verified in the display chunk).
- **Offline behavior is narrow and explicit (verified).** An internet connection is required to create an account, sign in, purchase, and activate. The confirmation screen warns: "Purchased tickets are saved to your account for later use. To start using your ticket, an internet connection is required." Stored tickets can be *viewed* from a cached list (there is a dedicated cached-passes route), so display of an already-activated ticket does not need the network — but nothing can be bought or activated offline. The generic offline error is: "Network is offline or not responding. Please check your network connection and try again."
- **Single-device activation lock (verified).** A ticket activated on one device cannot be displayed or activated on another: "Cannot display ticket. Ticket is currently active on another device." / "Cannot activate ticket. Ticket is currently active on another device." The app identifies the device with a persistent device identifier (UniqueDeviceID plugin is registered). Tickets themselves are account-bound, not device-bound: public docs say signing in on a new phone moves tickets over.
- **Purchase safety (verified):** purchase requests carry an idempotency key, and the client tracks a passes-state response header to reconcile ticket state after purchase. Metro should treat exactly-once purchase and post-purchase state reconciliation as required behavior, not polish.
- **Redemption codes (verified):** a "Redeem Code" screen accepts Token Transit redemption codes, described as usable for "redeeming fares, account permissions and other features." Deep links support this: `https://metrotransitmn.tokentransit.com/purchase` and `…/redeem` (plus `platform` / `platform-alt` and test-domain variants) open the app via verified app links.
- **History (verified):** a History screen lists past ticket actions with action, date, time, and price.
- **What is NOT in the app (verified by absence):** no refunds flow, no receipt / email-receipt flow, no stored-value balance, no auto-renew or subscription, no guest checkout (account required), no fare capping. **Go-To Card stored value explicitly cannot be used to buy tickets in the app** (public docs) — the app is a separate fare instrument from the Go-To Card, and only links out to check a Go-To balance.

**Metro mapping — REIMPLEMENT-FRESH (D6 fares, open decision — do not settle):**
Metro has **no fare or ticketing code at all** (no file matching fare/ticket/pass/payment/price exists in the `master` 9685075 tree). If D6 ever approves ticketing, the fresh build would be new files, e.g. proposed `app/src/main/java/com/intellitrip/ui/FareTicketing.kt` (purchase/cart/activate/display screens) and proposed `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Fare.kt` (fare catalog, ticket states Stored/Activated/Expired, validity windows), plus a purchase-history surface in `app/src/main/java/com/intellitrip/ui/SecondaryScreens.kt`. What Metro would build from scratch, taking only the *behavior* above: server-driven fare catalog; stored-vs-activated ticket states; activation as a separate confirmed step that starts a 2.5-hour / until-2-a.m. clock with a live countdown; visual (non-scanned) ticket display with raised brightness; single-device activation lock with account-level portability; idempotent purchase + state reconciliation; cached display of activated tickets with network required for purchase/activation. Nothing about the Token Transit backend, its API paths, or its ticket document format is to be reused — Metro would need its own fare backend or a D6 decision to adopt one.

### 4.2 Payments (verified)

- **Payment methods (verified):** card payment via Stripe (PaymentSheet / card entry, including card scanning and 3-D Secure challenge flows from the Stripe SDK) plus **Apple Pay and Google Pay, both enabled** in the shipped configuration. Public docs list Visa, MasterCard, American Express, Discover, pre-paid debit and pre-paid gift cards. A live Stripe publishable key is embedded in the web bundle (not reproduced here) — Metro must never embed or reuse another app's payment credentials; this is noted only as evidence that payments go through Stripe.
- **Account model (verified):** username + password account, with email confirmation on creation, password reset via the agency account website, and lockout after too many failed sign-ins ("this account has been locked… will become un-locked in a few minutes"). Account management (edit, delete) links out to `account.metrotransit.org`. No social sign-in.
- **Metro mapping — REIMPLEMENT-FRESH:** any future payment work is new code (no existing Metro file); the behavior to mirror is Stripe PaymentSheet + wallet-pay checkout behind an account, with card entry as the fallback. No payment code, key, or SDK configuration is carried over.

### 4.3 Real-time behavior — the app has none (verified; this is a finding, not a gap)

- **No real-time client exists in the app.** There is no GTFS-RT fetch, no polling loop, no ETag/conditional fetch, no staleness badge, no departure board, and no vehicle position. The only "real-time" surface is the NexTrip *website* link. The native dex contains Google Play services location/maps libraries, but no map is ever shown and no location-based feature is visible in the web UI; the location permission exists but its user-facing use could not be confirmed (see §6).
- **No push notifications (verified by absence).** There is no Firebase Cloud Messaging service in the manifest, no push plugin in the Capacitor plugin list, no push registration in the web bundle, and no notification permission. Service alerts reach riders only through the Rider Alerts website link. (The many "push"/"alert" hits in the web bundle are framework internals, not notifications.)
- **Corroboration / contradiction vs Metro's live-feed assumptions:** neither. Metro's GTFS-RT fusion (`core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/PollingGtfsRealtimeClient.kt`, `ConditionalFetch.kt`; domain `core/atlas-domain/src/commonMain/kotlin/com/intellitrip/domain/Realtime.kt`, `RealtimeEntities.kt`) and its 120 s TTL + stale badges (`app/src/main/java/com/intellitrip/ui/DepartureBoard.kt`, `app/src/main/java/com/intellitrip/DepartureRealtime.kt`, `app/src/main/java/com/intellitrip/ui/ArrivalCue.kt`) have no counterpart in the official app to compare against. The official app's silence is itself evidence for Metro's positioning: **the agency's own app does not do real-time departures in-app at all**, so Metro's departure board is not duplicating an in-app official feature — it is filling a hole the official app leaves to the mobile website. The one transferable behavior is negative: the official app never shows a departure time it did not fetch itself; Metro's stale-badge discipline (say when data is old rather than showing it as live) is the correct posture and has no contradicting precedent here.

### 4.4 Tools / external links (verified)

- The Tools menu is a fixed list of links: Trip Planner, NexTrip, Schedules & Maps, Alerts, Text for Safety, Go-To Card, Guaranteed Ride Home, Carpool, Other Transit Providers. Text for Safety is an in-app screen (emergency 9-1-1 wording plus a "Send a text" action); the rest are outbound links to `metrotransit.org` pages and `store.metrotransit.org`. Whether the links open inside the WebView or in the system browser could not be determined from the inspected output (§6).
- **Metro mapping — REIMPLEMENT-FRESH:** Metro already implements Trip Planner, NexTrip-style departures, schedules, and alerts natively, so there is nothing to adopt here. The transferable idea is narrow: a rider-safety contact action (Text for Safety pattern) could belong in `app/src/main/java/com/intellitrip/ui/SecondaryScreens.kt` or `app/src/main/java/com/intellitrip/ui/RiderNavigation.kt` as a fresh, Metro-built screen — not a link out.

### 4.5 Account, settings, and lifecycle (verified)

- Settings shows username and email, plus Report a Problem, Terms and Conditions, Manage User Account, Request Account Deletion, and Logout (with a sign-out confirm). Help is a FAQ screen. The app is localized into **6 languages**: English, Spanish, Hmong, Karen, Somali, Vietnamese (i18n tables `en/es/hmn/kar/so/vi.json`; Karen is the largest table).
- The splash screen shows for up to 5 seconds and does not auto-hide (Capacitor config); scrolling is disabled at the shell level; web storage backup is off; the WebView runs on the `http` scheme (Capacitor local server).
- Permissions requested (verified, manifest): Internet, coarse + fine location, network state, vibrate, read/write external storage (legacy). No camera, no notifications, no Bluetooth.
- **Metro mapping — REIMPLEMENT-FRESH:** the 6-language set is a useful bar for Metro's own localization scope (`app/src/main/res/values/`); the account-deletion entry is a behavior Metro should mirror if it ever holds accounts. No Metro file currently holds accounts, so this is future work, not a change to an existing file.

### 4.6 Architecture pattern worth noting (verified)

- The whole product is a **thin native shell + bundled web app + single-purpose backend**. The native side contributes: WebView hosting, Stripe plugin registration, screen-brightness control, geolocation, haptics, keyboard/status-bar handling, and deep links. Everything product-specific (catalog, cart, tickets, account) is web content talking to one backend (`api.tokentransit.com`, with a separate test backend `api.tokentransittest.com` selected by a PROD/TEST build flag).
- **Metro mapping:** Metro is the opposite architecture (native Kotlin, offline-first, on-device GTFS). The pattern is not a recommendation to copy — Metro's offline-first stance is the right one for its goals (see §5). The one reusable architectural idea is the **PROD/TEST backend switch**: Metro's feed/provider configuration (`core/atlas-contracts/src/commonMain/kotlin/com/intellitrip/contracts/RealtimeProviders.kt`, `core/atlas-gtfs-realtime/src/commonMain/kotlin/com/intellitrip/gtfsrt/UrlGtfsRealtimeFetcher.kt`) already separates endpoints; keeping a test-feed switch explicit rather than hard-coding one base URL matches the official app's posture.

## 5. What Metro already does better

- **Real departures, in-app, offline-tolerant.** Metro has a real departure board with GTFS-RT fusion, ETag polling, and stale badges; the official app has no departures in-app at all and sends riders to a mobile website.
- **Real trip planning.** Metro has a 3-axis Pareto planner with transfers, step-free wheelchair routing, cross-date planning, and the "~" marker (`core/atlas-routing/src/commonMain/kotlin/com/intellitrip/routing/StaticNetworkPlanner.kt`, `TransferIntelligenceService.kt`, `TransferConfidenceScorer.kt`); the official app links out to the website planner.
- **Offline-first.** Metro ships offline GTFS and MBTiles basemaps (`core/atlas-offline/…`, `app/src/main/java/com/intellitrip/MbtilesTileServer.kt`, `BasemapImport.kt`); the official app cannot buy, activate, or sign in offline and has no map at all.
- **Maps.** Metro renders MapLibre + offline tiles (`app/src/main/java/com/intellitrip/ui/MapCanvas.kt`, `MapChrome.kt`, `MapFeatureSheet.kt`); the official app has no map surface.
- **No account wall for core use.** Metro's planning and departures work without an account; the official app requires an account for everything except the outbound Tools links.
- **Receipts / QA discipline.** Metro's QA D15 run receipts (`docs/qa/runs/<date>_<sha>.json`) are a stronger verifiability posture than anything visible in the official app, which has no observable diagnostics surface.

## 6. Gaps no finding answers

1. **Fare catalog contents** (products, prices, rider/service matrix, Northstar station fares): server-driven, never observed. No network call was made and no catalog response was captured.
2. **Ticket visual design**: the exact animated/visual validation presentation (colors, motion, anti-screenshot or anti-copy behavior) could not be determined from the bundle — the ticket document is rendered server-side. Metro would design its own visual from scratch anyway.
3. **Whether Tools links open in the WebView or the system browser**: no in-app-browser plugin or link handler was found in the inspected output.
4. **User-facing use of location**: the permission and the Geolocation plugin exist, but no map, nearby-stop, or locate-me feature is visible in the web UI. Assumed to be vestigial or backend-only (e.g. fraud/device signals); unverified.
5. **Server-side behavior**: activation/expiry enforcement, refund policy, ticket transfer rules beyond the public docs, account-lockout thresholds, and API rate limits are all unobserved.
6. **jadx coverage for `classes.dex`, `classes2.dex`, `classes4.dex`**: no Java output exists for these dex files, and `smali_classes5` is missing (apktool OOM). The assessment that these contain only third-party SDKs rests on package inventories (smali directory names + raw string scan), not on decompiled code. The `classes3` jadx run was still in progress (~20%) when this spec was written; if it later finishes, it is expected to add only more third-party library files.
7. **Live behavior**: nothing was run on a device. Activation flows, countdown rendering, brightness behavior, and error paths are described from static strings and code structure, not from observed runs.
8. **Version**: the examined binary is 4.12.0; pass 1 cited 4.12.1 and public listings disagree about the current version. A newer release may have changed any behavior above.

## 7. Sources

- Clean room `~/workspace/rea-cleanrooms/metro-intellitrip/metro-transit-official/` — `decomp.log`; `apktool/AndroidManifest.xml`, `apktool/res/`; `dex/classes*.dex`; `jadx-dex/classes5/` (finished), `jadx-dex/classes3/` (in progress); `xapk-extract/manifest.json`; `assets/public/` web bundle (Angular/Ionic) and `assets/i18n/*.json`.
- Public docs (checked 7 Dec 2026): Metro Transit app page (`metrotransit.org/fares-passes/app/`); Google Play listing for `org.metrotransit.mt.mobiletickets`; Token Transit agency page for Metro Transit (`tokentransit.com/agency/metrotransitmn`).
- Metro target: `~/workspace/metro-intellitrip-docs/rea-pass-2/metro-tree-9685075.txt` (master 9685075 file list); pass-1 report `~/workspace/metro-intellitrip-docs/rea-pass-1-2026-12-07.md`.
- Open decisions NOT settled by this spec: RAPTOR D5 (Phase A active), fares D6, traffic D10.
