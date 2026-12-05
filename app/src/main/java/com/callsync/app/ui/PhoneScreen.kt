package com.callsync.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.callsync.app.data.Source

/** Names of the phone colours (Source.colorIndex), for the colour choice. */
private val COLOR_NAMES = listOf("Blue", "Orange", "Purple", "Teal")

/** Settings → one followed phone: its name, colour and sheet, or stop following it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneScreen(vm: ReceiverViewModel, sourceId: String, onBack: () -> Unit, onChangeLink: () -> Unit) {
    val source = vm.source(sourceId)
    var dialog by remember { mutableStateOf<String?>(null) }
    // Removed (here or by another screen): nothing left to show.
    LaunchedEffect(source == null) { if (source == null) onBack() }
    if (source == null) return
    val calls = remember(vm.calls, sourceId) { vm.calls.count { it.sourceId == sourceId } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(source.label) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SettingRow(
                title = "Name",
                summary = source.label,
                icon = Icons.Default.Edit,
                onClick = { dialog = "name" },
            )
            SettingRow(
                title = "Colour",
                summary = COLOR_NAMES.getOrElse(source.colorIndex) { "Colour ${source.colorIndex + 1}" } + " · marks this phone's calls",
                icon = Icons.Default.Phone,
                iconTint = sourceColor(source.colorIndex),
                onClick = { dialog = "color" },
            )
            SettingRow(
                title = "Google Sheet link",
                summary = updatedLabel(calls, source.lastFetch),
                icon = Icons.AutoMirrored.Filled.List,
                onClick = onChangeLink,
            )
            SettingRow(
                title = "Remove phone",
                summary = "Stop following this phone and remove its downloaded calls",
                icon = Icons.Default.Delete,
                onClick = { dialog = "remove" },
            )
        }
    }

    when (dialog) {
        "name" -> TextDialog(
            title = "Name",
            label = "e.g. Shop or Home",
            initial = source.label,
            note = "Shown on this phone's calls and in notifications.",
            onDismiss = { dialog = null },
            onSave = { vm.renameSource(sourceId, it); dialog = null },
        )
        "color" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Colour") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    (0 until Source.COLORS).forEach { i ->
                        val name = COLOR_NAMES.getOrElse(i) { "Colour ${i + 1}" }
                        Column(
                            Modifier
                                .clickable(role = Role.RadioButton) { vm.recolorSource(sourceId, i); dialog = null }
                                .semantics { contentDescription = name; selected = i == source.colorIndex }
                                .padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            SourceDot(source.copy(colorIndex = i), size = if (i == source.colorIndex) 36 else 28)
                            Text(name, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
        "remove" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Remove ${source.label}?") },
            text = { Text("Its link and downloaded calls are removed from this phone. The Google Sheet itself isn't changed.") },
            confirmButton = { TextButton(onClick = { dialog = null; vm.removeSource(sourceId) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
    }
}
