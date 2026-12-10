package at.drinkly.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import at.drinkly.app.bottle.BottleNicknames
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.drinkly.app.bottle.BottleLink
import at.drinkly.app.bottle.NearbyBottle
import at.drinkly.app.data.liters
import at.drinkly.app.ui.Dashboard
import at.drinkly.app.ui.components.BottleIcon
import at.drinkly.app.ui.components.BottleIllustration
import at.drinkly.app.ui.components.SectionCard
import at.drinkly.app.ui.theme.DrinklyColors
import at.drinkly.app.ui.theme.color
import java.time.Instant

/** How a bottle in the list relates to the phone. */
enum class RowState { OTHER, CONNECTING, CONNECTED }

/**
 * Everything about the bottle, shown in Profile: its state, connecting, finding it, and choosing it among
 * the bottles in range.
 */
@Composable
fun BottleCards(
    d: Dashboard,
    onToggle: () -> Unit,
    onChoose: (NearbyBottle) -> Unit,
    onDiscovering: (Boolean) -> Unit,
    onRename: (String) -> Unit,
    /** Only for the simulated bottle. */
    onSimulateSip: ((Int) -> Unit)?,
    /** Only for a bottle over Bluetooth. */
    onRingBottle: (() -> Unit)?,
) {
    // Bottles in range are only looked for by themselves while no bottle is connected; otherwise on request, briefly
    val connected = d.bottle.link == BottleLink.CONNECTED
    var searchRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(connected, searchRequested) {
        when {
            !connected -> onDiscovering(true)
            searchRequested -> {
                onDiscovering(true)
                delay(SEARCH_MS)
                onDiscovering(false)
                searchRequested = false
            }
            else -> onDiscovering(false)
        }
    }
    DisposableEffect(Unit) {
        onDispose { onDiscovering(false) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StatusCard(d, onToggle, onRename, onSimulateSip, onRingBottle)
        NearbyCard(d, onChoose, onSearch = { searchRequested = true })
    }
}

/** How long "Search for bottles" looks around while a bottle is connected. */
private const val SEARCH_MS = 10_000L

// TODO before the final release: decide whether "Find my bottle" stays (set this to true) or goes
//  (then also remove ringBottle in the view model and ring() in BluetoothBottle). Same switch in the iOS BottleCards.
private const val SHOW_FIND_MY_BOTTLE = false

@Composable
private fun StatusCard(
    d: Dashboard,
    onToggle: () -> Unit,
    onRename: (String) -> Unit,
    onSimulateSip: ((Int) -> Unit)?,
    onRingBottle: (() -> Unit)?,
) {
    val bottle = d.bottle
    var renaming by rememberSaveable { mutableStateOf(false) }
    val connected = bottle.link == BottleLink.CONNECTED
    val battery = bottle.batteryPercent?.let { "Battery $it%" + if (bottle.charging) " (charging)" else "" }
    // Below 20 % the battery turns orange, below 10 % red
    val batteryColor = bottle.batteryLevel.color.takeIf { connected }
    val status = when (bottle.link) {
        BottleLink.CONNECTED -> listOfNotNull("Connected", battery).joinToString(" · ")
        BottleLink.CONNECTING -> if (bottle.needsChoice) "Choose your bottle below" else "Looking for your bottle…"
        BottleLink.LOST ->
            if (bottle.bluetoothOff) "Bluetooth is off. Reconnects when it's back on."
            else "Out of range. Reconnects when it's nearby again."
        BottleLink.DISCONNECTED -> "Not connected"
    }
    SectionCard("Bottle") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BottleIllustration(Modifier.size(width = 40.dp, height = 100.dp), dimmed = !connected)
            Spacer(Modifier.width(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(bottle.displayName, Modifier.weight(1f, fill = false), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
                    if (bottle.id != null) {
                        IconButton(onClick = { renaming = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Rename bottle", tint = DrinklyColors.Blue, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (bottle.nickname != null) Text(bottle.name, fontSize = 13.sp, color = DrinklyColors.Muted)
                Text(
                    buildAnnotatedString {
                        append(status)
                        // The battery ends the text
                        if (batteryColor != null && battery != null) {
                            addStyle(SpanStyle(color = batteryColor, fontWeight = FontWeight.SemiBold), status.length - battery.length, status.length)
                        }
                    },
                    fontSize = 13.sp,
                    fontWeight = if (bottle.link == BottleLink.LOST) FontWeight.SemiBold else null,
                    color = if (bottle.link == BottleLink.LOST) DrinklyColors.Red else DrinklyColors.Muted,
                )
                val fill = bottle.fillMl
                if (connected && fill != null) {
                    Text(
                        bottle.capacityMl?.let { "${liters(fill)} of ${liters(it)} left" } ?: "${liters(fill)} left",
                        fontSize = 13.sp, color = DrinklyColors.Muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(onClick = onToggle, modifier = Modifier.fillMaxWidth()) {
            Text(if (bottle.link == BottleLink.DISCONNECTED) "Connect" else "Disconnect", fontWeight = FontWeight.SemiBold)
        }
        if (SHOW_FIND_MY_BOTTLE && connected && onRingBottle != null) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onRingBottle, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Find my bottle")
            }
        }
        if (connected && onSimulateSip != null) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { onSimulateSip(250) }, modifier = Modifier.fillMaxWidth()) {
                Text("Simulate a ${liters(250)} sip")
            }
        }
    }

    if (renaming) RenameDialog(bottle.displayName, bottle.name, onDismiss = { renaming = false }, onSave = {
        onRename(it)
        renaming = false
    })
}

/** Asks for a new name; an empty one goes back to the bottle's own [ownName]. */
@Composable
private fun RenameDialog(current: String, ownName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename bottle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Only shown in this app. Leave it empty to use \u201C$ownName\u201D.", fontSize = 14.sp, color = DrinklyColors.Muted)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(BottleNicknames.MAX_LENGTH) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(name) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NearbyCard(d: Dashboard, onChoose: (NearbyBottle) -> Unit, onSearch: () -> Unit) {
    val bottle = d.bottle
    // The connected bottle may stop advertising, so it's listed even when the scan doesn't see it; one out of range isn't
    val current = bottle.id?.takeIf { bottle.link == BottleLink.CONNECTED || bottle.link == BottleLink.CONNECTING }
    val rows = bottle.nearby.toMutableList()
    if (current != null && rows.none { it.id == current }) {
        rows.add(0, NearbyBottle(current, bottle.name, 0, Instant.now(), bottle.nickname))
    }

    SectionCard("Bottles nearby") {
        if (bottle.needsChoice) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = DrinklyColors.Blue, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Several bottles are in range. Tap yours.", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Blue)
            }
            Spacer(Modifier.height(6.dp))
        }
        rows.forEach { row ->
            val state = when {
                row.id != current -> RowState.OTHER
                bottle.link == BottleLink.CONNECTED -> RowState.CONNECTED
                else -> RowState.CONNECTING
            }
            NearbyRow(row, state, onChoose = { onChoose(row) })
        }
        // Without a connected bottle the phone keeps looking, so new bottles show up here; with one, on request
        when {
            bottle.searching -> Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(if (rows.isEmpty()) "Searching for bottles…" else "Searching for new bottles…", fontSize = 13.sp, color = DrinklyColors.Muted)
            }
            bottle.bluetoothOff -> Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.BluetoothDisabled, contentDescription = null, tint = DrinklyColors.Muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(10.dp))
                Text("Turn on and allow Bluetooth to find bottles.", fontSize = 13.sp, color = DrinklyColors.Muted)
            }
            else -> OutlinedButton(onClick = onSearch, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Search for bottles")
            }
        }
    }
}

/** One bottle in range; tap to connect it. */
@Composable
fun NearbyRow(bottle: NearbyBottle, state: RowState, onChoose: () -> Unit) {
    val other = state == RowState.OTHER
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = other, role = Role.Button, onClickLabel = "Connect", onClick = onChoose)
            .semantics { selected = state == RowState.CONNECTED }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (other) DrinklyColors.Sky else DrinklyColors.Blue),
            contentAlignment = Alignment.Center,
        ) {
            Icon(BottleIcon, contentDescription = null, tint = if (other) DrinklyColors.Blue else Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(bottle.displayName, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
            val status = when (state) {
                RowState.CONNECTED -> "Your bottle"
                RowState.CONNECTING -> "Connecting…"
                RowState.OTHER -> bottle.signal
            }
            // A renamed bottle still shows its own name, so it can be found on the bottle
            Text(if (bottle.nickname == null) status else "${bottle.name} · $status", fontSize = 13.sp, color = DrinklyColors.Muted)
        }
        when (state) {
            RowState.CONNECTED -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DrinklyColors.Blue)
            RowState.CONNECTING -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            RowState.OTHER -> Text("Connect", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Blue)
        }
    }
}
