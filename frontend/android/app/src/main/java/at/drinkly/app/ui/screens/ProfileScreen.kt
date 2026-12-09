package at.drinkly.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.drinkly.app.data.liters
import at.drinkly.app.bottle.BottleLink
import at.drinkly.app.data.AppSettings
import at.drinkly.app.data.Appearance
import at.drinkly.app.data.Hydration
import at.drinkly.app.ui.Dashboard
import at.drinkly.app.ui.components.BottleIllustration
import at.drinkly.app.ui.components.PillPicker
import at.drinkly.app.ui.components.SectionCard
import at.drinkly.app.ui.theme.DrinklyColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

@Composable
fun ProfileScreen(
    d: Dashboard,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onToggleBottle: () -> Unit,
    /** Only for the simulated bottle. */
    onSimulateSip: ((Int) -> Unit)?,
    /** Only for a bottle over Bluetooth. */
    onRingBottle: (() -> Unit)?,
) {
    val s = d.settings

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(DrinklyColors.Blue),
                contentAlignment = Alignment.Center,
            ) {
                Text(s.username.take(2).uppercase(), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(s.username, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
                Text("${d.streak}-day streak · ${liters(s.goalMl)} goal", color = DrinklyColors.Muted)
            }
        }

        SectionCard("Name") {
            CommitTextField(s.username, onCommit = { name -> onUpdate { it.copy(username = name) } })
        }

        SectionCard("Daily goal") {
            Text(liters(s.goalMl), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Blue)
            Slider(
                value = s.goalMl.toFloat(),
                onValueChange = { v -> onUpdate { it.copy(goalMl = (v / 50).roundToInt() * 50) } },
                valueRange = 1000f..4000f,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Body weight", Modifier.weight(1f), color = DrinklyColors.Ink)
                FilledTonalIconButton(
                    onClick = { onUpdate { it.copy(weightKg = (it.weightKg - 1).coerceAtLeast(30)) } },
                ) { Icon(Icons.Rounded.Remove, contentDescription = "Less weight") }
                Text(
                    "${s.weightKg} kg", Modifier.width(72.dp), textAlign = TextAlign.Center,
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink,
                )
                FilledTonalIconButton(
                    onClick = { onUpdate { it.copy(weightKg = (it.weightKg + 1).coerceAtMost(200)) } },
                ) { Icon(Icons.Rounded.Add, contentDescription = "More weight") }
            }
            val suggested = Hydration.suggestedGoal(s.weightKg)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Suggested: ${liters(suggested)}", Modifier.weight(1f), fontSize = 13.sp, color = DrinklyColors.Muted)
                TextButton(
                    onClick = { onUpdate { it.copy(goalMl = suggested.coerceIn(1000, 4000)) } },
                    enabled = suggested != s.goalMl,
                ) { Text("Use as goal") }
            }
        }

        SectionCard("Goal over time") {
            GoalHistoryChart(d, Modifier.fillMaxWidth().height(130.dp))
        }

        SectionCard("Bottle") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BottleIllustration(Modifier.size(width = 28.dp, height = 70.dp), dimmed = d.bottle.link != BottleLink.CONNECTED)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.bottle.name, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
                    Text(
                        when (d.bottle.link) {
                            BottleLink.CONNECTED -> listOfNotNull(
                                "Paired",
                                "battery ${d.bottle.batteryPercent ?: 0}%" + if (d.bottle.charging) " (charging)" else "",
                                d.bottle.fillMl?.let { "${liters(it)} left" },
                            ).joinToString(" · ")
                            BottleLink.CONNECTING -> "Pairing…"
                            BottleLink.DISCONNECTED -> "Not connected"
                        },
                        fontSize = 13.sp, color = DrinklyColors.Muted,
                    )
                }
                Button(onClick = onToggleBottle) {
                    Text(if (d.bottle.link == BottleLink.DISCONNECTED) "Connect" else "Disconnect")
                }
            }
            if (d.bottle.link == BottleLink.CONNECTED && onSimulateSip != null) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { onSimulateSip(250) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Simulate a ${liters(250)} sip")
                }
            }
            if (d.bottle.link == BottleLink.CONNECTED && onRingBottle != null) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onRingBottle, modifier = Modifier.fillMaxWidth()) {
                    Text("Find my bottle")
                }
            }
        }

        SectionCard("Appearance") {
            PillPicker(Appearance.entries, s.appearance, { it.label }) { appearance -> onUpdate { it.copy(appearance = appearance) } }
        }

        var showDeveloper by rememberSaveable { mutableStateOf(false) }
        SectionCard {
            val chevron by animateFloatAsState(if (showDeveloper) 180f else 0f, label = "chevron")
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClickLabel = if (showDeveloper) "Collapse" else "Expand") { showDeveloper = !showDeveloper },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Developer Settings", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Muted)
                Icon(Icons.Rounded.ExpandMore, contentDescription = null, Modifier.rotate(chevron), tint = DrinklyColors.Muted)
            }
            AnimatedVisibility(showDeveloper) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    Text("Server", fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
                    Spacer(Modifier.height(6.dp))
                    CommitTextField(s.backendUrl, keyboardType = KeyboardType.Uri, onCommit = { url -> onUpdate { it.copy(backendUrl = url) } })
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val (color, text) = when {
                            d.sync.error != null -> DrinklyColors.NoData to "Not reachable"
                            d.sync.live -> DrinklyColors.Blue to "Live connection"
                            else -> DrinklyColors.Muted to "Connecting…"
                        }
                        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                        Spacer(Modifier.width(8.dp))
                        Text(text, fontSize = 13.sp, color = DrinklyColors.Muted)
                    }
                }
            }
        }
    }
}

/** Step line of the daily goal over the last weeks, so you can see what it used to be. */
@Composable
private fun GoalHistoryChart(d: Dashboard, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = DrinklyColors.Muted)
    // Last 30 days, or back to the first real change (the first entry is the "since always" goal)
    val start = minOf(d.today.minusDays(30), d.goalHistory.getOrNull(1)?.day ?: d.today)
    val totalDays = ChronoUnit.DAYS.between(start, d.today).toFloat()
    val points = listOf(start to d.goalOn(start)) +
        d.goalHistory.filter { it.day.isAfter(start) && it.day.isBefore(d.today) }.map { it.day to it.goalMl } +
        listOf(d.today to d.settings.goalMl)
    val top = (points.maxOf { it.second } * 1.25f)
    val dateFormat = DateTimeFormatter.ofPattern("d MMM")

    Canvas(modifier.semantics { contentDescription = "Daily goal over time, currently ${liters(d.settings.goalMl)}" }) {
        val axisWidth = 34.dp.toPx()
        val labelHeight = 18.dp.toPx()
        val h = size.height - labelHeight
        val w = size.width - axisWidth
        fun x(day: LocalDate) = axisWidth + w * ChronoUnit.DAYS.between(start, day) / totalDays
        fun y(ml: Int) = h - h * ml / top

        for (ml in 0..top.toInt() step 1000) {
            drawLine(DrinklyColors.Line, Offset(axisWidth, y(ml)), Offset(size.width, y(ml)), strokeWidth = 1.dp.toPx())
            val layout = measurer.measure(liters(ml), style)
            drawText(layout, topLeft = Offset(axisWidth - 6.dp.toPx() - layout.size.width, y(ml) - layout.size.height / 2f))
        }

        val line = Path()
        points.forEachIndexed { i, (day, goal) ->
            if (i == 0) line.moveTo(x(day), y(goal)) else {
                line.lineTo(x(day), y(points[i - 1].second))
                line.lineTo(x(day), y(goal))
            }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(x(d.today), h)
            lineTo(x(start), h)
            close()
        }
        drawPath(area, DrinklyColors.Blue.copy(alpha = 0.12f))
        drawPath(line, DrinklyColors.Blue, style = Stroke(width = 2.dp.toPx()))

        listOf(start, start.plusDays((totalDays / 2).toLong()), d.today).forEachIndexed { i, day ->
            val layout = measurer.measure(day.format(dateFormat), style)
            val left = when (i) {
                0 -> x(day)
                2 -> x(day) - layout.size.width
                else -> x(day) - layout.size.width / 2
            }
            drawText(layout, topLeft = Offset(left, h + 4.dp.toPx()))
        }
    }
}

/** Text field that only saves when confirmed, so the backend isn't re-queried on every keystroke. */
@Composable
private fun CommitTextField(
    value: String,
    onCommit: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    var text by rememberSaveable(value) { mutableStateOf(value) }
    val changed = text.trim().isNotEmpty() && text.trim() != value
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (changed) onCommit(text.trim()) }),
        trailingIcon = {
            if (changed) {
                IconButton(onClick = { onCommit(text.trim()) }) {
                    Icon(Icons.Rounded.Check, contentDescription = "Save", tint = DrinklyColors.Blue)
                }
            }
        },
    )
}
