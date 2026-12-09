import Foundation

enum BottleLink {
    case disconnected, connecting, connected
}

struct BottleState {
    var name = "Drinkly Bottle"
    var link = BottleLink.disconnected
    var batteryPercent: Int?
    var charging = false
    /// What's left in the bottle and its size, when the bottle reports them.
    var fillMl: Int?
    var capacityMl: Int?
    var lastSync: Date?
}

/// Warns once when the bottle's battery drops to 15 % and once more at 3 %.
/// Charging back above a level lets it warn about that level again.
enum BatteryWarning {
    static let levels = [15, 3]

    /// `warned` is the lowest level already warned about. Returns the level to warn about now, if any,
    /// and the new `warned`.
    static func check(percent: Int, charging: Bool, warned: Int?) -> (warn: Int?, warned: Int?) {
        // Forget the levels the battery is back above
        let warned = warned.flatMap { warned in levels.filter { $0 >= percent && $0 >= warned }.min() }
        guard !charging, let reached = levels.filter({ percent <= $0 }).min(), reached < (warned ?? .max) else {
            return (nil, warned)
        }
        return (reached, reached)
    }
}

/// One sip the bottle measured, possibly a while ago if it stored it while out of range.
struct BottleSip {
    var milliliters: Int
    var takenAt: Date
}

/// The smart bottle, reached over Bluetooth. The app forwards every sip it reports
/// to the backend, so the bottle itself only ever talks to the phone.
///
/// `BluetoothBottle` talks to a real bottle (or the Mac bottle simulator) over Bluetooth LE;
/// `SimulatedBottle` stands in where there is no Bluetooth, like the iOS Simulator.
@MainActor
protocol BottleConnection: AnyObject {
    var state: BottleState { get }
    var onStateChange: ((BottleState) -> Void)? { get set }
    /// Called for every sip the bottle measured.
    var onSip: ((BottleSip) -> Void)? { get set }

    func connect()
    func disconnect()
}

/// Demo bottle: pairs after a short delay, slowly drains its battery and sends sips on request.
@MainActor
final class SimulatedBottle: BottleConnection {
    private(set) var state = BottleState() {
        didSet { onStateChange?(state) }
    }
    var onStateChange: ((BottleState) -> Void)?
    var onSip: ((BottleSip) -> Void)?

    private var task: Task<Void, Never>?

    func connect() {
        guard task == nil else { return }
        task = Task { [weak self] in
            self?.state.link = .connecting
            try? await Task.sleep(for: .seconds(1.2))
            guard let self, !Task.isCancelled else { return }
            state.link = .connected
            state.batteryPercent = state.batteryPercent ?? 85
            state.lastSync = .now
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(10 * 60))
                if Task.isCancelled { break }
                state.batteryPercent = max((state.batteryPercent ?? 85) - 1, 5)
            }
        }
    }

    func disconnect() {
        task?.cancel()
        task = nil
        state.link = .disconnected
    }

    func simulateSip(milliliters: Int) {
        guard state.link == .connected else { return }
        state.lastSync = .now
        onSip?(BottleSip(milliliters: milliliters, takenAt: .now))
    }
}
