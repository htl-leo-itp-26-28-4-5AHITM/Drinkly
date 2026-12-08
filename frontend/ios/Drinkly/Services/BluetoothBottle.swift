import CoreBluetooth
import Foundation

/// The bottle over Bluetooth LE, speaking `BottleProtocol`. Finds the nearest Drinkly bottle
/// by its service, subscribes to sips, battery and fill level, and reconnects whenever the
/// bottle goes out of range and comes back.
@MainActor
final class BluetoothBottle: NSObject, BottleConnection {
    private(set) var state = BottleState() {
        didSet { onStateChange?(state) }
    }
    var onStateChange: ((BottleState) -> Void)?
    var onSip: ((BottleSip) -> Void)?

    private var central: CBCentralManager!
    private var peripheral: CBPeripheral?
    private var commandCharacteristic: CBCharacteristic?
    /// Whether the user wants the bottle connected; then lost connections are picked up again.
    private var wanted = false

    override init() {
        super.init()
        central = CBCentralManager(delegate: self, queue: .main)
    }

    func connect() {
        wanted = true
        state.link = .connecting
        search()
    }

    func disconnect() {
        wanted = false
        central.stopScan()
        if let peripheral { central.cancelPeripheralConnection(peripheral) }
        peripheral = nil
        commandCharacteristic = nil
        state.link = .disconnected
    }

    /// Makes the bottle light up and beep.
    func ring() {
        guard let peripheral, let commandCharacteristic else { return }
        peripheral.writeValue(Data([BottleProtocol.ring]), for: commandCharacteristic, type: .withResponse)
    }

    private func search(includingConnected: Bool = true) {
        guard wanted, peripheral == nil, central.state == .poweredOn else { return }
        // A bottle another app already connected doesn't advertise, so look there first
        if includingConnected,
           let known = central.retrieveConnectedPeripherals(withServices: [BottleProtocol.service]).first {
            attach(known)
        } else {
            central.scanForPeripherals(withServices: [BottleProtocol.service])
        }
    }

    private func attach(_ found: CBPeripheral) {
        central.stopScan()
        peripheral = found
        found.delegate = self
        central.connect(found)
    }

    private func lost() {
        peripheral = nil
        commandCharacteristic = nil
        state.link = wanted ? .connecting : .disconnected
        // Only a bottle that advertises again is back; a lingering link may have lost the service
        search(includingConnected: false)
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
                search()
            } else {
                peripheral = nil
                commandCharacteristic = nil
                if state.link == .connected { state.link = .connecting }
            }
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                                    advertisementData: [String: Any], rssi RSSI: NSNumber) {
        MainActor.assumeIsolated {
            guard self.peripheral == nil else { return }
            attach(peripheral)
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        MainActor.assumeIsolated {
            peripheral.discoverServices([BottleProtocol.service])
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral,
                                    error: Error?) {
        MainActor.assumeIsolated { lost() }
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
            state.name = peripheral.name ?? BottleProtocol.localName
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
