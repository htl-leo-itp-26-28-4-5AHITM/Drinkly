import CoreBluetooth
import Foundation

/// The bottle over Bluetooth LE, speaking `BottleProtocol`. Lists the Drinkly bottles in range, connects
/// to the one the user chose (or the only one in range, the first time), subscribes to sips, battery and
/// fill level, and reconnects whenever the bottle goes out of range and comes back.
@MainActor
final class BluetoothBottle: NSObject, BottleConnection {
    private(set) var state = BottleState() {
        didSet { onStateChange?(state) }
    }
    var onStateChange: ((BottleState) -> Void)?
    var onSip: ((BottleSip) -> Void)?
    var autoChoose = true
    var discovering = false {
        didSet {
            guard discovering != oldValue else { return }
            if discovering {
                // Start over, so bottles that left in the meantime don't linger in the list
                found = found.filter { $0.value.peripheral == peripheral }
                publishNearby()
            }
            updateScan()
        }
    }

    private var central: CBCentralManager!
    private var peripheral: CBPeripheral?
    private var commandCharacteristic: CBCharacteristic?
    /// Whether the user wants the bottle connected; then lost connections are picked up again.
    private var wanted = false
    private var chosen = ChosenBottle.load()
    /// Bottles seen while scanning, by `NearbyBottle.id`; the peripheral is kept to connect to it later.
    private var found: [String: (peripheral: CBPeripheral, bottle: NearbyBottle)] = [:]
    private var scanning = false
    private var autoChoice: Task<Void, Never>?
    private var pruning: Task<Void, Never>?

    /// A bottle that wasn't heard from for this long is out of range.
    private static let forgetAfter: TimeInterval = 8
    /// How long to look around before taking the only bottle in range.
    private static let lookAround: Duration = .seconds(2)

    override init() {
        super.init()
        central = CBCentralManager(delegate: self, queue: .main)
    }

    func connect() {
        wanted = true
        state.link = .connecting
        updateScan()
        connectIfFound(includingConnected: true)
    }

    func disconnect() {
        wanted = false
        if let peripheral { central.cancelPeripheralConnection(peripheral) }
        peripheral = nil
        commandCharacteristic = nil
        state.link = .disconnected
        updateScan()
    }

    func choose(_ bottle: NearbyBottle) {
        let choice = ChosenBottle(id: bottle.id, name: bottle.name)
        choice.save()
        chosen = choice
        wanted = true
        state.needsChoice = false
        if let peripheral, peripheral.identifier.uuidString != bottle.id {
            central.cancelPeripheralConnection(peripheral)
            self.peripheral = nil
            commandCharacteristic = nil
            clearReadings()
        }
        state.link = state.id == bottle.id && peripheral != nil ? state.link : .connecting
        if peripheral == nil, let entry = found[bottle.id] {
            attach(entry.peripheral, name: entry.bottle.name)
        }
        updateScan()
    }

    /// Makes the bottle light up and beep.
    func ring() {
        guard let peripheral, let commandCharacteristic else { return }
        peripheral.writeValue(Data([BottleProtocol.ring]), for: commandCharacteristic, type: .withResponse)
    }

    // MARK: Scanning

    /// Scans while a bottle is wanted but not connected, and while the Bottle tab lists the bottles in range.
    private func updateScan() {
        let shouldScan = central.state == .poweredOn && (discovering || (wanted && peripheral == nil))
        if shouldScan && !scanning {
            // Duplicates keep the signal strength and "last seen" up to date
            central.scanForPeripherals(withServices: [BottleProtocol.service],
                                       options: [CBCentralManagerScanOptionAllowDuplicatesKey: true])
            scanning = true
            startPruning()
        } else if !shouldScan && scanning {
            central.stopScan()
            scanning = false
        }
        if state.searching != scanning { state.searching = scanning }
    }

    private func discovered(_ peripheral: CBPeripheral, name: String, rssi: Int) {
        let id = peripheral.identifier.uuidString
        // 127 means the strength couldn't be measured; keep the last value then
        let strength = rssi == 127 ? found[id]?.bottle.rssi ?? -80 : rssi
        found[id] = (peripheral, NearbyBottle(id: id, name: name, rssi: strength, lastSeen: .now))
        publishNearby()
        connectIfFound(includingConnected: false)
    }

    /// Connects to the chosen bottle once it is in range; without a choice, takes the only bottle in range.
    private func connectIfFound(includingConnected: Bool) {
        guard wanted, peripheral == nil, central.state == .poweredOn else { return }
        guard let chosen else {
            chooseAutomatically()
            return
        }
        // A bottle another app already connected doesn't advertise, so look there first
        if includingConnected,
           let known = central.retrieveConnectedPeripherals(withServices: [BottleProtocol.service])
               .first(where: { chosen.matches(id: $0.identifier.uuidString, name: $0.name ?? "") }) {
            attach(known, name: chosen.name)
        } else if let entry = found.values.first(where: { chosen.matches(id: $0.bottle.id, name: $0.bottle.name) }) {
            attach(entry.peripheral, name: entry.bottle.name)
        }
    }

    /// The first time: looks around briefly, then connects if there is exactly one bottle, or asks which one.
    private func chooseAutomatically() {
        guard autoChoose, autoChoice == nil, !found.isEmpty else { return }
        autoChoice = Task { [weak self] in
            try? await Task.sleep(for: Self.lookAround)
            guard let self, !Task.isCancelled else { return }
            autoChoice = nil
            guard wanted, chosen == nil, peripheral == nil else { return }
            if state.nearby.count == 1 {
                choose(state.nearby[0])
            } else {
                state.needsChoice = state.nearby.count > 1
            }
        }
    }

    private func startPruning() {
        guard pruning == nil else { return }
        pruning = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(2))
                guard let self else { return }
                publishNearby()
                if !scanning {
                    pruning = nil
                    return
                }
            }
        }
    }

    /// Drops bottles that went quiet and publishes the rest, closest first.
    private func publishNearby() {
        let cutoff = Date.now - Self.forgetAfter
        found = found.filter { $0.value.bottle.lastSeen > cutoff || $0.value.peripheral == peripheral }
        let nearby = found.values.map(\.bottle).sorted { ($0.distance, $0.name) < ($1.distance, $1.name) }
        // Advertisements come many times a second; only a change the list shows is passed on
        if nearby.map(\.shown) != state.nearby.map(\.shown) { state.nearby = nearby }
    }

    // MARK: Connection

    private func attach(_ found: CBPeripheral, name: String) {
        peripheral = found
        found.delegate = self
        state.id = found.identifier.uuidString
        state.name = name
        central.connect(found)
        updateScan()
    }

    private func lost() {
        peripheral = nil
        commandCharacteristic = nil
        state.link = wanted ? .connecting : .disconnected
        updateScan()
        // Only a bottle that advertises again is back; a lingering link may have lost the service
        connectIfFound(includingConnected: false)
    }

    private func clearReadings() {
        state.batteryPercent = nil
        state.charging = false
        state.fillMl = nil
        state.capacityMl = nil
    }

    private func received(_ data: Data, from uuid: CBUUID) {
        switch uuid {
        case BottleProtocol.sip:
            guard let sip = BottleProtocol.sip(from: data) else { return }
            state.lastSync = .now
            onSip?(BottleSip(milliliters: sip.milliliters, takenAt: .now - TimeInterval(sip.secondsAgo)))
        case BottleProtocol.battery:
            guard let battery = BottleProtocol.battery(from: data) else { return }
            state.batteryPercent = battery.percent
            state.charging = battery.charging
        case BottleProtocol.fill:
            guard let fill = BottleProtocol.fill(from: data) else { return }
            state.fillMl = fill.milliliters
            state.capacityMl = fill.capacity
        default:
            break
        }
    }
}

extension BluetoothBottle: CBCentralManagerDelegate {
    nonisolated func centralManagerDidUpdateState(_ central: CBCentralManager) {
        MainActor.assumeIsolated {
            if central.state == .poweredOn {
                scanning = false
                updateScan()
                connectIfFound(includingConnected: true)
            } else {
                scanning = false
                state.searching = false
                peripheral = nil
                commandCharacteristic = nil
                found = [:]
                state.nearby = []
                if state.link == .connected { state.link = .connecting }
            }
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                                    advertisementData: [String: Any], rssi RSSI: NSNumber) {
        MainActor.assumeIsolated {
            let name = advertisementData[CBAdvertisementDataLocalNameKey] as? String
                ?? peripheral.name ?? BottleProtocol.localName
            discovered(peripheral, name: name, rssi: RSSI.intValue)
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        MainActor.assumeIsolated {
            peripheral.discoverServices([BottleProtocol.service])
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral,
                                    error: Error?) {
        MainActor.assumeIsolated {
            guard peripheral == self.peripheral else { return }
            lost()
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral,
                                    error: Error?) {
        MainActor.assumeIsolated {
            guard peripheral == self.peripheral else { return }
            lost()
        }
    }
}

extension BluetoothBottle: CBPeripheralDelegate {
    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        MainActor.assumeIsolated {
            guard let service = peripheral.services?.first(where: { $0.uuid == BottleProtocol.service }) else {
                central.cancelPeripheralConnection(peripheral)
                lost()
                return
            }
            peripheral.discoverCharacteristics(nil, for: service)
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService,
                                error: Error?) {
        MainActor.assumeIsolated {
            for characteristic in service.characteristics ?? [] {
                switch characteristic.uuid {
                case BottleProtocol.sip:
                    peripheral.setNotifyValue(true, for: characteristic)
                case BottleProtocol.battery, BottleProtocol.fill:
                    peripheral.setNotifyValue(true, for: characteristic)
                    peripheral.readValue(for: characteristic)
                case BottleProtocol.command:
                    commandCharacteristic = characteristic
                default:
                    break
                }
            }
            state.link = .connected
            state.lastSync = .now
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic,
                                error: Error?) {
        MainActor.assumeIsolated {
            guard error == nil, let data = characteristic.value else { return }
            received(data, from: characteristic.uuid)
        }
    }

    /// The bottle took its service away (the simulator does this when it goes "out of range").
    nonisolated func peripheral(_ peripheral: CBPeripheral, didModifyServices invalidatedServices: [CBService]) {
        MainActor.assumeIsolated {
            guard invalidatedServices.contains(where: { $0.uuid == BottleProtocol.service }) else { return }
            central.cancelPeripheralConnection(peripheral)
            lost()
        }
    }
}
