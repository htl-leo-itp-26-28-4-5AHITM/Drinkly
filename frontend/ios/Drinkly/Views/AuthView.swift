import AuthenticationServices
import SwiftUI

/// The first screen when signed out: a card to create an account with email or Google, Apple or Facebook,
/// which turns into a login form behind "Already have an account?".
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
    @State private var error: String?
    @State private var showServer = false
    @FocusState private var focus: Field?

    var body: some View {
        GeometryReader { geo in
            ZStack {
                HydrationScene(fill: 0.3, water: HydrationStatus.onTrack.water, topInset: geo.safeAreaInsets.top)
                    .ignoresSafeArea()

                ScrollView {
                    VStack(spacing: 28) {
                        header
                        card
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 24)
                    .frame(maxWidth: 480)
                    .frame(maxWidth: .infinity, minHeight: geo.size.height)
                }
                .scrollDismissesKeyboard(.interactively)
            }
        }
        .overlay(alignment: .topTrailing) {
            Button {
                showServer = true
            } label: {
                Image(systemName: "gearshape.fill")
                    .foregroundStyle(Theme.muted)
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel("Server settings")
            .padding(.trailing, 8)
        }
        .sheet(isPresented: $showServer) {
            ServerSettingsSheet()
                .presentationDetents([.height(220)])
                .presentationDragIndicator(.visible)
        }
        .animation(.snappy, value: mode)
        .animation(.snappy, value: showEmailForm)
        .animation(.default, value: error)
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

            if let error {
                FormError(message: error)
            }

            OrDivider()

            VStack(spacing: 10) {
                ForEach([SignInMethod.google, .apple, .facebook], id: \.self) { provider in
                    ProviderButton(provider: provider, busy: busy == provider) { signIn(with: provider) }
                        .disabled(busy != nil)
                }
            }

            Button {
                mode = mode == .register ? .login : .register
                error = nil
                password = ""
            } label: {
                Group {
                    if mode == .register {
                        Text("Already have an account? ") + Text("Log in").fontWeight(.semibold).foregroundColor(Theme.blue)
                    } else {
                        Text("New to Drinkly? ") + Text("Create an account").fontWeight(.semibold).foregroundColor(Theme.blue)
                    }
                }
                .font(.subheadline)
                .foregroundStyle(Theme.muted)
                .padding(.vertical, 6)
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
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
            InputField(placeholder: mode == .register ? "Password (at least 8 characters)" : "Password",
                       text: $password, icon: "lock.fill", secure: true,
                       contentType: mode == .register ? .newPassword : .password)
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
        error = nil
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
                self.error = error.localizedDescription
            }
        }
    }

    /// Signs in on the provider's page in a browser sheet; the backend sends it back to `drinkly://auth`.
    private func signIn(with provider: SignInMethod) {
        error = nil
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
                self.error = error.localizedDescription
            }
        }
    }
}

/// "Continue with Google" and the like: white capsule with the provider's mark.
private struct ProviderButton: View {
    let provider: SignInMethod
    let busy: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                ProviderMark(provider: provider)
                    .frame(width: 22, height: 22)
                Text("Continue with \(provider.title)")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(Theme.ink)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 13)
            .background(Theme.card, in: Capsule())
            .overlay(Capsule().stroke(Theme.line, lineWidth: 1.5))
            .overlay(alignment: .trailing) {
                if busy { ProgressView().padding(.trailing, 18) }
            }
        }
        .buttonStyle(.pressable)
    }
}

/// A simple stand-in for each provider's logo.
private struct ProviderMark: View {
    let provider: SignInMethod

    var body: some View {
        switch provider {
        case .google:
            Text("G")
                .font(.system(size: 20, weight: .bold, design: .rounded))
                .foregroundStyle(AngularGradient(
                    colors: [Color(hex: 0xEA4335), Color(hex: 0xFBBC05), Color(hex: 0x34A853),
                             Color(hex: 0x4285F4), Color(hex: 0xEA4335)],
                    center: .center
                ))
        case .apple:
            Image(systemName: "apple.logo")
                .font(.system(size: 19, weight: .medium))
                .foregroundStyle(Theme.ink)
        case .facebook:
            Text("f")
                .font(.system(size: 17, weight: .bold))
                .foregroundStyle(.white)
                .frame(width: 22, height: 22)
                .background(Color(hex: 0x1877F2), in: Circle())
        case .email:
            Image(systemName: "envelope.fill").foregroundStyle(Theme.blue)
        }
    }
}

/// The backend address, reachable before signing in, since a phone needs the computer's address.
struct ServerSettingsSheet: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Server")
                .font(.headline)
                .foregroundStyle(Theme.ink)
            CommitTextField(value: model.settings.backendUrl, isURL: true) { model.settings.backendUrl = $0 }
        }
        .padding(24)
        .frame(maxHeight: .infinity, alignment: .top)
        .background(Theme.card)
    }
}
