---
name: handoff-notes
description: Writing and reading the Markdown notes in the Drinkly repo's claude/notes/ folder, where every Claude session records what it did so the other sessions (and the team) know - what changed, where, why, what's open and what others must watch out for. Use this at the start of each task to read the newest notes, and before you finish, commit or hand over any piece of work, even a small fix or a server change.
---

# Notes in claude/notes/

Claude sessions don't remember each other's work. The notes in `claude/notes/` are how the next session,
and the team, find out what happened: what was built, why it was done that way, and what's still open.
Writing one is part of every task, not an extra.

## At the start of a task

Read the newest notes and the ones for your branch before you change anything:
```bash
ls -t claude/notes | head
grep -l "Branch: <branch>" claude/notes/*.md
```
They often tell you about decisions, server changes or open problems that the code doesn't show.

## When to write

- One note per task (feature, fix, investigation, server change), created when you start the work and
  updated as it goes.
- Update it before you commit a step, before your session ends and when the status changes.
- Commit the note together with the work it describes, on the same branch.

## File name

`claude/notes/YYYY-MM-DD-<topic>.md`, with the date the task started and a short topic in lowercase with
hyphens, e.g. `2026-12-10-bottle-reconnect.md`.

## Content

Keep it short: someone should get the picture in a minute. No code dumps; name the files instead. Never
put secrets (keys, passwords, tokens) in a note, only where they're kept.

```markdown
# <What was done, in a few words>

- Date: 2026-12-10
- Branch: feat-bottle-reconnect
- Status: in progress | waiting for the team | merged into dev

## What changed
What users or developers notice now, in a few bullet points.

## Where
The main files or folders, with a few words each.

## Decisions
What was chosen and why, especially where there was another obvious way.

## Good to know
Things others must watch out for: database migrations, server or config changes, new settings,
something that only works on one platform, something not tested or not compiled.

## Open
What's left to do or decide.
```

Leave out sections that would be empty.

## Other sessions' notes

Don't rewrite another session's note. If something in it changed because of your work (e.g. you merged
its branch or fixed its open point), add a short dated line at the end under `## Updates`.
