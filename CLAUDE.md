# Drinkly: working rules for Claude

Drinkly is a smart water bottle with native apps (`frontend/android`, `frontend/ios`), a Quarkus backend
(`backend/`) and a bottle simulator (`bottle-simulator/`). See `README.md` for the overview.

These rules apply to every Claude session in this repo. The skills in `.claude/skills/` have the details;
use them whenever their topic comes up.

## Rules

1. **`main` is protected.** Never commit to, push to or merge into `main`. Humans move `dev` to `main`.
2. **Work on a feature branch from `dev` and commit regularly**, in small commits that each build. See the
   `git-workflow` skill.
3. **Only the team decides when a feature is finished.** Never call a feature finished yourself and never
   merge into `dev` on your own. When they say it's finished, merge the branch into `dev` as described in
   `git-workflow`.
4. **Other Claude sessions may be working at the same time.** Check before you start, work in your own
   worktree, tell the others what you're doing, and never touch their changes. See the
   `claude-coordination` skill.
5. **Frontend texts are short headlines that speak for themselves.** No subtitles, descriptions or helper
   texts in the UI, and no unnecessary code comments. See the `frontend-texts` skill.
6. **Leave a note.** Write what you did to `claude/notes/` (Markdown), and read the newest notes before you
   start. See the `handoff-notes` skill.

## Project facts

- **Both apps get every change.** A feature or fix in the Android app also goes into the iOS app, with
  the same texts, and the other way round.
- **Builds and tests**
  - Backend: `cd backend && ./mvnw test` (or `./mvnw quarkus:dev` to run it on port 8080).
  - Android: `cd frontend/android && ./gradlew :app:assembleDebug`. Gradle needs JDK 21; if the default
    JDK is newer, use `JAVA_HOME=~/.jdks/jbr-21.0.11` or another JDK 21.
  - iOS only builds in Xcode on a Mac. On Linux, at least check the syntax with `swiftc -parse <file>`
    and say that it wasn't compiled.
- **Database:** Flyway migrations in `backend/src/main/resources/db/migration`. Never change a migration
  that was already committed; add a new one.
- **Secrets stay out of git:** `backend/.env`, `frontend/android/local.properties` and
  `frontend/ios/Drinkly/AppKey.plist` (the app key). Don't print their values either.
- **Server:** the backend runs at `https://plechovruck.at:8443` and is updated with `backend/deploy.sh`.
  Deploy only when asked, back up `/opt/drinkly/data` on the server first, and tell the other sessions
  (it affects everyone).
