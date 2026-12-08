import CoreBluetooth
import Foundation

/// The Drinkly bottle's Bluetooth LE (GATT) profile. All numbers are little endian.
///
/// The same file is in the iOS app (`frontend/ios/Drinkly/Services/`) and in the Mac bottle
/// simulator (`bottle-simulator/Sources/`); keep both copies identical.
enum BottleProtocol {
    static let localName = "Drinkly Bottle"

    static let service = CBUUID(string: "6E1D0000-B5A3-4F39-9C1E-D2A1F0E7C8B4")
    /// notify: uint16 ml, uint32 seconds since the sip. The age instead of a time lets the
    /// bottle work without a clock and still deliver sips it stored while out of range.
    static let sip = CBUUID(string: "6E1D0001-B5A3-4F39-9C1E-D2A1F0E7C8B4")
    /// read + notify: uint8 percent, uint8 flags (bit 0 = charging).
    static let battery = CBUUID(string: "6E1D0002-B5A3-4F39-9C1E-D2A1F0E7C8B4")
    /// read + notify: uint16 ml in the bottle, uint16 capacity in ml.
    static let fill = CBUUID(string: "6E1D0003-B5A3-4F39-9C1E-D2A1F0E7C8B4")
    /// write: one command byte.
    static let command = CBUUID(string: "6E1D0004-B5A3-4F39-9C1E-D2A1F0E7C8B4")

    /// Command: the bottle lights up and beeps so it can be found.
    static let ring: UInt8 = 0x01

    struct Sip: Equatable {
        var milliliters: Int
        var secondsAgo: Int
    }

    struct Battery: Equatable {
        var percent: Int
        var charging: Bool
    }

    struct Fill: Equatable {
        var milliliters: Int
        var capacity: Int
    }

    static func encode(_ sip: Sip) -> Data {
        Data(bytes(UInt16(clamping: sip.milliliters)) + bytes(UInt32(clamping: sip.secondsAgo)))
    }

    static func encode(_ battery: Battery) -> Data {
        Data([UInt8(clamping: battery.percent), battery.charging ? 1 : 0])
    }

    static func encode(_ fill: Fill) -> Data {
        Data(bytes(UInt16(clamping: fill.milliliters)) + bytes(UInt16(clamping: fill.capacity)))
    }

    static func sip(from data: Data) -> Sip? {
        guard data.count >= 6 else { return nil }
        return Sip(milliliters: Int(read(UInt16.self, data, at: 0)), secondsAgo: Int(read(UInt32.self, data, at: 2)))
    }

    static func battery(from data: Data) -> Battery? {
        guard data.count >= 1 else { return nil }
        let bytes = [UInt8](data)
        return Battery(percent: Int(bytes[0]), charging: bytes.count > 1 && bytes[1] & 1 == 1)
    }

    static func fill(from data: Data) -> Fill? {
        guard data.count >= 4 else { return nil }
        return Fill(milliliters: Int(read(UInt16.self, data, at: 0)), capacity: Int(read(UInt16.self, data, at: 2)))
    }

    private static func bytes<T: FixedWidthInteger>(_ value: T) -> [UInt8] {
        withUnsafeBytes(of: value.littleEndian, Array.init)
    }

    private static func read<T: FixedWidthInteger>(_ type: T.Type, _ data: Data, at offset: Int) -> T {
        let start = data.startIndex + offset
        return data[start..<start + MemoryLayout<T>.size]
            .reduce(into: (value: T.zero, shift: 0)) { result, byte in
                result.value |= T(byte) << result.shift
                result.shift += 8
            }
            .value
    }
}
