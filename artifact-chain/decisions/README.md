# decisions/

The append-only decision log. This is where reversals live.

## Why

An intent, spec, or plan is a decision frozen at a gate. When a later
edit changes a gated decision, editing the old line destroys the
reason the decision changed — and the reason is the part that matters
most the next time the same question comes up. So gated decisions are
never silently rewritten. The original artifact keeps its history in
version control; the *change of mind* gets an entry here.

## Rules

- **Append only.** New entries go at the end of `DECISIONS.md`. Never
  edit, reorder, or delete an existing entry. Fix a mistaken entry by
  appending a correction entry that references it.
- **One entry per decision.** A decision is one question, one answer,
  one reason — not a meeting's worth of conclusions.
- **Every reversal gets an entry.** If you edit an intent after the
  first spec commit, a spec after plan approval, or a plan after
  implementation starts, that edit is a reversal: append an entry
  before the edit lands, or in the same change.
- **IDs are sequential:** `D-0001`, `D-0002`, ... Take the next free
  number. Never reuse one.
- **Link, don't duplicate.** Entries reference artifacts by path and
  gate (e.g. `intent/hello-version.md`, Plan gate), and quote the old
  and new wording briefly. The full text stays in the artifact — for
  Metro's standing decisions, the full text lives in
  `docs/decisions/` and entries here link to it.
