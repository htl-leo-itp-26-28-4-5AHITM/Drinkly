package at.drinkly.app.bottle

import java.util.UUID

/**
 * The Drinkly bottle's Bluetooth LE (GATT) profile, the same as `BottleProtocol.swift` in the iOS
 * app and the Mac bottle simulator (see `bottle-simulator/README.md`). All numbers are little endian.
 */
object BottleProtocol {
    const val LOCAL_NAME = "Drinkly Bottle"

    val SERVICE: UUID = UUID.fromString("6E1D0000-B5A3-4F39-9C1E-D2A1F0E7C8B4")
    /** notify: uint16 ml, uint32 seconds since the sip. */
    val SIP: UUID = UUID.fromString("6E1D0001-B5A3-4F39-9C1E-D2A1F0E7C8B4")
    /** read + notify: uint8 percent, uint8 flags (bit 0 = charging). */
    val BATTERY: UUID = UUID.fromString("6E1D0002-B5A3-4F39-9C1E-D2A1F0E7C8B4")
    /** read + notify: uint16 ml in the bottle, uint16 capacity in ml. */
    val FILL: UUID = UUID.fromString("6E1D0003-B5A3-4F39-9C1E-D2A1F0E7C8B4")
    /** write: one command byte. */
    val COMMAND: UUID = UUID.fromString("6E1D0004-B5A3-4F39-9C1E-D2A1F0E7C8B4")

    /** The standard descriptor that turns notifications on. */
    val CLIENT_CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    /** Command: the bottle lights up and beeps so it can be found. */
    const val RING: Byte = 0x01

    data class Sip(val milliliters: Int, val secondsAgo: Long)
    data class Battery(val percent: Int, val charging: Boolean)
    data class Fill(val milliliters: Int, val capacity: Int)

    fun sip(data: ByteArray): Sip? =
        if (data.size < 6) null else Sip(u16(data, 0), u16(data, 2).toLong() or (u16(data, 4).toLong() shl 16))

    fun battery(data: ByteArray): Battery? =
        if (data.isEmpty()) null else Battery(data[0].toInt() and 0xFF, data.size > 1 && data[1].toInt() and 1 == 1)

    fun fill(data: ByteArray): Fill? =
        if (data.size < 4) null else Fill(u16(data, 0), u16(data, 2))

    private fun u16(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
}
