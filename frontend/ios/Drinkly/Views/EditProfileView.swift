import SwiftUI

/// Opened from Profile: change name, email and password, or delete the account. The email only after
/// signing in with email; the password needs the current one.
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
    @State private var deleteState = FormState.idle
    @State private var explainDelete = false
    @State private var confirmDelete = false
    @State private var showPassword = false

    var body: some View {
        NavigationStack {
            ScrollView {
                if let account = model.account {
                    VStack(spacing: 14) {
                        Card(title: "Profile") {
                            profileForm(account)
                        }
                        if account.hasPassword {
                            if showPassword {
                                Card(title: "Password") {
                                    passwordForm
                                }
                            } else {
                                Button("Change password") { showPassword = true }
                                    .fontWeight(.semibold)
                                    .foregroundStyle(Theme.blue)
                                    .padding(.vertical, 8)
                            }
                        }
                        deleteLink(account)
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
        .animation(.default, value: deleteState)
        .animation(.default, value: showPassword)
    }

    // MARK: Profile

    private func profileChanged(_ account: Account) -> Bool {
        let name = name.trimmingCharacters(in: .whitespaces)
        let email = email.trimmingCharacters(in: .whitespaces)
        return (!name.isEmpty && name != account.name)
            || (account.canChangeEmail && !email.isEmpty && email != account.email)
    }

    @ViewBuilder
    private func profileForm(_ account: Account) -> some View {
        InputField(placeholder: "Name", text: $name, icon: "person.fill",
                   contentType: .givenName, capitalization: .words)
        if account.canChangeEmail {
            InputField(placeholder: "Email", text: $email, icon: "envelope.fill",
                       contentType: .emailAddress, keyboard: .emailAddress)
        } else {
            lockedEmail(account)
        }
        status(profileState, saved: "Saved")
        Button {
            saveProfile(account)
        } label: {
            progressLabel("Save changes", busy: profileState == .saving)
        }
        .prominentCapsuleButton(size: .regular)
        .disabled(!profileChanged(account) || profileState == .saving)
    }

    /// After Google, Discord or Facebook the email is the one the provider confirmed, so it can't be edited.
    @ViewBuilder
    private func lockedEmail(_ account: Account) -> some View {
        row("Email", account.email ?? "–")
        Label("Signed in with \(account.signInMethod.title), so your email comes from there and can't be changed.",
              systemImage: "lock.fill")
            .font(.footnote)
            .foregroundStyle(Theme.muted)
            .frame(maxWidth: .infinity, alignment: .leading)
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
                    email: !account.canChangeEmail || email.isEmpty || email == account.email ? nil : email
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

    // MARK: Delete account

    /// A red link that asks twice: first what deleting means, then whether they are really sure.
    /// The harmless choice is the cancel button, which iOS puts on the left.
    @ViewBuilder
    private func deleteLink(_ account: Account) -> some View {
        VStack(spacing: 8) {
            Button {
                explainDelete = true
            } label: {
                ZStack {
                    Text("Delete account").opacity(deleteState == .saving ? 0 : 1)
                    if deleteState == .saving { ProgressView().tint(Theme.red) }
                }
                .fontWeight(.semibold)
                .foregroundStyle(Theme.red)
                .padding(.vertical, 8)
            }
            .disabled(deleteState == .saving)
            if case .failed(let message) = deleteState {
                FormError(message: message)
            }
        }
        .frame(maxWidth: .infinity)
        .alert("Delete your account?", isPresented: $explainDelete) {
            Button("Keep account", role: .cancel) {}
            Button("Continue", role: .destructive) { confirmDelete = true }
        } message: {
            Text(deleteExplanation(account))
        }
        .alert("Are you really sure?", isPresented: $confirmDelete) {
            Button("Cancel", role: .cancel) {}
            Button("Delete", role: .destructive, action: deleteAccount)
        } message: {
            Text("\(account.email ?? account.name ?? "Your account") and all its data will be deleted right now. This can't be undone.")
        }
    }

    private func deleteExplanation(_ account: Account) -> String {
        let signIn = account.signInMethod == .email ? ""
            : " The link to your \(account.signInMethod.title) account is removed as well."
        return "Your account is deleted for good, not just deactivated: your profile, every drink you logged "
            + "and the names of your bottles.\(signIn) You're signed out on all your devices, and none "
            + "of it can be restored afterwards."
    }

    private func deleteAccount() {
        deleteState = .saving
        Task {
            do {
                try await model.deleteAccount()
                dismiss()
            } catch {
                deleteState = .failed(error.localizedDescription)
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
