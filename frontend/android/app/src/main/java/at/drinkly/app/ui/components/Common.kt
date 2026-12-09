package at.drinkly.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.drinkly.app.ui.theme.DrinklyColors

@Composable
fun SectionCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(DrinklyColors.Card)
            .padding(18.dp),
    ) {
        if (title != null) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Muted)
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

/** Shrinks slightly while pressed, so every tap gets visible feedback (on top of the ripple). */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Clickable [shape] with ripple and [pressScale]. */
@Composable
fun Modifier.pressable(shape: Shape, role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return pressScale(source)
        .clip(shape)
        .clickable(interactionSource = source, indication = ripple(), role = role, onClick = onClick)
}

/** A row of pill-shaped options, one of them selected, like iOS's segmented control. */
@Composable
fun <T> PillPicker(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(DrinklyColors.Sky)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Text(
                label(option),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) DrinklyColors.Blue else Color.Transparent)
                    .selectable(isSelected, role = Role.Tab, onClick = { onSelect(option) })
                    .padding(vertical = 8.dp),
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                color = if (isSelected) Color.White else DrinklyColors.Muted,
            )
        }
    }
}

/** Text field that only saves when confirmed, so the backend isn't re-queried on every keystroke. */
@Composable
fun CommitTextField(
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

/** A text or password field with an icon in front and an optional small hint under it. */
@Composable
fun InputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    supportingText: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = supportingText?.let { { Text(it, color = DrinklyColors.Muted) } },
        leadingIcon = { Icon(icon, contentDescription = null, tint = DrinklyColors.Muted) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth(),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else keyboardType,
            capitalization = capitalization,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
    )
}

/** A line with "or" in the middle, between two ways of doing the same thing. */
@Composable
fun OrDivider(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HorizontalDivider(Modifier.weight(1f), color = DrinklyColors.Line)
        Text("or", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Muted)
        HorizontalDivider(Modifier.weight(1f), color = DrinklyColors.Line)
    }
}

/** An error under a form, in red with an icon. */
@Composable
fun FormError(message: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = DrinklyColors.Red, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(message, fontSize = 13.sp, color = DrinklyColors.Red)
    }
}

/** A card titled "Developer Settings" that stays collapsed until tapped, for things like the server address. */
@Composable
fun DeveloperSettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionCard(modifier = modifier) {
        val chevron by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = if (expanded) "Collapse" else "Expand") { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Developer Settings", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Muted)
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, Modifier.rotate(chevron), tint = DrinklyColors.Muted)
        }
        AnimatedVisibility(expanded) {
            Column {
                Spacer(Modifier.height(10.dp))
                content()
            }
        }
    }
}
