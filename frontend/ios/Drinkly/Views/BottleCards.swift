import SwiftUI

/// Everything about the bottle, shown in Profile: its state, connecting, finding it, and choosing it among
/// the bottles in range.
struct BottleCards: View {
    @EnvironmentObject private var model: AppModel
    @State private var renaming = false
    @State private var newName = ""
    @State private var searchRequested = false

    /// How long "Search for bottles" looks around while a bottle is connected.
    private static let searchFor: Duration = .seconds(10)

    // TODO before the final release: decide whether "Find my bottle" stays (set this to true) or goes
    // (then also remove ringBottle in AppModel and ring() in BluetoothBottle). Same switch in the Android BottleCards.
    private static let showFindMyBottle = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            statusCard
            nearbyCard
        }
        .alert("Rename bottle", isPresented: $renaming) {
            TextField("Name", text: $newName)
                .textInputAutocapitalization(.words)
            Button("Save") { model.renameBottle(newName) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Only shown in this app. Leave it empty to use \u{201C}\(model.bottle.name)\u{201D}.")
        }
        // Bottles in range are only looked for by themselves while no bottle is connected; otherwise on request, briefly
        .task(id: [model.bottle.link == .connected, searchRequested]) {
            if model.bottle.link != .connected {
                model.setBottleDiscovery(true)
            } else if searchRequested {
                model.setBottleDiscovery(true)
                try? await Task.sleep(for: Self.searchFor)
                guard !Task.isCancelled else { return }
                model.setBottleDiscovery(false)
                searchRequested = false
            } else {
                model.setBottleDiscovery(false)
            }
        }
        .onDisappear {
            model.setBottleDiscovery(false)
            searchRequested = false
        }
        .animation(.default, value: model.bottle.nearby.map(\.shown))
        .animation(.default, value: model.bottle.needsChoice)
    }

    // MARK: The connected bottle

    private var statusCard: some View {
        let bottle = model.bottle
        let connected = bottle.link == .connected
        return Card(title: "Bottle") {
            HStack(spacing: 18) {
                BottleIllustration(dimmed: !connected)
                    .frame(width: 40, height: 100)
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(bottle.displayName).font(.title3.weight(.semibold)).foregroundStyle(Theme.ink)
                        if bottle.id != nil {
                            Button {
                                newName = bottle.displayName
                                renaming = true
                            } label: {
                                Image(systemName: "pencil")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(Theme.blue)
                                    .frame(width: 32, height: 32)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Rename bottle")
                        }
                    }
                    if bottle.nickname != nil {
                        Text(bottle.name).font(.footnote).foregroundStyle(Theme.muted)
                    }
                    statusText
                        .font(.footnote.weight(bottle.link == .lost ? .semibold : .regular))
                        .foregroundStyle(bottle.link == .lost ? Theme.red : Theme.muted)
                    if connected, let fill = bottle.fillMl {
                        Text(bottle.capacityMl.map { "\(Liters.text(fill)) of \(Liters.text($0)) left" } ?? "\(Liters.text(fill)) left")
                            .font(.footnote)
                            .foregroundStyle(Theme.muted)
                    }
                }
                Spacer()
            }

            Button(bottle.link == .disconnected ? "Connect" : "Disconnect") { model.toggleBottle() }
                .prominentCapsuleButton(size: .regular)
                .frame(maxWidth: .infinity)
            if Self.showFindMyBottle && connected && model.canRingBottle {
                Button {
                    model.ringBottle()
                } label: {
                    Label("Find my bottle", systemImage: "speaker.wave.2.fill").frame(maxWidth: .infinity)
                }
                .secondaryCapsuleButton()
            }
            if connected && model.canSimulateSips {
                Button {
                    model.simulateSip(milliliters: 250)
                } label: {
                    Text("Simulate a \(Liters.text(250)) sip").frame(maxWidth: .infinity)
                }
                .secondaryCapsuleButton()
            }
        }
    }

    private var battery: String? {
        model.bottle.batteryPercent.map { "Battery \($0)%" + (model.bottle.charging ? " (charging)" : "") }
    }

    /// The status with the battery, which ends it, in the battery's color: orange below 20 %, red below 10 %.
    private var statusText: Text {
        guard model.bottle.link == .connected, let color = model.bottle.batteryLevel.color, let battery else {
            return Text(verbatim: status)
        }
        let rest = String(status.dropLast(battery.count))
        return Text("\(Text(verbatim: rest))\(Text(verbatim: battery).foregroundStyle(color).fontWeight(.semibold))")
    }

    private var status: String {
        let bottle = model.bottle
        switch bottle.link {
        case .connected:
            return (["Connected", battery] as [String?]).compactMap { $0 }.joined(separator: " · ")
        case .connecting:
            return bottle.needsChoice ? "Choose your bottle below" : "Looking for your bottle…"
        case .lost:
            return bottle.bluetoothOff
                ? "Bluetooth is off. Reconnects when it's back on."
                : "Out of range. Reconnects when it's nearby again."
        case .disconnected:
            return "Not connected"
        }
    }

    // MARK: Bottles in range

    private var nearbyCard: some View {
        let bottle = model.bottle
        // The connected bottle may stop advertising, so it's listed even when the scan doesn't see it; one out of range isn't
        let current = bottle.link == .connected || bottle.link == .connecting ? bottle.id : nil
        var rows = bottle.nearby
        if let current, !rows.contains(where: { $0.id == current }) {
            rows.insert(NearbyBottle(id: current, name: bottle.name, nickname: bottle.nickname, rssi: 0, lastSeen: .now), at: 0)
        }

        return Card(title: "Bottles nearby") {
            if bottle.needsChoice {
                Label("Several bottles are in range. Tap yours.", systemImage: "hand.tap.fill")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(Theme.blue)
            }
            ForEach(rows) { row in
                NearbyRow(bottle: row, state: rowState(row, current: current)) { model.chooseBottle(row) }
            }
            // Without a connected bottle the phone keeps looking, so new bottles show up here; with one, on request
            if bottle.searching || bottle.bluetoothOff {
                HStack(spacing: 10) {
                    if bottle.searching {
                        ProgressView()
                        Text(rows.isEmpty ? "Searching for bottles…" : "Searching for new bottles…")
                    } else {
                        Image(systemName: "antenna.radiowaves.left.and.right.slash")
                        Text("Turn on Bluetooth to find bottles.")
                    }
                }
                .font(.footnote)
                .foregroundStyle(Theme.muted)
                .padding(.vertical, 6)
            } else {
                Button {
                    searchRequested = true
                } label: {
                    Label("Search for bottles", systemImage: "magnifyingglass").frame(maxWidth: .infinity)
                }
                .secondaryCapsuleButton()
            }
        }
    }

    private func rowState(_ row: NearbyBottle, current: String?) -> NearbyRow.RowState {
        guard row.id == current else { return .other }
        return model.bottle.link == .connected ? .connected : .connecting
    }
}

/// One bottle in range; tap to connect it.
struct NearbyRow: View {
    enum RowState { case other, connecting, connected }

    let bottle: NearbyBottle
    let state: RowState
    let onChoose: () -> Void

    var body: some View {
        Button(action: onChoose) {
            HStack(spacing: 14) {
                Image(systemName: "waterbottle.fill")
                    .foregroundStyle(state == .other ? Theme.blue : .white)
                    .frame(width: 40, height: 40)
                    .background(state == .other ? Theme.sky : Theme.blue, in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(bottle.displayName).fontWeight(.semibold).foregroundStyle(Theme.ink)
                    Text(detail).font(.footnote).foregroundStyle(Theme.muted)
                }
                Spacer()
                switch state {
                case .connected:
                    Image(systemName: "checkmark.circle.fill").font(.title3).foregroundStyle(Theme.blue)
                case .connecting:
                    ProgressView()
                case .other:
                    Text("Connect").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.blue)
                }
            }
            .padding(.vertical, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(.pressable)
        .disabled(state != .other)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(state == .connected ? [.isSelected] : [])
    }

    private var detail: String {
        let status = switch state {
        case .connected: "Your bottle"
        case .connecting: "Connecting…"
        case .other: bottle.signal
        }
        // A renamed bottle still shows its own name, so it can be found on the bottle
        return bottle.nickname == nil ? status : "\(bottle.name) · \(status)"
    }
}
