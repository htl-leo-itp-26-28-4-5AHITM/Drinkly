import Charts
import SwiftUI

struct ProfileView: View {
    @EnvironmentObject private var model: AppModel
    @State private var showDeveloper = false

    var body: some View {
        let settings = model.settings

        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 16) {
                    Text(settings.username.prefix(2).uppercased())
                        .font(.title2.weight(.semibold))
                        .foregroundStyle(.white)
                        .frame(width: 64, height: 64)
                        .background(Theme.blue, in: Circle())
                    VStack(alignment: .leading, spacing: 2) {
                        Text(settings.username).font(.title2.weight(.semibold)).foregroundStyle(Theme.ink)
                        Text("\(model.streak)-day streak · \(Liters.text(settings.goalMl)) goal").foregroundStyle(Theme.muted)
                    }
                }

                Card(title: "Name") {
                    CommitTextField(value: settings.username) { model.settings.username = $0 }
                }

                Card(title: "Daily goal") {
                    Text(Liters.text(settings.goalMl))
                        .font(.title2.weight(.semibold))
                        .monospacedDigit()
                        .foregroundStyle(Theme.blue)
                    Slider(
                        value: Binding(
                            get: { Double(model.settings.goalMl) },
                            set: { model.settings.goalMl = Int($0) }
                        ),
                        in: 1000...4000,
                        step: 50
                    )
                    .tint(Theme.blue)
                    Stepper(value: $model.settings.weightKg, in: 30...200) {
                        HStack {
                            Text("Body weight").foregroundStyle(Theme.ink)
                            Spacer()
                            Text("\(settings.weightKg) kg").fontWeight(.semibold).foregroundStyle(Theme.ink)
                        }
                    }
                    let suggested = Hydration.suggestedGoal(weightKg: settings.weightKg)
                    HStack {
                        Text("Suggested: \(Liters.text(suggested))").font(.footnote).foregroundStyle(Theme.muted)
                        Spacer()
                        Button("Use as goal") {
                            model.settings.goalMl = min(max(suggested, 1000), 4000)
                        }
                        .disabled(suggested == settings.goalMl)
                        .tint(Theme.blue)
                    }
                }

                Card(title: "Goal over time") {
                    GoalHistoryChart(history: model.goalHistory, current: settings.goalMl, today: model.now)
                }

                Card(title: "Bottle") {
                    HStack(spacing: 14) {
                        BottleIllustration(dimmed: model.bottle.link != .connected)
                            .frame(width: 28, height: 70)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(model.bottle.name).fontWeight(.semibold).foregroundStyle(Theme.ink)
                            Text(bottleStatus).font(.footnote).foregroundStyle(Theme.muted)
                        }
                        Spacer()
                        Button(model.bottle.link == .disconnected ? "Connect" : "Disconnect") { model.toggleBottle() }
                            .prominentCapsuleButton(size: .regular)
                    }
                    if model.bottle.link == .connected && model.canSimulateSips {
                        Button {
                            model.simulateSip(milliliters: 250)
                        } label: {
                            Text("Simulate a \(Liters.text(250)) sip").frame(maxWidth: .infinity)
                        }
                        .secondaryCapsuleButton()
                    }
                    if model.bottle.link == .connected && model.canRingBottle {
                        Button {
                            model.ringBottle()
                        } label: {
                            Text("Find my bottle").frame(maxWidth: .infinity)
                        }
                        .secondaryCapsuleButton()
                    }
                }

                Card(title: "Appearance") {
                    Picker("Appearance", selection: $model.settings.appearance) {
                        ForEach(Appearance.allCases) { Text($0.title).tag($0) }
                    }
                    .pickerStyle(.segmented)
                }

                Card {
                    Button {
                        withAnimation(.snappy) { showDeveloper.toggle() }
                    } label: {
                        HStack {
                            Text("Developer Settings")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(Theme.muted)
                            Spacer()
                            Image(systemName: "chevron.down")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(Theme.muted)
                                .rotationEffect(.degrees(showDeveloper ? 180 : 0))
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityValue(showDeveloper ? "Expanded" : "Collapsed")

                    if showDeveloper {
                        Text("Server").fontWeight(.semibold).foregroundStyle(Theme.ink)
                        CommitTextField(value: settings.backendUrl, isURL: true) { model.settings.backendUrl = $0 }
                        HStack(spacing: 8) {
                            Circle().fill(serverColor).frame(width: 8, height: 8)
                            Text(serverText).font(.footnote).foregroundStyle(Theme.muted)
                        }
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.top, 16)
            .padding(.bottom, 16)
        }
        .scrollDismissesKeyboard(.interactively)
    }

    private var bottleStatus: String {
        switch model.bottle.link {
        case .connected:
            ([
                "Paired",
                "battery \(model.bottle.batteryPercent ?? 0)%" + (model.bottle.charging ? " (charging)" : ""),
                model.bottle.fillMl.map { "\(Liters.text($0)) left" },
            ] as [String?]).compactMap { $0 }.joined(separator: " · ")
        case .connecting: "Pairing…"
        case .disconnected: "Not connected"
        }
    }

    private var serverColor: Color {
        if model.errorMessage != nil { return Theme.noData }
        return model.isLive ? Theme.blue : Theme.muted
    }

    private var serverText: String {
        if model.errorMessage != nil { return "Not reachable" }
        return model.isLive ? "Live connection" : "Connecting…"
    }
}

/// Step line of the daily goal over the last weeks, so you can see what it used to be.
private struct GoalHistoryChart: View {
    let history: [GoalChange]
    let current: Int
    let today: Date

    private struct Point: Identifiable {
        let day: Date
        let goalMl: Int
        var id: Date { day }
    }

    var body: some View {
        let calendar = Calendar.current
        let end = calendar.startOfDay(for: today)
        // Last 30 days, or back to the first real change (the first entry is the "since always" goal)
        let start = min(calendar.date(byAdding: .day, value: -30, to: end)!, history.dropFirst().first?.day ?? end)
        let points = [Point(day: start, goalMl: Hydration.goal(on: start, history: history, fallback: current))]
            + history.filter { $0.day > start && $0.day < end }.map { Point(day: $0.day, goalMl: $0.goalMl) }
            + [Point(day: end, goalMl: current)]
        let top = Double(points.map(\.goalMl).max() ?? current) * 1.25

        Chart(points) { point in
            AreaMark(x: .value("Day", point.day), y: .value("Goal", Double(point.goalMl)))
                .interpolationMethod(.stepEnd)
                .foregroundStyle(Theme.blue.opacity(0.12))
            LineMark(x: .value("Day", point.day), y: .value("Goal", Double(point.goalMl)))
                .interpolationMethod(.stepEnd)
                .foregroundStyle(Theme.blue)
                .lineStyle(StrokeStyle(lineWidth: 2))
        }
        .chartYScale(domain: 0...top)
        .chartYAxis {
            AxisMarks(position: .leading, values: .stride(by: 1000)) { value in
                AxisGridLine().foregroundStyle(Theme.line)
                AxisValueLabel {
                    Text(Liters.text(Int(value.as(Double.self) ?? 0))).foregroundStyle(Theme.muted)
                }
            }
        }
        .chartXAxis {
            AxisMarks(values: .automatic(desiredCount: 4)) { _ in
                AxisValueLabel(format: .dateTime.day().month(.abbreviated))
            }
        }
        .frame(height: 130)
        .accessibilityLabel("Daily goal over time, currently \(Liters.text(current))")
    }
}

/// Text field that only saves when confirmed, so the backend isn't re-queried on every keystroke.
private struct CommitTextField: View {
    let value: String
    var isURL = false
    let onCommit: (String) -> Void

    @State private var text = ""

    init(value: String, isURL: Bool = false, onCommit: @escaping (String) -> Void) {
        self.value = value
        self.isURL = isURL
        self.onCommit = onCommit
    }

    private var trimmed: String { text.trimmingCharacters(in: .whitespaces) }
    private var changed: Bool { !trimmed.isEmpty && trimmed != value }

    var body: some View {
        HStack {
            TextField("", text: $text)
                .keyboardType(isURL ? .URL : .default)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.done)
                .onSubmit { if changed { onCommit(trimmed) } }
            if changed {
                Button { onCommit(trimmed) } label: {
                    Image(systemName: "checkmark.circle.fill").font(.title3).foregroundStyle(Theme.blue)
                }
                .accessibilityLabel("Save")
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(Theme.sky, in: RoundedRectangle(cornerRadius: 14))
        .onAppear { text = value }
        .onChange(of: value) { _, new in text = new }
    }
}
