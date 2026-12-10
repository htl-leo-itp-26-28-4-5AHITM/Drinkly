import Foundation

/// How full the bottle's battery is: below 20 % it's low (orange), below 10 % almost empty (red).
enum BatteryLevel {
    case ok, low, almostEmpty
}

enum BottleLink {
    case disconnected, connecting, connected
    /// Wanted, but out of reach: out of range, or Bluetooth is off (`BottleState.bluetoothOff`). Reconnects by itself.
    case lost
}

struct BottleState {
    /// The name the bottle advertises, e.g. "Drinkly Bottle 4F2A".
    var name = "Drinkly Bottle"
    /// The name the user gave it in the app, see `BottleNicknames`.
    var nickname: String?
    /// Which bottle is connected (or being connected), see `NearbyBottle.id`.
    var id: String?
    var link = BottleLink.disconnected
    var batteryPercent: Int?
    var charging = false
    /// What's left in the bottle and its size, when the bottle reports them.
    var fillMl: Int?
    var capacityMl: Int?
    var lastSync: Date?
    /// Drinkly bottles in range, closest first.
    var nearby: [NearbyBottle] = []
    /// Several bottles are in range and none was chosen yet, so the app can't tell which one is yours.
    var needsChoice = false
    /// Whether the phone is looking for bottles right now (not when Bluetooth is off).
    var searching = false
    /// Bluetooth is off or not allowed, so no bottle can be found or connected until it's back.
    var bluetoothOff = false

    var displayName: String { nickname ?? name }

    /// Unknown counts as OK, so nothing warns before the bottle reported its battery.
    var batteryLevel: BatteryLevel {
        guard let batteryPercent else { return .ok }
        if batteryPercent < 10 { return .almostEmpty }
        if batteryPercent < 20 { return .low }
        return .ok
    }
}

/// A Drinkly bottle seen while scanning. Bottles advertise "Drinkly Bottle" plus a short id of their own.
struct NearbyBottle: Identifiable, Equatable {
    /// The phone's id for the bottle (stays the same on this phone).
    let id: String
    var name: String
    var nickname: String?
    /// Signal strength in dBm; closer to 0 is closer.
    var rssi: Int
    var lastSeen: Date

    var signal: String {
        switch rssi {
        case -60...: "Right here"
        case -75...: "Nearby"
        default: "Further away"
        }
    }

    /// 0 for the closest bottles; the list sorts by this, so it doesn't jump with every small change of signal.
    var distance: Int {
        switch rssi {
        case -60...: 0
        case -75...: 1
        default: 2
        }
    }

    /// What the list shows; the list only changes when this does, not with every advertisement.
    var shown: String { "\(id)|\(name)|\(nickname ?? "")|\(distance)" }

    var displayName: String { nickname ?? name }
}

/// Names the user gave their bottles. They are only kept in this app; the bottle keeps advertising its own name.
enum BottleNicknames {
    static let maxLength = 30
    private static let defaultsKey = "bottleNicknames"

    static func load() -> [String: String] {
        UserDefaults.standard.dictionary(forKey: defaultsKey) as? [String: String] ?? [:]
    }

    static func save(_ names: [String: String]) {
        UserDefaults.standard.set(names, forKey: defaultsKey)
    }

    /// A name with the bottle's own id identifies it best (the phone's id may change); otherwise the phone's id.
    static func key(id: String, name: String) -> String {
        name != BottleProtocol.localName ? name : id
    }
}

/// The bottle the user picked. The app only connects to it, so a friend's bottle next to it is left alone.
struct ChosenBottle: Codable, Equatable {
    let id: String
    let name: String

    private static let key = "chosenBottle"

    static func load() -> ChosenBottle? {
        UserDefaults.standard.data(forKey: key).flatMap { try? JSONDecoder().decode(ChosenBottle.self, from: $0) }
    }

    func save() {
        UserDefaults.standard.set(try? JSONEncoder().encode(self), forKey: Self.key)
    }

    /// The id may differ after the bottle restarted; a name with the bottle's own id still identifies it.
    func matches(id: String, name: String) -> Bool {
        id == self.id || (name == self.name && name != BottleProtocol.localName)
    }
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

    /// While true, keeps looking for bottles even when one is connected, to list the others (Profile).
    var discovering: Bool { get set }
    /// Whether the only bottle in range is connected by itself the first time. Off while the user picks one
    /// during onboarding.
    var autoChoose: Bool { get set }

    func connect()
    func disconnect()
    /// Connects to `bottle` from `state.nearby` and remembers it as yours.
    func choose(_ bottle: NearbyBottle)
    /// Pulled to refresh: reads the fill level and battery again, or looks for the bottle afresh while it's away.
    func refresh()
}

/// Demo bottles: two of them are "in range", so choosing one can be tried out. The chosen one pairs after a
/// short delay, slowly drains its battery and sends sips on request.
@MainActor
final class SimulatedBottle: BottleConnection {
    private(set) var state = BottleState() {
        didSet { onStateChange?(state) }
    }
    var onStateChange: ((BottleState) -> Void)?
    var onSip: ((BottleSip) -> Void)?
    var autoChoose = true
    var discovering = false {
        didSet {
            guard discovering != oldValue else { return }
            searchTask?.cancel()
            state.searching = discovering
            guard discovering else { return }
            // Start over and let the demo bottles show up one after the other, like a real search
            state.nearby = []
            searchTask = Task { [weak self] in
                for bottle in Self.demoBottles {
                    try? await Task.sleep(for: .seconds(1.2))
                    guard let self, !Task.isCancelled else { return }
                    state.nearby.append(bottle)
                }
            }
        }
    }

    private var task: Task<Void, Never>?
    private var searchTask: Task<Void, Never>?
    private var chosen = ChosenBottle.load()
    private static let demoBottles = [
        NearbyBottle(id: "demo-1A2B", name: "Drinkly Bottle 1A2B", rssi: -52, lastSeen: .now),
        NearbyBottle(id: "demo-7C3D", name: "Drinkly Bottle 7C3D", rssi: -79, lastSeen: .now),
    ]

    func connect() {
        guard task == nil else { return }
        task = Task { [weak self] in
            self?.state.link = .connecting
            try? await Task.sleep(for: .seconds(1.2))
            guard let self, !Task.isCancelled else { return }
            state.nearby = Self.demoBottles
            guard let chosen, let bottle = Self.demoBottles.first(where: { chosen.matches(id: $0.id, name: $0.name) }) else {
                state.needsChoice = true
                task = nil
                return
            }
            state.needsChoice = false
            state.id = bottle.id
            state.name = bottle.name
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

    func choose(_ bottle: NearbyBottle) {
        let choice = ChosenBottle(id: bottle.id, name: bottle.name)
        choice.save()
        chosen = choice
        disconnect()
        state.batteryPercent = nil
        connect()
    }

    // The demo bottles never go out of range, so there is nothing to look for again
    func refresh() {}

    func simulateSip(milliliters: Int) {
        guard state.link == .connected else { return }
        state.lastSync = .now
        onSip?(BottleSip(milliliters: milliliters, takenAt: .now))
    }
}
