import AuthenticationServices
import SwiftUI

/// The first screen when signed out: a card to create an account with email or Google, Discord or Facebook,
/// which turns into a login form behind "Already have an account?". The server address is under Developer Settings.
struct AuthView: View {
    private enum Mode { case register, login }
    private enum Field { case email, password }

    @EnvironmentObject private var model: AppModel
    @Environment(\.webAuthenticationSession) private var webAuthenticationSession
    @State private var mode = Mode.register
    @State private var showEmailForm = false
    @State private var email = ""
    @State private var password = ""
    /// The way of signing in that is currently working, to show a spinner and block the other buttons.
    @State private var busy: SignInMethod?
    @State private var confirmGuest = false
    @FocusState private var focus: Field?

    var body: some View {
        GeometryReader { geo in
            ZStack {
                HydrationScene(fill: 0.5, water: HydrationStatus.onTrack.water, topInset: geo.safeAreaInsets.top)
                    .ignoresSafeArea()

                ScrollView {
                    VStack(spacing: 28) {
                        header
                        VStack(spacing: 14) {
                            card
                            Button("Continue without account") { confirmGuest = true }
                                .font(.subheadline)
                                .foregroundStyle(Color(hex: 0x2B4775)) // navy on the water, in both modes
                                .disabled(busy != nil)
                            DeveloperSettingsCard {
                                Text("Server").fontWeight(.semibold).foregroundStyle(Theme.ink)
                                CommitTextField(value: model.settings.backendUrl, isURL: true) {
                                    model.settings.backendUrl = $0
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 24)
                    .frame(maxWidth: 480)
                    .frame(maxWidth: .infinity, minHeight: geo.size.height)
                }
                .scrollDismissesKeyboard(.interactively)
            }
        }
        .animation(.snappy, value: mode)
        .animation(.snappy, value: showEmailForm)
        .alert("Continue without account?", isPresented: $confirmGuest) {
            Button("Cancel", role: .cancel) {}
            Button("Continue", action: continueAsGuest)
        } message: {
            Text("Without an account you can't log in again or on another device.")
        }
    }

    private func continueAsGuest() {
        busy = .guest
        Task {
            defer { busy = nil }
            do {
                try await model.continueAsGuest()
            } catch {
                model.showFailure(error)
            }
        }
    }

    private var header: some View {
        VStack(spacing: 12) {
            Image(systemName: "drop.fill")
                .font(.system(size: 34))
                .foregroundStyle(.white)
                .frame(width: 72, height: 72)
                .background(Theme.blue, in: Circle())
                .shadow(color: Theme.blue.opacity(0.35), radius: 14, y: 6)
                .accessibilityHidden(true)
            Text("Drinkly")
                .font(.system(size: 34, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.navy)
                .accessibilityAddTraits(.isHeader)
        }
    }

    private var card: some View {
        VStack(spacing: 18) {
            Text(mode == .register ? "Create your account" : "Welcome back")
                .font(.title2.weight(.semibold))
                .foregroundStyle(Theme.ink)
                .frame(maxWidth: .infinity, alignment: .leading)

            if mode == .login || showEmailForm {
                emailForm
                    .transition(.opacity.combined(with: .move(edge: .top)))
            } else {
                Button {
                    showEmailForm = true
                    focus = .email
                } label: {
                    Label("Sign up with email", systemImage: "envelope.fill")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .prominentCapsuleButton()
                .disabled(busy != nil)
            }

            OrDivider()

            VStack(spacing: 10) {
                ForEach([SignInMethod.google, .discord, .facebook], id: \.self) { provider in
                    ProviderButton(provider: provider, busy: busy == provider) { signIn(with: provider) }
                        .disabled(busy != nil)
                }
            }

            VStack(spacing: 8) {
                Text(mode == .register ? "Already have an account?" : "New to Drinkly?")
                    .font(.subheadline)
                    .foregroundStyle(Theme.muted)
                Button {
                    mode = mode == .register ? .login : .register
                    password = ""
                } label: {
                    Text(mode == .register ? "Log in" : "Create an account")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .secondaryCapsuleButton()
                .disabled(busy != nil)
            }
            .padding(.top, 4)
        }
        .padding(22)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 28))
        .shadow(color: Theme.shadow.opacity(0.12), radius: 20, y: 8)
    }

    private var emailForm: some View {
        VStack(spacing: 10) {
            InputField(placeholder: "Email", text: $email, icon: "envelope.fill",
                       contentType: .username, keyboard: .emailAddress)
                .focused($focus, equals: .email)
                .submitLabel(.next)
                .onSubmit { focus = .password }
            InputField(placeholder: "Password", text: $password, icon: "lock.fill", secure: true,
                       contentType: mode == .register ? .newPassword : .password,
                       hint: mode == .register ? "At least 8 characters" : nil)
                .focused($focus, equals: .password)
                .submitLabel(.go)
                .onSubmit(submitEmail)

            Button(action: submitEmail) {
                ZStack {
                    Text(mode == .register ? "Create account" : "Log in").opacity(busy == .email ? 0 : 1)
                    if busy == .email { ProgressView().tint(.white) }
                }
                .font(.headline)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
            }
            .prominentCapsuleButton()
            .disabled(email.isEmpty || password.isEmpty || busy != nil)
            .padding(.top, 6)
        }
    }

    private func submitEmail() {
        guard !email.isEmpty, !password.isEmpty, busy == nil else { return }
        busy = .email
        focus = nil
        Task {
            defer { busy = nil }
            do {
                let email = email.trimmingCharacters(in: .whitespaces)
                if mode == .register {
                    try await model.register(email: email, password: password)
                } else {
                    try await model.login(email: email, password: password)
                }
            } catch {
                model.showFailure(error)
            }
        }
    }

    /// Signs in on the provider's page in a browser sheet; the backend sends it back to `drinkly://auth`.
    private func signIn(with provider: SignInMethod) {
        busy = provider
        Task {
            defer { busy = nil }
            do {
                let callback = try await webAuthenticationSession.authenticate(
                    using: model.ssoStartURL(provider),
                    callbackURLScheme: "drinkly",
                    preferredBrowserSession: .ephemeral
                )
                try await model.finishSso(callback)
            } catch let error as ASWebAuthenticationSessionError where error.code == .canceledLogin {
                // closed by the user
            } catch {
                model.showFailure(error)
            }
        }
    }
}

/// "Continue with Google" and the like: white capsule with the provider's mark at the same spot on the left
/// in every button, so the marks line up, and the text centered.
private struct ProviderButton: View {
    let provider: SignInMethod
    let busy: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text("Continue with \(provider.title)")
                .font(.body.weight(.semibold))
                .foregroundStyle(Theme.ink)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .padding(.horizontal, 52) // clear of the mark and the spinner
                .frame(maxWidth: .infinity)
                .padding(.vertical, 13)
                .overlay(alignment: .leading) {
                    ProviderMark(provider: provider)
                        .frame(width: 22, height: 22)
                        .padding(.leading, 20)
                }
                .background(Theme.card, in: Capsule())
            .overlay(Capsule().stroke(Theme.line, lineWidth: 1.5))
            .overlay(alignment: .trailing) {
                if busy { ProgressView().padding(.trailing, 18) }
            }
        }
        .buttonStyle(.pressable)
    }
}

/// The provider's logo.
private struct ProviderMark: View {
    let provider: SignInMethod

    var body: some View {
        switch provider {
        case .google:
            Image("GoogleLogo").resizable().scaledToFit()
        case .discord:
            Image("DiscordLogo").resizable().scaledToFit()
        case .facebook:
            Image("FacebookLogo").resizable().scaledToFit()
        case .email:
            Image(systemName: "envelope.fill").foregroundStyle(Theme.blue)
        case .guest:
            EmptyView()
        }
    }
}
