package at.drinkly.app.bottle

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant

/** How full the bottle's battery is: below 20 % it's low (orange), below 10 % almost empty (red). */
enum class BatteryLevel { OK, LOW, ALMOST_EMPTY }

enum class BottleLink {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    /** Wanted, but out of reach: out of range, or Bluetooth is off ([BottleState.bluetoothOff]). Reconnects by itself. */
    LOST,
}

data class BottleState(
    /** The name the bottle advertises, e.g. "Drinkly Bottle 4F2A". */
    val name: String = "Drinkly Bottle",
    /** The name the user gave it in the app, see [BottleNicknames]. */
    val nickname: String? = null,
    /** Which bottle is connected (or being connected), see [NearbyBottle.id]. */
    val id: String? = null,
    val link: BottleLink = BottleLink.DISCONNECTED,
    val batteryPercent: Int? = null,
    val charging: Boolean = false,
    /** What's left in the bottle and its size, when the bottle reports them. */
    val fillMl: Int? = null,
    val capacityMl: Int? = null,
    val lastSync: Instant? = null,
    /** Drinkly bottles in range, closest first. */
    val nearby: List<NearbyBottle> = emptyList(),
    /** Several bottles are in range and none was chosen yet, so the app can't tell which one is yours. */
    val needsChoice: Boolean = false,
    /** Whether the phone is looking for bottles right now (not when Bluetooth is off or not allowed). */
    val searching: Boolean = false,
    /** Bluetooth is off or not allowed, so no bottle can be found or connected until it's back. */
    val bluetoothOff: Boolean = false,
) {
    val displayName: String get() = nickname ?: name

    /** Unknown counts as OK, so nothing warns before the bottle reported its battery. */
    val batteryLevel: BatteryLevel
        get() {
            val percent = batteryPercent ?: return BatteryLevel.OK
            return when {
                percent < 10 -> BatteryLevel.ALMOST_EMPTY
                percent < 20 -> BatteryLevel.LOW
                else -> BatteryLevel.OK
            }
        }

    /** The same state with the names the user gave the bottles. */
    fun withNicknames(names: Map<String, String>): BottleState = copy(
        nickname = id?.let { names[BottleNicknames.key(it, name)] },
        nearby = nearby.map { it.copy(nickname = names[BottleNicknames.key(it.id, it.name)]) },
    )
}

/** A Drinkly bottle seen while scanning. Bottles advertise "Drinkly Bottle" plus a short id of their own. */
data class NearbyBottle(
    /** The bottle's Bluetooth address. */
    val id: String,
    val name: String,
    /** Signal strength in dBm; closer to 0 is closer. */
    val rssi: Int,
    val lastSeen: Instant,
    val nickname: String? = null,
) {
    val displayName: String get() = nickname ?: name

    val signal: String
        get() = when (distance) {
            0 -> "Right here"
            1 -> "Nearby"
            else -> "Further away"
        }

    /** 0 for the closest bottles; the list sorts by this, so it doesn't jump with every small change of signal. */
    val distance: Int
        get() = when {
            rssi >= -60 -> 0
            rssi >= -75 -> 1
            else -> 2
        }

    /** What the list shows; the list only changes when this does, not with every advertisement. */
    val shown: String get() = "$id|$name|${nickname.orEmpty()}|$distance"
}

/** Names the user gave their bottles. They are only kept in this app; the bottle keeps advertising its own name. */
class BottleNicknames(context: Context) {
    private val prefs = context.getSharedPreferences("drinkly-bottle-names", Context.MODE_PRIVATE)

    fun load(): Map<String, String> = prefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()

    /** Sets or, with null, removes the name for [key]. */
    fun save(key: String, nickname: String?) = prefs.edit { if (nickname == null) remove(key) else putString(key, nickname) }

    /** Replaces all names, e.g. with the account's from the backend. */
    fun replaceAll(names: Map<String, String>) = prefs.edit {
        clear()
        names.forEach { (key, name) -> putString(key, name) }
    }

    companion object {
        const val MAX_LENGTH = 30

        /** A name with the bottle's own id identifies it best (the address may change); otherwise the address. */
        fun key(id: String, name: String): String = if (name != BottleProtocol.LOCAL_NAME) name else id
    }
}

/** The bottle the user picked. The app only connects to it, so a friend's bottle next to it is left alone. */
data class ChosenBottle(val id: String, val name: String) {
    /** The address may change (some bottles use private addresses); a name with the bottle's own id still identifies it. */
    fun matches(id: String, name: String?): Boolean =
        id == this.id || (name == this.name && name != BottleProtocol.LOCAL_NAME)

    /** Kept in the app's private SharedPreferences. */
    class Store(context: Context) {
        private val prefs = context.getSharedPreferences("drinkly-bottle", Context.MODE_PRIVATE)

        fun load(): ChosenBottle? {
            val id = prefs.getString("id", null) ?: return null
            return ChosenBottle(id, prefs.getString("name", null).orEmpty())
        }

        fun save(bottle: ChosenBottle) = prefs.edit { putString("id", bottle.id).putString("name", bottle.name) }
    }
}

/**
 * Warns once when the bottle's battery drops to 15 % and once more at 3 %.
 * Charging back above a level lets it warn about that level again.
 */
object BatteryWarning {
    val LEVELS = listOf(15, 3)

    /** The level to warn about now, if any, and the lowest level warned about so far. */
    data class Result(val warn: Int?, val warned: Int?)

    /** [warned] is the lowest level already warned about. */
    fun check(percent: Int, charging: Boolean, warned: Int?): Result {
        // Forget the levels the battery is back above
        val stillWarned = warned?.let { w -> LEVELS.filter { it >= percent && it >= w }.minOrNull() }
        val reached = LEVELS.filter { percent <= it }.minOrNull()
        if (charging || reached == null || reached >= (stillWarned ?: Int.MAX_VALUE)) return Result(null, stillWarned)
        return Result(reached, reached)
    }
}

/** One sip the bottle measured, possibly a while ago if it stored it while out of range. */
data class BottleSip(val milliliters: Int, val takenAt: Instant)

/**
 * The smart bottle, reached over Bluetooth. The app forwards every sip it reports
 * to the backend, so the bottle itself only ever talks to the phone.
 *
 * [BluetoothBottle] talks to a real bottle (or the Mac bottle simulator) over Bluetooth LE;
 * [SimulatedBottle] stands in where there is no Bluetooth, like the emulator.
 */
interface BottleConnection {
    val state: StateFlow<BottleState>

    /** Sips the bottle measured since the last sync. */
    val sips: SharedFlow<BottleSip>

    fun connect()
    fun disconnect()

    /** Connects to [bottle] from [BottleState.nearby] and remembers it as yours. */
    fun choose(bottle: NearbyBottle)

    /** While on, keeps looking for bottles even when one is connected, to list the others (Profile). */
    fun setDiscovering(on: Boolean)

    /** Pulled to refresh: reads the fill level and battery again, or looks for the bottle afresh while it's away. */
    fun refresh()

    /** Lets go of the bottle and of Bluetooth for good. */
    fun close()

    /**
     * Whether the only bottle in range is connected by itself the first time. Off while the user picks one
     * after signing up or logging in.
     */
    var autoChoose: Boolean
}
