# Drinkly apps

Native apps for the Drinkly bottle:

- `android/`: Kotlin + Jetpack Compose (min. Android 8.0, API 26)
- `ios/`: Swift + SwiftUI (min. iOS 17)
- `index(2).html`: the web view

Signed out, both apps show a card to sign up with email or continue with Google, Discord or Facebook,
with "Already have an account?" leading to the login form. A new account is then asked
"How should we call you?". After that, and after every login, "Connect your bottle" shows the first
bottle found in large with "Connect", "Select another bottle" (all bottles in range) and "Continue
without bottle"; a bottle the phone already knows connects by itself and is just confirmed there.

Both apps have the same four tabs (icons only in the tab bar):

| Tab | Content |
| --- | --- |
| Today | Today's intake, hydration status (shown by color), streak, bottle connection and battery |
| Activity | 7/30-day chart, average, best day, goal days, longest streak, recent drinks |
| Reminders | Reminder plans (off / every 3 h / 2 h / 1 h), active hours, "only when I'm behind" |
| Profile | Edit Profile (name, email, password), daily goal (with a weight-based suggestion), the bottle (connection, battery, fill level, find my bottle, bottles in range to choose yours from), appearance, developer settings (backend address), log out |

The hydration status compares today's intake with the share of the goal that should be done by now,
spread evenly over the active hours: blue = on track, amber = slightly behind, orange = behind, green = goal reached.

## Backend

The apps use the Quarkus backend in `../backend`: accounts (`/auth/...`, `/me`) and the signed-in
user's drinks (`/drinks` and the `/drinks/events` stream for live updates), see
[`../backend/README.md`](../backend/README.md). Start it with `./mvnw quarkus:dev`.

Default backend address (can be changed under Developer Settings, both below the sign-in card and in
the Profile tab):

- Android emulator: `http://10.0.2.2:8080`
- iOS simulator: `http://localhost:8080`
- Real phone: `http://<your computer's LAN IP>:8080`

## Bottle

The app receives the bottle's data over Bluetooth and forwards every sip to the backend.
The Bluetooth (GATT) profile is described in [`../bottle-simulator`](../bottle-simulator/README.md).

When several bottles are in range, Profile lists them and the app remembers the one you
choose; it then only connects to that one. The first time, a single bottle in range is taken
automatically. The pencil next to the bottle's name renames it; the name is kept with the account in
the backend (`/bottles`), so it shows on every phone. The bottle keeps advertising its own name, which
is still shown underneath.

Both apps use `BluetoothBottle` on a real phone. Without bottle hardware, run the Mac bottle
simulator in `../bottle-simulator`. The iOS Simulator and Android emulators can't reach a bottle
and use `SimulatedBottle` instead, which offers two demo bottles to choose from (Profile →
Bottle → "Simulate a 250 ml sip").

## Run

**Android:** open `android/` in Android Studio, or run `./gradlew installDebug`.

**iOS:** open `ios/Drinkly.xcodeproj` in Xcode 16 or newer, pick your team under
Signing & Capabilities, and run it.
