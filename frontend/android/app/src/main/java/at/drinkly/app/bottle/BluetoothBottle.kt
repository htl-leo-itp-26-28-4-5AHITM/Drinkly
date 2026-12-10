package at.drinkly.app.bottle

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant

/**
 * The bottle over Bluetooth LE, speaking [BottleProtocol]. Lists the Drinkly bottles in range, connects to
 * the one the user chose (or the only one in range, the first time), subscribes to sips, battery and fill
 * level, and reconnects whenever the bottle goes out of range and comes back, or Bluetooth is turned back on.
 */
@SuppressLint("MissingPermission") // every entry point checks hasPermission() first
class BluetoothBottle(private val context: Context) : BottleConnection {

    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val _state = MutableStateFlow(BottleState(bluetoothOff = !bluetoothReady()))
    private val _sips = MutableSharedFlow<BottleSip>(extraBufferCapacity = 16)
    private val main = Handler(Looper.getMainLooper())

    private var gatt: BluetoothGatt? = null
    private var command: BluetoothGattCharacteristic? = null
    private var scanning = false
    /** Whether the user wants the bottle connected; then lost connections are picked up again. */
    private var wanted = false
    /** While the Bottle tab is open, scanning goes on to list the bottles in range. */
    private var discovering = false
    private val store = ChosenBottle.Store(context)
    private var chosen = store.load()
    /** Bottles seen while scanning, by address; the device is kept to connect to it later. */
    private val found = mutableMapOf<String, Pair<BluetoothDevice, NearbyBottle>>()
    private var autoChoicePending = false
    override var autoChoose = true

    /** Android runs one GATT request at a time, so subscriptions and reads wait in line. */
    private val requests = ArrayDeque<(BluetoothGatt) -> Boolean>()
    private var busy = false

    override val state: StateFlow<BottleState> = _state.asStateFlow()
    override val sips: SharedFlow<BottleSip> = _sips.asSharedFlow()

    /** Bluetooth being turned off and on again. */
    private val bluetoothChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_ON -> bluetoothOn()
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> bluetoothOff()
            }
        }
    }

    init {
        ContextCompat.registerReceiver(
            context, bluetoothChanged, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun connect() {
        if (!hasPermission(context)) {
            // The app asks for the permission and calls connect() again
            _state.update { it.copy(link = BottleLink.DISCONNECTED, bluetoothOff = true) }
            return
        }
        wanted = true
        if (adapter?.isEnabled != true) {
            // Picked up again when Bluetooth is turned on
            _state.update { it.copy(link = BottleLink.LOST, bluetoothOff = true) }
            return
        }
        lookFor()
    }

    override fun disconnect() {
        wanted = false
        main.removeCallbacks(notFound)
        gatt?.disconnect()
        gatt?.close()
        reset()
        _state.update { it.copy(link = BottleLink.DISCONNECTED) }
        updateScan()
    }

    override fun choose(bottle: NearbyBottle) {
        val choice = ChosenBottle(bottle.id, bottle.name)
        store.save(choice)
        chosen = choice
        wanted = true
        val current = gatt
        if (current != null && current.device.address != bottle.id) {
            current.disconnect()
            current.close()
            reset()
            _state.update { it.copy(batteryPercent = null, charging = false, fillMl = null, capacityMl = null) }
        }
        _state.update { it.copy(needsChoice = false) }
        if (gatt == null) lookFor() else updateScan()
    }

    override fun setDiscovering(on: Boolean) {
        if (on && !discovering) {
            // Start over, so bottles that left in the meantime don't linger in the list
            val connected = gatt?.device?.address
            found.keys.retainAll { it == connected }
            publishNearby()
        }
        discovering = on
        updateScan()
    }

    override fun refresh() {
        if (!bluetoothReady()) return
        val gatt = gatt
        if (gatt != null && _state.value.link == BottleLink.CONNECTED) {
            // Asks again, in case an update got lost
            gatt.getService(BottleProtocol.SERVICE)?.characteristics
                ?.filter { it.uuid == BottleProtocol.FILL || it.uuid == BottleProtocol.BATTERY }
                ?.forEach { characteristic -> enqueue { it.readCharacteristic(characteristic) } }
            return
        }
        if (!wanted) return
        // Starts over: gives up an attempt that may hang and only trusts bottles heard from from now on
        gatt?.disconnect()
        gatt?.close()
        reset()
        found.clear()
        publishNearby()
        lookFor()
    }

    override fun close() {
        disconnect()
        context.unregisterReceiver(bluetoothChanged)
    }

    /** Makes the bottle light up and beep. */
    fun ring() {
        val characteristic = command ?: return
        enqueue { write(it, characteristic, byteArrayOf(BottleProtocol.RING)) }
    }

    private fun bluetoothReady() = hasPermission(context) && adapter?.isEnabled == true

    /** Looks for the bottle; if it doesn't turn up within a few seconds it shows as out of range, but is still looked for. */
    private fun lookFor() {
        _state.update { it.copy(link = BottleLink.CONNECTING, bluetoothOff = false) }
        main.removeCallbacks(notFound)
        main.postDelayed(notFound, FIND_WITHIN_MS)
        updateScan()
        connectIfFound()
    }

    private val notFound = Runnable {
        // Without a chosen bottle the user has to pick one, that's not "out of range"
        if (wanted && chosen != null && _state.value.link == BottleLink.CONNECTING) {
            _state.update { it.copy(link = BottleLink.LOST) }
        }
    }

    private fun bluetoothOn() {
        if (wanted) lookFor() else {
            _state.update { it.copy(bluetoothOff = !hasPermission(context)) }
            updateScan()
        }
    }

    private fun bluetoothOff() {
        // The connection and the scan end with Bluetooth
        main.removeCallbacks(notFound)
        gatt?.close()
        reset()
        scanning = false
        found.clear()
        _state.update {
            it.copy(
                link = if (wanted) BottleLink.LOST else BottleLink.DISCONNECTED,
                bluetoothOff = true, searching = false, nearby = emptyList(),
            )
        }
    }

    // Scanning

    /** Scans while a bottle is wanted but not connected, and while the Bottle tab lists the bottles in range. */
    private fun updateScan() {
        val shouldScan = hasPermission(context) && adapter?.isEnabled == true && (discovering || (wanted && gatt == null))
        if (shouldScan && !scanning) {
            val scanner = adapter?.bluetoothLeScanner ?: return
            val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(BottleProtocol.SERVICE)).build()
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            scanner.startScan(listOf(filter), settings, scanCallback)
            scanning = true
            main.removeCallbacks(prune)
            main.postDelayed(prune, PRUNE_EVERY_MS)
        } else if (!shouldScan && scanning) {
            if (hasPermission(context)) adapter?.bluetoothLeScanner?.stopScan(scanCallback)
            scanning = false
        }
        if (_state.value.searching != scanning) _state.update { it.copy(searching = scanning) }
    }

    private fun discovered(result: ScanResult) {
        val device = result.device
        val name = result.scanRecord?.deviceName ?: device.name ?: BottleProtocol.LOCAL_NAME
        found[device.address] = device to NearbyBottle(device.address, name, result.rssi, Instant.now())
        publishNearby()
        connectIfFound()
    }

    /** Connects to the chosen bottle once it is in range; without a choice, takes the only bottle in range. */
    private fun connectIfFound() {
        if (!wanted || gatt != null) return
        val chosen = chosen
        if (chosen == null) {
            chooseAutomatically()
            return
        }
        found.values.firstOrNull { (_, seen) -> chosen.matches(seen.id, seen.name) }
            ?.let { (device, seen) -> attach(device, seen.name) }
    }

    /** The first time: looks around briefly, then connects if there is exactly one bottle, or asks which one. */
    private fun chooseAutomatically() {
        if (!autoChoose || autoChoicePending || found.isEmpty()) return
        autoChoicePending = true
        main.postDelayed({
            autoChoicePending = false
            if (!autoChoose || !wanted || chosen != null || gatt != null) return@postDelayed
            val nearby = _state.value.nearby
            if (nearby.size == 1) choose(nearby.single()) else _state.update { it.copy(needsChoice = nearby.size > 1) }
        }, LOOK_AROUND_MS)
    }

    private val prune = object : Runnable {
        override fun run() {
            publishNearby()
            if (scanning) main.postDelayed(this, PRUNE_EVERY_MS)
        }
    }

    /** Drops bottles that went quiet and publishes the rest, closest first. */
    private fun publishNearby() {
        val cutoff = Instant.now().minusMillis(FORGET_AFTER_MS)
        val connected = gatt?.device?.address
        found.entries.removeAll { (address, entry) -> entry.second.lastSeen.isBefore(cutoff) && address != connected }
        val nearby = found.values.map { it.second }.sortedWith(compareBy({ it.distance }, { it.name }))
        // Advertisements come many times a second; only a change the list shows is passed on
        if (nearby.map { it.shown } != _state.value.nearby.map { it.shown }) _state.update { it.copy(nearby = nearby) }
    }

    // Connection

    private fun attach(device: BluetoothDevice, name: String) {
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        // Shows as out of range if the attempt takes too long
        main.removeCallbacks(notFound)
        main.postDelayed(notFound, FIND_WITHIN_MS)
        _state.update { it.copy(id = device.address, name = name, link = BottleLink.CONNECTING) }
        updateScan()
    }

    private fun reset() {
        gatt = null
        command = null
        requests.clear()
        busy = false
    }

    private fun lost(lostGatt: BluetoothGatt) {
        lostGatt.close()
        if (lostGatt != gatt) return
        reset()
        // Only a bottle that advertises again is back; until then it's out of range
        found.remove(lostGatt.device.address)
        publishNearby()
        _state.update { it.copy(link = if (wanted) BottleLink.LOST else BottleLink.DISCONNECTED) }
        updateScan()
        connectIfFound()
    }

    private fun servicesFound(gatt: BluetoothGatt) {
        val service = gatt.getService(BottleProtocol.SERVICE)
        if (service == null) {
            // The bottle took its service away (the simulator does this when it goes "out of range")
            gatt.disconnect()
            lost(gatt)
            return
        }
        for (characteristic in service.characteristics) {
            when (characteristic.uuid) {
                BottleProtocol.SIP -> enqueue { subscribe(it, characteristic) }
                BottleProtocol.BATTERY, BottleProtocol.FILL -> {
                    enqueue { subscribe(it, characteristic) }
                    enqueue { it.readCharacteristic(characteristic) }
                }
                BottleProtocol.COMMAND -> command = characteristic
            }
        }
        _state.update { it.copy(link = BottleLink.CONNECTED, lastSync = Instant.now()) }
    }

    private fun received(characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        when (characteristic.uuid) {
            BottleProtocol.SIP -> BottleProtocol.sip(value)?.let { sip ->
                _state.update { it.copy(lastSync = Instant.now()) }
                _sips.tryEmit(BottleSip(sip.milliliters, Instant.now().minusSeconds(sip.secondsAgo)))
            }
            BottleProtocol.BATTERY -> BottleProtocol.battery(value)?.let { battery ->
                _state.update { it.copy(batteryPercent = battery.percent, charging = battery.charging) }
            }
            BottleProtocol.FILL -> BottleProtocol.fill(value)?.let { fill ->
                _state.update { it.copy(fillMl = fill.milliliters, capacityMl = fill.capacity) }
            }
        }
    }

    // One request at a time

    private fun enqueue(request: (BluetoothGatt) -> Boolean) {
        requests.addLast(request)
        if (!busy) next()
    }

    /** Starts the next request; a request that couldn't start is skipped, as no callback will come. */
    private fun next() {
        val gatt = gatt
        busy = false
        while (gatt != null && requests.isNotEmpty()) {
            if (requests.removeFirst()(gatt)) {
                busy = true
                return
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun subscribe(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic): Boolean {
        gatt.setCharacteristicNotification(characteristic, true)
        val descriptor = characteristic.getDescriptor(BottleProtocol.CLIENT_CONFIG) ?: return false
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        } else {
            descriptor.value = value
            gatt.writeDescriptor(descriptor)
        }
    }

    @Suppress("DEPRECATION")
    private fun write(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray): Boolean {
        val type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(characteristic, value, type) == BluetoothStatusCodes.SUCCESS
        } else {
            characteristic.value = value
            characteristic.writeType = type
            gatt.writeCharacteristic(characteristic)
        }
    }

    // Callbacks, handled on the main thread

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            main.post { discovered(result) }
        }

        override fun onScanFailed(errorCode: Int) {
            main.post {
                scanning = false
                _state.update { it.copy(searching = false) }
                main.postDelayed({ updateScan() }, 3000)
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices()
                } else if (newState != BluetoothProfile.STATE_CONNECTING) {
                    lost(gatt)
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            main.post { servicesFound(gatt) }
        }

        override fun onServiceChanged(gatt: BluetoothGatt) {
            main.post {
                requests.clear()
                busy = false
                gatt.discoverServices()
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            main.post { next() }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            main.post { next() }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int,
        ) {
            main.post {
                if (status == BluetoothGatt.GATT_SUCCESS) received(characteristic, value)
                next()
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray,
        ) {
            main.post { received(characteristic, value) }
        }

        // Before Android 13 the value only comes with the characteristic
        @Deprecated("Replaced by the overload with the value on Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            val value = characteristic.value ?: ByteArray(0)
            onCharacteristicRead(gatt, characteristic, value, status)
        }

        @Deprecated("Replaced by the overload with the value on Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            val value = characteristic.value ?: return
            onCharacteristicChanged(gatt, characteristic, value)
        }
    }

    companion object {
        /** A bottle that wasn't heard from for this long is out of range. */
        private const val FORGET_AFTER_MS = 8_000L
        private const val PRUNE_EVERY_MS = 2_000L
        /** How long to look around before taking the only bottle in range. */
        private const val LOOK_AROUND_MS = 2_000L
        /** How long the chosen bottle may take to turn up before it shows as out of range. */
        private const val FIND_WITHIN_MS = 10_000L

        /** What the app has to ask for before it may scan and connect. */
        val permissions: Array<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }

        fun hasPermission(context: Context): Boolean = permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

        /** Whether this device can talk Bluetooth LE at all (emulators usually can't reach a bottle). */
        fun isAvailable(context: Context): Boolean =
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
                context.getSystemService(BluetoothManager::class.java)?.adapter != null
    }
}
