package at.drinkly.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.drinkly.app.data.Account
import at.drinkly.app.data.DrinklyApi
import at.drinkly.app.ui.components.FormError
import at.drinkly.app.ui.components.InputField
import at.drinkly.app.ui.components.SectionCard
import at.drinkly.app.ui.theme.DrinklyColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private sealed interface FormState {
    data object Idle : FormState
    data object Saving : FormState
    data object Saved : FormState
    data class Failed(val message: String) : FormState
}

/**
 * Opened from Profile: change name, email and password. Name and email only after signing in with email;
 * the password needs the current one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileSheet(
    account: Account,
    onDismiss: () -> Unit,
    onSaveProfile: suspend (name: String?, email: String?) -> Unit,
    onChangePassword: suspend (current: String, new: String) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DrinklyColors.Sky,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "Edit Profile",
                Modifier.fillMaxWidth().semantics { heading() },
                fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink,
            )
            SectionCard("Profile") {
                if (account.canEditProfile) ProfileForm(account, onSaveProfile) else ReadOnlyProfile(account)
            }
            if (account.hasPassword) {
                SectionCard("Password") {
                    PasswordForm(onChangePassword)
                }
            }
        }
    }
}

@Composable
private fun ProfileForm(account: Account, onSave: suspend (String?, String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(account.name.orEmpty()) }
    var email by rememberSaveable { mutableStateOf(account.email.orEmpty()) }
    var state by remember { mutableStateOf<FormState>(FormState.Idle) }
    val scope = rememberCoroutineScope()
    val newName = name.trim().takeIf { it.isNotEmpty() && it != account.name }
    val newEmail = email.trim().takeIf { it.isNotEmpty() && it != account.email }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InputField(name, { name = it }, "Name", Icons.Rounded.Person, capitalization = KeyboardCapitalization.Words)
        InputField(email, { email = it }, "Email", Icons.Rounded.Email, keyboardType = KeyboardType.Email, imeAction = ImeAction.Done)
        Status(state, saved = "Saved")
        Button(
            onClick = {
                state = FormState.Saving
                scope.launch { state = attempt { onSave(newName, newEmail) } }
            },
            enabled = (newName != null || newEmail != null) && state != FormState.Saving,
            modifier = Modifier.fillMaxWidth(),
        ) {
            ProgressLabel("Save changes", busy = state == FormState.Saving)
        }
    }
}

@Composable
private fun ReadOnlyProfile(account: Account) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReadOnlyRow("Name", account.name ?: "–")
        ReadOnlyRow("Email", account.email ?: "–")
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = DrinklyColors.Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "Signed in with ${account.signInMethod.title}. Sign in with email to change your name or email.",
                fontSize = 13.sp, color = DrinklyColors.Muted,
            )
        }
    }
}

@Composable
private fun ReadOnlyRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, Modifier.weight(1f), color = DrinklyColors.Muted)
        Text(value, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
    }
}

@Composable
private fun PasswordForm(onChange: suspend (String, String) -> Unit) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<FormState>(FormState.Idle) }
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InputField(current, { current = it }, "Current password", Icons.Rounded.Lock, password = true)
        InputField(
            new, { new = it }, "New password", Icons.Rounded.Key,
            password = true, imeAction = ImeAction.Done, supportingText = "At least 8 characters",
        )
        Status(state, saved = "Password changed. Other devices were signed out.")
        Button(
            onClick = {
                state = FormState.Saving
                scope.launch {
                    state = attempt { onChange(current, new) }
                    if (state == FormState.Saved) {
                        current = ""
                        new = ""
                    }
                }
            },
            enabled = current.isNotEmpty() && new.length >= 8 && state != FormState.Saving,
            modifier = Modifier.fillMaxWidth(),
        ) {
            ProgressLabel("Change password", busy = state == FormState.Saving)
        }
    }
}

private suspend fun attempt(action: suspend () -> Unit): FormState = try {
    action()
    FormState.Saved
} catch (e: CancellationException) {
    throw e
} catch (e: DrinklyApi.ApiException) {
    FormState.Failed(e.message ?: "That didn't work.")
} catch (e: Exception) {
    FormState.Failed("Can't reach the server. Please try again.")
}

@Composable
private fun Status(state: FormState, saved: String) {
    when (state) {
        is FormState.Failed -> FormError(state.message)
        FormState.Saved -> Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DrinklyColors.Blue, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(saved, fontSize = 13.sp, color = DrinklyColors.Blue)
        }
        FormState.Idle, FormState.Saving -> Unit
    }
}

@Composable
private fun ProgressLabel(title: String, busy: Boolean) {
    if (busy) {
        CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
    } else {
        Text(title, fontWeight = FontWeight.SemiBold)
    }
}
