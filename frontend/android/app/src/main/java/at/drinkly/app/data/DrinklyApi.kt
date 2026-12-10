package at.drinkly.app.data

import at.drinkly.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

/**
 * Talks to the Quarkus backend: accounts (`/auth`, `/me`), drinks (`/drinks`) and their live stream.
 * Everything but signing in needs the session [token].
 */
class DrinklyApi(private val baseUrl: () -> String, private val token: () -> String? = { null }) {

    /** An answer other than 2xx; the message is meant to be shown as is. */
    class ApiException(message: String, val status: Int) : IOException(message) {
        /** The session ended or was never valid, so the app has to sign in again. */
        val unauthorized: Boolean get() = status == 401
    }

    companion object {
        /** For an answer without a message of its own: what went wrong, without status codes. */
        fun plainMessage(status: Int): String = when (status) {
            401 -> "Please sign in again."
            403 -> "You can't do that with this account."
            408, 504 -> "The server took too long to answer. Please try again."
            429 -> "Too many tries. Please wait a moment."
            in 500..599 -> "Drinkly is having trouble right now. Please try again later."
            else -> "Something went wrong. Please try again."
        }
    }

    /** What the backend answers to signing in or registering. */
    data class AuthResponse(val token: String, val account: Account, val suggestedName: String?)

    sealed interface LiveEvent {
        data object Connected : LiveEvent
        data object Changed : LiveEvent
        data object Disconnected : LiveEvent
    }

    // Account

    suspend fun register(email: String, password: String): AuthResponse = withContext(Dispatchers.IO) {
        authResponse(request("POST", "/auth/register", credentials(email, password)))
    }

    suspend fun login(email: String, password: String): AuthResponse = withContext(Dispatchers.IO) {
        authResponse(request("POST", "/auth/login", credentials(email, password)))
    }

    /** A guest account; this session is the only way into it. */
    suspend fun guest(): AuthResponse = withContext(Dispatchers.IO) {
        authResponse(request("POST", "/auth/guest"))
    }

    /** Where the browser starts a sign-in with Google, Apple or Facebook. */
    fun ssoStartUrl(provider: SignInMethod): String =
        baseUrl().trimEnd('/') + "/auth/sso/${provider.name.lowercase()}/start"

    /** Trades the one-time code from the browser sign-in for a session. */
    suspend fun exchange(code: String): AuthResponse = withContext(Dispatchers.IO) {
        authResponse(request("POST", "/auth/sso/exchange", JSONObject().put("code", code).toString()))
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        request("POST", "/auth/logout")
        Unit
    }

    suspend fun me(): Account = withContext(Dispatchers.IO) {
        account(JSONObject(request("GET", "/me")))
    }

    /** Leaves out what is null. */
    suspend fun updateProfile(name: String? = null, email: String? = null): Account = withContext(Dispatchers.IO) {
        val body = JSONObject()
        if (name != null) body.put("name", name)
        if (email != null) body.put("email", email)
        account(JSONObject(request("PATCH", "/me", body.toString())))
    }

    suspend fun changePassword(current: String, new: String) = withContext(Dispatchers.IO) {
        request("PUT", "/me/password", JSONObject().put("currentPassword", current).put("newPassword", new).toString())
        Unit
    }

    /** For good, with all drinks and bottle names. */
    suspend fun deleteAccount() = withContext(Dispatchers.IO) {
        request("DELETE", "/me")
        Unit
    }

    // Drinks

    suspend fun drinks(): List<DrinkEntry> = withContext(Dispatchers.IO) {
        val array = JSONArray(request("GET", "/drinks"))
        (0 until array.length()).map { i -> entry(array.getJSONObject(i)) }
    }

    /** Saves a drink and returns it as stored, so it can be undone by its id. Without [takenAt] the server uses its own time. */
    suspend fun add(milliliters: Int, takenAt: Instant? = null): DrinkEntry = withContext(Dispatchers.IO) {
        val body = JSONObject().put("amountMl", milliliters)
        if (takenAt != null) body.put("takenAt", takenAt.toString())
        entry(JSONObject(request("POST", "/drinks", body.toString())))
    }

    suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        request("DELETE", "/drinks/$id")
        Unit
    }

    /**
     * Server-sent events: the backend says "connected" when the stream opens and
     * "changed" whenever a drink is added or removed. Reconnects on its own.
     */
    fun liveEvents(): Flow<LiveEvent> = flow {
        while (true) {
            try {
                val conn = open("GET", "/drinks/events").apply {
                    readTimeout = 0
                    setRequestProperty("Accept", "text/event-stream")
                }
                conn.inputStream.bufferedReader().use { reader ->
                    emit(LiveEvent.Connected)
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.startsWith("data:") && line.substringAfter("data:").trim() == "changed") {
                            emit(LiveEvent.Changed)
                        }
                    }
                }
            } catch (_: IOException) {
            }
            emit(LiveEvent.Disconnected)
            delay(3000)
        }
    }.flowOn(Dispatchers.IO)

    // Bottle names

    /** The names the user gave their bottles, by what each bottle advertises. */
    suspend fun bottleNames(): Map<String, String> = withContext(Dispatchers.IO) {
        val array = JSONArray(request("GET", "/bottles"))
        (0 until array.length()).associate { i -> array.getJSONObject(i).let { it.getString("key") to it.getString("name") } }
    }

    /** Names the bottle, or with null goes back to its own name. */
    suspend fun setBottleName(key: String, name: String?) = withContext(Dispatchers.IO) {
        val path = "/bottles/" + URLEncoder.encode(key, "UTF-8").replace("+", "%20")
        if (name != null) request("PUT", path, JSONObject().put("name", name).toString()) else request("DELETE", path)
        Unit
    }

    // Internals

    private fun request(method: String, path: String, body: String? = null): String {
        val conn = open(method, path)
        try {
            // Always JSON: without it Android sends a form type on DELETE and the backend answers 415
            conn.setRequestProperty("Content-Type", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val message = conn.errorStream?.bufferedReader()?.readText().orEmpty()
                // The backend's own messages are plain sentences; HTML or JSON error pages are not for people
                val readable = message.isNotBlank() && message.trimStart().first() !in "<{[" && message.length < 300
                throw ApiException(if (readable) message else plainMessage(code), code)
            }
            return if (code == 204) "" else conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    private fun open(method: String, path: String): HttpURLConnection {
        val conn = URL(baseUrl().trimEnd('/') + path).openConnection() as HttpURLConnection
        // HttpURLConnection doesn't know PATCH; the backend accepts the override header
        if (method == "PATCH") {
            conn.requestMethod = "POST"
            conn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        } else {
            conn.requestMethod = method
        }
        token()?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
        // The server only answers the app
        if (BuildConfig.APP_KEY.isNotEmpty()) conn.setRequestProperty("X-App-Key", BuildConfig.APP_KEY)
        conn.connectTimeout = 5000
        conn.readTimeout = 10000
        return conn
    }

    private fun credentials(email: String, password: String) =
        JSONObject().put("email", email).put("password", password).toString()

    private fun authResponse(text: String): AuthResponse {
        val o = JSONObject(text)
        return AuthResponse(o.getString("token"), account(o.getJSONObject("user")), o.stringOrNull("suggestedName"))
    }

    private fun account(o: JSONObject) = Account(
        id = o.getLong("id"),
        email = o.stringOrNull("email"),
        name = o.stringOrNull("name"),
        signInMethod = SignInMethod.valueOf(o.getString("signInMethod")),
        hasPassword = o.optBoolean("hasPassword"),
    )

    private fun entry(o: JSONObject) = DrinkEntry(
        id = o.getLong("id"),
        timestamp = o.stringOrNull("takenAt")?.let(Instant::parse) ?: Instant.now(),
        milliliters = o.getInt("amountMl"),
    )

    // optString turns JSON null into "null"
    private fun JSONObject.stringOrNull(key: String): String? = if (isNull(key)) null else optString(key)
}

/** What to tell people about an error: the server's message, or in plain words why it didn't work. */
fun Throwable.userMessage(): String = when (this) {
    is DrinklyApi.ApiException -> message ?: DrinklyApi.plainMessage(status)
    is java.net.SocketTimeoutException -> "The server took too long to answer. Please try again."
    is IOException -> "Can't reach the server. Check your internet connection and try again."
    else -> "Something went wrong. Please try again."
}
