import SwiftUI

/// Right after creating an account: asks for the name the app greets you with.
/// The water rises a little with every letter, and the button greets you by name.
struct NameOnboardingView: View {
    @EnvironmentObject private var model: AppModel
    @State private var name = ""
    @State private var busy = false
    @State private var error: String?
    @State private var appeared = false
    @FocusState private var focused: Bool

    private var trimmed: String { name.trimmingCharacters(in: .whitespaces) }
    private var fill: Double {
        guard appeared else { return 0 }
        return 0.22 + 0.28 * min(Double(trimmed.count), 10) / 10
    }

    var body: some View {
        GeometryReader { geo in
            ZStack {
                HydrationScene(fill: fill, water: HydrationStatus.goalReached.water, topInset: geo.safeAreaInsets.top)
                    .animation(.spring(duration: 1.2), value: fill)
                    .ignoresSafeArea()

                VStack(spacing: 0) {
                    Spacer(minLength: 24)

                    Image(systemName: "hand.wave.fill")
                        .font(.system(size: 40))
                        .foregroundStyle(Theme.blue)
                        .frame(width: 92, height: 92)
                        .background(Theme.card, in: Circle())
                        .shadow(color: Theme.blue.opacity(0.25), radius: 16, y: 6)
                        .symbolEffect(.bounce, value: appeared)
                        .scaleEffect(appeared ? 1 : 0.6)
                        .opacity(appeared ? 1 : 0)
                        .accessibilityHidden(true)

                    Text("How should we call you?")
                        .font(.system(size: 30, weight: .bold, design: .rounded))
                        .foregroundStyle(Theme.navy)
                        .multilineTextAlignment(.center)
                        .padding(.top, 24)
                        .offset(y: appeared ? 0 : 12)
                        .opacity(appeared ? 1 : 0)
                        .accessibilityAddTraits(.isHeader)

                    TextField("", text: $name)
                        .accessibilityLabel("Your name")
                        .font(.system(size: 26, weight: .semibold, design: .rounded))
                        .foregroundStyle(Theme.ink)
                        .multilineTextAlignment(.center)
                        .textContentType(.givenName)
                        .textInputAutocapitalization(.words)
                        .autocorrectionDisabled()
                        .submitLabel(.continue)
                        .focused($focused)
                        .onSubmit(save)
                        // A smaller placeholder than the name itself
                        .background {
                            if name.isEmpty {
                                Text("Your name")
                                    .font(.system(size: 18, weight: .medium, design: .rounded))
                                    .foregroundStyle(Theme.muted)
                                    .accessibilityHidden(true)
                            }
                        }
                        .padding(.vertical, 18)
                        .padding(.horizontal, 16)
                        .background(Theme.card, in: RoundedRectangle(cornerRadius: 22))
                        .shadow(color: Theme.shadow.opacity(0.1), radius: 14, y: 6)
                        .padding(.top, 28)
                        .opacity(appeared ? 1 : 0)
                        .onChange(of: name) { _, new in
                            if new.count > 40 { name = String(new.prefix(40)) }
                        }

                    if let error {
                        FormError(message: error)
                            .padding(.top, 12)
                    }

                    Spacer(minLength: 24)

                    Button(action: save) {
                        ZStack {
                            Text(trimmed.isEmpty ? "Continue" : "Let's go, \(trimmed)!")
                                .lineLimit(1)
                                .opacity(busy ? 0 : 1)
                            if busy { ProgressView().tint(.white) }
                        }
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                    }
                    .prominentCapsuleButton()
                    .disabled(trimmed.isEmpty || busy)
                    .animation(.snappy, value: trimmed.isEmpty)
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 24)
                .frame(maxWidth: 480)
            }
        }
        .onAppear {
            name = model.suggestedName ?? ""
            withAnimation(.spring(duration: 0.8, bounce: 0.35)) { appeared = true }
            focused = true
        }
    }

    private func save() {
        guard !trimmed.isEmpty, !busy else { return }
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                try await model.setName(trimmed)
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}
