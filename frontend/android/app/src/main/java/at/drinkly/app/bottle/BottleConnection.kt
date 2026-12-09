package at.drinkly.app.bottle

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant

enum class BottleLink { DISCONNECTED, CONNECTING, CONNECTED }

data class BottleState(
    val name: String = "Drinkly Bottle",
    val link: BottleLink = BottleLink.DISCONNECTED,
    val batteryPercent: Int? = null,
    val charging: Boolean = false,
    /** What's left in the bottle and its size, when the bottle reports them. */
    val fillMl: Int? = null,
    val capacityMl: Int? = null,
    val lastSync: Instant? = null,
)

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
}
