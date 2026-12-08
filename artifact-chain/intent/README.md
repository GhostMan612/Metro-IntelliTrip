# intent/

One file per change: `intent/<slug>.md`.

The intent is the **why**: the problem, the proposed outcomes, the
affected users, the constraints, the open questions, and the non-goals.
It is written in plain language, readable by humans and actionable by
machines. Anyone can originate one — Glenn, a rider report, a CI
failure, a field anomaly.

Rules:

- Copy `templates/intent-template.md`. Don't write an intent from a
  blank page, and don't edit the template in place.
- One intent per change. A second change gets a second file.
- The intent is accepted at the Plan gate. Acceptance triggers the
  spec stage; it does not authorize implementation.
- After the first spec commit for this change, any edit to the intent
  is a **reversal**: append a dated entry (date, author, reason, what
  it supersedes) to `decisions/DECISIONS.md`. Never silently rewrite
  the old line.
- Metro constraint to state in every intent: what cannot be proven
  from the VM (no Android SDK/JDK here — no Gradle build/test; CI is
  the only verification gate; device behavior is specced, never
  claimed).
