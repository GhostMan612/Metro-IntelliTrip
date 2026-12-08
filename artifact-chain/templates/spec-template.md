# Spec: <name>

Status: DRAFT — awaiting approval (Design gate)
Intent: <link to the accepted intent; if intent and spec disagree,
intent wins and the spec is revised>
Source evidence: <what was actually checked>

## What this spec defines

<The technical requirements and expected behavior. Boundaries: what is
in, what is out.>

## Current behavior

<Verified facts about today — code, runs, device state — with file
paths. Separate what was verified in code from what was verified by
running something.>

## Requirements

<Numbered R1, R2, ... Each requirement is testable. State defaults
where a value must be tuned by running, and say so.>

## Decisions required (Design gate)

<Numbered D1, D2, ... Each with options, a recommendation, and the
default that applies if deferred. A decision that is Glenn's is
presented here, never settled here.>

## Acceptance criteria

<Numbered A1, A2, ... Each is a checkable statement, including the
runtime/device/integration checks where code checks cannot reach.
Device criteria record results per QA D15 at
`docs/qa/runs/<date>_<sha>.json`.>

## Risks

<What could go wrong, and what mitigates it.>

## Explicitly not changed

<Files, features, and behaviors this change leaves alone.>

## PR body shape

<Every PR that implements this spec carries Intent / Evidence / Work
Order / Verification, and states: "No Gradle build/test was run on
this VM (no Android SDK/JDK); CI is the only verification gate.">
