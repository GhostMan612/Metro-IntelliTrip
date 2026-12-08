# Layer 3 — Launch composable (SPEC-ONLY)

Status: spec-only. Layers 1+2 (launch theme + SplashScreen API) already cover
cold-start branding. Layer 3 is optional polish and is NOT built here: no
animation asset exists and no Lottie/Coil dependency exists. Do not add the
dependency until the asset is designed.

## What it is

A full animated image as the first Compose screen after the system splash
(Android 12+ system splash cannot do a full-bleed image): the existing
`ic_transit_arrow` mark animated, then fading into `IntelliTripApp()`.

## Asset needed (design task)

- Format: Lottie JSON preferred (vector — small, crisp at any density);
  animated WebP acceptable if the design needs raster motion. One format only.
- Motion: the arrow draws on / rises, ~1–2 s maximum, ending in the static
  arrow state so the fade into the main screen is seamless. Never indefinite.
- Size bound: ≤200 KB.
- Palettes (same tokens as layers 1+2, no new colors): light — BrandLight
  `#FF006B93` on CanvasLight `#FFF4F7FA`; dark — BrandDark `#FF53D1EE` on
  CanvasDark `#FF0D1522`.
- The animation MUST be built from the existing `ic_transit_arrow` mark. No
  invented logo, no new mark, no web-fetched images, no video player.

## Dependency (add only when the asset exists)

- Lottie: `com.airbnb.android:lottie-compose` (version compatible with the
  Compose BOM in use at build time), OR
- Coil: `io.coil-kt:coil-compose` (only if the asset is animated WebP).
- One only, per the asset format. Do not add both.

## Plug-in point

`MainActivity.setContent`: a state-held splash composable shown first,
hidden on animation end (or first frame + 1.5 s cap, whichever is first),
then `IntelliTripApp()`. It must NOT delay the first data load, must NOT
gate on network, and must respect the existing lifecycle gate (Plan O:
no polling while backgrounded). TalkBack: the splash must not trap focus.
Honor the system's animator-duration scale where feasible.

## Verification (device gate, not VM)

- Eyeball on Moto G, light + dark, cold start: branded splash → animated
  composable → main screen, no plain white/black frame at any point.
- CI instrumented launch tests (`RotationStateInstrumentedTest` et al.) must
  still pass: the splash composable must not block `ActivityScenario`
  reaching RESUMED.
