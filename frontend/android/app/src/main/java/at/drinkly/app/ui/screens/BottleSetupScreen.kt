package at.drinkly.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.drinkly.app.bottle.BottleLink
import at.drinkly.app.bottle.BottleState
import at.drinkly.app.bottle.NearbyBottle
import at.drinkly.app.data.HydrationStatus
import at.drinkly.app.ui.components.BottleIllustration
import at.drinkly.app.ui.components.HydrationScene
import at.drinkly.app.ui.components.SectionCard
import at.drinkly.app.ui.components.rememberWaterSurface
import at.drinkly.app.ui.theme.DrinklyColors
import at.drinkly.app.ui.theme.water
import java.time.Instant

private enum class SetupPhase { SEARCHING, FOUND, CONNECTING, CONNECTED }

/**
 * After signing up or logging in: shows the first bottle found in large, to connect it with one tap, or
 * another one from the list, or to go on without a bottle. A bottle this phone already knows connects by
 * itself and is confirmed here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottleSetupScreen(
    bottle: BottleState,
    onConnect: (NearbyBottle) -> Unit,
    onDiscovering: (Boolean) -> Unit,
    onDone: () -> Unit,
) {
    // The bottle shown in large: the first one found until the user picks another
    var featuredId by rememberSaveable { mutableStateOf<String?>(null) }
    // The bottle the user asked to connect
    var chosenId by rememberSaveable { mutableStateOf<String?>(null) }
    var showList by rememberSaveable { mutableStateOf(false) }
    var confirmSkip by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDiscovering(true)
        onDispose { onDiscovering(false) }
    }

    val nearby = bottle.nearby
    // A bottle this phone chose before connects by itself
    val known = bottle.id?.takeIf { bottle.link != BottleLink.DISCONNECTED }?.let { id ->
        nearby.firstOrNull { it.id == id } ?: NearbyBottle(id, bottle.name, 0, Instant.now(), bottle.nickname)
    }
    val featured = nearby.firstOrNull { it.id == featuredId } ?: known ?: nearby.firstOrNull()
    LaunchedEffect(featured?.id) { if (featuredId == null) featuredId = featured?.id }

    val phase = when {
        featured == null -> SetupPhase.SEARCHING
        (chosenId == featured.id || (chosenId == null && known?.id == featured.id)) && bottle.id == featured.id ->
            if (bottle.link == BottleLink.CONNECTED) SetupPhase.CONNECTED else SetupPhase.CONNECTING
        else -> SetupPhase.FOUND
    }

    val haptics = LocalHapticFeedback.current
    LaunchedEffect(phase) {
        if (phase == SetupPhase.CONNECTED) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }

    fun connect(target: NearbyBottle) {
        featuredId = target.id
        chosenId = target.id
        onConnect(target)
    }

    val surface = rememberWaterSurface { 0.35f }
    Box(Modifier.fillMaxSize()) {
        HydrationScene(surface, HydrationStatus.ON_TRACK.water, Modifier.fillMaxSize())

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Text(
                "Connect your bottle",
                Modifier.semantics { heading() },
                fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold,
                color = DrinklyColors.Navy, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            BottleCard(featured, phase, bottle.searching)
            Spacer(Modifier.weight(1f))

            Button(
                onClick = { if (phase == SetupPhase.CONNECTED) onDone() else featured?.let(::connect) },
                enabled = phase == SetupPhase.FOUND || phase == SetupPhase.CONNECTED,
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().height(56.dp),
            ) {
                when (phase) {
                    SetupPhase.CONNECTING -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    SetupPhase.CONNECTED -> Text("Continue", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    else -> Text("Connect", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (nearby.isNotEmpty()) {
                TextButton(onClick = { showList = true }) {
                    Text("Select another bottle", fontWeight = FontWeight.SemiBold)
                }
            }
            if (phase != SetupPhase.CONNECTED) {
                TextButton(onClick = { confirmSkip = true }) {
                    Text("Continue without bottle", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (confirmSkip) {
        AlertDialog(
            onDismissRequest = { confirmSkip = false },
            title = { Text("Continue without a bottle?") },
            text = { Text("You can connect your bottle later in Profile.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSkip = false
                    onDone()
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { confirmSkip = false }) { Text("Cancel") } },
        )
    }

    if (showList) {
        ModalBottomSheet(onDismissRequest = { showList = false }, containerColor = DrinklyColors.Sky) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            ) {
                Text(
                    "Bottles nearby",
                    Modifier.fillMaxWidth().semantics { heading() },
                    fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink,
                )
                Spacer(Modifier.height(14.dp))
                SectionCard {
                    nearby.forEach { row ->
                        val state = when {
                            row.id != chosenId || bottle.id != row.id -> RowState.OTHER
                            bottle.link == BottleLink.CONNECTED -> RowState.CONNECTED
                            else -> RowState.CONNECTING
                        }
                        NearbyRow(row, state, onChoose = {
                            connect(row)
                            showList = false
                        })
                    }
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Searching for more bottles…", fontSize = 13.sp, color = DrinklyColors.Muted)
                    }
                }
            }
        }
    }
}

/** The bottle in large, with rings spreading out while the phone is still looking. */
@Composable
private fun BottleCard(featured: NearbyBottle?, phase: SetupPhase, searching: Boolean) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .shadow(20.dp, shape, ambientColor = DrinklyColors.Shadow, spotColor = DrinklyColors.Shadow.copy(alpha = 0.2f))
            .clip(shape)
            .background(DrinklyColors.Card)
            .padding(vertical = 28.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
            if (phase == SetupPhase.SEARCHING) {
                val transition = rememberInfiniteTransition(label = "rings")
                repeat(2) { ring ->
                    val progress by transition.animateFloat(
                        0f, 1f,
                        infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart, StartOffset(ring * 900)),
                        label = "ring$ring",
                    )
                    Box(
                        Modifier
                            .size(170.dp)
                            .graphicsLayer {
                                val scale = 0.8f + 0.5f * progress
                                scaleX = scale
                                scaleY = scale
                                alpha = 1f - progress
                            }
                            .border(2.dp, DrinklyColors.Blue.copy(alpha = 0.35f), CircleShape),
                    )
                }
            }
            Box(Modifier.size(170.dp).clip(CircleShape).background(DrinklyColors.Sky))
            BottleIllustration(Modifier.size(width = 62.dp, height = 150.dp), dimmed = phase == SetupPhase.SEARCHING)
            // The plain overload, not the Column one (this is inside a Box)
            androidx.compose.animation.AnimatedVisibility(
                phase == SetupPhase.CONNECTED,
                Modifier.offset(x = 58.dp, y = 58.dp),
                enter = scaleIn() + fadeIn(),
            ) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(DrinklyColors.Card), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DrinklyColors.Green, modifier = Modifier.size(36.dp))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            featured?.displayName ?: "Looking for your bottle…",
            fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            when (phase) {
                SetupPhase.SEARCHING ->
                    if (searching) "Turn your bottle on and keep it close." else "Turn on and allow Bluetooth to find your bottle."
                SetupPhase.FOUND -> featured?.signal.orEmpty()
                SetupPhase.CONNECTING -> "Connecting…"
                SetupPhase.CONNECTED -> "Connected"
            },
            fontSize = 15.sp, color = DrinklyColors.Muted, textAlign = TextAlign.Center,
        )
    }
}
