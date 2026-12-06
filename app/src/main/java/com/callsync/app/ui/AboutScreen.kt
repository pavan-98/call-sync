package com.callsync.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.callsync.app.R
import com.callsync.app.update.UpdateChecker

private const val PRIVACY = "Call Sync has no servers, accounts, ads or analytics.\n\n" +
    "• Host phones read the call log and save it to a file in the folder you choose and, if you set it up, to your own Google Sheet.\n" +
    "• Receiver phones only download the Google Sheet whose link you paste.\n" +
    "• The only other connection is the update check, which asks GitHub for the latest release.\n\n" +
    "Anyone who has the sheet's share link can see the calls in it, so share it only with people you trust."

private val LIBRARIES = listOf(
    "Kotlin & kotlinx.coroutines" to "Apache License 2.0",
    "AndroidX (Core, Activity, Lifecycle, Navigation, WorkManager, DocumentFile)" to "Apache License 2.0",
    "Jetpack Compose & Material 3" to "Apache License 2.0",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(appVm: AppViewModel, onBack: () -> Unit, onOpenDocument: (Document) -> Unit) {
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // The launcher icon: its 72dp visible area (of 108dp) fills the box.
                Box(Modifier.size(96.dp).clip(RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(144.dp))
                    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(144.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text("Call Sync", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Version ${appVm.currentVersion}" + if (com.callsync.app.update.Versions.isRelease(appVm.currentVersion)) "" else " (development build)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Keeps a daily record of your phone calls in one Excel, CSV or PDF file and a Google Sheet, and shows them as a call log on other phones.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
            HorizontalDivider()
            SettingRow(
                title = if (appVm.update != null) "Update to version ${appVm.update!!.version}" else "Check for updates",
                summary = appVm.checkMessage,
                icon = AppIcons.Download,
                onClick = { if (appVm.update != null) appVm.showUpdateDialog = true else appVm.check(manual = true) },
                trailing = if (appVm.checking) ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }) else null,
            )
            SettingRow("What's new", "Changes in every version", AppIcons.History) {
                onOpenDocument(Document.CHANGELOG)
            }
            SettingRow("Source code", "Opens github.com/${UpdateChecker.REPO}", Icons.Default.Build) {
                Actions.openUrl(context, UpdateChecker.REPO_URL)
            }
            SettingRow("Report a problem or suggest an idea", "Opens GitHub Issues", Icons.Default.Warning) {
                Actions.openUrl(context, "${UpdateChecker.REPO_URL}/issues")
            }
            SettingRow("Privacy", "What the app does with your data", Icons.Default.Lock, onClick = { dialog = "privacy" })
            SettingRow("License", "GNU GPL version 3 or later", Icons.Default.Info) {
                onOpenDocument(Document.LICENSE)
            }
            SettingRow("Open-source libraries", null, Icons.AutoMirrored.Filled.List, onClick = { dialog = "libraries" })
            Text(
                "© 2026 Pavan Kalyan Neerukonda\n" +
                    "Free software under the GNU GPL version 3 or later. You may share and change it under its terms, " +
                    "keeping this notice and the credit to the original author. It comes with no warranty.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            )
        }
    }

    when (dialog) {
        "privacy" -> InfoDialog("Privacy", PRIVACY) { dialog = null }
        "libraries" -> InfoDialog(
            "Open-source libraries",
            LIBRARIES.joinToString("\n\n") { (name, license) -> "$name\n$license" },
        ) { dialog = null }
    }
}

@Composable
private fun InfoDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}
