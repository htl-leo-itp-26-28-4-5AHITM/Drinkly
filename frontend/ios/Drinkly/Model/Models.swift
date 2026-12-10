import Foundation

/// One drink as stored by the backend.
struct DrinkEntry: Identifiable, Hashable {
    let id: Int
    let timestamp: Date
    let milliliters: Int
}

/// How the current session signed in. The email can only be changed after signing in with email.
enum SignInMethod: String, Codable, CaseIterable {
    case email = "EMAIL", google = "GOOGLE", discord = "DISCORD", facebook = "FACEBOOK", guest = "GUEST"

    var title: String {
        switch self {
        case .email: "Email"
        case .google: "Google"
        case .discord: "Discord"
        case .facebook: "Facebook"
        case .guest: "Guest"
        }
    }
}

/// The signed-in user. `name` is nil until onboarding asked for it.
struct Account: Codable, Equatable {
    let id: Int
    var email: String?
    var name: String?
    var signInMethod: SignInMethod
    var hasPassword: Bool

    /// After Google, Discord or Facebook, the email is the one the provider confirmed.
    var canChangeEmail: Bool { signInMethod == .email }

    /// Uses the app without an account: no email or password, and no way to sign in again.
    var isGuest: Bool { signInMethod == .guest }

    /// Up to two letters for the avatar.
    var initials: String {
        let words = (name ?? "").split(separator: " ")
        if words.count > 1 {
            return (words[0].prefix(1) + words[1].prefix(1)).uppercased()
        }
        return (name ?? email ?? "").prefix(2).uppercased()
    }
}

enum ReminderPlan: String, CaseIterable, Identifiable, Codable {
    case off, relaxed, balanced, steady

    var id: String { rawValue }

    var title: String {
        switch self {
        case .off: "Off"
        case .relaxed: "Relaxed"
        case .balanced: "Balanced"
        case .steady: "Steady"
        }
    }

    var intervalHours: Int? {
        switch self {
        case .off: nil
        case .relaxed: 3
        case .balanced: 2
        case .steady: 1
        }
    }

    var symbol: String {
        switch self {
        case .off: "bell.slash.fill"
        case .relaxed: "leaf.fill"
        case .balanced: "scalemass.fill"
        case .steady: "bolt.fill"
        }
    }
}

/// Light or dark colors, or whatever the system uses.
enum Appearance: String, CaseIterable, Identifiable, Codable {
    case system, light, dark

    var id: String { rawValue }

    var title: String {
        switch self {
        case .system: "System"
        case .light: "Light"
        case .dark: "Dark"
        }
    }
}

struct AppSettings: Codable, Equatable {
    var goalMl = 2000
    var weightKg = 70
    // The simulator shares the Mac's network, so localhost reaches the backend there
    var backendUrl = "http://localhost:8080"
    var reminderPlan = ReminderPlan.balanced
    var wakeHour = 7
    var sleepHour = 22
    var onlyWhenBehind = true
    /// Start the day when you get up (first use of the app or bottle) instead of at `wakeHour`.
    var startOnWakeUp = true
    var appearance = Appearance.system

    init() {}

    /// Missing keys fall back to the defaults, so settings saved by older versions still load.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let d = AppSettings()
        goalMl = try c.decodeIfPresent(Int.self, forKey: .goalMl) ?? d.goalMl
        weightKg = try c.decodeIfPresent(Int.self, forKey: .weightKg) ?? d.weightKg
        backendUrl = try c.decodeIfPresent(String.self, forKey: .backendUrl) ?? d.backendUrl
        reminderPlan = try c.decodeIfPresent(ReminderPlan.self, forKey: .reminderPlan) ?? d.reminderPlan
        wakeHour = try c.decodeIfPresent(Int.self, forKey: .wakeHour) ?? d.wakeHour
        sleepHour = try c.decodeIfPresent(Int.self, forKey: .sleepHour) ?? d.sleepHour
        onlyWhenBehind = try c.decodeIfPresent(Bool.self, forKey: .onlyWhenBehind) ?? d.onlyWhenBehind
        startOnWakeUp = try c.decodeIfPresent(Bool.self, forKey: .startOnWakeUp) ?? d.startOnWakeUp
        appearance = try c.decodeIfPresent(Appearance.self, forKey: .appearance) ?? d.appearance
    }
}

/// A short message at the top that confirms something worked or says what went wrong, e.g. after logging in.
struct Banner: Equatable, Identifiable {
    enum Kind { case success, failure }

    let id = UUID()
    let kind: Kind
    let message: String
}

/// A drink that was just saved, by hand or measured by the bottle.
struct AddedDrink: Equatable {
    let entry: DrinkEntry
    let fromBottle: Bool
}

/// The daily goal from `day` on, so past days are judged by the goal that applied back then.
struct GoalChange: Codable, Equatable {
    let day: Date
    let goalMl: Int
}

enum HydrationStatus {
    case goalReached, onTrack, slightlyBehind, behind, tooMuch

    var label: String {
        switch self {
        case .goalReached: "Goal reached"
        case .onTrack: "On track"
        case .slightlyBehind: "A little behind"
        case .behind: "Time for a drink"
        case .tooMuch: "Take it easy"
        }
    }
}

/// The headline on the Today screen: what's going on and what to do next.
struct HydrationMessage: Equatable {
    let status: HydrationStatus
    let title: String
    let detail: String
}
