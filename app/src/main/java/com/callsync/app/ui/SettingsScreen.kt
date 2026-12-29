package com.callsync.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.data.SwipeLeftAction
import com.callsync.app.data.ThemeMode
import com.callsync.app.data.ThemeStyle
import com.callsync.app.data.Source
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import android.os.Build
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Warning
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.callsync.app.data.AlertMode
import com.callsync.app.data.CheckInterval
import com.callsync.app.notify.Alerts
import com.callsync.app.sync.SyncScheduler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    appVm: AppViewModel,
    receiverVm: ReceiverViewModel,
    onBack: () -> Unit,
    onRoleChanged: () -> Unit,
    onOpenPhone: (String) -> Unit,
    onAddPhone: () -> Unit,
    onOpenQuickTexts: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenGuide: () -> Unit,
) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var syncOnOpen by remember { mutableStateOf(settings.receiverSyncOnOpen) }
    var swipe by remember { mutableStateOf(settings.swipeActions) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var directCall by remember { mutableStateOf(settings.directCall && Actions.canCallDirectly(context)) }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        directCall = granted
        settings.directCall = granted
        if (!granted) dialog = "callPermission"
    }
    var swipeLeft by remember { mutableStateOf(settings.swipeLeftAction) }
    var countryCode by remember { mutableStateOf(settings.countryCode) }
    var autoUpdate by remember { mutableStateOf(settings.autoUpdateCheck) }
    var alertMode by remember { mutableStateOf(settings.alertMode) }
    var checkInterval by remember { mutableStateOf(settings.checkInterval) }
    var messageAlerts by remember { mutableStateOf(settings.messageAlerts) }
    var canNotify by remember { mutableStateOf(Alerts.canNotify(context)) }
    LifecycleResumeEffect(Unit) {
        canNotify = Alerts.canNotify(context) // the user may come back from Android's settings
        onPauseOrDispose { }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        canNotify = granted
        if (!granted) Actions.openNotificationSettings(context)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            GroupTitle("General")
            SettingRow(
                title = "Phone role",
                summary = when (appVm.role) {
                    Role.HOST -> "Host: uploads this phone's calls"
                    Role.RECEIVER -> "Receiver: shows calls from a shared sheet"
                    null -> "Not chosen"
                },
                icon = Icons.Default.Person,
                onClick = { dialog = "role" },
            )
            SettingRow("Theme", appVm.theme.label, AppIcons.Palette, onClick = { dialog = "theme" })
            SettingRow("Style", appVm.themeStyle.label, AppIcons.Palette, onClick = { dialog = "style" })
            SettingRow(
                title = "Google Sheets setup",
                summary = "How to create the sheet, add or update the script, and share it",
                icon = AppIcons.Sheet,
                onClick = onOpenGuide,
            )

            if (appVm.role == Role.RECEIVER) {
                HorizontalDivider(Modifier.padding(top = 8.dp))
                GroupTitle("Phones")
                if (!receiverVm.connected) {
                    SettingRow(
                        title = "Not connected",
                        summary = "Paste a host phone's Google Sheet link to see its calls",
                        icon = Icons.AutoMirrored.Filled.List,
                        onClick = onAddPhone,
                    )
                }
                receiverVm.phones.forEach { phone ->
                    val count = receiverVm.calls.count { it.phoneId == phone.id }
                    val messages = receiverVm.messages.count { it.phoneId == phone.id }
                    val source = receiverVm.source(phone.sourceId)
                    SettingRow(
                        title = phone.label,
                        summary = updatedLabel(count, source?.lastFetch ?: 0L, messages) + if (source?.shared == true) " · shared sheet" else "",
                        icon = Icons.Default.Phone,
                        iconTint = sourceColor(phone.colorIndex),
                        onClick = { onOpenPhone(phone.id) },
                    )
                }
                if (receiverVm.connected && receiverVm.canAddSource) {
                    SettingRow(
                        title = "Add phone",
                        summary = "Follow up to ${Source.MAX} host phones and see their calls together",
                        icon = Icons.Default.Add,
                        onClick = onAddPhone,
                    )
                }
                if (receiverVm.phones.size > 1) {
                    SettingRow(
                        title = "Open the call log on",
                        summary = receiverVm.phone(receiverVm.defaultSource)?.label ?: "All phones",
                        icon = Icons.Default.Home,
                        onClick = { dialog = "defaultPhone" },
                    )
                }

                HorizontalDivider(Modifier.padding(top = 8.dp))
                GroupTitle("Call log")
                SwitchRow(
                    title = "Sync when the app opens",
                    summary = "Download new calls every time you open Call Sync",
                    icon = Icons.Default.Refresh,
                    checked = syncOnOpen,
                    onChange = { syncOnOpen = it; settings.receiverSyncOnOpen = it },
                )
                SettingRow(
                    title = "New-call notifications",
                    summary = when {
                        alertMode == AlertMode.OFF -> "Off"
                        !canNotify -> alertMode.label + " · blocked by Android"
                        else -> alertMode.label + " · checked " + checkInterval.label.lowercase()
                    },
                    icon = Icons.Default.Notifications,
                ) { dialog = "alerts" }
                if (alertMode != AlertMode.OFF) {
                    if (!canNotify) {
                        SettingRow(
                            title = "Allow notifications",
                            summary = "Android is blocking Call Sync's notifications. Tap to allow them.",
                            icon = Icons.Default.Warning,
                        ) {
                            if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else Actions.openNotificationSettings(context)
                        }
                    }
                }
                SwitchRow(
                    title = "New-message notifications",
                    summary = when {
                        !messageAlerts -> "Off"
                        !canNotify -> "On · blocked by Android"
                        else -> "Text messages received by the host phones"
                    },
                    icon = AppIcons.Message,
                    checked = messageAlerts,
                    onChange = { on ->
                        messageAlerts = on
                        settings.messageAlerts = on
                        SyncScheduler.schedule(context, replace = false)
                        if (!on) Alerts.clearMessages(context)
                        if (on && !canNotify && Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                )
                if (alertMode != AlertMode.OFF || messageAlerts) {
                    if (!canNotify && alertMode == AlertMode.OFF) {
                        SettingRow(
                            title = "Allow notifications",
                            summary = "Android is blocking Call Sync's notifications. Tap to allow them.",
                            icon = Icons.Default.Warning,
                        ) {
                            if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else Actions.openNotificationSettings(context)
                        }
                    }
                    SettingRow(
                        title = "Check for new calls and messages",
                        summary = checkInterval.label + " (in the background)",
                        icon = AppIcons.History,
                    ) { dialog = "checkInterval" }
                }
                SwitchRow(
                    title = "Call directly",
                    summary = if (directCall) "Calls start straight away" else "Opens the phone app with the number filled in",
                    icon = Icons.Default.Call,
                    checked = directCall,
                    onChange = { on ->
                        when {
                            !on -> { directCall = false; settings.directCall = false }
                            Actions.canCallDirectly(context) -> { directCall = true; settings.directCall = true }
                            else -> callPermission.launch(Manifest.permission.CALL_PHONE)
                        }
                    },
                )
                SwitchRow(
                    title = "Swipe actions",
                    summary = "Swipe a call right to call, left to message",
                    icon = AppIcons.Swipe,
                    checked = swipe,
                    onChange = { swipe = it; settings.swipeActions = it },
                )
                SettingRow(
                    title = "Swipe left",
                    summary = swipeLeft.label,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    enabled = swipe,
                    onClick = { dialog = "swipe" },
                )
                SettingRow(
                    title = "Country code for WhatsApp",
                    summary = countryCode.ifEmpty { "Not set: needed for numbers without a + code" },
                    icon = AppIcons.Globe,
                    onClick = { dialog = "country" },
                )
                SettingRow(
                    title = "Quick texts",
                    summary = "${settings.quickTexts.size} ready-made messages",
                    icon = AppIcons.Message,
                    onClick = onOpenQuickTexts,
                )
            }

            HorizontalDivider(Modifier.padding(top = 8.dp))
            GroupTitle("Updates")
            SwitchRow(
                title = "Check for updates automatically",
                summary = "Look for a new version on GitHub when the app opens",
                icon = AppIcons.Download,
                checked = autoUpdate,
                onChange = { autoUpdate = it; Settings(context).autoUpdateCheck = it },
            )
            SettingRow(
                title = if (appVm.update != null) "Update to version ${appVm.update!!.version}" else "Check for updates now",
                summary = appVm.checkMessage ?: "Installed version: ${appVm.currentVersion}",
                icon = Icons.Default.Refresh,
                onClick = { if (appVm.update != null) appVm.showUpdateDialog = true else appVm.check(manual = true) },
                trailing = if (appVm.checking) ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }) else null,
            )

            HorizontalDivider(Modifier.padding(top = 8.dp))
            GroupTitle("Help")
            DiagnosticLogRow(appVm.role, onSaved = { receiverVm.reloadIfUpdated() })

            HorizontalDivider(Modifier.padding(top = 8.dp))
            GroupTitle("About")
            SettingRow("About Call Sync", "Version ${appVm.currentVersion}", Icons.Default.Info, onClick = onOpenAbout)
        }
    }

    when (dialog) {
        "role" -> ChoiceDialog(
            title = "Phone role",
            options = listOf(Role.HOST to "Host: upload this phone's calls", Role.RECEIVER to "Receiver: show calls from a sheet"),
            selected = appVm.role,
            note = "Switching a host to receiver stops its daily upload. Your settings are kept.",
            onDismiss = { dialog = null },
            onSelect = {
                dialog = null
                if (it != appVm.role) {
                    appVm.changeRole(it)
                    onRoleChanged()
                }
            },
        )
        "theme" -> ChoiceDialog(
            title = "Theme",
            options = ThemeMode.entries.map { it to it.label },
            selected = appVm.theme,
            onDismiss = { dialog = null },
            onSelect = { appVm.changeTheme(it); dialog = null },
        )
        "style" -> ChoiceDialog(
            title = "Style",
            options = ThemeStyle.entries.map { it to it.label },
            selected = appVm.themeStyle,
            note = "Material 3 Expressive has pill-shaped search and filters, rounded-square call icons, rounder cards, bolder titles and springier screen transitions.",
            onDismiss = { dialog = null },
            onSelect = { appVm.changeThemeStyle(it); dialog = null },
        )
        "defaultPhone" -> ChoiceDialog(
            title = "Open the call log on",
            options = listOf<Pair<String?, String>>(null to "All phones") + receiverVm.phones.map { it.id to it.label },
            selected = receiverVm.defaultSource,
            note = "You can still switch phones at the top of the call log.",
            onDismiss = { dialog = null },
            onSelect = { receiverVm.changeDefaultSource(it); dialog = null },
        )
        "swipe" -> ChoiceDialog(
            title = "Swipe left",
            options = SwipeLeftAction.entries.map { it to it.label },
            selected = swipeLeft,
            onDismiss = { dialog = null },
            onSelect = { swipeLeft = it; settings.swipeLeftAction = it; dialog = null },
        )
        "country" -> TextDialog(
            title = "Country code",
            label = "e.g. +91",
            initial = countryCode,
            note = "Added to numbers that don't start with + when opening WhatsApp.",
            keyboard = KeyboardType.Phone,
            onDismiss = { dialog = null },
            onSave = { value ->
                val digits = value.filter { it.isDigit() }
                val code = if (digits.isEmpty()) "" else "+$digits"
                countryCode = code
                settings.countryCode = code
                dialog = null
            },
        )
        "alerts" -> ChoiceDialog(
            title = "New-call notifications",
            options = AlertMode.entries.map { it to it.label },
            selected = alertMode,
            note = "Call Sync checks the sheet in the background and tells you about new calls from the host phone.",
            onDismiss = { dialog = null },
            onSelect = {
                alertMode = it
                settings.alertMode = it
                SyncScheduler.schedule(context, replace = false)
                dialog = null
                if (it != AlertMode.OFF && !canNotify && Build.VERSION.SDK_INT >= 33) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
        )
        "checkInterval" -> ChoiceDialog(
            title = "Check for new calls and messages",
            options = CheckInterval.entries.map { it to it.label },
            selected = checkInterval,
            note = "Each check downloads only the last few days, so it uses very little data. Android may check a little later to save battery.",
            onDismiss = { dialog = null },
            onSelect = {
                checkInterval = it
                settings.checkInterval = it
                SyncScheduler.schedule(context, replace = true)
                dialog = null
            },
        )
        "callPermission" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Phone permission needed") },
            text = { Text("To start calls straight away, Call Sync needs permission to make phone calls. You can allow it in the app's settings. Until then, calls open the phone app.") },
            confirmButton = { TextButton(onClick = { dialog = null; Actions.openAppSettings(context) }) { Text("Open settings") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Not now") } },
        )
    }
}

@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    note: String? = null,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = value == selected, onClick = { onSelect(value) }, role = SemanticsRole.RadioButton)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == selected, onClick = null)
                        Text(label, Modifier.padding(start = 12.dp))
                    }
                }
                if (note != null) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun TextDialog(
    title: String,
    label: String,
    initial: String,
    note: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(label) },
                    singleLine = singleLine,
                    minLines = if (singleLine) 1 else 3,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboard),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

