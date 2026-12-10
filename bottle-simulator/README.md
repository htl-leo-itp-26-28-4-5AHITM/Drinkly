# Drinkly bottle simulator

A Mac app that pretends to be the Drinkly bottle over Bluetooth LE, so the iOS and Android apps
can be tested on a real phone without the bottle hardware.

## Mac

```bash
./build.sh
open "Drinkly Bottle.app"
```

macOS asks once whether the app may use Bluetooth. Then start the Drinkly app on the phone, allow
Bluetooth and tap the bottle pill on Today (or Profile → Bottle → Connect). Set Profile → Server
to `http://<the Mac's LAN IP>:8080` so the sips reach the backend. The iOS Simulator and Android
emulators keep using the built-in demo bottle.

## Windows and Linux

`python/` has the same simulator in Python (bless for Bluetooth, Tkinter for the window). It needs
Python 3.10 or newer and a Bluetooth adapter that can act as a Bluetooth LE peripheral.

- **Windows 10/11:** install Python from python.org (includes Tkinter), then double-click
  `python/start-windows.bat`.
- **Linux:** needs BlueZ and Tkinter, e.g. `sudo apt install bluez python3-tk python3-venv`,
  then run `python/start-linux.sh`. If Bluetooth is blocked, `rfkill unblock bluetooth` and
  `sudo systemctl start bluetooth` help.

The first start installs bless into `python/.venv`. It also runs on a Mac with a Python that
includes Tkinter.

## What it can simulate

- **Drinking:** 50 / 100 / 250 / 500 ml, any amount, a sip taken earlier (10 min … yesterday),
  or drinking by itself every few seconds
- **Range:** take the bottle out of range; sips drunk meanwhile are stored on the bottle and
  delivered with their original time when the app is back
- **Fill level:** the bottle holds 750 ml, refill or pour it out; an empty bottle measures nothing
- **Battery:** any level, charging, draining over time; at 0 % the bottle switches off
- **Find my bottle:** the app's button makes the bottle glow and play a sound

## Bluetooth profile

Defined in `Sources/BottleProtocol.swift` (the same file as in the iOS app; Android has it as
`bottle/BottleProtocol.kt`). All numbers are
little endian.

| Characteristic | UUID | Access | Value |
| --- | --- | --- | --- |
| Service | `6E1D0000-B5A3-4F39-9C1E-D2A1F0E7C8B4` | | advertised with the name "Drinkly Bottle" and a short id of the bottle, e.g. "Drinkly Bottle 4F2A" |
| Sip | `6E1D0001-…` | notify | uint16 ml, uint32 seconds since the sip |
| Battery | `6E1D0002-…` | read, notify | uint8 percent, uint8 flags (bit 0 = charging) |
| Fill level | `6E1D0003-…` | read, notify | uint16 ml in the bottle, uint16 capacity in ml |
| Command | `6E1D0004-…` | write | `0x01` = ring (find my bottle) |

The real bottle's firmware only needs to provide the same service for the app to work with it.
The id in the name tells bottles apart when several are in range: the app lists them and remembers
the one the user chose. Each simulator picks a random id once and keeps it (on the Mac in its
settings, on Windows and Linux in `~/.drinkly-bottle-id`), so two simulators show up as two bottles.
