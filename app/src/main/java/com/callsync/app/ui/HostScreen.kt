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
import com.callsync.app.data.CallDatabase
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
fun HostScreen(onOpenSettings: () -> Unit, banner: @Composable () -> Unit) {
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

    fun runSync() {
        if (syncing) return
        syncing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { sync.sync() }
            total = withContext(Dispatchers.IO) { CallDatabase.get(context).count() }
            status = statusText(settings)
            syncing = false
            Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        total = withContext(Dispatchers.IO) { CallDatabase.get(context).count() }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (granted) runSync()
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
                "Keeps one file with all your call records and updates it every day.",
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
                Text("$total calls recorded", style = MaterialTheme.typography.titleMedium)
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
                    "Paste the web app URL of the Apps Script from the README. New calls are added to your Google Sheet at every sync.",
                    style = MaterialTheme.typography.bodySmall,
                )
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
                        scope.launch(Dispatchers.IO) { CallDatabase.get(context).resetUploaded() }
                        if (hasPermission && sheetsUrl.isNotBlank()) runSync()
                    }) { Text("Save") }
                }
            }
        }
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
