package at.drinkly.app.bottle

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Demo bottles: two of them are "in range", so choosing one can be tried out. The chosen one pairs after a
 * short delay, slowly drains its battery and sends sips on request.
 */
class SimulatedBottle(context: Context, private val scope: CoroutineScope) : BottleConnection {

    private val _state = MutableStateFlow(BottleState())
    private val _sips = MutableSharedFlow<BottleSip>(extraBufferCapacity = 8)
    private var job: Job? = null
    private var searchJob: Job? = null
    override var autoChoose = true
    private val store = ChosenBottle.Store(context)
    private var chosen = store.load()

    override val state: StateFlow<BottleState> = _state.asStateFlow()
    override val sips: SharedFlow<BottleSip> = _sips.asSharedFlow()

    override fun connect() {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.update { it.copy(link = BottleLink.CONNECTING) }
            delay(1200)
            val demo = demoBottles()
            val bottle = chosen?.let { c -> demo.firstOrNull { c.matches(it.id, it.name) } }
            if (bottle == null) {
                _state.update { it.copy(nearby = demo, needsChoice = true) }
                return@launch
            }
            _state.update {
                it.copy(
                    id = bottle.id, name = bottle.name, nearby = demo, needsChoice = false,
                    link = BottleLink.CONNECTED, batteryPercent = it.batteryPercent ?: 85, lastSync = Instant.now(),
                )
            }
            while (true) {
                delay(10 * 60 * 1000L)
                _state.update { it.copy(batteryPercent = ((it.batteryPercent ?: 85) - 1).coerceAtLeast(5)) }
            }
        }
    }

    override fun disconnect() {
        job?.cancel()
        _state.update { it.copy(link = BottleLink.DISCONNECTED) }
    }

    override fun choose(bottle: NearbyBottle) {
        val choice = ChosenBottle(bottle.id, bottle.name)
        store.save(choice)
        chosen = choice
        disconnect()
        _state.update { it.copy(batteryPercent = null) }
        connect()
    }

    override fun setDiscovering(on: Boolean) {
        searchJob?.cancel()
        _state.update { it.copy(searching = on) }
        if (!on) return
        // Start over and let the demo bottles show up one after the other, like a real search
        _state.update { it.copy(nearby = emptyList()) }
        searchJob = scope.launch {
            for (bottle in demoBottles()) {
                delay(1200)
                _state.update { it.copy(nearby = it.nearby + bottle) }
            }
        }
    }

    // The demo bottles never go out of range, so there is nothing to look for again
    override fun refresh() {}

    override fun close() = disconnect()

    fun simulateSip(milliliters: Int) {
        if (_state.value.link != BottleLink.CONNECTED) return
        _state.update { it.copy(lastSync = Instant.now()) }
        _sips.tryEmit(BottleSip(milliliters, Instant.now()))
    }

    private fun demoBottles() = listOf(
        NearbyBottle("demo-1A2B", "Drinkly Bottle 1A2B", -52, Instant.now()),
        NearbyBottle("demo-7C3D", "Drinkly Bottle 7C3D", -79, Instant.now()),
    )
}
