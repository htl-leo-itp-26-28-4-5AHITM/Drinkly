package at.drinkly.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.background
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import at.drinkly.app.data.liters
import at.drinkly.app.data.litersValue
import at.drinkly.app.bottle.BatteryLevel
import at.drinkly.app.bottle.BottleLink
import at.drinkly.app.bottle.BottleState
import at.drinkly.app.data.Hydration
import at.drinkly.app.data.HydrationMessage
import at.drinkly.app.data.HydrationStatus
import at.drinkly.app.ui.Dashboard
import at.drinkly.app.ui.components.BottleIllustration
import at.drinkly.app.ui.components.HydrationScene
import at.drinkly.app.ui.components.WaterSurface
import at.drinkly.app.ui.components.rememberWaterSurface
import at.drinkly.app.ui.components.underwater
import at.drinkly.app.ui.components.pressScale
import at.drinkly.app.ui.components.pressable
import at.drinkly.app.ui.theme.DrinklyColors
import at.drinkly.app.ui.theme.accent
import at.drinkly.app.ui.theme.accentOnWater
import at.drinkly.app.ui.theme.color
import at.drinkly.app.ui.theme.water
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    d: Dashboard,
    onAdd: (Int) -> Unit,
    onRefresh: () -> Unit,
    /** Pulled down from the top: reloads the drinks and the bottle's connection and fill level. */
    onPullRefresh: () -> Unit,
    onBottle: () -> Unit,
    playIntro: Boolean = false,
    onIntroPlayed: () -> Unit = {},
) {
    var showAddSheet by rememberSaveable { mutableStateOf(false) }

    val accent by animateColorAsState(d.status.accent, label = "accent")
    val water by animateColorAsState(d.status.water, label = "water")
    val accentOnWater by animateColorAsState(d.status.accentOnWater, label = "accentOnWater")
    // Water follows new drinks slowly; Animatable so the intro can snap it to the current level first
    val fill = remember { Animatable(d.progress) }
    LaunchedEffect(d.progress) { fill.animateTo(d.progress, spring(stiffness = Spring.StiffnessVeryLow)) }
    val progress by rememberUpdatedState(d.progress)
    val animatedMl by animateIntAsState(d.todayMl, label = "ml")

    // On opening the app the number counts up from 0 and the water rises with it
    val intro = remember { Animatable(if (playIntro) 0f else 1f) }
    var introRunning by remember { mutableStateOf(false) }
    val hasEntries by rememberUpdatedState(d.entries.isNotEmpty())
    LaunchedEffect(playIntro) {
        if (!playIntro) return@LaunchedEffect
        intro.snapTo(0f)
        introRunning = true
        // On a cold start, wait briefly for the first load so it doesn't count up to 0
        withTimeoutOrNull(2000) { snapshotFlow { hasEntries }.first { it } }
        fill.snapTo(progress)
        intro.animateTo(1f, tween(durationMillis = 1200, easing = EaseOutCubic))
        onIntroPlayed()
        introRunning = false
    }
    // While an intro is requested but hasn't started yet (the effect runs a frame later), show 0, not the old value
    val introFactor = if (playIntro && !introRunning) 0f else intro.value
    val shownMl = (animatedMl * introFactor).roundToInt()
    val surface = rememberWaterSurface { fill.value * introFactor }

    // Pulling down from the top refreshes the drinks and the bottle
    var refreshing by remember { mutableStateOf(false) }
    val loading by rememberUpdatedState(d.sync.loading)
    LaunchedEffect(refreshing) {
        if (!refreshing) return@LaunchedEffect
        // Long enough to be seen, and until the drinks are loaded
        delay(800)
        withTimeoutOrNull(10_000) { snapshotFlow { loading }.first { !it } }
        refreshing = false
    }
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            onPullRefresh()
        },
        modifier = Modifier.fillMaxSize(),
        state = pullState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = refreshing,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            )
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The screen itself doesn't scroll; this only gives the pull something to drag
            Box(Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().height(maxHeight)) {
                HydrationScene(
                    surface = surface,
                    water = water,
                    modifier = Modifier.fillMaxSize(),
                )

                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 24.dp)
                        .padding(top = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BottlePill(d.bottle, onBottle)
                        Spacer(Modifier.weight(1f))
                        SyncButton(d, surface, onRefresh)
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "${greeting(d.now.hour)}, ${d.account?.name.orEmpty()}",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DrinklyColors.Navy,
                        modifier = Modifier.underwater(surface, DrinklyColors.NavyOnWater).semantics { heading() },
                    )
                }

                // Hero: today's amount with the streak under it, together in the vertical middle of the screen
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        Modifier.semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        // Invisible twin of the unit on the left, so the digits themselves are centred
                        Text("L", Modifier.alignByBaseline().alpha(0f).clearAndSetSemantics {}, fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            litersValue(shownMl),
                            Modifier.alignByBaseline().underwater(surface, accentOnWater),
                            fontSize = 136.sp,
                            lineHeight = 136.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-6).sp,
                            color = accent,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("L", Modifier.alignByBaseline().underwater(surface, accentOnWater), fontSize = 40.sp, fontWeight = FontWeight.SemiBold, color = accent)
                    }
                    StreakLine(d.streak, surface)
                    // The status card is hidden for now; bring it back with StatusCard(d.message, d.streak)
                }

                // The main action, within thumb reach on the water above the bottom bar
                val source = remember { MutableInteractionSource() }
                Button(
                    onClick = { showAddSheet = true },
                    interactionSource = source,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 92.dp + 32.dp)
                        .pressScale(source)
                        .size(72.dp)
                        .shadow(16.dp, CircleShape, ambientColor = DrinklyColors.Shadow, spotColor = DrinklyColors.Shadow.copy(alpha = 0.35f)),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = DrinklyColors.Card, contentColor = DrinklyColors.Blue),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add a drink", modifier = Modifier.size(36.dp))
                }
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }, containerColor = DrinklyColors.Card) {
            AddDrinkSheet(d.todayMl, d.settings.goalMl, d.lastHourMl, onAdd = { ml ->
                onAdd(ml)
                showAddSheet = false
            })
        }
    }
}

private val HydrationStatus.icon: ImageVector
    get() = when (this) {
        HydrationStatus.BEHIND -> Icons.Outlined.WaterDrop
        HydrationStatus.SLIGHTLY_BEHIND, HydrationStatus.ON_TRACK -> Icons.Rounded.WaterDrop
        HydrationStatus.GOAL_REACHED -> Icons.Rounded.Verified
        HydrationStatus.TOO_MUCH -> Icons.Rounded.PanTool
    }

/** What's going on right now plus the streak, as one pill (currently not shown on Today): status on the left, streak chip on the right. */
@Composable
private fun StatusCard(message: HydrationMessage, streak: Int) {
    val shape = RoundedCornerShape(50)
    val accent = message.status.accent
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(12.dp, shape, ambientColor = DrinklyColors.Shadow.copy(alpha = 0.2f), spotColor = DrinklyColors.Shadow.copy(alpha = 0.2f))
            .clip(shape)
            .background(DrinklyColors.Card.copy(alpha = 0.95f))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            message.status.icon, contentDescription = null, tint = Color.White,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(accent)
                .padding(11.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(message.title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
        StreakChip(streak)
    }
}

private fun greeting(hour: Int) = when (hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

/** The streak as a small line under the number: a warm flame while it runs, grey at zero. */
@Composable
private fun StreakLine(streak: Int, surface: WaterSurface) {
    val active = streak > 0
    Row(
        Modifier.clearAndSetSemantics { contentDescription = "$streak-day streak" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.LocalFireDepartment, contentDescription = null,
            tint = if (active) Flame else DrinklyColors.NoData,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(2.dp))
        Text(
            "$streak",
            Modifier.underwater(surface, if (active) DrinklyColors.NavyOnWater else DrinklyColors.MutedOnWater),
            fontSize = 24.sp, fontWeight = FontWeight.Bold,
            color = if (active) DrinklyColors.Navy else DrinklyColors.Muted,
        )
    }
}

private val Flame = Color(0xFFFF8A3D)

@Composable
private fun StreakChip(streak: Int) {
    val active = streak > 0
    val color = if (active) DrinklyColors.Blue else DrinklyColors.Muted
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) DrinklyColors.Sky else DrinklyColors.NoData.copy(alpha = 0.3f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clearAndSetSemantics { contentDescription = "$streak-day streak" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("$streak", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color)
        Spacer(Modifier.width(3.dp))
        Text(if (streak == 1) "day" else "days", fontSize = 13.sp, color = DrinklyColors.Muted)
    }
}

/** The bottle's connection and battery in one pill; tap to open the bottle in Profile. */
@Composable
private fun BottlePill(bottle: BottleState, onClick: () -> Unit) {
    val connected = bottle.link == BottleLink.CONNECTED
    val battery = bottle.batteryPercent?.let { "$it %" }
    // Below 20 % the battery turns orange, below 10 % red
    val batteryColor = bottle.batteryLevel.color.takeIf { connected }
    val text = when (bottle.link) {
        BottleLink.CONNECTED -> listOfNotNull("Paired", battery).joinToString(" · ")
        BottleLink.CONNECTING -> if (bottle.needsChoice) "Choose bottle" else "Pairing…"
        BottleLink.LOST -> if (bottle.bluetoothOff) "Bluetooth off" else "Out of range"
        BottleLink.DISCONNECTED -> "Bottle off"
    }
    val dot = when (bottle.link) {
        BottleLink.CONNECTED -> batteryColor ?: DrinklyColors.Blue
        BottleLink.LOST -> DrinklyColors.Red
        else -> DrinklyColors.NoData
    }
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .shadow(18.dp, shape, ambientColor = DrinklyColors.Shadow.copy(alpha = 0.6f), spotColor = DrinklyColors.Shadow.copy(alpha = 0.6f))
            .pressable(shape, onClick = onClick)
            .background(DrinklyColors.Card)
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .clearAndSetSemantics {
                val warning = when (bottle.batteryLevel) {
                    BatteryLevel.OK -> ""
                    BatteryLevel.LOW -> ", battery low"
                    BatteryLevel.ALMOST_EMPTY -> ", battery almost empty"
                }
                contentDescription = "${bottle.displayName}: $text${if (connected) warning else ""}, tap to open the bottle in Profile"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BottleIllustration(Modifier.size(width = 9.dp, height = 20.dp), dimmed = !connected)
        Text(
            buildAnnotatedString {
                append(text)
                // The percentage ends the text
                if (batteryColor != null && battery != null) addStyle(SpanStyle(color = batteryColor), text.length - battery.length, text.length)
            },
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink,
        )
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
    }
}

/** Backend status as a cloud, checked while live and crossed out otherwise; tap to reload. */
@Composable
private fun SyncButton(d: Dashboard, surface: WaterSurface, onRefresh: () -> Unit) {
    val live = d.sync.live && d.sync.error == null
    val (icon, description) = when {
        live -> Icons.Rounded.CloudDone to "Synced"
        d.sync.error != null -> Icons.Rounded.CloudOff to "Offline, tap to retry"
        else -> Icons.Rounded.CloudOff to "Not synced, tap to retry"
    }
    IconButton(onClick = onRefresh) {
        Icon(
            icon, contentDescription = description,
            modifier = Modifier.underwater(surface, if (live) DrinklyColors.BlueOnWater else DrinklyColors.RedOnWater),
            tint = if (live) DrinklyColors.Blue else DrinklyColors.Red,
        )
    }
}

/** A plain outlined glass, filled up to [level] (0..1). */
@Composable
private fun GlassIcon(level: Float) {
    Canvas(Modifier.size(width = 20.dp, height = 24.dp)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2
        val top = inset
        val bottom = size.height - inset
        val topLeft = inset
        val topRight = size.width - inset
        val taper = size.width * 0.14f
        fun leftAt(y: Float) = topLeft + taper * (y - top) / (bottom - top)
        fun rightAt(y: Float) = topRight - taper * (y - top) / (bottom - top)

        val waterTop = bottom - (bottom - top) * level
        val water = Path().apply {
            moveTo(leftAt(waterTop), waterTop)
            lineTo(rightAt(waterTop), waterTop)
            lineTo(rightAt(bottom), bottom)
            lineTo(leftAt(bottom), bottom)
            close()
        }
        drawPath(water, DrinklyColors.Blue.copy(alpha = 0.3f))

        val glass = Path().apply {
            moveTo(topLeft, top)
            lineTo(leftAt(bottom), bottom)
            lineTo(rightAt(bottom), bottom)
            lineTo(topRight, top)
        }
        drawPath(glass, DrinklyColors.Blue, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private val presets = listOf("Cup" to 150, "Glass" to 250, "Can" to 330, "Bottle" to 500)

@OptIn(ExperimentalMaterial3Api::class) // SliderDefaults.Track without the tick dots
@Composable
private fun AddDrinkSheet(todayMl: Int, goalMl: Int, lastHourMl: Int, onAdd: (Int) -> Unit) {
    var amount by rememberSaveable { mutableFloatStateOf(200f) }
    var showInfo by remember { mutableStateOf(false) }
    val custom = amount.roundToInt()

    // A gentle hint when the amount would be more than the body needs
    val warning = when {
        lastHourMl + custom > Hydration.MAX_PER_HOUR_ML -> "That's over 1 L within an hour. Better spread it out."
        todayMl + custom >= goalMl * Hydration.TOO_MUCH_FACTOR -> "That brings you to ${liters(todayMl + custom)}, well above your goal."
        else -> null
    }

    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Add a drink", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
            Box {
                IconButton(onClick = { showInfo = !showInfo }) {
                    Icon(Icons.Outlined.Info, contentDescription = "About adding drinks", tint = DrinklyColors.Blue)
                }
                if (showInfo) {
                    Popup(
                        offset = IntOffset(0, with(LocalDensity.current) { 48.dp.roundToPx() }),
                        onDismissRequest = { showInfo = false },
                        properties = PopupProperties(focusable = true),
                    ) {
                        Text(
                            "Sips from your Drinkly bottle are logged automatically. Add drinks from other glasses or bottles here.",
                            modifier = Modifier
                                .width(260.dp)
                                .shadow(12.dp, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .background(DrinklyColors.Card)
                                .padding(14.dp),
                            fontSize = 14.sp,
                            color = DrinklyColors.Ink,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            presets.forEach { (name, ml) ->
                val shape = RoundedCornerShape(18.dp)
                Column(
                    Modifier
                        .weight(1f)
                        .pressable(shape) { onAdd(ml) }
                        .background(DrinklyColors.Sky)
                        .border(1.dp, DrinklyColors.Water, shape)
                        .padding(vertical = 14.dp)
                        .clearAndSetSemantics { contentDescription = "Add $name, ${liters(ml)}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GlassIcon(level = (ml / 600f).coerceAtMost(0.85f))
                    Spacer(Modifier.height(6.dp))
                    Text(liters(ml), fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
                    Text(name, fontSize = 12.sp, color = DrinklyColors.Muted)
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Other amount", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
            Text(liters(custom), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Blue)
        }
        Slider(
            value = amount,
            onValueChange = { amount = it },
            valueRange = 50f..1000f,
            steps = 18, // snaps to 50 ml, but without drawing the tick dots
            modifier = Modifier.semantics { contentDescription = "Amount, ${liters(custom)}" },
            track = { state -> SliderDefaults.Track(state, drawStopIndicator = null, drawTick = { _, _ -> }) },
        )
        Row {
            Text(liters(50), Modifier.weight(1f), fontSize = 12.sp, color = DrinklyColors.Muted)
            Text(liters(1000), fontSize = 12.sp, color = DrinklyColors.Muted)
        }

        AnimatedVisibility(warning != null) {
            Row(
                Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DrinklyColors.Sky)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.PanTool, contentDescription = null, tint = DrinklyColors.Navy, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(warning.orEmpty(), fontSize = 13.sp, color = DrinklyColors.Navy)
            }
        }

        Spacer(Modifier.height(16.dp))
        val source = remember { MutableInteractionSource() }
        Button(
            onClick = { onAdd(custom) },
            interactionSource = source,
            modifier = Modifier.pressScale(source).fillMaxWidth().height(54.dp),
        ) {
            Text("Add ${liters(custom)}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}
