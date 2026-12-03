package com.callsync.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.callsync.app.data.Settings
import com.callsync.app.data.SwipeLeftAction
import com.callsync.app.remote.RemoteCall
import com.callsync.app.remote.RemoteCall.Kind

/** One person: totals and every call with them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactScreen(vm: ReceiverViewModel, contactKey: String, onBack: () -> Unit, onEditQuickTexts: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val calls = remember(vm.calls, contactKey) { vm.callsWith(contactKey) }
    var sheetCall by remember { mutableStateOf<RemoteCall?>(null) }
    val latest = calls.firstOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Call history") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (latest != null) IconButton(onClick = { sheetCall = latest }) { Icon(Icons.Default.MoreVert, "More") }
                },
            )
        },
    ) { padding ->
        if (latest == null) {
            Text("No calls with this number.", Modifier.padding(padding).padding(24.dp))
            return@Scaffold
        }
        // The newest call with a name gives the best title.
        val named = calls.firstOrNull { it.name.isNotBlank() } ?: latest
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(named.title, size = 72)
                    Spacer(Modifier.height(12.dp))
                    Text(named.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    if (named.name.isNotBlank()) {
                        Text(named.number, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(16.dp))
                    if (latest.dialable) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { Actions.dial(context, latest.number) }) {
                                Icon(Icons.Default.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Call")
                            }
                            FilledTonalButton(onClick = {
                                when (settings.swipeLeftAction) {
                                    SwipeLeftAction.WHATSAPP -> Actions.whatsapp(context, latest.number)
                                    SwipeLeftAction.SMS -> Actions.sms(context, latest.number)
                                    SwipeLeftAction.OPTIONS -> sheetCall = latest
                                }
                            }) {
                                Icon(AppIcons.Message, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Message")
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    Stats(calls)
                }
            }
            itemsIndexed(calls, key = { i, _ -> i }) { _, call ->
                CallRow(
                    call = call,
                    swipe = settings.swipeActions,
                    onOpenContact = null,
                    onShowActions = { sheetCall = call },
                    onSwipeMessage = { sheetCall = call },
                    showDate = true,
                )
            }
        }
    }

    sheetCall?.let { call ->
        ActionsSheet(
            call = call,
            callCount = calls.size,
            onDismiss = { sheetCall = null },
            onOpenHistory = null,
            onEditQuickTexts = onEditQuickTexts,
        )
    }
}

@Composable
private fun Stats(calls: List<RemoteCall>) {
    val talk = calls.sumOf { it.durationSec }
    val items = listOf(
        "Calls" to calls.size.toString(),
        "Incoming" to calls.count { it.kind == Kind.INCOMING }.toString(),
        "Outgoing" to calls.count { it.kind == Kind.OUTGOING }.toString(),
        "Missed" to calls.count { it.kind == Kind.MISSED || it.kind == Kind.REJECTED }.toString(),
        "Talk time" to if (talk > 0) formatTalk(talk) else "–",
    )
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            items.forEach { (label, value) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
    val first = calls.last()
    Spacer(Modifier.height(8.dp))
    Text(
        "First call in the sheet: ${dayLabel(first.date, first.dateText)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
