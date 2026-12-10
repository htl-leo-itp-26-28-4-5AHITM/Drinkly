package at.drinkly.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.drinkly.app.R
import at.drinkly.app.data.HydrationStatus
import at.drinkly.app.data.SignInMethod
import at.drinkly.app.ui.components.CommitTextField
import at.drinkly.app.ui.components.DeveloperSettingsCard
import at.drinkly.app.ui.components.HydrationScene
import at.drinkly.app.ui.components.InputField
import at.drinkly.app.ui.components.OrDivider
import at.drinkly.app.ui.components.pressable
import at.drinkly.app.ui.components.rememberWaterSurface
import at.drinkly.app.ui.theme.DrinklyColors
import at.drinkly.app.ui.theme.water
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The first screen when signed out: a card to create an account with email or Google, Discord or Facebook,
 * which turns into a login form behind "Already have an account?". The server address is under Developer Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    backendUrl: String,
    ssoBusy: Boolean,
    onRegister: suspend (email: String, password: String) -> Unit,
    onLogin: suspend (email: String, password: String) -> Unit,
    onGuest: suspend () -> Unit,
    onFailure: (Throwable) -> Unit,
    onSso: (SignInMethod) -> Unit,
    onBackendUrl: (String) -> Unit,
) {
    var login by rememberSaveable { mutableStateOf(false) }
    var showEmailForm by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmGuest by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    fun continueAsGuest() {
        confirmGuest = false
        busy = true
        scope.launch {
            try {
                onGuest()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFailure(e)
            } finally {
                busy = false
            }
        }
    }

    fun submit() {
        if (email.isBlank() || password.isEmpty() || busy) return
        busy = true
        focus.clearFocus()
        scope.launch {
            try {
                if (login) onLogin(email.trim(), password) else onRegister(email.trim(), password)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFailure(e)
            } finally {
                busy = false
            }
        }
    }

    val surface = rememberWaterSurface { 0.5f }
    Box(Modifier.fillMaxSize()) {
        HydrationScene(surface, HydrationStatus.ON_TRACK.water, Modifier.fillMaxSize())

        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
            ) {
                Header()

                Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val cardShape = RoundedCornerShape(28.dp)
                    Column(
                        Modifier
                            .widthIn(max = 480.dp)
                            .fillMaxWidth()
                            .shadow(20.dp, cardShape, ambientColor = DrinklyColors.Shadow, spotColor = DrinklyColors.Shadow.copy(alpha = 0.2f))
                            .clip(cardShape)
                            .background(DrinklyColors.Card)
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Text(
                            if (login) "Welcome back" else "Create your account",
                            Modifier.semantics { heading() },
                            fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink,
                        )

                        AnimatedContent(login || showEmailForm, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "email") { form ->
                            if (form) {
                                EmailForm(
                                    login = login, email = email, password = password, busy = busy,
                                    onEmail = { email = it }, onPassword = { password = it }, onSubmit = ::submit,
                                )
                            } else {
                                Button(
                                    onClick = { showEmailForm = true },
                                    enabled = !busy && !ssoBusy,
                                    modifier = Modifier.fillMaxWidth().height(52.dp),
                                ) {
                                    Icon(Icons.Rounded.Email, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text("Sign up with email", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        OrDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(SignInMethod.GOOGLE, SignInMethod.DISCORD, SignInMethod.FACEBOOK).forEach { provider ->
                                ProviderButton(provider, enabled = !busy && !ssoBusy, onClick = { onSso(provider) })
                            }
                        }
                        AnimatedVisibility(ssoBusy) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (login) "New to Drinkly?" else "Already have an account?", fontSize = 15.sp, color = DrinklyColors.Muted)
                            OutlinedButton(
                                onClick = {
                                    login = !login
                                    password = ""
                                },
                                enabled = !busy && !ssoBusy,
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                            ) {
                                Text(if (login) "Create an account" else "Log in", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    TextButton(
                        onClick = { confirmGuest = true },
                        enabled = !busy && !ssoBusy,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text("Continue without account", fontSize = 14.sp, color = DrinklyColors.NavyOnWater)
                    }

                    DeveloperSettingsCard {
                        Text("Server", fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
                        Spacer(Modifier.height(6.dp))
                        CommitTextField(backendUrl, onCommit = onBackendUrl, keyboardType = KeyboardType.Uri)
                    }
                }
            }
        }
    }

    if (confirmGuest) {
        AlertDialog(
            onDismissRequest = { confirmGuest = false },
            title = { Text("Continue without account?") },
            text = { Text("Without an account you can't log in again or on another device.") },
            confirmButton = { Button(onClick = ::continueAsGuest) { Text("Continue") } },
            dismissButton = { TextButton(onClick = { confirmGuest = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Header() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .shadow(14.dp, CircleShape, spotColor = DrinklyColors.Blue)
                .size(72.dp)
                .clip(CircleShape)
                .background(DrinklyColors.Blue),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.WaterDrop, contentDescription = null, tint = Color.White, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Drinkly",
            Modifier.semantics { heading() },
            fontSize = 34.sp, fontWeight = FontWeight.Bold, color = DrinklyColors.Navy,
        )
    }
}

@Composable
private fun EmailForm(
    login: Boolean,
    email: String,
    password: String,
    busy: Boolean,
    onEmail: (String) -> Unit,
    onPassword: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val passwordFocus = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InputField(
            email, onEmail, "Email", Icons.Rounded.Email,
            keyboardType = KeyboardType.Email,
            onImeAction = { passwordFocus.requestFocus() },
        )
        InputField(
            password, onPassword, "Password", Icons.Rounded.Lock,
            modifier = Modifier.focusRequester(passwordFocus),
            supportingText = if (login) null else "At least 8 characters",
            password = true,
            imeAction = ImeAction.Go,
            onImeAction = onSubmit,
        )
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onSubmit,
            enabled = email.isNotBlank() && password.isNotEmpty() && !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            } else {
                Text(if (login) "Log in" else "Create account", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * "Continue with Google" and the like: white capsule with the provider's mark at the same spot on the left
 * in every button, so the marks line up, and the text centered.
 */
@Composable
private fun ProviderButton(provider: SignInMethod, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .fillMaxWidth()
            .border(1.5.dp, DrinklyColors.Line, shape)
            .then(if (enabled) Modifier.pressable(shape, onClick = onClick) else Modifier.clip(shape))
            .background(DrinklyColors.Card)
            .padding(vertical = 13.dp),
    ) {
        Box(Modifier.align(Alignment.CenterStart).padding(start = 20.dp)) {
            ProviderMark(provider)
        }
        Text(
            "Continue with ${provider.title}",
            Modifier.align(Alignment.Center).padding(horizontal = 52.dp),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = DrinklyColors.Ink.copy(alpha = if (enabled) 1f else 0.4f),
            maxLines = 1,
        )
    }
}

/** The provider's logo. */
@Composable
private fun ProviderMark(provider: SignInMethod) {
    val mark = Modifier.size(22.dp)
    when (provider) {
        SignInMethod.GOOGLE -> Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = mark)
        SignInMethod.DISCORD -> Image(painterResource(R.drawable.ic_discord), contentDescription = null, modifier = mark)
        SignInMethod.FACEBOOK -> Image(painterResource(R.drawable.ic_facebook), contentDescription = null, modifier = mark)
        SignInMethod.EMAIL -> Icon(Icons.Rounded.Email, contentDescription = null, tint = DrinklyColors.Blue, modifier = mark)
        SignInMethod.GUEST -> Unit
    }
}
