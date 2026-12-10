# Drinkly

Drinkly is a smart water bottle with an app that tracks how much you drink. The bottle measures every
sip and sends it over Bluetooth to the phone; the app forwards it to the backend, shows today's intake,
the hydration status, streaks and statistics, and reminds you to drink.

An ITP project at HTL Leonding.

```
 ┌──────────────┐  Bluetooth LE  ┌──────────────────┐   HTTPS + app key   ┌──────────────────┐
 │ Drinkly      │ ─────────────▶ │ App              │ ──────────────────▶ │ Backend          │
 │ bottle       │  sips, battery,│ iOS (SwiftUI)    │  REST, live updates │ Quarkus + H2     │
 │ (or the      │  fill level    │ Android (Compose)│ ◀────────────────── │ accounts, drinks,│
 │  simulator)  │ ◀───────────── │                  │   (server-sent      │ bottle names     │
 └──────────────┘  "find bottle" └──────────────────┘    events)          └──────────────────┘
```

The bottle only ever talks to the phone, which keeps its traffic and battery use low.

## Features

- **Accounts:** sign up with email and password, sign in with Google, Discord or Facebook, or continue
  as a guest. Edit Profile changes name, email and password and deletes the account.
- **Today:** today's intake as a big number with water that fills the screen, the hydration status as a
  color, the streak, the bottle's connection and battery, and the backend's live status. Pull down to
  refresh the drinks and the bottle.
- **Activity:** 7/30-day chart, average, best day, goal days, longest streak and the recent drinks.
- **Reminders:** reminder plans (every 3 h / 2 h / 1 h), active hours, "only when I'm behind".
- **Bottle:** connects by itself to the bottle you chose, lists the other bottles in range, shows the
  fill level and the battery (orange below 20 %, red below 10 %), and reconnects by itself when the
  bottle comes back in range or Bluetooth is turned back on. Bottles can be renamed; the names are kept
  with the account. Sips stored on the bottle while it was out of range arrive with their real time.
- **Live updates:** a drink added on one phone shows up on the others right away.

## Repository

| Folder | Content |
| --- | --- |
| [`backend/`](backend/README.md) | Quarkus backend: REST API, single sign-on, Flyway migrations, tests |
| [`frontend/`](frontend/README.md) | Native apps: `android/` (Kotlin, Jetpack Compose) and `ios/` (Swift, SwiftUI) |
| [`bottle-simulator/`](bottle-simulator/README.md) | Pretends to be the bottle over Bluetooth LE (Mac app, or Python for Windows and Linux), and describes the bottle's Bluetooth profile |
| `documents/` | Corporate design manual, SSO setup guide (German) |
| `claude/` | The original app specification and main page design |

## Getting started

You need JDK 21, Android Studio (Android) and Xcode 16 or newer (iOS).

**1. Backend**

```bash
cd backend
./mvnw quarkus:dev
```

It runs on `http://localhost:8080` with an H2 database in `backend/data/`. Flyway creates and updates
the schema on start. Run the tests with `./mvnw test`.

**2. Apps**

- **Android:** open `frontend/android` in Android Studio and run it, or `./gradlew installDebug`.
- **iOS:** open `frontend/ios/Drinkly.xcodeproj`, pick your team under Signing & Capabilities, and run it.

The emulator and the iOS Simulator reach the local backend by default (`http://10.0.2.2:8080` and
`http://localhost:8080`). On a real phone, set the backend address under Developer Settings (below the
sign-in card or in Profile), e.g. `http://<your computer's LAN IP>:8080`.

**3. Bottle**

Without bottle hardware, start the [bottle simulator](bottle-simulator/README.md) on a computer next
to the phone. The emulator and the iOS Simulator can't use Bluetooth and offer two demo bottles instead.

## Configuration

The backend is configured in `backend/src/main/resources/application.properties`; every setting can be
overridden with an environment variable (e.g. `drinkly.public-url` → `DRINKLY_PUBLIC_URL`). In dev mode
Quarkus also reads `backend/.env`, which is not in git.

| Setting | Purpose |
| --- | --- |
| `DRINKLY_PUBLIC_URL` | The backend's address as the SSO providers reach it; callbacks go to `<public-url>/auth/sso/<provider>/callback` |
| `DRINKLY_SSO_GOOGLE_CLIENT_ID` / `_SECRET` | Google sign-in (off while empty) |
| `DRINKLY_SSO_DISCORD_CLIENT_ID` / `_SECRET` | Discord sign-in (off while empty) |
| `DRINKLY_SSO_FACEBOOK_CLIENT_ID` / `_SECRET` | Facebook sign-in (off while empty) |
| `DRINKLY_APP_KEY` | When set, only requests with this key in the `X-App-Key` header get through; everything else gets a 404. Leave it empty for development |

How to register the apps at Google, Discord and Facebook is described in the
[backend README](backend/README.md#sign-in-with-google-discord-or-facebook) and in
`documents/Drinkly-SSO-Einrichtung.pdf`.

### App key

The server only answers the apps. They send the key from files that are not in git, so ask a team
member for the key:

- **Android:** `frontend/android/local.properties`
  ```properties
  drinkly.appKey=<key>
  ```
- **iOS:** `frontend/ios/Drinkly/AppKey.plist`
  ```xml
  <?xml version="1.0" encoding="UTF-8"?>
  <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
  <plist version="1.0">
  <dict>
  	<key>AppKey</key>
  	<string>KEY</string>
  </dict>
  </plist>
  ```

Without the file the apps send no key, which is fine for a local backend.

## Deployment

The backend runs at **`https://plechovruck.at:8443`**. Deploy the current code with:

```bash
backend/deploy.sh
```

It builds the backend, uploads it and restarts the service; Flyway migrates the database on start. The
server doesn't update by itself, so deploy after every backend change. On the server:

- the backend runs as the systemd service `drinkly` on `127.0.0.1:8090`; nginx serves it with TLS on
  port 8443 (the live updates under `/drinks/events` without buffering)
- the settings and secrets are in `/etc/drinkly/drinkly.env` (`systemctl restart drinkly` after changes)
- the database is in `/opt/drinkly/data`

## Tech stack

| Part | Technology |
| --- | --- |
| Backend | Java 21, Quarkus, Hibernate ORM with Panache, Flyway, H2 |
| Android | Kotlin, Jetpack Compose, Material 3, min. Android 8.0 (API 26) |
| iOS | Swift, SwiftUI, Core Bluetooth, min. iOS 17 |
| Bottle | Bluetooth LE (GATT), see [the profile](bottle-simulator/README.md#bluetooth-profile) |
| Server | Ubuntu, nginx, Let's Encrypt, systemd |
