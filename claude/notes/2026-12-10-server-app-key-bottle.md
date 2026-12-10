# Backend on the server, app key, bottle connection, battery colors

- Date: 2026-12-10
- Branch: feat-user-login-system
- Status: waiting for the team

## What changed
- The backend runs at `https://plechovruck.at:8443`, deployed with `backend/deploy.sh`.
- With an app key set (on the server), only the apps get through: they send `X-App-Key`, everything else
  gets a 404. The SSO browser pages (`/auth/sso/<provider>/start` and `/callback`) stay open.
- Bottle: a lost connection shows "Out of range" or "Bluetooth off" (red dot), and the app reconnects by
  itself when the bottle is back or Bluetooth is turned on again. Profile only scans by itself while no
  bottle is connected, otherwise "Search for bottles" scans for 10 s.
- Pull down on Today reloads the drinks and the bottle (fill level and battery, or looks for it again).
- The backend status cloud is checked while live, crossed out otherwise.
- Battery: orange below 20 %, red below 10 % (pill on Today, bottle card in Profile).

## Where
- `backend/src/main/java/at/htl/AppKeyFilter.java`, `drinkly.app-key` in `SsoConfig`
- Android: `bottle/BluetoothBottle.kt`, `bottle/BottleConnection.kt`, `ui/screens/TodayScreen.kt`,
  `ui/screens/BottleCards.kt`, `ui/theme/Theme.kt`
- iOS: `Services/BluetoothBottle.swift`, `Services/Bottle.swift`, `Views/TodayView.swift`,
  `Views/BottleCards.swift`, `Views/Theme.swift`

## Good to know
- Server: systemd service `drinkly` on `127.0.0.1:8090`, nginx on port 8443 with the `plechovruck.at`
  certificate, settings and secrets in `/etc/drinkly/drinkly.env`, database in `/opt/drinkly/data`,
  backups in `/root/drinkly-data-backup-*`.
- nginx serves `/drinks/events` without buffering and with a 24 h timeout. Without that, the apps never
  see the live stream and the cloud stays crossed out.
- Quarkus needs `QUARKUS_HTTP_HOST_VALIDATION_REQUIRE_LOCALHOST=false` behind nginx (set in the service),
  otherwise every request gets a 400.
- The app key lives in `frontend/android/local.properties` (`drinkly.appKey`) and
  `frontend/ios/Drinkly/AppKey.plist`, not in git. Without it the apps send no key (fine locally).
- SSO callback addresses to register: `https://plechovruck.at:8443/auth/sso/<google|discord|facebook>/callback`.
  Google is set up; Discord and Facebook settings on the server are still empty.
- The iOS changes were only syntax-checked on Linux, not compiled.
