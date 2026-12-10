---
name: git-workflow
description: How to use git in the Drinkly repo - feature branches from dev, small regular commits, commit messages, pushing, keeping a branch up to date, and merging into dev only after the team says the feature is finished (main is protected). Use this whenever you start work on a feature or fix, commit, push, create or switch a branch, resolve conflicts, or someone asks to merge, finish, ship or release something, even if they don't mention git.
---

# Git workflow

The team works in this order: **feature branch → `dev` → `main`**. `main` is protected and is only
updated by humans (through a pull request from `dev`). Everything you do happens on a feature branch, and
reaches `dev` only when the team says the feature is finished.

## Starting work

1. Check what's going on first (see the `claude-coordination` skill): other sessions, worktrees, branches.
2. If the task continues an existing branch, use it. Otherwise make a new branch from the latest `dev`,
   in a worktree of your own, so you don't change the branch another session has checked out:
   ```bash
   git fetch origin
   git worktree add ../Drinkly-<topic> -b <type>-<topic> origin/dev
   ```
   Then work only inside that worktree.
3. Branch names: `<type>-<topic>` in lowercase with hyphens, like the existing `feat-user-login-system`.
   Types: `feat` (new feature), `fix` (bug fix), `chore` (tooling, config, dependencies), `docs`.

## Committing

Commit regularly: after every step that works on its own (it builds and the tests pass), not one big
commit at the end. Small commits are easier to review, to revert and to merge, and nothing gets lost when
a session ends.

- **Stage your own files by name** (`git add path/to/File.kt`), never `git add -A` or `git add .`. Another
  session may have uncommitted changes in the same checkout, and they're not yours to commit.
- **One logical change per commit.** Backend, Android and iOS parts of the same feature belong together.
- **Check before committing:** `git diff --staged` contains only what you meant to commit, with no
  secrets (`backend/.env`, `local.properties`, `AppKey.plist`), build output or stray debug code.
- **The dev database** (`backend/data/drinking.mv.db`) is in git on purpose, but only commit it when the
  change is intended (e.g. `chore(backend): update the dev database to schema V4`), never mixed into a
  feature commit.

### Commit messages

Use the format the history already uses: `type(scope): what changed`, in the imperative, lowercase,
without a period, at most about 70 characters. Scopes: `apps` (both apps), `android`, `ios`, `backend`,
`auth`, `account`, or leave it out. The body says why and what a reviewer should know, wrapped at 72.

```
feat(apps): battery turns orange below 20 % and red below 10 %

The percentage in Today's bottle pill and the battery in Profile's bottle
card take the warning color. Only while the bottle is connected.
```

Add the co-author line your session's instructions ask for.

## Pushing

Push your feature branch after a few commits and whenever you stop, so the work is backed up and the
others can see it: `git push -u origin <branch>`. Only push your own feature branch this way.

Never force-push `dev` or `main`, and never rewrite history that's already pushed (no rebase, amend or
reset of pushed commits). If you need to undo something that's pushed, add a commit with `git revert`.

## Staying up to date

When `dev` moved on, merge it into your branch instead of rebasing a pushed branch:
```bash
git fetch origin
git merge origin/dev
```
Resolve conflicts by keeping both sides' intentions. If a conflict touches someone else's work and you're
not sure, ask instead of guessing. Run the tests afterwards.

## When is a feature finished?

**Only the team decides that.** You can say what's done and what's open ("works on Android, iOS not
compiled yet", "ready for you to try"), but never declare a feature finished and never merge it into
`dev` on your own initiative, even if everything works. Merging into `dev` is what makes the work
everyone's base, so it needs the team's go.

## Merging into dev (only after the team said "finished")

1. Bring the branch up to date with `origin/dev` (see above) and make sure the backend tests pass and both
   apps build (or say clearly what you couldn't build).
2. Merge it with a merge commit, so the feature stays visible as one block:
   ```bash
   git fetch origin
   git worktree add ../Drinkly-dev dev    # or use an existing checkout of dev
   cd ../Drinkly-dev
   git pull --ff-only origin dev
   git merge --no-ff <branch>
   git push origin dev
   ```
   If `git pull --ff-only` fails, someone's local `dev` has diverged. Stop and ask.
3. Run the backend tests on `dev` again if the merge needed conflict resolution.
4. Update your note in `claude/notes/` (status: merged into dev).
5. Keep the feature branch unless the team says to delete it. Remove your worktree when you're done:
   `git worktree remove ../Drinkly-<topic>`.

`dev` reaches `main` only through a pull request that a human merges on GitHub.

## Never

- commit, push or merge into `main`
- merge into `dev` before the team says the feature is finished
- force-push or rewrite pushed history
- commit other people's changes, or `git stash`, `reset --hard` or `checkout --` over them
- skip hooks with `--no-verify`
