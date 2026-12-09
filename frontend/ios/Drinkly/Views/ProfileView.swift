import Charts
import SwiftUI

struct ProfileView: View {
    @EnvironmentObject private var model: AppModel
    @State private var showEditProfile = false

    var body: some View {
        let settings = model.settings

        ScrollViewReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(spacing: 16) {
                        Text(model.account?.initials ?? "")
                            .font(.title2.weight(.semibold))
                            .foregroundStyle(.white)
                            .frame(width: 64, height: 64)
                            .background(Theme.blue, in: Circle())
                        VStack(alignment: .leading, spacing: 2) {
                            Text(model.account?.name ?? "").font(.title2.weight(.semibold)).foregroundStyle(Theme.ink)
                            Text("\(model.streak)-day streak · \(Liters.text(settings.goalMl)) goal").foregroundStyle(Theme.muted)
                        }
                    }

                    Button {
                        showEditProfile = true
                    } label: {
                        Label("Edit Profile", systemImage: "person.crop.circle")
                            .fontWeight(.semibold)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .secondaryCapsuleButton()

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

                    BottleCards()
                    .id(Self.bottleAnchor)

                    Card(title: "Appearance") {
                        Picker("Appearance", selection: $model.settings.appearance) {
                            ForEach(Appearance.allCases) { Text($0.title).tag($0) }
                        }
                        .pickerStyle(.segmented)
                    }

                    DeveloperSettingsCard {
                        Text("Server").fontWeight(.semibold).foregroundStyle(Theme.ink)
                        CommitTextField(value: settings.backendUrl, isURL: true) { model.settings.backendUrl = $0 }
                        HStack(spacing: 8) {
                            Circle().fill(serverColor).frame(width: 8, height: 8)
                            Text(serverText).font(.footnote).foregroundStyle(Theme.muted)
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.top, 16)
                .padding(.bottom, 16)

                Button("Log out", role: .destructive) { model.logout() }
                    .fontWeight(.semibold)
                    .tint(Theme.red)
                    .padding(.bottom, 24)
            }
            .onAppear { showBottleIfAsked(proxy) }
            .onChange(of: model.showBottleRequest) { showBottleIfAsked(proxy) }
        }
        .scrollDismissesKeyboard(.interactively)
        .sheet(isPresented: $showEditProfile) {
            EditProfileView()
        }
    }

    private static let bottleAnchor = "bottle"

    /// Today's bottle pill asks to show the bottle; scrolls there once Profile is on screen.
    private func showBottleIfAsked(_ proxy: ScrollViewProxy) {
        guard model.showBottleRequest != nil else { return }
        model.showBottleRequest = nil
        Task {
            // Right after switching tabs the layout isn't done yet
            try? await Task.sleep(for: .milliseconds(80))
            withAnimation(.smooth) { proxy.scrollTo(Self.bottleAnchor, anchor: .top) }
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
