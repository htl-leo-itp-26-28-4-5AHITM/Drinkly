import AppKit
import CoreBluetooth

struct LogLine: Identifiable {
    let id = UUID()
    let time = Date.now
    let text: String
}

/// A sip the bottle measured and hasn't handed to the app yet.
struct StoredSip: Identifiable {
    let id = UUID()
    let milliliters: Int
    let takenAt: Date
}

/// The simulated bottle: a Bluetooth LE peripheral speaking `BottleProtocol`, so the Drinkly app
/// connects to this Mac exactly like it would to the real bottle.
@MainActor
final class Bottle: NSObject, ObservableObject {
    @Published private(set) var bluetooth = "Starting…"
    /// Apps subscribed to sips, i.e. connected and listening.
    @Published private(set) var listeners: Set<UUID> = []
    /// Out of range, the bottle stops advertising and takes its service away.
    @Published var inRange = true {
        didSet { if inRange != oldValue { inRange ? publish() : withdraw() } }
    }
    @Published var battery = 85 {
        didSet { if battery != oldValue { batteryChanged() } }
    }
    @Published var charging = false {
        didSet { if charging != oldValue { sendBattery() } }
    }
    @Published var drains = false
    @Published private(set) var fillMl = 750
    let capacityMl = 750
    /// Sips measured while no app was listening; sent as soon as one is.
    @Published private(set) var stored: [StoredSip] = []
    @Published var autoDrink = false {
        didSet { nextAutoSip = .now + autoInterval }
    }
    @Published var autoInterval = 20.0
    @Published private(set) var ringing = false
    @Published private(set) var log: [LogLine] = []

    static let drainSeconds = 30

    /// "Drinkly Bottle" plus a short id that stays the same on this Mac, so the app can tell bottles apart.
    static let name: String = {
        let key = "bottleId"
        let id = UserDefaults.standard.string(forKey: key) ?? String(format: "%04X", Int.random(in: 0...0xFFFF))
        UserDefaults.standard.set(id, forKey: key)
        return "\(BottleProtocol.localName) \(id)"
    }()

    private var manager: CBPeripheralManager!
    private var service: CBMutableService?
    private var sipCharacteristic: CBMutableCharacteristic?
    private var batteryCharacteristic: CBMutableCharacteristic?
    private var fillCharacteristic: CBMutableCharacteristic?
    private var ticks = 0
    private var nextAutoSip = Date.now
    private var ringTask: Task<Void, Never>?

    var connected: Bool { inRange && !listeners.isEmpty }

    override init() {
        super.init()
        manager = CBPeripheralManager(delegate: self, queue: .main)
        Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.tick() }
        }
    }

    // MARK: Things the bottle does

    /// Someone drinks `ml` from the bottle, `ago` seconds ago.
    func drink(_ ml: Int, ago: TimeInterval = 0) {
        let amount = min(ml, fillMl)
        guard amount > 0 else {
            note("Bottle is empty, nothing to drink")
            return
        }
        guard battery > 0 else {
            note("Battery is empty, the sip isn't measured")
            return
        }
        fillMl -= amount
        sendFill()
        stored.append(StoredSip(milliliters: amount, takenAt: .now - ago))
        note("Drank \(amount) ml" + (ago > 0 ? " (\(Self.age(ago)) ago)" : "") + (connected ? "" : ", stored"))
        flush()
    }

    func refill() {
        fillMl = capacityMl
        sendFill()
        note("Refilled to \(capacityMl) ml")
    }

    func empty() {
        fillMl = 0
        sendFill()
        note("Poured out")
    }

    func clearStored() {
        stored.removeAll()
        note("Stored sips deleted")
    }

    // MARK: Bluetooth

    private func publish() {
        guard inRange, manager.state == .poweredOn, service == nil else { return }
        let sip = CBMutableCharacteristic(type: BottleProtocol.sip, properties: [.notify],
                                          value: nil, permissions: [.readable])
        let battery = CBMutableCharacteristic(type: BottleProtocol.battery, properties: [.read, .notify],
                                              value: nil, permissions: [.readable])
        let fill = CBMutableCharacteristic(type: BottleProtocol.fill, properties: [.read, .notify],
                                           value: nil, permissions: [.readable])
        let command = CBMutableCharacteristic(type: BottleProtocol.command, properties: [.write],
                                              value: nil, permissions: [.writeable])
        let service = CBMutableService(type: BottleProtocol.service, primary: true)
        service.characteristics = [sip, battery, fill, command]
        self.service = service
        sipCharacteristic = sip
        batteryCharacteristic = battery
        fillCharacteristic = fill
        manager.add(service)
    }

    private func withdraw() {
        manager.stopAdvertising()
        manager.removeAllServices()
        service = nil
        sipCharacteristic = nil
        batteryCharacteristic = nil
        fillCharacteristic = nil
        listeners.removeAll()
        note("Out of range: no longer advertising")
    }

    /// Hands stored sips to the app, oldest first, as far as the connection takes them.
    private func flush() {
        guard connected, let sipCharacteristic else { return }
        while let sip = stored.first {
            let data = BottleProtocol.encode(BottleProtocol.Sip(
                milliliters: sip.milliliters, secondsAgo: Int(Date.now.timeIntervalSince(sip.takenAt))))
            // When the queue is full, peripheralManagerIsReady calls flush again
            guard manager.updateValue(data, for: sipCharacteristic, onSubscribedCentrals: nil) else { return }
            stored.removeFirst()
            note("Sent \(sip.milliliters) ml to the app")
        }
    }

    private var batteryValue: Data {
        BottleProtocol.encode(BottleProtocol.Battery(percent: battery, charging: charging))
    }

    private var fillValue: Data {
        BottleProtocol.encode(BottleProtocol.Fill(milliliters: fillMl, capacity: capacityMl))
    }

    private func sendBattery() {
        guard let batteryCharacteristic else { return }
        manager.updateValue(batteryValue, for: batteryCharacteristic, onSubscribedCentrals: nil)
    }

    private func sendFill() {
        guard let fillCharacteristic else { return }
        manager.updateValue(fillValue, for: fillCharacteristic, onSubscribedCentrals: nil)
    }

    private func batteryChanged() {
        sendBattery()
        if battery == 0 && !charging && inRange {
            note("Battery empty: the bottle switches off")
            inRange = false
        }
    }

    private func ring() {
        note("The app is looking for the bottle")
        NSSound(named: "Glass")?.play()
        ringing = true
        ringTask?.cancel()
        ringTask = Task {
            try? await Task.sleep(for: .seconds(3))
            guard !Task.isCancelled else { return }
            ringing = false
        }
    }

    // MARK: Time

    private func tick() {
        ticks += 1
        if charging, battery < 100, ticks % 2 == 0 {
            battery += 1
        } else if drains, !charging, battery > 0, ticks % Self.drainSeconds == 0 {
            battery -= 1
        }
        if autoDrink, Date.now >= nextAutoSip {
            nextAutoSip = .now + autoInterval
            drink(Int.random(in: 3...25) * 10)
        }
    }

    func note(_ text: String) {
        log.insert(LogLine(text: text), at: 0)
        if log.count > 200 { log.removeLast() }
    }

    static func age(_ seconds: TimeInterval) -> String {
        Duration.seconds(seconds).formatted(.units(allowed: [.hours, .minutes, .seconds], width: .abbreviated, maximumUnitCount: 2))
    }
}

extension Bottle: CBPeripheralManagerDelegate {
    nonisolated func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) {
        MainActor.assumeIsolated {
            switch peripheral.state {
            case .poweredOn:
                bluetooth = "On"
                publish()
            case .poweredOff: bluetooth = "Bluetooth is off"
            case .unauthorized: bluetooth = "Not allowed: System Settings → Privacy & Security → Bluetooth"
            case .unsupported: bluetooth = "This Mac can't act as a Bluetooth LE device"
            default: bluetooth = "Starting…"
            }
            if peripheral.state != .poweredOn {
                service = nil
                listeners.removeAll()
            }
        }
    }

    nonisolated func peripheralManager(_ peripheral: CBPeripheralManager, didAdd service: CBService, error: Error?) {
        MainActor.assumeIsolated {
            if let error {
                note("Couldn't add the service: \(error.localizedDescription)")
                return
            }
            peripheral.startAdvertising([
                CBAdvertisementDataLocalNameKey: Self.name,
                CBAdvertisementDataServiceUUIDsKey: [BottleProtocol.service],
            ])
        }
    }

    nonisolated func peripheralManagerDidStartAdvertising(_ peripheral: CBPeripheralManager, error: Error?) {
        MainActor.assumeIsolated {
            note(error.map { "Couldn't advertise: \($0.localizedDescription)" } ?? "Advertising as \"\(Self.name)\"")
        }
    }

    nonisolated func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral,
                                       didSubscribeTo characteristic: CBCharacteristic) {
        MainActor.assumeIsolated {
            guard characteristic.uuid == BottleProtocol.sip else { return }
            listeners.insert(central.identifier)
            note("App connected")
            flush()
        }
    }

    nonisolated func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral,
                                       didUnsubscribeFrom characteristic: CBCharacteristic) {
        MainActor.assumeIsolated {
            guard characteristic.uuid == BottleProtocol.sip else { return }
            listeners.remove(central.identifier)
            note("App disconnected")
        }
    }

    nonisolated func peripheralManagerIsReady(toUpdateSubscribers peripheral: CBPeripheralManager) {
        MainActor.assumeIsolated { flush() }
    }

    nonisolated func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveRead request: CBATTRequest) {
        MainActor.assumeIsolated {
            let value: Data
            switch request.characteristic.uuid {
            case BottleProtocol.battery: value = batteryValue
            case BottleProtocol.fill: value = fillValue
            default:
                peripheral.respond(to: request, withResult: .readNotPermitted)
                return
            }
            guard request.offset <= value.count else {
                peripheral.respond(to: request, withResult: .invalidOffset)
                return
            }
            request.value = value.subdata(in: request.offset..<value.count)
            peripheral.respond(to: request, withResult: .success)
        }
    }

    nonisolated func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveWrite requests: [CBATTRequest]) {
        MainActor.assumeIsolated {
            for request in requests where request.characteristic.uuid == BottleProtocol.command {
                switch request.value?.first {
                case BottleProtocol.ring: ring()
                case let command?: note("Unknown command 0x" + String(command, radix: 16))
                case nil: break
                }
            }
            if let first = requests.first {
                peripheral.respond(to: first, withResult: .success)
            }
        }
    }
}
