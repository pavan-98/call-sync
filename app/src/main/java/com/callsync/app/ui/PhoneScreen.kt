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
import androidx.compose.material.icons.filled.Info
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

/**
 * Settings → one followed phone: its name, colour and sheet, or stop following it. [phoneId] is a
 * sheet's id, or one phone of a sheet that several phones share (then the sheet's link and removal
 * apply to all of them).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneScreen(vm: ReceiverViewModel, phoneId: String, onBack: () -> Unit, onChangeLink: () -> Unit) {
    val phone = vm.phone(phoneId)
    val source = vm.sourceOfPhone(phoneId)
    var dialog by remember { mutableStateOf<String?>(null) }
    // Removed (here or by another screen): nothing left to show.
    LaunchedEffect(phone == null || source == null) { if (phone == null || source == null) onBack() }
    if (phone == null || source == null) return
    val calls = remember(vm.calls, phoneId) { vm.calls.count { it.phoneId == phoneId } }
    val messages = remember(vm.messages, phoneId) { vm.messages.count { it.phoneId == phoneId } }
    val sharedWith = if (source.shared) vm.phones.filter { it.sourceId == source.id && it.id != phoneId } else emptyList()
    // The Phone ID this phone is shown under, the other Phone IDs of the same phone, and whether it was split off.
    val key = phone.key ?: source.phones.singleOrNull()?.key
    val mergedIn = key?.let { source.mergedInto(it) }.orEmpty()
    val splitOff = key != null && key in source.separate
    val namedHere = if (phone.key == null) source.labelSet else source.phones.firstOrNull { it.key == phone.key }?.named ?: true

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(phone.label) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SettingRow(
                title = "Name",
                summary = phone.label + if (namedHere) "" else " · the name set on the host phone",
                icon = Icons.Default.Edit,
                onClick = { dialog = "name" },
            )
            SettingRow(
                title = "Colour",
                summary = COLOR_NAMES.getOrElse(phone.colorIndex) { "Colour ${phone.colorIndex + 1}" } + " · marks this phone's calls",
                icon = Icons.Default.Phone,
                iconTint = sourceColor(phone.colorIndex),
                onClick = { dialog = "color" },
            )
            SettingRow(
                title = "Google Sheet link",
                summary = updatedLabel(calls, source.lastFetch, messages) +
                    if (sharedWith.isNotEmpty()) "\nShared with " + sharedWith.joinToString { it.label } else "",
                icon = Icons.AutoMirrored.Filled.List,
                onClick = onChangeLink,
            )
            if (mergedIn.isNotEmpty()) {
                SettingRow(
                    title = "Also includes",
                    summary = mergedIn.joinToString("\n") { m ->
                        if (m.key.isEmpty()) "Older rows without a Phone ID"
                        else m.name.ifBlank { "Phone ID ${m.key}" } + " (an earlier install of this phone)"
                    } + "\nTap to show separately",
                    icon = Icons.Default.Info,
                    onClick = { dialog = "separate" },
                )
            }
            if (splitOff) {
                SettingRow(
                    title = "Shown separately",
                    summary = "Tap to show it together with the phone it belongs to again",
                    icon = Icons.Default.Info,
                    onClick = { vm.showTogether(phoneId) },
                )
            }
            SettingRow(
                title = if (source.shared) "Remove sheet" else "Remove phone",
                summary = if (source.shared) "Stop following this sheet and its ${sharedWith.size + 1} phones"
                else "Stop following this phone and remove its downloaded calls",
                icon = Icons.Default.Delete,
                onClick = { dialog = "remove" },
            )
        }
    }

    when (dialog) {
        "name" -> TextDialog(
            title = "Name",
            label = "e.g. Shop or Home",
            initial = phone.label,
            note = "Shown on this phone's calls and in notifications. Leave it empty to use the name set on the host phone.",
            onDismiss = { dialog = null },
            onSave = { vm.renameSource(phoneId, it); dialog = null },
        )
        "separate" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Show separately?") },
            text = {
                Text(
                    "Call Sync shows these rows as ${phone.label} because they have the same calls, or were stored " +
                        "before the sheet recorded which phone each row came from. Show them as a phone of their own only " +
                        "if they really come from a different phone.",
                )
            },
            confirmButton = { TextButton(onClick = { dialog = null; vm.showSeparately(phoneId) }) { Text("Show separately") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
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
                                .clickable(role = Role.RadioButton) { vm.recolorSource(phoneId, i); dialog = null }
                                .semantics { contentDescription = name; selected = i == phone.colorIndex }
                                .padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ColorDot(i, size = if (i == phone.colorIndex) 36 else 28)
                            Text(name, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
        "remove" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(if (source.shared) "Remove this sheet?" else "Remove ${phone.label}?") },
            text = {
                Text(
                    (if (source.shared) "All ${sharedWith.size + 1} phones in this sheet are removed. " else "") +
                        "Its link and downloaded calls and messages are removed from this phone. The Google Sheet itself isn't changed.",
                )
            },
            confirmButton = { TextButton(onClick = { dialog = null; vm.removeSource(source.id) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
    }
}
