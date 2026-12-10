package at.drinkly.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import at.drinkly.app.data.SignInMethod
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
 * Opened from Profile: change name, email and password, or delete the account. The email only after
 * signing in with email; the password needs the current one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileSheet(
    account: Account,
    onDismiss: () -> Unit,
    onSaveProfile: suspend (name: String?, email: String?) -> Unit,
    onChangePassword: suspend (current: String, new: String) -> Unit,
    onDeleteAccount: suspend () -> Unit,
) {
    var deleteStep by rememberSaveable { mutableStateOf(DeleteStep.NONE) }
    var showPassword by rememberSaveable { mutableStateOf(false) }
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
                ProfileForm(account, onSaveProfile)
            }
            if (account.hasPassword) {
                if (showPassword) {
                    SectionCard("Password") {
                        PasswordForm(onChangePassword)
                    }
                } else {
                    TextButton(onClick = { showPassword = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Change password", fontWeight = FontWeight.SemiBold, color = DrinklyColors.Blue)
                    }
                }
            }
            TextButton(onClick = { deleteStep = DeleteStep.EXPLAIN }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Delete account", fontWeight = FontWeight.SemiBold, color = DrinklyColors.Red)
            }
        }
    }
    DeleteAccountDialogs(account, deleteStep, onStep = { deleteStep = it }, onDelete = onDeleteAccount)
}

private enum class DeleteStep { NONE, EXPLAIN, CONFIRM }

/**
 * Asks twice: first what deleting means, then whether they are really sure. The harmless choice is
 * always on the left.
 */
@Composable
private fun DeleteAccountDialogs(account: Account, step: DeleteStep, onStep: (DeleteStep) -> Unit, onDelete: suspend () -> Unit) {
    var state by remember { mutableStateOf<FormState>(FormState.Idle) }
    val scope = rememberCoroutineScope()
    val deleting = state == FormState.Saving
    val close = { if (!deleting) { state = FormState.Idle; onStep(DeleteStep.NONE) } }

    when (step) {
        DeleteStep.NONE -> Unit
        DeleteStep.EXPLAIN -> AlertDialog(
            onDismissRequest = close,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = DrinklyColors.Red) },
            title = { Text("Delete your account?") },
            text = {
                val signIn = if (account.signInMethod == SignInMethod.EMAIL) "" else
                    " The link to your ${account.signInMethod.title} account is removed as well."
                Text(
                    "Your account is deleted for good, not just deactivated: your profile, every drink you logged " +
                        "and the names of your bottles.$signIn You're signed out on all your devices, and none " +
                        "of it can be restored afterwards.",
                )
            },
            dismissButton = { TextButton(onClick = close) { Text("Keep account") } },
            confirmButton = {
                TextButton(onClick = { onStep(DeleteStep.CONFIRM) }) {
                    Text("Continue", color = DrinklyColors.Red)
                }
            },
        )
        DeleteStep.CONFIRM -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Are you really sure?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${account.email ?: account.name ?: "Your account"} and all its data will be deleted right now. This can't be undone.")
                    if (state is FormState.Failed) FormError((state as FormState.Failed).message)
                }
            },
            dismissButton = { TextButton(onClick = close, enabled = !deleting) { Text("Cancel") } },
            confirmButton = {
                TextButton(
                    onClick = {
                        state = FormState.Saving
                        scope.launch {
                            // On success the account is gone and the app goes back to the sign-in screen
                            state = attempt(onDelete)
                        }
                    },
                    enabled = !deleting,
                ) {
                    if (deleting) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = DrinklyColors.Red, strokeWidth = 2.dp)
                    } else {
                        Text("Delete", fontWeight = FontWeight.SemiBold, color = DrinklyColors.Red)
                    }
                }
            },
        )
    }
}

@Composable
private fun ProfileForm(account: Account, onSave: suspend (String?, String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(account.name.orEmpty()) }
    var email by rememberSaveable { mutableStateOf(account.email.orEmpty()) }
    var state by remember { mutableStateOf<FormState>(FormState.Idle) }
    val scope = rememberCoroutineScope()
    val newName = name.trim().takeIf { it.isNotEmpty() && it != account.name }
    val newEmail = email.trim().takeIf { account.canChangeEmail && it.isNotEmpty() && it != account.email }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InputField(
            name, { name = it }, "Name", Icons.Rounded.Person, capitalization = KeyboardCapitalization.Words,
            imeAction = if (account.canChangeEmail) ImeAction.Next else ImeAction.Done,
        )
        if (account.canChangeEmail) {
            InputField(email, { email = it }, "Email", Icons.Rounded.Email, keyboardType = KeyboardType.Email, imeAction = ImeAction.Done)
        } else {
            LockedEmail(account)
        }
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

/** After Google, Discord or Facebook the email is the one the provider confirmed, so it can't be edited. */
@Composable
private fun LockedEmail(account: Account) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ReadOnlyRow("Email", account.email ?: "–")
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = DrinklyColors.Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                "Signed in with ${account.signInMethod.title}, so your email comes from there and can't be changed.",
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
