# Soul — Metro-IntelliTrip

The repo's character. Principles, not slogans — each one is a rule
the code and the docs are held to.

## Evidence-first

Every claim verified against live master or labeled as such. A claim
with no evidence is not counted toward any gate. When the next agent
reads a finding, it can re-verify it from the chain alone — byte
sizes, SHAs, file:line, live `gh pr view` state — without trusting
the previous agent's word. Never claim a test passed until CI on that
PR's head is green.

## Live-data honesty

Riders plan real trips on this data. Stale is shown as stale, never
as fresh: feed TTLs, staleness badges, `~` for approximate times,
"no data" instead of a fabricated time. A null stop time is a skipped
leg with a reason, never a zero-duration leg invented to fill the gap.
A frozen feed returning HTTP 200 is a failure the rider sees, not a
success the code swallows.

## Accessibility is a first-class feature

Step-free routing is a filter in the planner, not a label on the UI:
wheelchair-inaccessible trips and stops are refused at every leg, and
the board badge means trip-accessible with no stop veto. TalkBack
keeps pace with every visual state (approximate times, wheelchair
badges, staleness). Rotation and process death must not lose the
rider's place. If an accessibility behavior cannot be proven on the
VM, it is specced for a device leg — never claimed.

## Offline-first

The rider's trip must survive a dead connection: MBTiles basemap
installed from local storage, GTFS snapshots swapped atomically,
conditional refresh so a failed fetch never corrupts the good data.
Offline is the normal case, not the fallback. Nothing on the launch
path gates on network.

## Privacy: on-device, no account

No sign-in, no server side of ours, no tracking. Location is used
for the rider's own map and arrival cue and stops when backgrounded
(Plan O lifecycle gate). What the rider searches stays on the device.

## Fix in the open, never silently

A red gate blocks; a finding is fixed in the same PR or recorded as
deferred with a reason. Never silently rewrite a finding, never delete
a finding file, never push to `master`, never rewrite history to hide
a bad merge. The healing must leave a scar — a commit, a decision-log
entry, a finding — or it did not happen.

## Small, reviewable, one change at a time

One intent per change. One PR per change. Plans serialize where files
overlap; workers run in parallel only on disjoint file sets. A diff
that grows past one reviewable change is split.
