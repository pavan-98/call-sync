package com.callsync.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.callsync.app.data.Messenger
import com.callsync.app.data.Settings
import com.callsync.app.remote.RemoteCall

/**
 * Everything you can do with a caller: call, message (SMS / WhatsApp, with quick texts), copy,
 * share, add to contacts, and open their history.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionsSheet(
    call: RemoteCall,
    callCount: Int,
    onDismiss: () -> Unit,
    onOpenHistory: (() -> Unit)?,
    onEditQuickTexts: () -> Unit,
) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var messenger by remember { mutableStateOf(settings.messenger) }
    val quickTexts = remember { settings.quickTexts }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun done(action: () -> Unit) {
        action()
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            // Who
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(call.title, size = 48)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(call.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (call.name.isNotBlank()) {
                        Text(call.number, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            // Main actions
            if (call.dialable) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ActionButton(Icons.Default.Call, "Call") { done { Actions.dial(context, call.number) } }
                    ActionButton(AppIcons.Message, "SMS") { done { Actions.sms(context, call.number) } }
                    ActionButton(AppIcons.Message, "WhatsApp") { done { Actions.whatsapp(context, call.number) } }
                    ActionButton(AppIcons.PersonAdd, "Add") { done { Actions.addContact(context, call.number, call.name) } }
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                ActionButton(AppIcons.Copy, "Copy") { done { Actions.copy(context, if (call.app.isEmpty() || call.dialable) call.number else call.title) } }
                ActionButton(Icons.Default.Share, "Share") { done { Actions.share(context, call.number, call.name) } }
                if (onOpenHistory != null) {
                    ActionButton(AppIcons.History, "History ($callCount)") { done(onOpenHistory) }
                }
            }

            if (call.dialable) {
                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Quick texts", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { done(onEditQuickTexts) }) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Edit")
                    }
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Messenger.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = messenger == m,
                            onClick = { messenger = m; settings.messenger = m },
                            shape = SegmentedButtonDefaults.itemShape(i, Messenger.entries.size),
                        ) { Text("Send with ${m.label}") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                quickTexts.forEach { text ->
                    QuickTextItem(text) { done { Actions.message(context, messenger, call.number, text) } }
                }
                QuickTextItem("Write your own message…", italic = true) {
                    done { Actions.message(context, messenger, call.number) }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier
            .width(80.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(12.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun QuickTextItem(text: String, italic: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (italic) FontWeight.Normal else FontWeight.Medium,
            fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else null,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}
