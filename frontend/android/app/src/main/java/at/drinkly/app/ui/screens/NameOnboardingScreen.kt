package at.drinkly.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.drinkly.app.data.DrinklyApi
import at.drinkly.app.data.HydrationStatus
import at.drinkly.app.ui.components.FormError
import at.drinkly.app.ui.components.HydrationScene
import at.drinkly.app.ui.components.rememberWaterSurface
import at.drinkly.app.ui.theme.DrinklyColors
import at.drinkly.app.ui.theme.water
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val MAX_NAME_LENGTH = 40

/**
 * Right after creating an account: asks for the name the app greets you with.
 * The water rises a little with every letter, and the button greets you by name.
 */
@Composable
fun NameOnboardingScreen(suggestedName: String?, onSave: suspend (String) -> Unit) {
    var name by rememberSaveable(suggestedName) { mutableStateOf(suggestedName.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var appeared by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val trimmed = name.trim()

    val fill by animateFloatAsState(
        if (appeared) 0.22f + 0.28f * minOf(trimmed.length, 10) / 10f else 0f,
        spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessVeryLow),
        label = "fill",
    )
    val entrance by animateFloatAsState(if (appeared) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 200f), label = "entrance")
    val wave = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appeared = true
        runCatching { focus.requestFocus() }
        // A little wave hello
        repeat(2) {
            wave.animateTo(18f, tween(140))
            wave.animateTo(-12f, tween(140))
        }
        wave.animateTo(0f, tween(140))
    }

    fun save() {
        if (trimmed.isEmpty() || busy) return
        busy = true
        error = null
        scope.launch {
            try {
                onSave(trimmed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DrinklyApi.ApiException) {
                error = e.message
            } catch (e: Exception) {
                error = "Can't reach the server. Please try again."
            } finally {
                busy = false
            }
        }
    }

    val surface = rememberWaterSurface { fill }
    Box(Modifier.fillMaxSize()) {
        HydrationScene(surface, HydrationStatus.GOAL_REACHED.water, Modifier.fillMaxSize())

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))

            Box(
                Modifier
                    .graphicsLayer {
                        scaleX = 0.6f + 0.4f * entrance
                        scaleY = 0.6f + 0.4f * entrance
                        alpha = entrance.coerceIn(0f, 1f)
                    }
                    .shadow(16.dp, CircleShape, spotColor = DrinklyColors.Blue)
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(DrinklyColors.Card),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.WavingHand,
                    contentDescription = null,
                    tint = DrinklyColors.Blue,
                    modifier = Modifier.size(44.dp).graphicsLayer { rotationZ = wave.value },
                )
            }

            Spacer(Modifier.height(24.dp))
            Text(
                "How should we call you?",
                Modifier
                    .semantics { heading() }
                    .graphicsLayer {
                        alpha = entrance.coerceIn(0f, 1f)
                        translationY = (1 - entrance) * 24.dp.toPx()
                    },
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                color = DrinklyColors.Navy,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(28.dp))
            val fieldShape = RoundedCornerShape(22.dp)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_NAME_LENGTH) },
                placeholder = {
                    Text("Your name", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 26.sp, color = DrinklyColors.Muted)
                },
                singleLine = true,
                textStyle = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = DrinklyColors.Ink),
                shape = fieldShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = DrinklyColors.Card,
                    unfocusedContainerColor = DrinklyColors.Card,
                    unfocusedBorderColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .shadow(14.dp, fieldShape, ambientColor = DrinklyColors.Shadow, spotColor = DrinklyColors.Shadow.copy(alpha = 0.15f))
                    .focusRequester(focus),
            )

            error?.let {
                Spacer(Modifier.height(12.dp))
                FormError(it, Modifier.widthIn(max = 480.dp))
            }

            Spacer(Modifier.weight(1f))

            Button(
                onClick = ::save,
                enabled = trimmed.isNotEmpty() && !busy,
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().height(56.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text(
                        if (trimmed.isEmpty()) "Continue" else "Let's go, $trimmed!",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
