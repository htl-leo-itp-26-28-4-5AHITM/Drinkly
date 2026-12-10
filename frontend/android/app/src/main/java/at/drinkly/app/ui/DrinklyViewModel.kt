package at.drinkly.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import at.drinkly.app.data.liters
import at.drinkly.app.bottle.BatteryWarning
import at.drinkly.app.bottle.BluetoothBottle
import at.drinkly.app.bottle.BottleNicknames
import at.drinkly.app.bottle.BottleConnection
import at.drinkly.app.bottle.BottleLink
import at.drinkly.app.bottle.BottleState
import at.drinkly.app.bottle.NearbyBottle
import at.drinkly.app.bottle.SimulatedBottle
import at.drinkly.app.data.Account
import at.drinkly.app.data.AppSettings
import at.drinkly.app.data.Appearance
import at.drinkly.app.data.DrinkEntry
import at.drinkly.app.data.DrinklyApi
import at.drinkly.app.data.GoalChange
import at.drinkly.app.data.Hydration
import at.drinkly.app.data.HydrationMessage
import at.drinkly.app.data.HydrationStatus
import at.drinkly.app.data.SessionStore
import at.drinkly.app.data.SettingsStore
import at.drinkly.app.data.SignInMethod
import at.drinkly.app.reminders.ReminderScheduler
import at.drinkly.app.reminders.ReminderWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

data class SyncState(
    val loading: Boolean = false,
    val live: Boolean = false,
    val error: String? = null,
)

/** Everything the screens show, derived from the entries and settings. */
data class Dashboard(
    val account: Account?,
    val settings: AppSettings,
    val entries: List<DrinkEntry>,
    val totals: Map<LocalDate, Int>,
    val today: LocalDate,
    val todayMl: Int,
    val lastHourMl: Int,
    val streak: Int,
    val longestStreak: Int,
    val goalHistory: List<GoalChange>,
    val dayStart: LocalDateTime,
    val message: HydrationMessage,
    val bottle: BottleState,
    val sync: SyncState,
    val now: LocalDateTime,
) {
    val status: HydrationStatus get() = message.status

    /** Share of the goal, may go above 1. */
    val progress: Float get() = todayMl.toFloat() / settings.goalMl

    /** The goal that applied on [day] (the current one for today). */
    fun goalOn(day: LocalDate): Int = Hydration.goalOn(day, goalHistory, settings.goalMl)
}

/** A short message at the top that confirms something worked or says what went wrong, e.g. after logging in. */
data class Banner(val success: Boolean, val message: String, val id: Long = System.nanoTime())

/** A drink that was just saved, by hand or measured by the bottle. */
data class AddedDrink(val entry: DrinkEntry, val fromBottle: Boolean)

/** The account and settings plus the goal history and when today started. */
private data class Profile(
    val account: Account?,
    val settings: AppSettings,
    val goalHistory: List<GoalChange>,
    val firstActive: LocalDateTime?,
)

class DrinklyViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    private val session = SessionStore(app)
    private val api = DrinklyApi({ store.current.backendUrl }, { session.token.value })

    /** The signed-in user; null when signed out. */
    val account: StateFlow<Account?> = session.account

    private val _suggestedName = MutableStateFlow<String?>(null)
    /** The name a sign-on provider knows, to prefill onboarding. */
    val suggestedName: StateFlow<String?> = _suggestedName.asStateFlow()
    // Emulators have no Bluetooth that reaches a bottle
    private val bottle: BottleConnection =
        if (BluetoothBottle.isAvailable(app)) BluetoothBottle(app) else SimulatedBottle(app, viewModelScope)

    /** Only the simulated bottle can be told to report a sip; a real one is drunk from. */
    val canSimulateSips: Boolean get() = bottle is SimulatedBottle
    val canRingBottle: Boolean get() = bottle is BluetoothBottle

    private val entries = MutableStateFlow<List<DrinkEntry>>(emptyList())
    private val sync = MutableStateFlow(SyncState())
    private val clock = flow {
        while (true) {
            emit(LocalDateTime.now())
            delay(60_000)
        }
    }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _added = MutableSharedFlow<AddedDrink>(extraBufferCapacity = 4)
    /** Freshly saved drinks, for the "Added 0.25 L · Undo" notice. */
    val added: SharedFlow<AddedDrink> = _added.asSharedFlow()

    val appearance: StateFlow<Appearance> =
        store.settings.map { it.appearance }.stateIn(viewModelScope, SharingStarted.Eagerly, store.current.appearance)

    private val profile = combine(session.account, store.settings, store.goalHistory, store.firstActive, ::Profile)

    private val nicknameStore = BottleNicknames(app)
    private val bottleNames = MutableStateFlow(nicknameStore.load())
    /** The bottle as the connection reports it, with the names the user gave the bottles. */
    private val namedBottle = combine(bottle.state, bottleNames) { state, names -> state.withNicknames(names) }

    val dashboard: StateFlow<Dashboard> =
        combine(entries, profile, namedBottle, sync, clock, ::buildDashboard)
            .stateIn(
                viewModelScope, SharingStarted.Eagerly,
                buildDashboard(
                    emptyList(), Profile(session.account.value, store.current, store.goalHistory.value, store.firstActive.value),
                    bottle.state.value.withNicknames(bottleNames.value), sync.value, LocalDateTime.now(),
                ),
            )

    /** After signing up or logging in, a step to connect the bottle comes before the tabs. */
    val bottleSetupPending: StateFlow<Boolean> = session.bottleSetupPending

    init {
        // While the user picks a bottle, nothing connects by itself
        bottle.autoChoose = !session.bottleSetupPending.value
        viewModelScope.launch { session.bottleSetupPending.collect { bottle.autoChoose = !it } }
        bottle.connect()
        ReminderScheduler.apply(app, store.current)

        // (Re)load and follow the backend's live stream whenever the server or the session changes
        viewModelScope.launch {
            combine(store.settings.map { it.backendUrl }, session.token, ::Pair).distinctUntilChanged().collectLatest { (_, token) ->
                entries.value = emptyList()
                sync.value = SyncState()
                if (token == null) return@collectLatest
                api.liveEvents().collect { event ->
                    when (event) {
                        DrinklyApi.LiveEvent.Connected -> {
                            sync.update { it.copy(live = true) }
                            load()
                        }
                        DrinklyApi.LiveEvent.Changed -> load()
                        DrinklyApi.LiveEvent.Disconnected -> {
                            sync.update { it.copy(live = false) }
                            load()
                        }
                    }
                }
            }
        }

        viewModelScope.launch {
            bottle.state.collect(::checkBattery)
        }

        // Sips measured by the bottle go straight to the backend
        viewModelScope.launch {
            bottle.sips.collect { sip ->
                // Sips the bottle stored while out of range keep the time they were taken
                val takenAt = sip.takenAt.takeIf { it.isBefore(Instant.now().minusSeconds(60)) }
                addDrink(sip.milliliters, takenAt, fromBottle = true)
            }
        }
    }

    fun refresh() {
        store.markActive()
        viewModelScope.launch {
            load()
            refreshAccount()
            loadBottleNames()
        }
    }

    /** Pulled down on Today: the drinks from the backend, and the bottle's connection and fill level. */
    fun pullToRefresh() {
        bottle.refresh()
        refresh()
    }

    override fun onCleared() {
        bottle.close()
    }

    fun addDrink(milliliters: Int, takenAt: Instant? = null, fromBottle: Boolean = false) {
        if (session.token.value == null) return
        viewModelScope.launch {
            try {
                val entry = api.add(milliliters, takenAt)
                load()
                _added.tryEmit(AddedDrink(entry, fromBottle))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("Couldn't save the drink. ${e.message.orEmpty()}".trim())
            }
        }
    }

    private val _banner = MutableStateFlow<Banner?>(null)
    /** Success or failure of signing in and the like, shown at the top. */
    val banner: StateFlow<Banner?> = _banner.asStateFlow()
    private var bannerJob: Job? = null

    fun showBanner(success: Boolean, message: String) {
        bannerJob?.cancel()
        val banner = Banner(success, message)
        _banner.value = banner
        bannerJob = viewModelScope.launch {
            delay(if (success) 3000 else 4500)
            _banner.compareAndSet(banner, null)
        }
    }

    /** Says what went wrong in words people understand. */
    fun showFailure(error: Throwable) {
        showBanner(
            false,
            if (error is DrinklyApi.ApiException) error.message.orEmpty()
            else "Can't reach the server. Check its address under Developer Settings.",
        )
    }

    fun dismissBanner() {
        bannerJob?.cancel()
        _banner.value = null
    }

    private fun welcome(account: Account) = account.name?.let { "Welcome back, $it!" } ?: "Welcome back!"

    // Account. These throw, with a message to show, when the backend says no.

    suspend fun register(email: String, password: String) {
        signedIn(api.register(email, password))
        showBanner(true, "Account created. Welcome to Drinkly!")
    }

    suspend fun login(email: String, password: String) {
        val response = api.login(email, password)
        signedIn(response)
        session.setBottleSetupPending(true)
        showBanner(true, welcome(response.account))
    }

    /** Where the browser starts a sign-in with Google, Discord or Facebook. */
    fun ssoStartUrl(provider: SignInMethod): String = api.ssoStartUrl(provider)

    private val _ssoBusy = MutableStateFlow(false)
    /** True while the code from the browser is traded for a session. */
    val ssoBusy: StateFlow<Boolean> = _ssoBusy.asStateFlow()

    /** Finishes a sign-in in the browser; [uri] is `drinkly://auth?code=…` or `?error=…`. */
    fun finishSso(uri: Uri) {
        val error = uri.getQueryParameter("error")
        val code = uri.getQueryParameter("code")
        when {
            error == "cancelled" -> Unit
            error != null -> showBanner(false, error)
            code == null -> showBanner(false, "Signing in didn't work. Please try again.")
            else -> viewModelScope.launch {
                _ssoBusy.value = true
                try {
                    val response = api.exchange(code)
                    signedIn(response)
                    session.setBottleSetupPending(true)
                    val account = response.account
                    showBanner(true, if (account.name == null) "Signed in with ${account.signInMethod.title}." else welcome(account))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showFailure(e)
                } finally {
                    _ssoBusy.value = false
                }
            }
        }
    }

    /** Names a new account during onboarding; connecting a bottle comes next. */
    suspend fun setName(name: String) {
        val named = api.updateProfile(name = name)
        session.setBottleSetupPending(true)
        session.update(named)
        _suggestedName.value = null
    }

    /** Leaves out what is null; the email can only be changed after signing in with email. */
    suspend fun updateProfile(name: String?, email: String?) {
        session.update(api.updateProfile(name = name, email = email))
    }

    suspend fun changePassword(current: String, new: String) = api.changePassword(current, new)

    /** Deletes the account on the server, then forgets it here like a logout. */
    suspend fun deleteAccount() {
        api.deleteAccount()
        signedOut()
        showBanner(true, "Your account was deleted.")
    }

    fun logout() {
        val token = session.token.value
        viewModelScope.launch {
            // The session is forgotten here either way; this only ends it on the server too
            runCatching { DrinklyApi({ store.current.backendUrl }, { token }).logout() }
        }
        signedOut()
        showBanner(true, "You're logged out.")
    }

    private fun signedIn(response: DrinklyApi.AuthResponse) {
        session.signedIn(response.token, response.account)
        _suggestedName.value = response.suggestedName
        viewModelScope.launch { loadBottleNames() }
    }

    /** Forgets the session, e.g. after signing out or when the backend no longer accepts it. */
    private fun signedOut(message: String? = null) {
        session.clear()
        _suggestedName.value = null
        entries.value = emptyList()
        // Bottle names belong to the account
        nicknameStore.replaceAll(emptyMap())
        bottleNames.value = emptyMap()
        if (message != null) showBanner(false, message)
    }

    private suspend fun refreshAccount() {
        if (session.token.value == null) return
        try {
            session.update(api.me())
        } catch (e: DrinklyApi.ApiException) {
            if (e.unauthorized) signedOut("Please sign in again.")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun deleteDrink(entry: DrinkEntry) {
        viewModelScope.launch {
            try {
                api.delete(entry.id)
                load()
                _messages.tryEmit("Removed ${liters(entry.milliliters)}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("Couldn't remove the drink.")
            }
        }
    }

    /** Takes back a drink from the notice, quietly unless it fails. */
    fun undoDrink(entry: DrinkEntry) {
        viewModelScope.launch {
            try {
                api.delete(entry.id)
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.tryEmit("Couldn't undo the drink. ${e.message.orEmpty()}".trim())
            }
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val before = store.current
        store.update(transform)
        val after = store.current
        if (before.reminderPlan != after.reminderPlan) ReminderScheduler.apply(getApplication(), after)
    }

    fun toggleBottle() {
        if (bottle.state.value.link == BottleLink.DISCONNECTED) bottle.connect() else bottle.disconnect()
    }

    /** Called once the Bluetooth permission was granted. */
    fun connectBottle() = bottle.connect()

    /** Gives the current bottle a name of the user's; an empty name goes back to the bottle's own. */
    fun renameBottle(name: String) {
        val state = bottle.state.value
        val id = state.id ?: return
        val key = BottleNicknames.key(id, state.name)
        val trimmed = name.trim().take(BottleNicknames.MAX_LENGTH)
        val nickname = trimmed.takeIf { it.isNotEmpty() && it != state.name }
        nicknameStore.save(key, nickname)
        bottleNames.update { if (nickname == null) it - key else it + (key to nickname) }
        // Kept with the account, so the name shows on every phone
        viewModelScope.launch {
            try {
                api.setBottleName(key, nickname)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showBanner(false, "The name is only saved on this phone for now.")
            }
        }
    }

    /** The account's bottle names from the backend; the local copy is used while offline. */
    private suspend fun loadBottleNames() {
        if (session.token.value == null) return
        val names = try {
            api.bottleNames()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        nicknameStore.replaceAll(names)
        bottleNames.value = names
    }

    /** Ends the bottle step after signing up or logging in, with or without a bottle. */
    fun finishBottleSetup() = session.setBottleSetupPending(false)

    /** Connects to [bottle] and remembers it as the user's own. */
    fun chooseBottle(bottle: NearbyBottle) = this.bottle.choose(bottle)

    /** While the Bottle tab is open, the app keeps listing the bottles in range. */
    fun setBottleDiscovery(on: Boolean) = bottle.setDiscovering(on)

    fun simulateSip(milliliters: Int) {
        (bottle as? SimulatedBottle)?.simulateSip(milliliters)
    }

    fun ringBottle() {
        (bottle as? BluetoothBottle)?.ring()
    }

    fun sendTestReminder() {
        val d = dashboard.value
        ReminderWorker.notify(getApplication(), "Time for a sip", "You're at ${d.todayMl} of ${d.settings.goalMl} ml today.")
    }

    private fun checkBattery(state: BottleState) {
        val percent = state.batteryPercent ?: return
        if (state.link != BottleLink.CONNECTED) return
        val result = BatteryWarning.check(percent, state.charging, store.batteryWarned)
        store.batteryWarned = result.warned
        val level = result.warn ?: return
        val (title, text) = if (level <= 3) {
            "Bottle battery almost empty" to "Your Drinkly bottle is at $percent%. Charge it now so no sips get lost."
        } else {
            "Bottle battery low" to "Your Drinkly bottle is at $percent%. Charge it soon."
        }
        ReminderWorker.notify(getApplication(), title, text, ReminderScheduler.BATTERY_CHANNEL_ID, ReminderWorker.BATTERY_ID)
    }

    private suspend fun load() {
        if (session.token.value == null) return
        val settings = store.current
        sync.update { it.copy(loading = true) }
        try {
            entries.value = api.drinks().sortedByDescending { it.timestamp }
            sync.update { it.copy(error = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: DrinklyApi.ApiException) {
            if (e.unauthorized) signedOut("Please sign in again.")
            else sync.update { it.copy(error = "Can't reach the backend at ${settings.backendUrl}") }
        } catch (e: Exception) {
            sync.update { it.copy(error = "Can't reach the backend at ${settings.backendUrl}") }
        } finally {
            sync.update { it.copy(loading = false) }
        }
    }

    private fun buildDashboard(
        entries: List<DrinkEntry>,
        profile: Profile,
        bottle: BottleState,
        sync: SyncState,
        clockTime: LocalDateTime,
    ): Dashboard {
        // The clock only ticks every minute; new drinks should count right away
        val now = LocalDateTime.now().takeIf { it.isAfter(clockTime) } ?: clockTime
        val settings = profile.settings
        val totals = Hydration.dailyTotals(entries)
        val today = now.toLocalDate()
        val todayMl = totals[today] ?: 0
        val goal = { day: LocalDate -> Hydration.goalOn(day, profile.goalHistory, settings.goalMl) }
        val streak = Hydration.streak(totals, goal, today)
        val lastHourMl = Hydration.lastHour(entries, Instant.now())
        val dayStart = Hydration.dayStart(now, settings.wakeHour, settings.startOnWakeUp, profile.firstActive, entries)
        val expected = Hydration.expectedBy(now.toLocalTime(), settings.goalMl, dayStart.toLocalTime(), settings.sleepHour)
        return Dashboard(
            account = profile.account,
            settings = settings,
            entries = entries,
            totals = totals,
            today = today,
            todayMl = todayMl,
            lastHourMl = lastHourMl,
            streak = streak,
            longestStreak = Hydration.longestStreak(totals, goal),
            goalHistory = profile.goalHistory,
            dayStart = dayStart,
            message = Hydration.message(todayMl, settings.goalMl, expected, lastHourMl, streak),
            bottle = bottle,
            sync = sync,
            now = now,
        )
    }
}
