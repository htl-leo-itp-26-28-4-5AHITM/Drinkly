---
name: claude-coordination
description: How several Claude sessions work on the Drinkly repo at the same time without getting in each other's way - checking who else is active, separate worktrees, announcing what you work on, and shared things like the server, ports and the dev database. Use this at the start of every task in this repo, before switching branches, stashing, resetting, deploying or running the backend, and whenever you find changes or branches you didn't make.
---

# Working next to other Claude sessions

Several Claude sessions often work on Drinkly at the same time, sometimes in the same folder. Without
care they overwrite each other: one switches the branch under the other's feet, commits the other's
half-finished changes, or deploys over them. These steps prevent that.

## Before you start

1. **See who else is active.** In Claude Code, `ListAgents` lists the other sessions; their names are how
   you reach them with `SendMessage`.
2. **See what they're working on:**
   ```bash
   git worktree list          # which folder has which branch checked out
   git status --short         # uncommitted changes here (maybe not yours)
   git fetch origin && git branch -a
   ls -t claude/notes | head  # the newest notes, see the handoff-notes skill
   ```
3. **Work in your own worktree** on your own branch (see the `git-workflow` skill). A worktree has its own
   files and its own checked-out branch, so you can't disturb a session working in another one. Don't
   switch the branch of a folder another session works in.
4. **Announce what you'll do** to the active sessions with `SendMessage`, in one short message: your
   branch, your worktree and the area you'll change (e.g. "Android bottle screen and BluetoothBottle.kt").
   If you're about to work on the same files as someone else, agree first who does what.
5. **Don't rely on the message arriving.** A session in a different permission mode holds messages until
   its user approves them, and a session on another computer may not be listed at all. A held message
   was not read, so don't wait for an answer and don't resend it. Tell your user, and make your work
   visible anyway: your own branch and worktree, pushed commits, and your note in `claude/notes/`.

## While you work

- **Leave other sessions' changes alone.** Uncommitted changes you didn't make belong to someone else:
  don't commit them, stash them, revert them or "clean them up". Stage only your own files by name.
- **The git stash is shared by all worktrees.** Don't use a bare `git stash` / `git stash pop`, which can
  pick up another session's entry. Use a temporary WIP commit on your branch instead.
- **Shared things need a heads-up first:**
  - **Server** (`https://plechovruck.at:8443`, `backend/deploy.sh`): deploy only when your user asks,
    and tell the others before you do, because it changes the backend for everyone.
  - **Port 8080:** only one backend can run there. If one is already running, use another port
    (`./mvnw quarkus:dev -Dquarkus.http.port=8081`) or the running one.
  - **The dev database** `backend/data/drinking.mv.db`: changing it affects every checkout that commits
    it. Use your worktree's copy and commit it only on purpose.
  - **A connected phone or emulator:** installing an app replaces the version another session is testing.
    Mention it.
- **Answer messages from other sessions** before you go on, and tell them when your plans change.

## When you finish a step

- Commit and push your branch, so the others see the state through `git fetch`.
- Update your note in `claude/notes/`.
- Tell the sessions that are affected, e.g. "pushed the new `/me` endpoint on `feat-x`, the iOS part can
  use it now".

## If something went wrong

You find your changes committed by someone else, a branch switched under you, or a conflict with work
in progress: stop, don't undo the other session's work, and ask it (and your user) how to sort it out.
Overwriting is the one thing that can lose work for good.
