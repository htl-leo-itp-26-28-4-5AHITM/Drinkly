import SwiftUI

struct ContentView: View {
    @EnvironmentObject private var bottle: Bottle

    var body: some View {
        HStack(spacing: 0) {
            StatusPanel()
                .frame(width: 280)
            Divider()
            Controls()
        }
    }
}

/// The bottle itself, its connection and what happened.
private struct StatusPanel: View {
    @EnvironmentObject private var bottle: Bottle

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            BottleShape(fill: Double(bottle.fillMl) / Double(bottle.capacityMl), ringing: bottle.ringing)
                .frame(width: 90, height: 210)
                .frame(maxWidth: .infinity)
                .padding(.top, 8)

            VStack(alignment: .leading, spacing: 6) {
                status("Bluetooth", bottle.bluetooth, bottle.bluetooth == "On" ? .green : .red)
                status("Range", bottle.inRange ? "Advertising" : "Out of range", bottle.inRange ? .green : .secondary)
                status("App", bottle.connected ? "Connected" : "Not connected", bottle.connected ? .green : .orange)
                status("Battery", "\(bottle.battery) %" + (bottle.charging ? " ⚡︎" : ""), bottle.battery <= 15 ? .red : .green)
                status("Stored", "\(bottle.stored.count) sips", bottle.stored.isEmpty ? .secondary : .orange)
            }

            Text("Log").font(.headline)
            List(bottle.log) { line in
                HStack(alignment: .firstTextBaseline) {
                    Text(line.time, format: .dateTime.hour().minute().second())
                        .monospacedDigit()
                        .foregroundStyle(.secondary)
                    Text(line.text)
                }
                .font(.caption)
            }
            .listStyle(.plain)
        }
        .padding(16)
    }

    private func status(_ label: String, _ value: String, _ color: Color) -> some View {
        HStack(spacing: 8) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text(label).foregroundStyle(.secondary).frame(width: 64, alignment: .leading)
            Text(value).lineLimit(2)
        }
        .font(.callout)
    }
}

/// Everything the bottle can do, as buttons.
private struct Controls: View {
    @EnvironmentObject private var bottle: Bottle
    @State private var customMl = 200
    @State private var ago: TimeInterval = 0

    private let ages: [(String, TimeInterval)] = [
        ("now", 0), ("10 min ago", 600), ("1 h ago", 3600), ("3 h ago", 3 * 3600), ("yesterday", 24 * 3600),
    ]

    var body: some View {
        Form {
            Section {
                Toggle("Bottle in range", isOn: $bottle.inRange)
                Text("Out of range, the bottle stops advertising and the app loses it. Sips you drink meanwhile are stored and sent once the app is back.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } header: {
                Text("Connection")
            }

            Section {
                HStack {
                    ForEach([50, 100, 250, 500], id: \.self) { ml in
                        Button("\(ml) ml") { bottle.drink(ml) }
                    }
                }
                HStack {
                    Stepper(value: $customMl, in: 10...750, step: 10) {
                        Text("\(customMl) ml").monospacedDigit().frame(width: 60, alignment: .trailing)
                    }
                    Picker("", selection: $ago) {
                        ForEach(ages, id: \.1) { Text($0.0).tag($0.1) }
                    }
                    .labelsHidden()
                    .frame(width: 130)
                    Button("Drink") { bottle.drink(customMl, ago: ago) }
                        .keyboardShortcut(.return)
                }
                Toggle("Drink by itself", isOn: $bottle.autoDrink)
                if bottle.autoDrink {
                    LabeledContent("Every \(Int(bottle.autoInterval)) s, 30–250 ml") {
                        Slider(value: $bottle.autoInterval, in: 5...120, step: 5).frame(width: 220)
                    }
                }
            } header: {
                Text("Drink")
            }

            Section {
                LabeledContent("In the bottle") {
                    HStack {
                        ProgressView(value: Double(bottle.fillMl), total: Double(bottle.capacityMl))
                            .frame(width: 160)
                        Text("\(bottle.fillMl) / \(bottle.capacityMl) ml").monospacedDigit()
                    }
                }
                HStack {
                    Button("Refill") { bottle.refill() }
                    Button("Pour out") { bottle.empty() }
                }
            } header: {
                Text("Fill level")
            }

            Section {
                LabeledContent("\(bottle.battery) %") {
                    Slider(value: Binding(get: { Double(bottle.battery) }, set: { bottle.battery = Int($0.rounded()) }),
                           in: 0...100)
                        .frame(width: 260)
                }
                HStack {
                    Button("Full") { bottle.battery = 100 }
                    Button("Low (15 %)") { bottle.battery = 15 }
                    Button("Almost empty (3 %)") { bottle.battery = 3 }
                }
                Toggle("Charging", isOn: $bottle.charging)
                Toggle("Drain 1 % every \(Bottle.drainSeconds) s", isOn: $bottle.drains)
            } header: {
                Text("Battery")
            }

            Section {
                if bottle.stored.isEmpty {
                    Text("Nothing waiting: every sip reached the app.").foregroundStyle(.secondary)
                } else {
                    ForEach(bottle.stored) { sip in
                        LabeledContent("\(sip.milliliters) ml") {
                            Text(sip.takenAt, format: .dateTime.weekday().hour().minute())
                        }
                    }
                    Button("Delete stored sips", role: .destructive) { bottle.clearStored() }
                }
            } header: {
                Text("Stored on the bottle")
            }
        }
        .formStyle(.grouped)
    }
}

/// A simple bottle drawing that shows the fill level and glows while it rings.
private struct BottleShape: View {
    let fill: Double
    let ringing: Bool

    var body: some View {
        VStack(spacing: 2) {
            RoundedRectangle(cornerRadius: 6)
                .fill(Color(red: 0.11, green: 0.2, blue: 0.4))
                .frame(width: 44, height: 22)
            ZStack(alignment: .bottom) {
                RoundedRectangle(cornerRadius: 22).fill(Color.secondary.opacity(0.15))
                RoundedRectangle(cornerRadius: 22)
                    .fill(Color.blue.gradient)
                    .frame(height: max(0, min(1, fill)) * 188)
                RoundedRectangle(cornerRadius: 22).stroke(Color.secondary.opacity(0.5), lineWidth: 2)
            }
            .clipShape(RoundedRectangle(cornerRadius: 22))
        }
        .shadow(color: ringing ? .yellow : .clear, radius: ringing ? 24 : 0)
        .scaleEffect(ringing ? 1.05 : 1)
        .animation(ringing ? .easeInOut(duration: 0.3).repeatForever() : .default, value: ringing)
        .animation(.easeOut, value: fill)
    }
}
