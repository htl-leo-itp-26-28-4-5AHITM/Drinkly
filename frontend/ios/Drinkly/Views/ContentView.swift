import SwiftUI

enum Tab: CaseIterable {
    case today, activity, reminders, profile

    var title: String {
        switch self {
        case .today: "Today"
        case .activity: "Activity"
        case .reminders: "Reminders"
        case .profile: "Profile"
        }
    }

    var symbol: String {
        switch self {
        case .today: "drop.fill"
        case .activity: "chart.bar.fill"
        case .reminders: "bell.badge.fill"
        case .profile: "person.fill"
        }
    }
}

/// Signed out: the account card. Signed up but not named yet: onboarding. Otherwise the tabs.
struct ContentView: View {
    private enum Stage { case signedOut, naming, bottle, ready }

    @EnvironmentObject private var model: AppModel

    private var stage: Stage {
        guard let account = model.account else { return .signedOut }
        if account.name == nil { return .naming }
        return model.bottleSetupPending ? .bottle : .ready
    }

    var body: some View {
        ZStack {
            switch stage {
            case .signedOut: AuthView().transition(.opacity)
            case .naming: NameOnboardingView().transition(.opacity)
            case .bottle: BottleSetupView().transition(.opacity)
            case .ready: MainTabs().transition(.opacity)
            }
        }
        .animation(.smooth(duration: 0.4), value: stage)
        .overlay(alignment: .top) {
            if let banner = model.banner {
                BannerView(banner: banner) { model.dismissBanner() }
                    .padding(.horizontal, 20)
                    .padding(.top, 8)
                    .transition(.move(edge: .top).combined(with: .opacity))
                    .id(banner.id)
            }
        }
        .animation(.spring(duration: 0.4, bounce: 0.25), value: model.banner)
        .sensoryFeedback(trigger: model.banner) { _, new in
            new.map { $0.kind == .success ? SensoryFeedback.success : SensoryFeedback.error }
        }
        .overlay(alignment: .bottom) {
            if let toast = model.toast {
                Label {
                    Text(toast).foregroundStyle(Theme.ink)
                } icon: {
                    Image(systemName: "drop.fill").foregroundStyle(Theme.blue)
                }
                .font(.subheadline.weight(.semibold))
                .padding(.horizontal, 16)
                .padding(.vertical, 11)
                .glassSurface(in: Capsule())
                .padding(.bottom, 64) // above the tab bar
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
    }
}

private struct MainTabs: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        // The system tab bar: Liquid Glass on iOS 26
        TabView(selection: $model.tab) {
            ForEach(Tab.allCases, id: \.self) { tab in
                page(tab)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(Theme.sky.ignoresSafeArea())
                    // Icons only; VoiceOver still reads the name
                    .tabItem { Image(systemName: tab.symbol).accessibilityLabel(tab.title) }
                    .tag(tab)
            }
        }
        .tint(Theme.blue)
        .overlay(alignment: .top) {
            if let added = model.added {
                AddedNotice(drink: added) { model.undo(added) }
                    .padding(.top, 8)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
    }

    @ViewBuilder
    private func page(_ tab: Tab) -> some View {
        switch tab {
        case .today: TodayView()
        case .activity: ActivityView()
        case .reminders: RemindersView()
        case .profile: ProfileView()
        }
    }
}

/// Small pill from the top after a drink was saved, with a plain-text "Undo".
private struct AddedNotice: View {
    let drink: AddedDrink
    let onUndo: () -> Void

    var body: some View {
        let amount = Liters.text(drink.entry.milliliters)
        HStack(spacing: 6) {
            Image(systemName: "drop.fill")
                .font(.footnote)
                .foregroundStyle(Theme.blue)
            Text(drink.fromBottle ? "Synced \(amount)" : "Added \(amount)")
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Theme.ink)
            Button("Undo", action: onUndo)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(Theme.blue)
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .contentShape(Rectangle())
                .buttonStyle(.plain)
        }
        .padding(.leading, 14)
        .glassSurface(in: Capsule(), shadowRadius: 8)
        .accessibilityElement(children: .combine)
        .accessibilityAction(named: "Undo", onUndo)
    }
}

/// The success or failure message at the top; tap to close it early.
private struct BannerView: View {
    let banner: Banner
    let onTap: () -> Void

    var body: some View {
        let success = banner.kind == .success
        Button(action: onTap) {
            HStack(spacing: 10) {
                Image(systemName: success ? "checkmark.circle.fill" : "exclamationmark.circle.fill")
                    .font(.title3)
                    .foregroundStyle(success ? Theme.green : Theme.red)
                Text(banner.message)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Theme.ink)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .glassSurface(in: RoundedRectangle(cornerRadius: 22))
        }
        .buttonStyle(.plain)
        .accessibilityHint("Closes the message")
    }
}
