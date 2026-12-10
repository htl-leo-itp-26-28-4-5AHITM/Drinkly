# Rules and skills for Claude sessions

- Date: 2026-12-10
- Branch: chore-claude-guidelines
- Status: waiting for the team

## What changed
- `CLAUDE.md` in the repo root: the rules every session follows, loaded automatically by Claude Code.
- Four skills in `.claude/skills/`:
  - `git-workflow`: feature branches from `dev`, regular commits, merging into `dev` only after the team
    says a feature is finished, `main` is protected
  - `claude-coordination`: several sessions at once (own worktree, announce work, shared server/ports)
  - `frontend-texts`: short headlines that speak for themselves, no subtitles or descriptions, few comments
  - `handoff-notes`: these notes
- `claude/notes/` for the notes.

## Decisions
- The skills are in `.claude/skills/` and not in `claude/`, because Claude Code only finds project skills
  there. `claude/` keeps the specification and the notes.
- The short rules are also in `CLAUDE.md`, because skills are only loaded when their topic comes up,
  but the rules must always apply.
