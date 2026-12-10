package at.drinkly.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The session token and the signed-in account, in the app's private SharedPreferences
 * (only this app can read them). Signed in means both are known.
 */
class SessionStore(context: Context) {

    private val prefs = context.getSharedPreferences("drinkly-session", Context.MODE_PRIVATE)
    private val _token = MutableStateFlow(prefs.getString("token", null))
    private val _account = MutableStateFlow(loadAccount())

    val token: StateFlow<String?> = _token.asStateFlow()
    val account: StateFlow<Account?> = _account.asStateFlow()

    private val _bottleSetupPending = MutableStateFlow(prefs.getBoolean("bottleSetupPending", false))
    /** After signing up (and naming the account) or logging in, the app offers to connect a bottle first. */
    val bottleSetupPending: StateFlow<Boolean> = _bottleSetupPending.asStateFlow()

    fun setBottleSetupPending(pending: Boolean) {
        prefs.edit { putBoolean("bottleSetupPending", pending) }
        _bottleSetupPending.value = pending
    }

    init {
        // A token without its account is of no use
        if (_token.value != null && _account.value == null) clear()
    }

    fun signedIn(token: String, account: Account) {
        prefs.edit { putString("token", token) }
        _token.value = token
        update(account)
    }

    fun update(account: Account) {
        prefs.edit {
            putLong("id", account.id)
            putString("email", account.email)
            putString("name", account.name)
            putString("signInMethod", account.signInMethod.name)
            putBoolean("hasPassword", account.hasPassword)
        }
        _account.value = account
    }

    fun clear() {
        prefs.edit { clear() }
        _token.value = null
        _account.value = null
        _bottleSetupPending.value = false
    }

    private fun loadAccount(): Account? {
        if (!prefs.contains("id")) return null
        return Account(
            id = prefs.getLong("id", 0),
            email = prefs.getString("email", null),
            name = prefs.getString("name", null),
            signInMethod = prefs.getString("signInMethod", null)
                ?.let { name -> SignInMethod.entries.firstOrNull { it.name == name } } ?: return null,
            hasPassword = prefs.getBoolean("hasPassword", false),
        )
    }
}
