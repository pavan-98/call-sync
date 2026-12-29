package com.callsync.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.callsync.app.data.Role
import com.callsync.app.diag.LogExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings → Save diagnostic log: checks the connection, saves the log to Downloads and offers to share it. */
@Composable
fun DiagnosticLogRow(role: Role?, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<LogExport.Saved?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }

    fun save() {
        if (saving) return
        saving = true
        failed = null
        scope.launch {
            try {
                saved = withContext(Dispatchers.IO) { LogExport.save(context) }
                onSaved()
            } catch (e: Exception) {
                failed = "Couldn't make the log: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                saving = false
            }
        }
    }
    // Without the permission (Android 8 and 9) the log is still made, and can be shared.
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { save() }

    SettingRow(
        title = "Save diagnostic log",
        summary = when {
            saving -> "Checking the connection to the sheet…"
            else -> failed ?: "Calls or messages not arriving? Saves a file to Downloads that you can share."
        },
        icon = AppIcons.Download,
        enabled = !saving,
        trailing = if (saving) ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }) else null,
        onClick = { if (LogExport.needsPermission(context)) storage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else save() },
    )

    saved?.let { log ->
        DiagnosticLogDialog(log, role, onShare = { Actions.shareLog(context, log.file) }, onDismiss = { saved = null })
    }
}

@Composable
fun DiagnosticLogDialog(log: LogExport.Saved, role: Role?, onShare: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { androidx.compose.material3.Icon(Icons.Default.Info, contentDescription = null) },
        title = { Text(if (log.error == null) "Log saved to Downloads" else "Log ready to share") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (log.error == null) log.file.name else "It couldn't be saved to Downloads (${log.error}). You can still share it.")
                Text("What looks wrong", fontWeight = FontWeight.Bold)
                if (log.findings.isEmpty()) Text("Nothing on this phone.") else log.findings.forEach { Text("• $it") }
                Text(
                    when (role) {
                        Role.HOST -> "Save a log on the receiver phone too and send both: together they show where calls get lost."
                        Role.RECEIVER -> "Save a log on the host phone too and send both: together they show where calls get lost."
                        null -> ""
                    } + " Phone numbers, names, message texts and links are left out.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onShare) { Text("Share") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
