import Foundation
import SwiftUI

/// App state shared by all screens: the account, settings, drinks from the backend and the bottle.
@MainActor
final class AppModel: ObservableObject {

    @Published var settings: AppSettings {
        didSet { settingsChanged(from: oldValue) }
    }
    /// The signed-in user; nil when signed out.
    @Published private(set) var account: Account? {
        didSet { saveAccount() }
    }
    /// The name a sign-on provider knows, to prefill onboarding.
    @Published private(set) var suggestedName: String?
    @Published private(set) var entries: [DrinkEntry] = []
    @Published private(set) var isLive = false
    @Published private(set) var errorMessage: String?
    /// The bottle as the connection reports it, with the names the user gave the bottles.
    @Published private(set) var bottle = BottleState()
    private var reportedBottle = BottleState()
    private var bottleNicknames = BottleNicknames.load()
    /// The selected tab, so other screens can switch to one (Today's bottle pill opens Profile).
    @Published var tab = Tab.today
    /// After signing up (and naming the account) or logging in, the app offers to connect a bottle before
    /// showing the tabs.
    @Published private(set) var bottleSetupPending = UserDefaults.standard.bool(forKey: AppModel.bottleSetupKey) {
        didSet {
            UserDefaults.standard.set(bottleSetupPending, forKey: Self.bottleSetupKey)
            bottleConnection.autoChoose = !bottleSetupPending
        }
    }
    /// Set by Today's bottle pill; Profile then scrolls to the bottle and clears it.
    @Published var showBottleRequest: UUID?

    func showBottle() {
        showBottleRequest = UUID()
        tab = .profile
    }
    @Published private(set) var now = Date.now
    @Published var toast: String?
    /// Success or failure of signing in and the like, shown at the top.
    @Published private(set) var banner: Banner?
    /// A drink that was just saved, for the "Added 0.25 L · Undo" notice at the top.
    @Published private(set) var added: AddedDrink?
    /// Changes every time the app comes to the foreground; Today then counts its number up once.
    @Published private(set) var introRequest = UUID()
    /// The request Today has already played, so switching tabs doesn't replay it.
    @Published var introPlayed: UUID?
    /// Goal changes over time, oldest first.
    @Published private(set) var goalHistory: [GoalChange] = []
    /// The first time the app was opened today, used to detect when the day started.
    @Published private(set) var firstActive: Date?

    #if targetEnvironment(simulator)
    // The iOS Simulator has no Bluetooth
    private let bottleConnection: BottleConnection = SimulatedBottle()
    #else
    private let bottleConnection: BottleConnection = BluetoothBottle()
    #endif
    private var liveTask: Task<Void, Never>?
    private var clockTask: Task<Void, Never>?
    private var toastTask: Task<Void, Never>?
    private var bannerTask: Task<Void, Never>?
    private var addedTask: Task<Void, Never>?

    private static let settingsKey = "settings"
    private static let goalHistoryKey = "goalHistory"
    private static let firstActiveKey = "firstActive"
    private static let batteryWarnedKey = "batteryWarned"
    private static let accountKey = "account"
    private static let tokenKey = "sessionToken"
    private static let bottleSetupKey = "bottleSetupPending"

    /// The session token, kept in the Keychain.
    private var token: String? {
        didSet { Keychain.save(token, for: Self.tokenKey) }
    }

    init() {
        if let data = UserDefaults.standard.data(forKey: Self.settingsKey),
           let saved = try? JSONDecoder().decode(AppSettings.self, from: data) {
            settings = saved
        } else {
            settings = AppSettings()
        }
        let defaults = UserDefaults.standard
        if let data = defaults.data(forKey: Self.goalHistoryKey),
           let saved = try? JSONDecoder().decode([GoalChange].self, from: data), !saved.isEmpty {
            goalHistory = saved
        } else {
            goalHistory = [GoalChange(day: Hydration.sinceAlways, goalMl: settings.goalMl)]
        }
        firstActive = defaults.object(forKey: Self.firstActiveKey) as? Date
        if let token = Keychain.read(Self.tokenKey), let data = defaults.data(forKey: Self.accountKey),
           let saved = try? JSONDecoder().decode(Account.self, from: data) {
            self.token = token
            account = saved
        } else {
            // A token without its account is of no use (observers don't run in init, so remove it here)
            Keychain.save(nil, for: Self.tokenKey)
        }
        markActive()

        // During onboarding the user picks the bottle, nothing connects by itself
        bottleConnection.autoChoose = !bottleSetupPending
        bottleConnection.onStateChange = { [weak self] state in
            guard let self else { return }
            reportedBottle = state
            bottle = withNicknames(state)
            checkBattery(state)
        }
        // Sips measured by the bottle go straight to the backend
        bottleConnection.onSip = { [weak self] sip in
            // Sips the bottle stored while out of range keep the time they were taken
            let takenAt = sip.takenAt < .now - 60 ? sip.takenAt : nil
            self?.addDrink(milliliters: sip.milliliters, at: takenAt, fromBottle: true)
        }
        bottleConnection.connect()

        startLiveUpdates()
        clockTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(60))
                self?.now = .now
            }
        }
    }

    // MARK: Derived values

    private var api: DrinklyAPI { DrinklyAPI(baseUrl: settings.backendUrl, token: token) }
    var totals: [Date: Int] { Hydration.dailyTotals(entries) }
    var todayMl: Int { totals[Calendar.current.startOfDay(for: now)] ?? 0 }
    /// Share of the goal, may go above 1.
    var progress: Double { Double(todayMl) / Double(settings.goalMl) }
    var streak: Int { Hydration.streak(totals: totals, goal: goal(on:), today: now) }
    var longestStreak: Int { Hydration.longestStreak(totals: totals, goal: goal(on:)) }
    var dayStart: Date {
        Hydration.dayStart(now: now, wakeHour: settings.wakeHour, detectWakeUp: settings.startOnWakeUp,
                           firstActive: firstActive, entries: entries)
    }
    var expectedMl: Int {
        Hydration.expected(by: now, goalMl: settings.goalMl, start: dayStart, sleepHour: settings.sleepHour)
    }
    var message: HydrationMessage {
        Hydration.message(todayMl: todayMl, goalMl: settings.goalMl, expectedMl: expectedMl,
                          lastHourMl: Hydration.lastHour(entries, now: now), streak: streak)
    }
    var status: HydrationStatus { message.status }

    /// The goal that applied on `day` (the current one for today).
    func goal(on day: Date) -> Int {
        Hydration.goal(on: Calendar.current.startOfDay(for: day), history: goalHistory, fallback: settings.goalMl)
    }

    // MARK: Actions

    func refresh() {
        now = .now
        markActive()
        Task {
            await load()
            await refreshAccount()
            await loadBottleNames()
        }
    }

    /// Pulled down on Today: the drinks from the backend, and the bottle's connection and fill level.
    func pullToRefresh() async {
        bottleConnection.refresh()
        now = .now
        markActive()
        await load()
        await refreshAccount()
        await loadBottleNames()
    }

    /// Called when the app comes back to the foreground.
    func requestIntro() {
        introRequest = UUID()
    }

    func addDrink(milliliters: Int, at takenAt: Date? = nil, fromBottle: Bool = false) {
        guard isSignedIn else { return }
        Task {
            do {
                let entry = try await api.add(milliliters: milliliters, at: takenAt)
                await load()
                showAdded(AddedDrink(entry: entry, fromBottle: fromBottle))
            } catch {
                show("Couldn't save the drink.")
            }
        }
    }

    /// Takes back a drink from the notice, quietly unless it fails.
    func undo(_ drink: AddedDrink) {
        addedTask?.cancel()
        withAnimation(.snappy) { added = nil }
        Task {
            do {
                try await api.delete(id: drink.entry.id)
                await load()
            } catch {
                show("Couldn't undo the drink.")
            }
        }
    }

    func deleteDrink(_ entry: DrinkEntry) {
        Task {
            do {
                try await api.delete(id: entry.id)
                await load()
                show("Removed \(Liters.text(entry.milliliters))")
            } catch {
                show("Couldn't remove the drink.")
            }
        }
    }

    func toggleBottle() {
        if bottle.link == .disconnected {
            bottleConnection.connect()
        } else {
            bottleConnection.disconnect()
        }
    }

    /// Only the simulated bottle can be told to report a sip; a real one is drunk from.
    var canSimulateSips: Bool { bottleConnection is SimulatedBottle }
    var canRingBottle: Bool { bottleConnection is BluetoothBottle }

    /// Gives the current bottle a name of the user's; an empty name goes back to the bottle's own.
    func renameBottle(_ name: String) {
        guard let id = reportedBottle.id else { return }
        let key = BottleNicknames.key(id: id, name: reportedBottle.name)
        let trimmed = String(name.trimmingCharacters(in: .whitespaces).prefix(BottleNicknames.maxLength))
        let nickname = trimmed.isEmpty || trimmed == reportedBottle.name ? nil : trimmed
        bottleNicknames[key] = nickname
        BottleNicknames.save(bottleNicknames)
        bottle = withNicknames(reportedBottle)
        // Kept with the account, so the name shows on every phone
        let api = api
        Task {
            do {
                try await api.setBottleName(nickname, for: key)
            } catch {
                showBanner(.failure, "The name is only saved on this phone for now.")
            }
        }
    }

    /// The account's bottle names from the backend; the local copy is used while offline.
    private func loadBottleNames() async {
        guard isSignedIn, let names = try? await api.bottleNames() else { return }
        bottleNicknames = names
        BottleNicknames.save(names)
        bottle = withNicknames(reportedBottle)
    }

    private func withNicknames(_ state: BottleState) -> BottleState {
        var state = state
        state.nickname = state.id.flatMap { bottleNicknames[BottleNicknames.key(id: $0, name: state.name)] }
        state.nearby = state.nearby.map { bottle in
            var bottle = bottle
            bottle.nickname = bottleNicknames[BottleNicknames.key(id: bottle.id, name: bottle.name)]
            return bottle
        }
        return state
    }

    /// Connects to `bottle` and remembers it as the user's own.
    func chooseBottle(_ bottle: NearbyBottle) {
        bottleConnection.choose(bottle)
    }

    /// While the Bottle tab is open, the app keeps listing the bottles in range.
    func setBottleDiscovery(_ on: Bool) {
        bottleConnection.discovering = on
    }

    func simulateSip(milliliters: Int) {
        (bottleConnection as? SimulatedBottle)?.simulateSip(milliliters: milliliters)
    }

    func ringBottle() {
        (bottleConnection as? BluetoothBottle)?.ring()
    }

    func sendTestReminder() {
        Task { await ReminderScheduler.sendTest(todayMl: todayMl, goalMl: settings.goalMl) }
    }

    // MARK: Account

    var isSignedIn: Bool { account != nil }

    func register(email: String, password: String) async throws {
        signedIn(try await api.register(email: email, password: password))
        showBanner(.success, "Account created. Welcome to Drinkly!")
    }

    func login(email: String, password: String) async throws {
        signedIn(try await api.login(email: email, password: password))
        bottleSetupPending = true
        showBanner(.success, welcome)
    }

    /// Where the browser starts a sign-in with Google, Discord or Facebook.
    func ssoStartURL(_ provider: SignInMethod) throws -> URL {
        try api.ssoStartURL(provider)
    }

    /// Finishes a sign-in in the browser; `url` is `drinkly://auth?code=…` or `?error=…`.
    func finishSso(_ url: URL) async throws {
        let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        if let error = items.first(where: { $0.name == "error" })?.value {
            if error == "cancelled" { return }
            throw DrinklyAPI.ServerError(message: error)
        }
        guard let code = items.first(where: { $0.name == "code" })?.value else {
            throw DrinklyAPI.ServerError(message: "Signing in didn't work. Please try again.")
        }
        signedIn(try await api.exchange(code: code))
        bottleSetupPending = true
        showBanner(.success, account?.name == nil ? "Signed in with \(account?.signInMethod.title ?? "")." : welcome)
    }

    /// Names a new account during onboarding; connecting a bottle comes next.
    func setName(_ name: String) async throws {
        let named = try await api.updateProfile(name: name)
        bottleSetupPending = true
        account = named
        suggestedName = nil
    }

    /// Ends onboarding, with or without a bottle.
    func finishBottleSetup() {
        bottleSetupPending = false
    }

    /// Leaves out what is nil; only possible after signing in with email.
    func updateProfile(name: String?, email: String?) async throws {
        account = try await api.updateProfile(name: name, email: email)
    }

    func changePassword(current: String, new: String) async throws {
        try await api.changePassword(current: current, new: new)
    }

    /// Deletes the account on the server, then forgets it here like a logout.
    func deleteAccount() async throws {
        try await api.deleteAccount()
        signedOut()
        showBanner(.success, "Your account was deleted.")
    }

    func logout() {
        let api = api
        Task { try? await api.logout() }
        signedOut()
        showBanner(.success, "You're logged out.")
    }

    func showBanner(_ kind: Banner.Kind, _ message: String) {
        bannerTask?.cancel()
        banner = Banner(kind: kind, message: message)
        AccessibilityNotification.Announcement(message).post()
        bannerTask = Task {
            try? await Task.sleep(for: .seconds(kind == .success ? 3 : 4.5))
            guard !Task.isCancelled else { return }
            banner = nil
        }
    }

    /// Says what went wrong in words people understand.
    func showFailure(_ error: Error) {
        let message = switch error {
        case let error as DrinklyAPI.ServerError: error.message
        case is URLError: "Can't reach the server. Check its address under Developer Settings."
        default: error.localizedDescription
        }
        showBanner(.failure, message)
    }

    func dismissBanner() {
        bannerTask?.cancel()
        banner = nil
    }

    private var welcome: String {
        account?.name.map { "Welcome back, \($0)!" } ?? "Welcome back!"
    }

    // MARK: Internals

    private func signedIn(_ response: DrinklyAPI.AuthResponse) {
        token = response.token
        account = response.user
        suggestedName = response.suggestedName
        startLiveUpdates()
        Task { await loadBottleNames() }
    }

    /// Forgets the session, e.g. after signing out or when the backend no longer accepts it.
    private func signedOut(message: String? = nil) {
        liveTask?.cancel()
        liveTask = nil
        token = nil
        account = nil
        suggestedName = nil
        entries = []
        isLive = false
        errorMessage = nil
        tab = .today
        bottleSetupPending = false
        // Bottle names belong to the account
        bottleNicknames = [:]
        BottleNicknames.save([:])
        bottle = withNicknames(reportedBottle)
        if let message { showBanner(.failure, message) }
    }

    private func refreshAccount() async {
        guard isSignedIn else { return }
        do {
            account = try await api.me()
        } catch let error as DrinklyAPI.ServerError where error.isUnauthorized {
            signedOut(message: "Please sign in again.")
        } catch {}
    }

    private func saveAccount() {
        let data = account.flatMap { try? JSONEncoder().encode($0) }
        UserDefaults.standard.set(data, forKey: Self.accountKey)
    }

    private func checkBattery(_ state: BottleState) {
        guard state.link == .connected, let percent = state.batteryPercent else { return }
        let defaults = UserDefaults.standard
        let warned = defaults.object(forKey: Self.batteryWarnedKey) as? Int
        let result = BatteryWarning.check(percent: percent, charging: state.charging, warned: warned)
        if result.warned != warned {
            defaults.set(result.warned, forKey: Self.batteryWarnedKey)
        }
        if let level = result.warn {
            Task { await ReminderScheduler.sendBatteryWarning(level: level, percent: percent) }
        }
    }

    private func settingsChanged(from old: AppSettings) {
        if let data = try? JSONEncoder().encode(settings) {
            UserDefaults.standard.set(data, forKey: Self.settingsKey)
        }
        if old.goalMl != settings.goalMl {
            goalHistory = Hydration.recordGoal(settings.goalMl, on: Calendar.current.startOfDay(for: .now), in: goalHistory)
            if let data = try? JSONEncoder().encode(goalHistory) {
                UserDefaults.standard.set(data, forKey: Self.goalHistoryKey)
            }
        }
        if old.backendUrl != settings.backendUrl && isSignedIn {
            startLiveUpdates()
        }
        if old.reminderPlan != settings.reminderPlan && settings.reminderPlan != .off {
            Task { await ReminderScheduler.requestPermission() }
        }
        rescheduleReminders()
    }

    /// Loads the drinks and then follows the backend's live stream, reconnecting when it drops.
    private func startLiveUpdates() {
        liveTask?.cancel()
        entries = []
        liveTask = Task { [weak self] in
            while !Task.isCancelled {
                guard let api = self?.api, api.token != nil else { return }
                do {
                    try await api.listen { [weak self] _ in
                        self?.isLive = true
                        await self?.load()
                    }
                } catch {}
                self?.isLive = false
                await self?.load()
                try? await Task.sleep(for: .seconds(3))
            }
        }
    }

    private func load() async {
        guard isSignedIn else { return }
        let settings = settings
        do {
            entries = try await api.drinks().sorted { $0.timestamp > $1.timestamp }
            errorMessage = nil
        } catch is CancellationError {
            return
        } catch let error as DrinklyAPI.ServerError where error.isUnauthorized {
            signedOut(message: "Please sign in again.")
            return
        } catch {
            errorMessage = "Can't reach the backend at \(settings.backendUrl)"
        }
        rescheduleReminders()
    }

    /// Remembers the first time the app is used each day, as a sign that you got up.
    private func markActive() {
        let now = Date.now
        let calendar = Calendar.current
        if let firstActive, calendar.isDate(firstActive, inSameDayAs: now) { return }
        guard calendar.component(.hour, from: now) >= Hydration.earliestDayStartHour else { return }
        firstActive = now
        UserDefaults.standard.set(now, forKey: Self.firstActiveKey)
    }

    private func rescheduleReminders() {
        let settings = settings
        let todayMl = todayMl
        let dayStart = dayStart
        Task { await ReminderScheduler.reschedule(settings: settings, todayMl: todayMl, dayStart: dayStart) }
    }

    private func showAdded(_ drink: AddedDrink) {
        addedTask?.cancel()
        withAnimation(.snappy) { added = drink }
        addedTask = Task {
            try? await Task.sleep(for: .seconds(4))
            guard !Task.isCancelled else { return }
            withAnimation(.snappy) { added = nil }
        }
    }

    private func show(_ message: String) {
        toastTask?.cancel()
        withAnimation { toast = message }
        toastTask = Task {
            try? await Task.sleep(for: .seconds(2.5))
            guard !Task.isCancelled else { return }
            withAnimation { toast = nil }
        }
    }
}
