import SwiftUI

/// Opened from Profile: change name, email and password. Name and email only after signing in with email;
/// the password needs the current one.
struct EditProfileView: View {
    private enum FormState: Equatable {
        case idle, saving, saved
        case failed(String)
    }

    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var email = ""
    @State private var currentPassword = ""
    @State private var newPassword = ""
    @State private var profileState = FormState.idle
    @State private var passwordState = FormState.idle

    var body: some View {
        NavigationStack {
            ScrollView {
                if let account = model.account {
                    VStack(spacing: 14) {
                        Card(title: "Profile") {
                            if account.canEditProfile {
                                profileForm(account)
                            } else {
                                readOnlyProfile(account)
                            }
                        }
                        if account.hasPassword {
                            Card(title: "Password") {
                                passwordForm
                            }
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 16)
                }
            }
            .scrollDismissesKeyboard(.interactively)
            .background(Theme.sky.ignoresSafeArea())
            .navigationTitle("Edit Profile")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .onAppear {
            name = model.account?.name ?? ""
            email = model.account?.email ?? ""
        }
        .animation(.default, value: profileState)
        .animation(.default, value: passwordState)
    }

    // MARK: Profile

    private func profileChanged(_ account: Account) -> Bool {
        let name = name.trimmingCharacters(in: .whitespaces)
        let email = email.trimmingCharacters(in: .whitespaces)
        return (!name.isEmpty && name != account.name) || (!email.isEmpty && email != account.email)
    }

    @ViewBuilder
    private func profileForm(_ account: Account) -> some View {
        InputField(placeholder: "Name", text: $name, icon: "person.fill",
                   contentType: .givenName, capitalization: .words)
        InputField(placeholder: "Email", text: $email, icon: "envelope.fill",
                   contentType: .emailAddress, keyboard: .emailAddress)
        status(profileState, saved: "Saved")
        Button {
            saveProfile(account)
        } label: {
            progressLabel("Save changes", busy: profileState == .saving)
        }
        .prominentCapsuleButton(size: .regular)
        .disabled(!profileChanged(account) || profileState == .saving)
    }

    @ViewBuilder
    private func readOnlyProfile(_ account: Account) -> some View {
        row("Name", account.name ?? "–")
        row("Email", account.email ?? "–")
        Label("Signed in with \(account.signInMethod.title). Sign in with email to change your name or email.",
              systemImage: "lock.fill")
            .font(.footnote)
            .foregroundStyle(Theme.muted)
    }

    private func row(_ label: String, _ value: String) -> some View {
        HStack {
            Text(label).foregroundStyle(Theme.muted)
            Spacer()
            Text(value).fontWeight(.semibold).foregroundStyle(Theme.ink)
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }

    private func saveProfile(_ account: Account) {
        let name = name.trimmingCharacters(in: .whitespaces)
        let email = email.trimmingCharacters(in: .whitespaces)
        profileState = .saving
        Task {
            do {
                try await model.updateProfile(
                    name: name.isEmpty || name == account.name ? nil : name,
                    email: email.isEmpty || email == account.email ? nil : email
                )
                profileState = .saved
            } catch {
                profileState = .failed(error.localizedDescription)
            }
        }
    }

    // MARK: Password

    @ViewBuilder
    private var passwordForm: some View {
        InputField(placeholder: "Current password", text: $currentPassword, icon: "lock.fill",
                   secure: true, contentType: .password)
        InputField(placeholder: "New password", text: $newPassword, icon: "lock.rotation",
                   secure: true, contentType: .newPassword, hint: "At least 8 characters")
        status(passwordState, saved: "Password changed. Other devices were signed out.")
        Button(action: changePassword) {
            progressLabel("Change password", busy: passwordState == .saving)
        }
        .prominentCapsuleButton(size: .regular)
        .disabled(currentPassword.isEmpty || newPassword.count < 8 || passwordState == .saving)
    }

    private func changePassword() {
        passwordState = .saving
        Task {
            do {
                try await model.changePassword(current: currentPassword, new: newPassword)
                currentPassword = ""
                newPassword = ""
                passwordState = .saved
            } catch {
                passwordState = .failed(error.localizedDescription)
            }
        }
    }

    // MARK: Shared

    @ViewBuilder
    private func status(_ state: FormState, saved: String) -> some View {
        switch state {
        case .failed(let message):
            FormError(message: message)
        case .saved:
            Label(saved, systemImage: "checkmark.circle.fill")
                .font(.footnote)
                .foregroundStyle(Theme.blue)
                .frame(maxWidth: .infinity, alignment: .leading)
        case .idle, .saving:
            EmptyView()
        }
    }

    private func progressLabel(_ title: String, busy: Bool) -> some View {
        ZStack {
            Text(title).opacity(busy ? 0 : 1)
            if busy { ProgressView().tint(.white) }
        }
        .frame(maxWidth: .infinity)
    }
}
