import Foundation

/// Talks to the Quarkus backend: accounts (`/auth`, `/me`), drinks (`/drinks`) and their live stream.
/// Everything but signing in needs the session `token`.
struct DrinklyAPI {
    let baseUrl: String
    var token: String?

    struct ServerError: LocalizedError {
        let message: String
        var status = 0
        var errorDescription: String? { message }
        /// The session ended or was never valid, so the app has to sign in again.
        var isUnauthorized: Bool { status == 401 }

        /// For an answer without a message of its own: what went wrong, without status codes.
        static func plainMessage(status: Int) -> String {
            switch status {
            case 401: "Please sign in again."
            case 403: "You can't do that with this account."
            case 408, 504: "The server took too long to answer. Please try again."
            case 429: "Too many tries. Please wait a moment."
            case 500...599: "Drinkly is having trouble right now. Please try again later."
            default: "Something went wrong. Please try again."
            }
        }
    }

    /// What the backend answers to signing in or registering.
    struct AuthResponse: Decodable {
        let token: String
        let user: Account
        /// From Google, Discord or Facebook, to prefill onboarding.
        let suggestedName: String?
    }

    private struct Credentials: Encodable {
        let email: String
        let password: String
    }

    private struct ProfileChange: Encodable {
        let name: String?
        let email: String?
    }

    private struct PasswordChange: Encodable {
        let currentPassword: String
        let newPassword: String
    }

    private struct Drink: Decodable {
        let id: Int
        let amountMl: Int
        let takenAt: String
    }

    private struct NewDrink: Encodable {
        let amountMl: Int
        /// Left out to let the server use its own time.
        let takenAt: String?
    }

    // MARK: Account

    func register(email: String, password: String) async throws -> AuthResponse {
        try await decode(send(json("POST", "/auth/register", Credentials(email: email, password: password))))
    }

    func login(email: String, password: String) async throws -> AuthResponse {
        try await decode(send(json("POST", "/auth/login", Credentials(email: email, password: password))))
    }

    /// A guest account; this session is the only way into it.
    func guest() async throws -> AuthResponse {
        try await decode(send(request("POST", "/auth/guest")))
    }

    /// Where the app sends the browser to sign in with a provider.
    func ssoStartURL(_ provider: SignInMethod) throws -> URL {
        try request("GET", "/auth/sso/\(provider.rawValue.lowercased())/start").url!
    }

    /// Trades the one-time code from the browser sign-in for a session.
    func exchange(code: String) async throws -> AuthResponse {
        struct Exchange: Encodable { let code: String }
        return try await decode(send(json("POST", "/auth/sso/exchange", Exchange(code: code))))
    }

    func logout() async throws {
        _ = try await send(request("POST", "/auth/logout"))
    }

    func me() async throws -> Account {
        try await decode(send(request("GET", "/me")))
    }

    /// Leaves out what is nil.
    func updateProfile(name: String? = nil, email: String? = nil) async throws -> Account {
        try await decode(send(json("PATCH", "/me", ProfileChange(name: name, email: email))))
    }

    func changePassword(current: String, new: String) async throws {
        _ = try await send(json("PUT", "/me/password", PasswordChange(currentPassword: current, newPassword: new)))
    }

    /// For good, with all drinks and bottle names.
    func deleteAccount() async throws {
        _ = try await send(request("DELETE", "/me"))
    }

    // MARK: Drinks

    func drinks() async throws -> [DrinkEntry] {
        let drinks: [Drink] = try await decode(send(request("GET", "/drinks")))
        return drinks.map(Self.entry)
    }

    /// Saves a drink and returns it as stored, so it can be undone by its id.
    @discardableResult
    func add(milliliters: Int, at takenAt: Date? = nil) async throws -> DrinkEntry {
        let body = NewDrink(amountMl: milliliters, takenAt: takenAt.map { Self.formatDate($0) })
        let drink: Drink = try await decode(send(json("POST", "/drinks", body)))
        return Self.entry(drink)
    }

    func delete(id: Int) async throws {
        _ = try await send(request("DELETE", "/drinks/\(id)"))
    }

    /// Server-sent events: the backend says "connected" when the stream opens and
    /// "changed" whenever a drink is added or removed. Returns when the stream ends.
    func listen(onEvent: (String) async -> Void) async throws {
        var req = try request("GET", "/drinks/events")
        req.setValue("text/event-stream", forHTTPHeaderField: "Accept")
        req.timeoutInterval = 24 * 60 * 60
        let (bytes, response) = try await URLSession.shared.bytes(for: req)
        guard let http = response as? HTTPURLResponse, http.statusCode == 200 else {
            let status = (response as? HTTPURLResponse)?.statusCode ?? 0
            throw ServerError(message: ServerError.plainMessage(status: status), status: status)
        }
        for try await line in bytes.lines where line.hasPrefix("data:") {
            await onEvent(line.dropFirst(5).trimmingCharacters(in: .whitespaces))
        }
    }

    // MARK: Bottle names

    private struct BottleName: Codable {
        var key: String?
        let name: String
    }

    /// The names the user gave their bottles, by what each bottle advertises.
    func bottleNames() async throws -> [String: String] {
        let names: [BottleName] = try await decode(send(request("GET", "/bottles")))
        return Dictionary(names.compactMap { name in name.key.map { ($0, name.name) } }, uniquingKeysWith: { $1 })
    }

    /// Names the bottle, or with nil goes back to its own name.
    func setBottleName(_ name: String?, for key: String) async throws {
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "-._~"))
        let path = "/bottles/" + (key.addingPercentEncoding(withAllowedCharacters: allowed) ?? key)
        if let name {
            _ = try await send(json("PUT", path, BottleName(key: nil, name: name)))
        } else {
            _ = try await send(request("DELETE", path))
        }
    }

    // MARK: Internals

    private static func entry(_ drink: Drink) -> DrinkEntry {
        DrinkEntry(id: drink.id, timestamp: parseDate(drink.takenAt) ?? .now, milliliters: drink.amountMl)
    }

    private func request(_ method: String, _ path: String) throws -> URLRequest {
        let base = baseUrl.hasSuffix("/") ? String(baseUrl.dropLast()) : baseUrl
        guard let url = URL(string: base + path) else {
            throw ServerError(message: "The server address isn't valid. Check it under Developer Settings.")
        }
        var req = URLRequest(url: url, timeoutInterval: 10)
        req.httpMethod = method
        if let token {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        // The server only answers the app
        if let appKey = Self.appKey {
            req.setValue(appKey, forHTTPHeaderField: "X-App-Key")
        }
        return req
    }

    /// From Drinkly/AppKey.plist (not in git, key "AppKey"); without it nothing is sent, as for a local backend.
    private static let appKey: String? = {
        guard let url = Bundle.main.url(forResource: "AppKey", withExtension: "plist"),
              let values = NSDictionary(contentsOf: url),
              let key = values["AppKey"] as? String, !key.isEmpty else { return nil }
        return key
    }()

    private func json(_ method: String, _ path: String, _ body: some Encodable) throws -> URLRequest {
        var req = try request(method, path)
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONEncoder().encode(body)
        return req
    }

    private func send(_ req: URLRequest) async throws -> Data {
        let (data, response) = try await URLSession.shared.data(for: req)
        guard let http = response as? HTTPURLResponse else { return data }
        guard (200..<300).contains(http.statusCode) else {
            let text = String(data: data, encoding: .utf8) ?? ""
            // The backend's own messages are plain sentences; HTML or JSON error pages are not for people
            let looksLikeMessage = !text.isEmpty && !"<{[".contains(text.first!) && text.count < 300
            throw ServerError(message: looksLikeMessage ? text : ServerError.plainMessage(status: http.statusCode),
                              status: http.statusCode)
        }
        return data
    }

    private func decode<T: Decodable>(_ data: Data) throws -> T {
        try JSONDecoder().decode(T.self, from: data)
    }

    /// The backend sends e.g. "2026-11-01T08:15:00.123Z".
    static func parseDate(_ text: String) -> Date? {
        let withFraction = ISO8601DateFormatter()
        withFraction.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return withFraction.date(from: text) ?? ISO8601DateFormatter().date(from: text)
    }

    static func formatDate(_ date: Date) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter.string(from: date)
    }
}

extension Error {
    /// What to tell people about an error: the server's message, or in plain words why it didn't work.
    var userMessage: String {
        switch self {
        case let error as DrinklyAPI.ServerError:
            error.message
        case let error as URLError where error.code == .timedOut:
            "The server took too long to answer. Please try again."
        case is URLError:
            "Can't reach the server. Check your internet connection and try again."
        default:
            "Something went wrong. Please try again."
        }
    }
}
