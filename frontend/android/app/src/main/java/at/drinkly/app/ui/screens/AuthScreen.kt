package at.drinkly.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.drinkly.app.data.DrinklyApi
import at.drinkly.app.data.HydrationStatus
import at.drinkly.app.data.SignInMethod
import at.drinkly.app.ui.components.CommitTextField
import at.drinkly.app.ui.components.FormError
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
 * The first screen when signed out: a card to create an account with email or Google, Apple or Facebook,
 * which turns into a login form behind "Already have an account?".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    backendUrl: String,
    ssoBusy: Boolean,
    ssoError: String?,
    onRegister: suspend (email: String, password: String) -> Unit,
    onLogin: suspend (email: String, password: String) -> Unit,
    onSso: (SignInMethod) -> Unit,
    onBackendUrl: (String) -> Unit,
) {
    var login by rememberSaveable { mutableStateOf(false) }
    var showEmailForm by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showServer by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    fun submit() {
        if (email.isBlank() || password.isEmpty() || busy) return
        busy = true
        error = null
        focus.clearFocus()
        scope.launch {
            try {
                if (login) onLogin(email.trim(), password) else onRegister(email.trim(), password)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DrinklyApi.ApiException) {
                error = e.message
            } catch (e: Exception) {
                error = "Can't reach the server at $backendUrl."
            } finally {
                busy = false
            }
        }
    }

    val surface = rememberWaterSurface { 0.3f }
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

                    (error ?: ssoError)?.let { FormError(it) }

                    OrDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(SignInMethod.GOOGLE, SignInMethod.APPLE, SignInMethod.FACEBOOK).forEach { provider ->
                            ProviderButton(provider, enabled = !busy && !ssoBusy, onClick = {
                                error = null
                                onSso(provider)
                            })
                        }
                    }
                    AnimatedVisibility(ssoBusy) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                    }

                    Text(
                        buildAnnotatedString {
                            append(if (login) "New to Drinkly? " else "Already have an account? ")
                            withStyle(SpanStyle(color = DrinklyColors.Blue, fontWeight = FontWeight.SemiBold)) {
                                append(if (login) "Create an account" else "Log in")
                            }
                        },
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) {
                                login = !login
                                error = null
                                password = ""
                            }
                            .padding(vertical = 8.dp),
                        fontSize = 15.sp,
                        color = DrinklyColors.Muted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        IconButton(
            onClick = { showServer = true },
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(4.dp),
        ) {
            Icon(Icons.Rounded.Settings, contentDescription = "Server settings", tint = DrinklyColors.Muted)
        }
    }

    if (showServer) {
        ModalBottomSheet(onDismissRequest = { showServer = false }, containerColor = DrinklyColors.Card) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
                Text("Server", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
                Spacer(Modifier.height(10.dp))
                CommitTextField(backendUrl, onCommit = onBackendUrl, keyboardType = KeyboardType.Uri)
            }
        }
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
            password, onPassword, if (login) "Password" else "Password (at least 8 characters)", Icons.Rounded.Lock,
            modifier = Modifier.focusRequester(passwordFocus),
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

/** "Continue with Google" and the like: white capsule with the provider's mark. */
@Composable
private fun ProviderButton(provider: SignInMethod, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .fillMaxWidth()
            .border(1.5.dp, DrinklyColors.Line, shape)
            .then(if (enabled) Modifier.pressable(shape, onClick = onClick) else Modifier.clip(shape))
            .background(DrinklyColors.Card)
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderMark(provider)
        Spacer(Modifier.width(12.dp))
        Text(
            "Continue with ${provider.title}",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = DrinklyColors.Ink.copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

/** A simple stand-in for each provider's logo. */
@Composable
private fun ProviderMark(provider: SignInMethod) {
    val mark = Modifier.size(22.dp)
    when (provider) {
        SignInMethod.GOOGLE -> Text(
            "G",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(
                brush = Brush.sweepGradient(
                    listOf(Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF34A853), Color(0xFF4285F4), Color(0xFFEA4335)),
                ),
            ),
        )
        SignInMethod.APPLE -> Box(mark.clip(CircleShape).background(DrinklyColors.Ink), contentAlignment = Alignment.Center) {
            Text("A", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = DrinklyColors.Card)
        }
        SignInMethod.FACEBOOK -> Box(mark.clip(CircleShape).background(Color(0xFF1877F2)), contentAlignment = Alignment.Center) {
            Text("f", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        SignInMethod.EMAIL -> Icon(Icons.Rounded.Email, contentDescription = null, tint = DrinklyColors.Blue, modifier = mark)
    }
}
