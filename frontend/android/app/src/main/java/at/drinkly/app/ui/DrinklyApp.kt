package at.drinkly.app.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.drinkly.app.bottle.BluetoothBottle
import at.drinkly.app.bottle.BottleLink
import androidx.browser.customtabs.CustomTabsIntent
import at.drinkly.app.data.SignInMethod
import at.drinkly.app.data.liters
import at.drinkly.app.ui.screens.ActivityScreen
import at.drinkly.app.ui.screens.AuthScreen
import at.drinkly.app.ui.screens.BottleSetupScreen
import at.drinkly.app.ui.screens.NameOnboardingScreen
import at.drinkly.app.ui.screens.ProfileScreen
import at.drinkly.app.ui.screens.RemindersScreen
import at.drinkly.app.ui.screens.TodayScreen
import at.drinkly.app.ui.components.pressScale
import at.drinkly.app.ui.theme.DrinklyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

enum class Tab(val label: String, val icon: ImageVector) {
    TODAY("Today", Icons.Rounded.WaterDrop),
    ACTIVITY("Activity", Icons.Rounded.BarChart),
    REMINDERS("Reminders", Icons.Rounded.NotificationsActive),
    PROFILE("Profile", Icons.Rounded.Person),
}

@Composable
fun DrinklyApp(vm: DrinklyViewModel) {
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    val snackbar = remember { SnackbarHostState() }
    var added by remember { mutableStateOf<AddedDrink?>(null) }
    var addedVisible by remember { mutableStateOf(false) }

    // The bottle needs Bluetooth permission; ask on start and when it's tapped without it
    val context = LocalContext.current
    val bluetoothPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) vm.connectBottle()
    }
    LaunchedEffect(Unit) {
        if (vm.canRingBottle && !BluetoothBottle.hasPermission(context)) {
            bluetoothPermission.launch(BluetoothBottle.permissions)
        }
    }
    val toggleBottle = {
        if (vm.canRingBottle && dashboard.bottle.link == BottleLink.DISCONNECTED && !BluetoothBottle.hasPermission(context)) {
            bluetoothPermission.launch(BluetoothBottle.permissions)
        } else {
            vm.toggleBottle()
        }
    }
    // Searching for bottles in Profile needs the permission too
    val onBottleDiscovery = { on: Boolean ->
        if (on && vm.canRingBottle && !BluetoothBottle.hasPermission(context)) {
            bluetoothPermission.launch(BluetoothBottle.permissions)
        }
        vm.setBottleDiscovery(on)
    }

    // Every time the app comes to the foreground, Today plays its count-up once (not on tab switches)
    var introPending by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { introPending = true }

    LaunchedEffect(vm) {
        vm.messages.collect { message ->
            snackbar.currentSnackbarData?.dismiss()
            launch { snackbar.showSnackbar(message) }
        }
    }
    LaunchedEffect(vm) {
        vm.added.collectLatest {
            added = it
            addedVisible = true
            delay(4000)
            addedVisible = false
        }
    }

    val account by vm.account.collectAsStateWithLifecycle()
    val bottleSetupPending by vm.bottleSetupPending.collectAsStateWithLifecycle()
    val stage = when {
        account == null -> Stage.SIGNED_OUT
        account?.name == null -> Stage.NAMING
        bottleSetupPending -> Stage.BOTTLE
        else -> Stage.READY
    }
    // The next person to sign in starts on Today
    LaunchedEffect(stage) { if (stage == Stage.SIGNED_OUT) tab = Tab.TODAY }
    val openSso = { provider: SignInMethod ->
        try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(vm.ssoStartUrl(provider)))
        } catch (_: ActivityNotFoundException) {
            vm.showBanner(false, "There's no browser to sign in with.")
        }
    }
    val banner by vm.banner.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(banner?.id) {
        banner?.let { haptics.performHapticFeedback(if (it.success) HapticFeedbackType.Confirm else HapticFeedbackType.Reject) }
    }

    Box(Modifier.fillMaxSize().background(DrinklyColors.Sky)) {
        Crossfade(targetState = stage, label = "stage") { current ->
            when (current) {
                Stage.SIGNED_OUT -> {
                    val ssoBusy by vm.ssoBusy.collectAsStateWithLifecycle()
                    AuthScreen(
                        backendUrl = dashboard.settings.backendUrl,
                        ssoBusy = ssoBusy,
                        onRegister = vm::register,
                        onLogin = vm::login,
                        onGuest = vm::continueAsGuest,
                        onFailure = vm::showFailure,
                        onSso = openSso,
                        onBackendUrl = { url -> vm.updateSettings { it.copy(backendUrl = url) } },
                    )
                }
                Stage.NAMING -> {
                    val suggestedName by vm.suggestedName.collectAsStateWithLifecycle()
                    NameOnboardingScreen(suggestedName, onSave = vm::setName)
                }
                Stage.BOTTLE -> BottleSetupScreen(
                    dashboard.bottle,
                    onConnect = vm::chooseBottle,
                    onDiscovering = onBottleDiscovery,
                    onDone = vm::finishBottleSetup,
                )
                Stage.READY -> MainTabs(
                    vm, dashboard, tab, onTab = { tab = it }, toggleBottle = toggleBottle, onBottleDiscovery = onBottleDiscovery,
                    introPending = introPending, onIntroPlayed = { introPending = false },
                    added = added, addedVisible = addedVisible, onUndo = { addedVisible = false },
                )
            }
        }
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (stage == Stage.READY) 92.dp else 24.dp),
        ) { data -> Toast(data.visuals.message) }
        // Keeps the last banner while it slides out
        var shownBanner by remember { mutableStateOf<Banner?>(null) }
        LaunchedEffect(banner) { banner?.let { shownBanner = it } }
        AnimatedVisibility(
            banner != null,
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
            enter = slideInVertically { -it * 2 } + fadeIn(),
            exit = slideOutVertically { -it * 2 } + fadeOut(),
        ) {
            (banner ?: shownBanner)?.let { BannerPill(it, onClick = vm::dismissBanner) }
        }
    }
}

private enum class Stage { SIGNED_OUT, NAMING, BOTTLE, READY }

/** The success or failure message at the top; tap to close it early. */
@Composable
private fun BannerPill(banner: Banner, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .shadow(12.dp, shape, ambientColor = DrinklyColors.Shadow, spotColor = DrinklyColors.Shadow.copy(alpha = 0.25f))
            .clip(shape)
            .background(DrinklyColors.Card)
            .clickable(onClickLabel = "Close the message", onClick = onClick)
            .semantics { liveRegion = if (banner.success) LiveRegionMode.Polite else LiveRegionMode.Assertive }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (banner.success) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
            contentDescription = null,
            tint = if (banner.success) DrinklyColors.Green else DrinklyColors.Red,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(banner.message, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
    }
}

@Composable
private fun MainTabs(
    vm: DrinklyViewModel,
    dashboard: Dashboard,
    tab: Tab,
    onTab: (Tab) -> Unit,
    toggleBottle: () -> Unit,
    onBottleDiscovery: (Boolean) -> Unit,
    introPending: Boolean,
    onIntroPlayed: () -> Unit,
    added: AddedDrink?,
    addedVisible: Boolean,
    onUndo: () -> Unit,
) {
    // Today's bottle pill opens Profile scrolled to the bottle
    var showBottle by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = tab, label = "tab") { current ->
            when (current) {
                Tab.TODAY -> TodayScreen(
                    dashboard,
                    onAdd = vm::addDrink,
                    onRefresh = vm::refresh,
                    onPullRefresh = vm::pullToRefresh,
                    onBottle = {
                        showBottle = true
                        onTab(Tab.PROFILE)
                    },
                    playIntro = introPending,
                    onIntroPlayed = onIntroPlayed,
                )
                Tab.ACTIVITY -> ActivityScreen(dashboard, onDelete = vm::deleteDrink)
                Tab.REMINDERS -> RemindersScreen(dashboard, onUpdate = vm::updateSettings, onTest = vm::sendTestReminder)
                Tab.PROFILE -> ProfileScreen(
                    dashboard,
                    onUpdate = vm::updateSettings,
                    onToggleBottle = toggleBottle,
                    onChooseBottle = vm::chooseBottle,
                    onBottleDiscovery = onBottleDiscovery,
                    onRenameBottle = vm::renameBottle,
                    onSimulateSip = if (vm.canSimulateSips) vm::simulateSip else null,
                    onRingBottle = if (vm.canRingBottle) vm::ringBottle else null,
                    onSaveProfile = vm::updateProfile,
                    onChangePassword = vm::changePassword,
                    onDeleteAccount = vm::deleteAccount,
                    onLogout = vm::logout,
                    showBottle = showBottle,
                    onBottleShown = { showBottle = false },
                )
            }
        }
        AnimatedVisibility(
            addedVisible,
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
            enter = slideInVertically { -it * 2 } + fadeIn(),
            exit = slideOutVertically { -it * 2 } + fadeOut(),
        ) {
            added?.let { drink ->
                AddedNotice(drink, onUndo = {
                    onUndo()
                    vm.undoDrink(drink.entry)
                })
            }
        }
        BottomBar(
            tab, onSelect = onTab,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}

/** Short confirmation like "Removed 0.25 L". */
@Composable
private fun Toast(message: String) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .shadow(12.dp, shape, ambientColor = DrinklyColors.Shadow, spotColor = DrinklyColors.Shadow.copy(alpha = 0.25f))
            .clip(shape)
            .background(DrinklyColors.Card)
            .border(1.dp, DrinklyColors.Water, shape)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WaterDrop, contentDescription = null, tint = DrinklyColors.Blue, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(message, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = DrinklyColors.Ink)
    }
}

/** Small pill from the top after a drink was saved, with a plain-text "Undo". */
@Composable
private fun AddedNotice(drink: AddedDrink, onUndo: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val amount = liters(drink.entry.milliliters)
    Row(
        Modifier
            .shadow(8.dp, shape, ambientColor = DrinklyColors.Shadow.copy(alpha = 0.15f), spotColor = DrinklyColors.Shadow.copy(alpha = 0.15f))
            .clip(shape)
            .background(DrinklyColors.Card.copy(alpha = 0.96f))
            .padding(start = 14.dp, end = 2.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WaterDrop, contentDescription = null, tint = DrinklyColors.Blue, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            if (drink.fromBottle) "Synced $amount" else "Added $amount",
            fontSize = 14.sp, fontWeight = FontWeight.Medium, color = DrinklyColors.Ink,
        )
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        Text(
            "Undo",
            Modifier
                .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onUndo)
                .padding(horizontal = 12.dp, vertical = 11.dp),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = DrinklyColors.Blue.copy(alpha = if (pressed) 0.5f else 1f),
        )
    }
}

@Composable
private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier
            .fillMaxWidth()
            .shadow(16.dp, shape, ambientColor = DrinklyColors.Shadow, spotColor = DrinklyColors.Shadow.copy(alpha = 0.3f))
            .clip(shape)
            .background(DrinklyColors.Card)
            .padding(6.dp)
            .selectableGroup(),
    ) {
        Tab.entries.forEach { tab ->
            val isSelected = tab == selected
            val color = if (isSelected) DrinklyColors.Blue else DrinklyColors.Muted
            val source = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .weight(1f)
                    .pressScale(source)
                    .clip(RoundedCornerShape(26.dp))
                    .background(if (isSelected) DrinklyColors.Sky else Color.Transparent)
                    .selectable(isSelected, interactionSource = source, indication = ripple(), role = Role.Tab, onClick = { onSelect(tab) })
                    .padding(vertical = 13.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Icons only; TalkBack still reads the name
                Icon(tab.icon, contentDescription = tab.label, tint = color, modifier = Modifier.size(26.dp))
            }
        }
    }
}
