package com.callsync.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.Role
import android.os.Build
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.callsync.app.appcalls.AppCallNumbers
import com.callsync.app.appcalls.WhatsAppCallListener
import com.callsync.app.data.CallDatabase
import com.callsync.app.data.PhoneIds
import com.callsync.app.data.SmsReader
import com.callsync.app.sync.SheetsUploader
import com.callsync.app.data.Settings
import com.callsync.app.data.UploadInterval
import com.callsync.app.export.ExportFormat
import com.callsync.app.sync.SyncManager
import com.callsync.app.sync.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostScreen(onOpenSettings: () -> Unit, onOpenGuide: () -> Unit, banner: @Composable () -> Unit) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val sync = remember { SyncManager(context) }
    val scope = rememberCoroutineScope()

    var hasPermission by remember { mutableStateOf(sync.hasPermission()) }
    var folderUri by remember { mutableStateOf(settings.folderUri) }
    var format by remember { mutableStateOf(settings.format) }
    var fileName by remember { mutableStateOf(settings.fileBaseName) }
    var autoSync by remember { mutableStateOf(settings.autoSync) }
    var hour by remember { mutableIntStateOf(settings.syncHour) }
    var minute by remember { mutableIntStateOf(settings.syncMinute) }
    var sheetsUrl by remember { mutableStateOf(settings.sheetsUrl) }
    var syncing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(statusText(settings)) }
    var total by remember { mutableIntStateOf(0) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showIntervalPicker by remember { mutableStateOf(false) }
    var interval by remember { mutableStateOf(settings.uploadInterval) }
    var afterCall by remember { mutableStateOf(settings.uploadAfterCall) }
    var messageCount by remember { mutableIntStateOf(0) }
    var syncMessages by remember { mutableStateOf(settings.syncMessages && SmsReader.hasPermission(context)) }
    var fileMessages by remember { mutableStateOf(settings.fileIncludesMessages && SmsReader.hasPermission(context)) }
    var phoneName by remember { mutableStateOf(settings.phoneName) }
    var phoneId by remember { mutableStateOf(settings.phoneId) }
    var changingPhoneId by remember { mutableStateOf(false) }
    var scriptVersion by remember { mutableIntStateOf(settings.scriptVersion) }
    /** The question "Also sync text messages?", asked once after call log access is allowed. */
    var askMessages by remember { mutableStateOf(false) }
    /** What the SMS permission is being asked for: "sync" (the sheet) or "file". */
    var smsPurpose by remember { mutableStateOf<String?>(null) }
    var smsDenied by remember { mutableStateOf(false) }

    fun runSync() {
        if (syncing) return
        syncing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { sync.sync("from the app") }
            total = withContext(Dispatchers.IO) { CallDatabase.get(context).count() }
            messageCount = withContext(Dispatchers.IO) { CallDatabase.get(context).messageCount() }
            status = statusText(settings)
            scriptVersion = settings.scriptVersion
            syncing = false
            Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        total = withContext(Dispatchers.IO) { CallDatabase.get(context).count() }
        messageCount = withContext(Dispatchers.IO) { CallDatabase.get(context).messageCount() }
        // Phones set up before messages existed are asked once too.
        if (hasPermission && !settings.askedMessages) askMessages = true
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (granted) runSync()
        if (granted && !settings.askedMessages) askMessages = true
    }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val granted = result[android.Manifest.permission.READ_SMS] == true || SmsReader.hasPermission(context)
        when (smsPurpose) {
            "sync" -> { settings.syncMessages = granted; syncMessages = granted }
            "file" -> {
                settings.fileIncludesMessages = granted
                fileMessages = granted
                if (granted) SyncManager.localFile(context)?.delete() // written again with the messages
            }
        }
        smsPurpose = null
        if (granted) {
            SyncScheduler.schedule(context, replace = true)
            if (hasPermission) runSync()
        } else {
            smsDenied = true
        }
    }

    /** Turns messages on for the sheet ("sync") or the file ("file"), asking Android first if needed. */
    fun enableMessages(purpose: String) {
        if (SmsReader.hasPermission(context)) {
            if (purpose == "sync") { settings.syncMessages = true; syncMessages = true }
            else {
                settings.fileIncludesMessages = true
                fileMessages = true
                SyncManager.localFile(context)?.delete()
            }
            SyncScheduler.schedule(context, replace = true)
            if (hasPermission) runSync()
        } else {
            smsPurpose = purpose
            smsLauncher.launch(SmsReader.PERMISSIONS)
        }
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            settings.folderUri = uri.toString()
            folderUri = uri.toString()
            if (hasPermission) runSync()
        }
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Call Sync", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Host phone", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
            }
            banner()
            Text(
                "Keeps one file with all your call records and keeps it up to date.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!hasPermission) {
                Section("Permission needed", highlight = true) {
                    Text("Call Sync needs access to your call log to read your calls. Nothing leaves the phone unless you set up Google Sheets below.")
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.READ_CALL_LOG) }) {
                        Text("Allow call log access")
                    }
                }
            }

            Section("Status") {
                Text(
                    "$total calls recorded" + if (syncMessages || fileMessages) " · $messageCount messages" else "",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(status, style = MaterialTheme.typography.bodySmall)
                Text(
                    if (autoSync) "Automatic: " + SyncScheduler.describe(interval, afterCall, hour, minute).replaceFirstChar { it.lowercase() }
                    else "Automatic updates are off.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { runSync() }, enabled = hasPermission && !syncing) {
                        if (syncing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Sync now")
                    }
                    OutlinedButton(onClick = { openFile(context, settings, share = false) }) { Text("Open") }
                    OutlinedButton(onClick = { openFile(context, settings, share = true) }) { Text("Share") }
                }
            }

            Section("File") {
                Text("Format")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ExportFormat.entries.forEachIndexed { i, f ->
                        SegmentedButton(
                            selected = format == f,
                            onClick = {
                                format = f
                                settings.format = f
                                if (hasPermission) runSync()
                            },
                            shape = SegmentedButtonDefaults.itemShape(i, ExportFormat.entries.size),
                        ) { Text(f.label) }
                    }
                }
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it; settings.fileBaseName = it },
                    label = { Text("File name") },
                    suffix = { Text(".${format.extension}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = fileMessages, role = Role.Checkbox, onValueChange = { on ->
                            if (on) {
                                enableMessages("file")
                            } else {
                                settings.fileIncludesMessages = false
                                fileMessages = false
                                SyncManager.localFile(context)?.delete()
                                SyncScheduler.schedule(context, replace = true)
                                if (hasPermission) runSync()
                            }
                        }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = fileMessages, onCheckedChange = null)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text("Include text messages")
                        Text(
                            when (format) {
                                ExportFormat.XLSX -> "Adds a Messages sheet to the file."
                                ExportFormat.CSV -> "Adds a second table with the messages below the calls."
                                ExportFormat.PDF -> "Adds a Text messages section after the calls."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text("Save to folder")
                Text(
                    folderUri?.let { folderLabel(context, it) }
                        ?: "No folder chosen: the file is kept inside the app (use Open / Share).",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { folderLauncher.launch(null) }) {
                        Text(if (folderUri == null) "Choose folder" else "Change folder")
                    }
                    if (folderUri != null) {
                        TextButton(onClick = { settings.folderUri = null; folderUri = null }) { Text("Remove") }
                    }
                }
            }

            Section("Text messages") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Sync text messages")
                        Text(
                            "Received and sent SMS go to the Google Sheet's Messages tab within seconds.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = syncMessages, onCheckedChange = { on ->
                        settings.askedMessages = true
                        if (on) {
                            enableMessages("sync")
                        } else {
                            settings.syncMessages = false
                            syncMessages = false
                            SyncScheduler.schedule(context, replace = true)
                        }
                    })
                }
                if (syncMessages) {
                    Text(
                        when {
                            settings.sheetsUrl.isEmpty() -> "Set up Google Sheets below to upload them."
                            scriptVersion in 1 until SheetsUploader.MESSAGES_VERSION ->
                                "Your Google Sheets script is the old version, which can't store messages. Update it (see the setup guide); your sheet and its calls are kept."
                            else -> "Anyone with the sheet's link can read the messages, including codes sent by banks and apps."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (scriptVersion in 1 until SheetsUploader.MESSAGES_VERSION) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            WhatsAppCallsSection(settings, scriptVersion)

            Section("Automatic updates") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Update automatically", Modifier.weight(1f))
                    Switch(checked = autoSync, onCheckedChange = {
                        autoSync = it
                        settings.autoSync = it
                        SyncScheduler.schedule(context, replace = true)
                    })
                }
                if (autoSync) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("How often", Modifier.weight(1f))
                        OutlinedButton(onClick = { showIntervalPicker = true }) { Text(interval.label) }
                    }
                    if (interval == UploadInterval.DAILY) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Time", Modifier.weight(1f))
                            OutlinedButton(onClick = { showTimePicker = true }) {
                                Text(String.format(Locale.US, "%02d:%02d", hour, minute))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Also right after each call")
                            Text(
                                "New calls reach the sheet within about two minutes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = afterCall, onCheckedChange = {
                            afterCall = it
                            settings.uploadAfterCall = it
                            SyncScheduler.schedule(context, replace = true)
                        })
                    }
                    Text(
                        "Android may run updates a little later to save battery. For reliable updates, set battery usage for Call Sync to \"Unrestricted\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Section("Upload to Google Sheets (optional)") {
                Text(
                    "Paste the web app URL of the Call Sync script. New calls" + (if (syncMessages) " and messages" else "") +
                        " are added to your Google Sheet at every sync. Several phones can use the same URL to share one sheet.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = onOpenGuide) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("How to set up Google Sheets")
                }
                OutlinedTextField(
                    value = sheetsUrl,
                    onValueChange = { sheetsUrl = it },
                    label = { Text("https://script.google.com/macros/s/…/exec") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (sheetsUrl.trim() != settings.sheetsUrl) {
                    Button(onClick = {
                        settings.sheetsUrl = sheetsUrl
                        settings.scriptVersion = 0 // asked again from the new script
                        scriptVersion = 0
                        SyncScheduler.schedule(context, replace = true)
                        scope.launch {
                            withContext(Dispatchers.IO) { CallDatabase.get(context).resetAllUploaded() }
                            if (hasPermission && sheetsUrl.isNotBlank()) runSync()
                        }
                    }) { Text("Save") }
                }
                if (settings.sheetsUrl.isNotEmpty()) {
                    Text(
                        when {
                            scriptVersion == 0 -> "Script version: checked at the next sync."
                            scriptVersion < SheetsUploader.MESSAGES_VERSION ->
                                "Old script (version $scriptVersion): calls only, one phone per sheet. Update it to add messages and share the sheet."
                            scriptVersion < SheetsUploader.APP_CALLS_VERSION ->
                                "Script version $scriptVersion: calls, messages and shared sheets. Update it to add WhatsApp calls."
                            else -> "Script version $scriptVersion: calls, WhatsApp calls, messages and shared sheets."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = phoneName,
                    onValueChange = { phoneName = it },
                    label = { Text("This phone's name") },
                    supportingText = { Text("Written next to each call in the sheet, so a shared sheet shows which phone it came from.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (phoneName.trim().isNotEmpty() && phoneName.trim() != settings.phoneName) {
                    Button(onClick = { settings.phoneName = phoneName; phoneName = settings.phoneName }) { Text("Save name") }
                }
                if (settings.sheetsUrl.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Phone ID: $phoneId",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            context.getSystemService(android.content.ClipboardManager::class.java)
                                ?.setPrimaryClip(android.content.ClipData.newPlainText("Phone ID", phoneId))
                            Toast.makeText(context, "Phone ID copied", Toast.LENGTH_SHORT).show()
                        }) { Text("Copy") }
                        TextButton(onClick = { changingPhoneId = true }) { Text("Change") }
                    }
                }
            }
        }
    }

    if (changingPhoneId) {
        TextDialog(
            title = "Phone ID",
            label = "Phone ID from the sheet",
            initial = phoneId,
            note = "Written next to every call and message, so receivers know which phone it came from. " +
                "Change it only to carry on as a phone that is already in the sheet, e.g. after moving to a new phone: " +
                "copy that phone's ID from the sheet's Phone ID column. Everything is then sent once more; rows the " +
                "sheet already has are skipped.",
            onDismiss = { changingPhoneId = false },
            onSave = { value ->
                val id = value.trim()
                when {
                    id == phoneId -> changingPhoneId = false
                    !PhoneIds.isValid(id) -> Toast.makeText(context, "Use letters, digits, - or _ (2 to 40)", Toast.LENGTH_LONG).show()
                    else -> {
                        changingPhoneId = false
                        settings.phoneId = id
                        phoneId = id
                        scope.launch {
                            withContext(Dispatchers.IO) { CallDatabase.get(context).resetAllUploaded() }
                            if (hasPermission) runSync()
                        }
                    }
                }
            },
        )
    }

    if (askMessages) {
        AlertDialog(
            onDismissRequest = { askMessages = false; settings.askedMessages = true },
            icon = { Icon(AppIcons.Message, contentDescription = null) },
            title = { Text("Also sync text messages?") },
            text = {
                Text(
                    "Call Sync can also copy this phone's text messages (SMS) to your Google Sheet, so receivers see them " +
                        "next to the calls and get notified about new ones. New messages are sent within seconds.\n\n" +
                        "Anyone with the sheet's link can read them, including codes sent by banks and apps. You can change this " +
                        "later under Text messages.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askMessages = false
                    settings.askedMessages = true
                    enableMessages("sync")
                }) { Text("Yes, sync messages") }
            },
            dismissButton = {
                TextButton(onClick = { askMessages = false; settings.askedMessages = true }) { Text("No, only calls") }
            },
        )
    }

    if (smsDenied) {
        AlertDialog(
            onDismissRequest = { smsDenied = false },
            title = { Text("SMS permission needed") },
            text = {
                Text(
                    "To read text messages, Call Sync needs the SMS permission. If Android doesn't ask any more, allow it in the app's " +
                        "settings under Permissions → SMS, then turn messages on again.",
                )
            },
            confirmButton = { TextButton(onClick = { smsDenied = false; Actions.openAppSettings(context) }) { Text("Open settings") } },
            dismissButton = { TextButton(onClick = { smsDenied = false }) { Text("Not now") } },
        )
    }

    if (showIntervalPicker) {
        ChoiceDialog(
            title = "Upload new calls",
            options = UploadInterval.entries.map { it to it.label },
            selected = interval,
            note = "More often means receivers see calls sooner. Each check only sends calls the sheet doesn't have yet.",
            onDismiss = { showIntervalPicker = false },
            onSelect = {
                interval = it
                settings.uploadInterval = it
                SyncScheduler.schedule(context, replace = true)
                showIntervalPicker = false
            },
        )
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    hour = state.hour
                    minute = state.minute
                    settings.syncHour = state.hour
                    settings.syncMinute = state.minute
                    SyncScheduler.schedule(context, replace = true)
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } },
            text = { TimePicker(state = state) },
        )
    }
}

/** Turns recording WhatsApp calls on, and leads through what Android needs for it. */
@Composable
private fun WhatsAppCallsSection(settings: Settings, scriptVersion: Int) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(settings.syncWhatsAppCalls) }
    var allowed by remember { mutableStateOf(WhatsAppCallListener.allowed(context)) }
    var contacts by remember { mutableStateOf(AppCallNumbers.contactsAllowed(context)) }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { contacts = it }
    // Back from Android's settings.
    LifecycleResumeEffect(Unit) {
        allowed = WhatsAppCallListener.allowed(context)
        contacts = AppCallNumbers.contactsAllowed(context)
        onPauseOrDispose { }
    }

    Section("WhatsApp calls") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Record WhatsApp calls")
                Text(
                    "Voice and video calls from now on, added to your file and Google Sheet. Earlier calls can't be read.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = on, onCheckedChange = {
                on = it
                settings.syncWhatsAppCalls = it
            })
        }
        if (on && !allowed) {
            Text(
                "One more step: WhatsApp shows calls only as notifications, so Call Sync needs notification access. It uses WhatsApp's " +
                    "call notifications only and ignores all others.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Button(onClick = { Actions.openNotificationAccess(context) }) { Text("Allow notification access") }
            if (Build.VERSION.SDK_INT >= 33) {
                Text(
                    "If Android says \"Restricted setting\": open App info, tap ⋮ at the top, choose \"Allow restricted settings\", then try again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { Actions.openAppSettings(context) }) { Text("App info") }
            }
        }
        if (on && allowed) {
            if (settings.sheetsUrl.isNotEmpty() && scriptVersion in 1 until SheetsUploader.APP_CALLS_VERSION) {
                Text(
                    "Your Google Sheets script can't store WhatsApp calls yet. They wait on this phone until you update it (see the setup guide).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (!contacts) {
                Text(
                    "WhatsApp shows only the name of a saved contact. Allow contacts to add the number too; without it, the number is only " +
                        "known for people with phone calls in the log.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) }) { Text("Allow contacts") }
            }
        }
    }
}

private fun statusText(settings: Settings): String =
    if (settings.lastSyncAt == 0L) {
        "Not synced yet."
    } else {
        val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(settings.lastSyncAt))
        (if (settings.lastSyncOk) "Last sync $time: " else "Last sync $time had a problem: ") + settings.lastSyncMessage
    }

private fun folderLabel(context: android.content.Context, uri: String): String {
    val name = runCatching { DocumentFile.fromTreeUri(context, Uri.parse(uri))?.name }.getOrNull()
    return "Folder: ${name ?: Uri.parse(uri).lastPathSegment ?: uri}"
}

private fun openFile(context: android.content.Context, settings: Settings, share: Boolean) {
    val file = SyncManager.localFile(context)
    if (file == null) {
        Toast.makeText(context, "No file yet. Tap \"Sync now\" first.", Toast.LENGTH_SHORT).show()
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val mime = settings.format.mimeType
    val intent = if (share) {
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Share call records",
        )
    } else {
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No app installed that can open ${settings.format.label} files.", Toast.LENGTH_SHORT).show()
    }
}
