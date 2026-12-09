import SwiftUI

/// After signing up or logging in: shows the first bottle found in large, to connect it with one tap,
/// or another one from the list, or to go on without a bottle (after asking). A bottle this phone already
/// knows connects by itself and is shown as connected; the user always goes on with "Continue".
struct BottleSetupView: View {
    private enum Phase { case searching, found, connecting, connected }

    @EnvironmentObject private var model: AppModel
    /// The bottle shown in large; the first one found until the user picks another.
    @State private var featuredId: String?
    /// The bottle the user asked to connect.
    @State private var chosenId: String?
    @State private var showList = false
    @State private var confirmSkip = false
    @State private var pulse = false

    private var nearby: [NearbyBottle] { model.bottle.nearby }

    /// The bottle this phone is connecting to by itself (it was chosen here before), if any.
    private var known: NearbyBottle? {
        let bottle = model.bottle
        guard let id = bottle.id, bottle.link != .disconnected else { return nil }
        return nearby.first { $0.id == id }
            ?? NearbyBottle(id: id, name: bottle.name, nickname: bottle.nickname, rssi: 0, lastSeen: .now)
    }

    private var featured: NearbyBottle? {
        nearby.first { $0.id == featuredId } ?? known ?? nearby.first
    }

    private var phase: Phase {
        guard let featured else { return .searching }
        let chosen = chosenId == featured.id || (chosenId == nil && known?.id == featured.id)
        guard chosen, model.bottle.id == featured.id else { return .found }
        return model.bottle.link == .connected ? .connected : .connecting
    }

    var body: some View {
        GeometryReader { geo in
            ZStack {
                HydrationScene(fill: 0.35, water: HydrationStatus.onTrack.water, topInset: geo.safeAreaInsets.top)
                    .ignoresSafeArea()

                VStack(spacing: 0) {
                    Spacer(minLength: 16)
                    Text("Connect your bottle")
                        .font(.system(size: 30, weight: .bold, design: .rounded))
                        .foregroundStyle(Theme.navy)
                        .multilineTextAlignment(.center)
                        .accessibilityAddTraits(.isHeader)
                    Spacer(minLength: 24)
                    bottleCard
                    Spacer(minLength: 24)
                    connectButton
                    links.padding(.top, 14)
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 16)
                .frame(maxWidth: 480)
                .frame(maxWidth: .infinity)
            }
        }
        .onAppear {
            model.setBottleDiscovery(true)
            pulse = true
        }
        .onDisappear { model.setBottleDiscovery(false) }
        .onChange(of: featured?.id) { _, id in
            // Keep showing the same bottle while others come and go
            if featuredId == nil { featuredId = id }
        }
        .sheet(isPresented: $showList) { list }
        .alert("Continue without a bottle?", isPresented: $confirmSkip) {
            Button("Continue") { model.finishBottleSetup() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("You can connect your bottle later in Profile.")
        }
        .animation(.smooth, value: phase)
        .animation(.smooth, value: featured?.id)
        .sensoryFeedback(.success, trigger: phase == .connected)
    }

    // MARK: The bottle in large

    private var bottleCard: some View {
        VStack(spacing: 18) {
            ZStack {
                // Rings that spread out while the phone is looking
                ForEach(0..<2) { ring in
                    Circle()
                        .stroke(Theme.blue.opacity(0.35), lineWidth: 2)
                        .frame(width: 170, height: 170)
                        .scaleEffect(pulse ? 1.3 : 0.8)
                        .opacity(pulse ? 0 : 1)
                        .animation(.easeOut(duration: 1.8).repeatForever(autoreverses: false).delay(Double(ring) * 0.9),
                                   value: pulse)
                }
                .opacity(phase == .searching ? 1 : 0)

                Circle()
                    .fill(Theme.sky)
                    .frame(width: 170, height: 170)
                BottleIllustration(dimmed: phase == .searching)
                    .frame(width: 62, height: 150)

                if phase == .connected {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 36))
                        .foregroundStyle(Theme.green)
                        .background(Circle().fill(Theme.card).padding(2))
                        .offset(x: 58, y: 58)
                        .transition(.scale.combined(with: .opacity))
                }
            }
            .frame(width: 220, height: 220)
            .accessibilityHidden(true)

            VStack(spacing: 4) {
                Text(featured?.displayName ?? "Looking for your bottle…")
                    .font(.title2.weight(.semibold))
                    .foregroundStyle(Theme.ink)
                    .multilineTextAlignment(.center)
                Text(detail)
                    .font(.subheadline)
                    .foregroundStyle(Theme.muted)
                    .multilineTextAlignment(.center)
            }
            .accessibilityElement(children: .combine)
        }
        .padding(.vertical, 28)
        .padding(.horizontal, 20)
        .frame(maxWidth: .infinity)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 28))
        .shadow(color: Theme.shadow.opacity(0.12), radius: 20, y: 8)
    }

    private var detail: String {
        switch phase {
        case .searching:
            model.bottle.searching ? "Turn your bottle on and keep it close." : "Turn on Bluetooth to find your bottle."
        case .found: featured?.signal ?? ""
        case .connecting: "Connecting…"
        case .connected: "Connected"
        }
    }

    // MARK: Actions

    private var connectButton: some View {
        Button {
            if phase == .connected {
                model.finishBottleSetup()
            } else if let featured {
                connect(featured)
            }
        } label: {
            ZStack {
                switch phase {
                case .connecting:
                    ProgressView().tint(.white)
                case .connected:
                    Text("Continue")
                default:
                    Text("Connect")
                }
            }
            .font(.headline)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 6)
        }
        .prominentCapsuleButton()
        .disabled(phase == .searching || phase == .connecting)
    }

    private var links: some View {
        VStack(spacing: 4) {
            if !nearby.isEmpty {
                Button("Select another bottle") { showList = true }
                    .padding(.vertical, 8)
            }
            if phase != .connected {
                Button("Continue without bottle") { confirmSkip = true }
                    .padding(.vertical, 8)
            }
        }
        .font(.subheadline.weight(.semibold))
        .foregroundStyle(Theme.blue)
        .buttonStyle(.plain)
    }

    private func connect(_ bottle: NearbyBottle) {
        featuredId = bottle.id
        chosenId = bottle.id
        model.chooseBottle(bottle)
    }

    // MARK: All bottles in range

    private var list: some View {
        NavigationStack {
            ScrollView {
                Card {
                    ForEach(nearby) { bottle in
                        NearbyRow(bottle: bottle, state: bottle.id == chosenId && model.bottle.id == bottle.id
                                  ? (model.bottle.link == .connected ? .connected : .connecting) : .other) {
                            connect(bottle)
                            showList = false
                        }
                    }
                    HStack(spacing: 10) {
                        ProgressView()
                        Text("Searching for more bottles…")
                    }
                    .font(.footnote)
                    .foregroundStyle(Theme.muted)
                    .padding(.vertical, 6)
                }
                .padding(20)
            }
            .background(Theme.sky.ignoresSafeArea())
            .navigationTitle("Bottles nearby")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { showList = false }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
