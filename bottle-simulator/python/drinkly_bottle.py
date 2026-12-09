"""Drinkly bottle simulator for Windows and Linux: the same as the Mac app in `../Sources`,
built on bless (Bluetooth LE peripheral) and Tkinter."""

import asyncio
import random
import time
from pathlib import Path
import tkinter as tk
from dataclasses import dataclass
from datetime import datetime
from tkinter import ttk

from bless import (
    BlessServer,
    GATTAttributePermissions,
    GATTCharacteristicProperties,
)

import bottle_protocol as protocol

CAPACITY_ML = 750
DRAIN_SECONDS = 30
AGES = [("now", 0), ("10 min ago", 600), ("1 h ago", 3600), ("3 h ago", 3 * 3600), ("yesterday", 24 * 3600)]
# Subscribing to all characteristics takes a moment; sips sent before that would be lost
SETTLE_SECONDS = 1.5


def bottle_name() -> str:
    """"Drinkly Bottle" plus a short id that stays the same on this computer, so the app can tell bottles apart."""
    file = Path.home() / ".drinkly-bottle-id"
    try:
        bottle_id = file.read_text().strip()
    except OSError:
        bottle_id = ""
    if not bottle_id:
        bottle_id = f"{random.randrange(0x10000):04X}"
        try:
            file.write_text(bottle_id)
        except OSError:
            pass
    return f"{protocol.LOCAL_NAME} {bottle_id}"


NAME = bottle_name()


@dataclass
class StoredSip:
    """A sip the bottle measured and hasn't handed to the app yet."""
    milliliters: int
    taken_at: float


class Bottle:
    """The simulated bottle: a Bluetooth LE peripheral speaking the Drinkly profile, so the app
    connects to this computer exactly like it would to the real bottle."""

    def __init__(self, changed):
        self.changed = changed
        self.bluetooth = "Starting…"
        # Out of range, the bottle stops advertising and the app loses it
        self.in_range = True
        # An app is subscribed, i.e. connected and listening
        self.connected = False
        self.battery = 85
        self.charging = False
        self.drains = False
        self.fill_ml = CAPACITY_ML
        # Sips measured while no app was listening; sent as soon as one is
        self.stored = []
        self.auto_drink = False
        self.auto_interval = 20
        self.ringing_until = 0.0
        self.log = []
        self._server = None
        self._connected_since = None
        self._next_auto_sip = 0.0
        self._ticks = 0

    # Things the bottle does

    def drink(self, ml, ago=0):
        amount = min(ml, self.fill_ml)
        if amount <= 0:
            return self.note("Bottle is empty, nothing to drink")
        if self.battery <= 0:
            return self.note("Battery is empty, the sip isn't measured")
        self.fill_ml -= amount
        self._send_fill()
        self.stored.append(StoredSip(amount, time.time() - ago))
        self.note(f"Drank {amount} ml" + (f" ({age(ago)} ago)" if ago else "") + ("" if self.connected else ", stored"))
        self._flush()

    def refill(self):
        self.fill_ml = CAPACITY_ML
        self._send_fill()
        self.note(f"Refilled to {CAPACITY_ML} ml")

    def empty(self):
        self.fill_ml = 0
        self._send_fill()
        self.note("Poured out")

    def clear_stored(self):
        self.stored.clear()
        self.note("Stored sips deleted")

    def set_battery(self, percent):
        percent = max(0, min(100, int(percent)))
        if percent == self.battery:
            return
        self.battery = percent
        self._send_battery()
        if percent == 0 and not self.charging and self.in_range:
            self.note("Battery empty: the bottle switches off")
            self.set_in_range(False)
        self.changed()

    def set_charging(self, charging):
        self.charging = charging
        self._send_battery()
        self.changed()

    def set_auto_drink(self, on):
        self.auto_drink = on
        self._next_auto_sip = time.time() + self.auto_interval

    def set_in_range(self, in_range):
        if in_range == self.in_range:
            return
        self.in_range = in_range
        asyncio.get_running_loop().create_task(self.publish() if in_range else self.withdraw())
        self.changed()

    # Bluetooth

    async def publish(self):
        if not self.in_range or self._server is not None:
            return
        server = BlessServer(name=NAME, loop=asyncio.get_running_loop())
        server.read_request_func = self._read
        server.write_request_func = self._write
        # Values are left empty: reads are answered live and notifications set them
        readable = GATTAttributePermissions.readable
        notify = GATTCharacteristicProperties.notify
        read = GATTCharacteristicProperties.read
        try:
            await server.add_new_service(protocol.SERVICE)
            await server.add_new_characteristic(protocol.SERVICE, protocol.SIP, notify, None, readable)
            await server.add_new_characteristic(protocol.SERVICE, protocol.BATTERY, read | notify, None, readable)
            await server.add_new_characteristic(protocol.SERVICE, protocol.FILL, read | notify, None, readable)
            await server.add_new_characteristic(protocol.SERVICE, protocol.COMMAND, GATTCharacteristicProperties.write,
                                                None, GATTAttributePermissions.writeable)
            await server.start()
        except Exception as error:  # no adapter, Bluetooth off, no permission …
            self.bluetooth = f"Error: {error}"
            self.note(f"Couldn't start Bluetooth: {error}")
            self.changed()
            return
        self._server = server
        self.bluetooth = "On"
        self.note(f'Advertising as "{NAME}"')
        self.changed()

    async def withdraw(self):
        server, self._server = self._server, None
        self._set_connected(False)
        if server is not None:
            await server.stop()
        self.note("Out of range: no longer advertising")
        self.changed()

    def _flush(self):
        """Hands stored sips to the app, oldest first."""
        settled = self._connected_since is not None and time.time() - self._connected_since >= SETTLE_SECONDS
        if not (self.connected and settled and self._server):
            return
        while self.stored:
            sip = self.stored.pop(0)
            self._update(protocol.SIP, protocol.encode_sip(sip.milliliters, time.time() - sip.taken_at))
            self.note(f"Sent {sip.milliliters} ml to the app")

    def _battery_value(self):
        return protocol.encode_battery(self.battery, self.charging)

    def _fill_value(self):
        return protocol.encode_fill(self.fill_ml, CAPACITY_ML)

    def _send_battery(self):
        self._update(protocol.BATTERY, self._battery_value())

    def _send_fill(self):
        self._update(protocol.FILL, self._fill_value())

    def _update(self, uuid, value):
        if self._server is None:
            return
        characteristic = self._server.get_characteristic(uuid)
        if characteristic is None:
            return
        characteristic.value = value
        self._server.update_value(protocol.SERVICE, uuid)

    def _read(self, characteristic, **kwargs):
        uuid = str(characteristic.uuid).lower()
        if uuid == protocol.BATTERY:
            return self._battery_value()
        if uuid == protocol.FILL:
            return self._fill_value()
        return characteristic.value

    def _write(self, characteristic, value, **kwargs):
        if str(characteristic.uuid).lower() != protocol.COMMAND or not value:
            return
        if value[0] == protocol.RING:
            self.note("The app is looking for the bottle")
            self.ringing_until = time.time() + 3
        else:
            self.note(f"Unknown command 0x{value[0]:02x}")
        self.changed()

    def _set_connected(self, connected):
        if connected == self.connected:
            return
        self.connected = connected
        self._connected_since = time.time() if connected else None
        self.note("App connected" if connected else "App disconnected")

    # Time

    async def tick(self):
        self._ticks += 1
        if self._server is not None:
            try:
                self._set_connected(await self._server.is_connected())
            except Exception:
                pass
        self._flush()
        if self.charging and self.battery < 100 and self._ticks % 2 == 0:
            self.set_battery(self.battery + 1)
        elif self.drains and not self.charging and self.battery > 0 and self._ticks % DRAIN_SECONDS == 0:
            self.set_battery(self.battery - 1)
        if self.auto_drink and time.time() >= self._next_auto_sip:
            self._next_auto_sip = time.time() + self.auto_interval
            self.drink(random.randint(3, 25) * 10)
        self.changed()

    def note(self, text):
        self.log.insert(0, (datetime.now().strftime("%H:%M:%S"), text))
        del self.log[200:]
        self.changed()


def age(seconds):
    seconds = int(seconds)
    if seconds >= 3600:
        return f"{seconds // 3600} h" + (f" {seconds % 3600 // 60} min" if seconds % 3600 else "")
    if seconds >= 60:
        return f"{seconds // 60} min"
    return f"{seconds} s"


class App:
    """The window: the bottle and its status on the left, everything it can do on the right."""

    def __init__(self, root):
        self.root = root
        self.bottle = Bottle(self.request_refresh)
        self._refresh_pending = False
        self._ringing = False
        root.title(NAME)
        root.geometry("940x760")
        root.minsize(860, 680)

        left = ttk.Frame(root, padding=16, width=290)
        left.pack(side="left", fill="y")
        left.pack_propagate(False)
        ttk.Separator(root, orient="vertical").pack(side="left", fill="y")
        right = ttk.Frame(root, padding=16)
        right.pack(side="left", fill="both", expand=True)

        self._build_status(left)
        self._build_controls(right)
        self.refresh()

    # Left side

    def _build_status(self, parent):
        self.canvas = tk.Canvas(parent, width=130, height=240, highlightthickness=0)
        self.canvas.pack(pady=(4, 12))

        self.status = {}
        grid = ttk.Frame(parent)
        grid.pack(fill="x")
        for row, label in enumerate(["Bluetooth", "Range", "App", "Battery", "Stored"]):
            dot = tk.Label(grid, text="●")
            dot.grid(row=row, column=0, sticky="w")
            ttk.Label(grid, text=label, foreground="gray").grid(row=row, column=1, sticky="w", padx=(6, 12))
            value = ttk.Label(grid, wraplength=170)
            value.grid(row=row, column=2, sticky="w")
            self.status[label] = (dot, value)

        ttk.Label(parent, text="Log", font=("TkDefaultFont", 12, "bold")).pack(anchor="w", pady=(16, 4))
        self.log = tk.Listbox(parent, activestyle="none", borderwidth=0, highlightthickness=0)
        self.log.pack(fill="both", expand=True)

    def _draw_bottle(self):
        c = self.canvas
        c.delete("all")
        ringing = time.time() < self.bottle.ringing_until
        if ringing:
            c.create_oval(5, 30, 125, 240, fill="#fff3b0", outline="")
        c.create_rectangle(43, 6, 87, 28, fill="#1c3366", outline="")
        c.create_rectangle(25, 34, 105, 230, fill="#e6e9ef", outline="#9aa3b2", width=2)
        height = 194 * self.bottle.fill_ml / CAPACITY_ML
        if height > 0:
            c.create_rectangle(27, 229 - height, 104, 229, fill="#3d8bfd", outline="")

    # Right side

    def _section(self, parent, title):
        frame = ttk.LabelFrame(parent, text=title, padding=10)
        frame.pack(fill="x", pady=(0, 10))
        return frame

    def _build_controls(self, parent):
        b = self.bottle

        section = self._section(parent, "Connection")
        self.in_range = tk.BooleanVar(value=True)
        ttk.Checkbutton(section, text="Bottle in range", variable=self.in_range,
                        command=lambda: b.set_in_range(self.in_range.get())).pack(anchor="w")
        ttk.Label(section, foreground="gray", wraplength=560,
                  text="Out of range, the bottle stops advertising and the app loses it. Sips you drink "
                       "meanwhile are stored and sent once the app is back.").pack(anchor="w", pady=(4, 0))

        section = self._section(parent, "Drink")
        row = ttk.Frame(section)
        row.pack(anchor="w")
        for ml in (50, 100, 250, 500):
            ttk.Button(row, text=f"{ml} ml", command=lambda ml=ml: b.drink(ml)).pack(side="left", padx=(0, 6))
        row = ttk.Frame(section)
        row.pack(anchor="w", pady=(8, 0))
        self.custom_ml = tk.IntVar(value=200)
        ttk.Spinbox(row, from_=10, to=750, increment=10, width=6, textvariable=self.custom_ml).pack(side="left")
        ttk.Label(row, text="ml").pack(side="left", padx=(4, 12))
        self.ago = tk.StringVar(value=AGES[0][0])
        ttk.Combobox(row, textvariable=self.ago, values=[a[0] for a in AGES], state="readonly", width=12).pack(side="left")
        ttk.Button(row, text="Drink", command=self._drink_custom).pack(side="left", padx=(12, 0))
        row = ttk.Frame(section)
        row.pack(anchor="w", pady=(8, 0))
        self.auto_drink = tk.BooleanVar(value=False)
        ttk.Checkbutton(row, text="Drink by itself", variable=self.auto_drink,
                        command=lambda: b.set_auto_drink(self.auto_drink.get())).pack(side="left")
        self.auto_label = ttk.Label(row)
        self.auto_label.pack(side="left", padx=(16, 6))
        self.auto_interval = tk.IntVar(value=b.auto_interval)
        ttk.Scale(row, from_=5, to=120, length=200, variable=self.auto_interval,
                  command=self._interval_changed).pack(side="left")

        section = self._section(parent, "Fill level")
        row = ttk.Frame(section)
        row.pack(anchor="w")
        self.fill_bar = ttk.Progressbar(row, maximum=CAPACITY_ML, length=220)
        self.fill_bar.pack(side="left")
        self.fill_label = ttk.Label(row)
        self.fill_label.pack(side="left", padx=(10, 0))
        row = ttk.Frame(section)
        row.pack(anchor="w", pady=(8, 0))
        ttk.Button(row, text="Refill", command=b.refill).pack(side="left", padx=(0, 6))
        ttk.Button(row, text="Pour out", command=b.empty).pack(side="left")

        section = self._section(parent, "Battery")
        row = ttk.Frame(section)
        row.pack(anchor="w")
        self.battery_label = ttk.Label(row, width=6)
        self.battery_label.pack(side="left")
        self.battery = tk.IntVar(value=b.battery)
        ttk.Scale(row, from_=0, to=100, length=300, variable=self.battery,
                  command=lambda value: b.set_battery(round(float(value)))).pack(side="left")
        row = ttk.Frame(section)
        row.pack(anchor="w", pady=(8, 0))
        for text, percent in (("Full", 100), ("Low (15 %)", 15), ("Almost empty (3 %)", 3)):
            ttk.Button(row, text=text, command=lambda p=percent: b.set_battery(p)).pack(side="left", padx=(0, 6))
        self.charging = tk.BooleanVar(value=False)
        ttk.Checkbutton(section, text="Charging", variable=self.charging,
                        command=lambda: b.set_charging(self.charging.get())).pack(anchor="w", pady=(8, 0))
        self.drains = tk.BooleanVar(value=False)
        ttk.Checkbutton(section, text=f"Drain 1 % every {DRAIN_SECONDS} s", variable=self.drains,
                        command=lambda: setattr(b, "drains", self.drains.get())).pack(anchor="w")

        section = self._section(parent, "Stored on the bottle")
        self.stored = ttk.Label(section, justify="left")
        self.stored.pack(anchor="w")
        self.clear_button = ttk.Button(section, text="Delete stored sips", command=b.clear_stored)

    def _drink_custom(self):
        try:
            ml = int(self.custom_ml.get())
        except (tk.TclError, ValueError):
            return
        self.bottle.drink(ml, dict(AGES)[self.ago.get()])

    def _interval_changed(self, value):
        self.bottle.auto_interval = max(5, round(float(value) / 5) * 5)
        self.refresh()

    # Showing the state

    def request_refresh(self):
        if not self._refresh_pending:
            self._refresh_pending = True
            self.root.after_idle(self.refresh)

    def refresh(self):
        self._refresh_pending = False
        b = self.bottle
        self._set_status("Bluetooth", b.bluetooth, "green" if b.bluetooth == "On" else "red")
        self._set_status("Range", "Advertising" if b.in_range else "Out of range", "green" if b.in_range else "gray")
        self._set_status("App", "Connected" if b.connected else "Not connected", "green" if b.connected else "orange")
        self._set_status("Battery", f"{b.battery} %" + (" ⚡" if b.charging else ""), "red" if b.battery <= 15 else "green")
        self._set_status("Stored", f"{len(b.stored)} sips", "orange" if b.stored else "gray")

        self.in_range.set(b.in_range)
        self.battery.set(b.battery)
        self.battery_label.config(text=f"{b.battery} %")
        self.auto_label.config(text=f"every {b.auto_interval} s, 30–250 ml")
        self.fill_bar.config(value=b.fill_ml)
        self.fill_label.config(text=f"{b.fill_ml} / {CAPACITY_ML} ml")

        if b.stored:
            lines = [f"{s.milliliters} ml  ·  {datetime.fromtimestamp(s.taken_at):%a %H:%M}" for s in b.stored]
            self.stored.config(text="\n".join(lines), foreground="")
            self.clear_button.pack(anchor="w", pady=(8, 0))
        else:
            self.stored.config(text="Nothing waiting: every sip reached the app.", foreground="gray")
            self.clear_button.pack_forget()

        self.log.delete(0, "end")
        for when, text in b.log:
            self.log.insert("end", f"{when}  {text}")

        ringing = time.time() < b.ringing_until
        if ringing and not self._ringing:
            self.root.bell()
        self._ringing = ringing
        self._draw_bottle()

    def _set_status(self, label, text, color):
        dot, value = self.status[label]
        dot.config(fg=color)
        value.config(text=text)


async def main():
    root = tk.Tk()
    app = App(root)
    closed = asyncio.Event()
    root.protocol("WM_DELETE_WINDOW", closed.set)
    # Starting Bluetooth can take a while; the window works meanwhile
    asyncio.create_task(app.bottle.publish())

    async def every_second():
        while not closed.is_set():
            await asyncio.sleep(1)
            await app.bottle.tick()

    ticker = asyncio.create_task(every_second())
    # Tk and bless share one thread: Tk handles its events between the Bluetooth work
    while not closed.is_set():
        root.update()
        await asyncio.sleep(1 / 60)
    ticker.cancel()
    if app.bottle._server is not None:
        await app.bottle.withdraw()
    root.destroy()


if __name__ == "__main__":
    asyncio.run(main())
