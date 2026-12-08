"""The Drinkly bottle's Bluetooth LE (GATT) profile, the same as `Sources/BottleProtocol.swift`.
All numbers are little endian."""

import struct

LOCAL_NAME = "Drinkly Bottle"

SERVICE = "6e1d0000-b5a3-4f39-9c1e-d2a1f0e7c8b4"
# notify: uint16 ml, uint32 seconds since the sip
SIP = "6e1d0001-b5a3-4f39-9c1e-d2a1f0e7c8b4"
# read + notify: uint8 percent, uint8 flags (bit 0 = charging)
BATTERY = "6e1d0002-b5a3-4f39-9c1e-d2a1f0e7c8b4"
# read + notify: uint16 ml in the bottle, uint16 capacity in ml
FILL = "6e1d0003-b5a3-4f39-9c1e-d2a1f0e7c8b4"
# write: one command byte
COMMAND = "6e1d0004-b5a3-4f39-9c1e-d2a1f0e7c8b4"

# Command: the bottle lights up and beeps so it can be found
RING = 0x01


def _clamp(value, high):
    return max(0, min(int(value), high))


def encode_sip(milliliters, seconds_ago):
    return bytearray(struct.pack("<HI", _clamp(milliliters, 0xFFFF), _clamp(seconds_ago, 0xFFFFFFFF)))


def encode_battery(percent, charging):
    return bytearray([_clamp(percent, 0xFF), 1 if charging else 0])


def encode_fill(milliliters, capacity):
    return bytearray(struct.pack("<HH", _clamp(milliliters, 0xFFFF), _clamp(capacity, 0xFFFF)))
