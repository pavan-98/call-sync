package com.callsync.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.callsync.app.remote.RemoteCall
import com.callsync.app.remote.RemoteCall.Kind
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class Filter(val label: String, val matches: (Kind) -> Boolean) {
    ALL("All", { true }),
    MISSED("Missed", { it == Kind.MISSED || it == Kind.REJECTED }),
    INCOMING("Incoming", { it == Kind.INCOMING }),
    OUTGOING("Outgoing", { it == Kind.OUTGOING }),
}

private val MISSED_RED = Color(0xFFD32F2F)
private val INCOMING_GREEN = Color(0xFF2E7D32)

@Composable
fun ReceiverScreen(onSwitchRole: () -> Unit, vm: ReceiverViewModel = viewModel()) {
    var editingLink by rememberSaveable { mutableStateOf(false) }

    // Pull new calls whenever the app is opened or brought back to the screen.
    LifecycleResumeEffect(Unit) {
        vm.syncIfStale()
        onPauseOrDispose { }
    }

    if (vm.link.isEmpty() || editingLink) {
        ConnectScreen(
            vm = vm,
            canCancel = vm.link.isNotEmpty(),
            onDone = { editingLink = false },
            onSwitchRole = onSwitchRole,
        )
    } else {
        CallLogScreen(vm = vm, onChangeLink = { editingLink = true }, onSwitchRole = onSwitchRole)
    }
}

@Composable
private fun ConnectScreen(vm: ReceiverViewModel, canCancel: Boolean, onDone: () -> Unit, onSwitchRole: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(vm.link) }
    val clipboard = LocalClipboardManager.current

    Scaffold { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Call Sync", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Receiver phone", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                RoleMenu(switchTo = "host", onSwitchRole = onSwitchRole)
            }
            Section("Connect a Google Sheet") {
                Text("On the host's Google Sheet:", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "1. Tap Share.\n" +
                        "2. Under General access choose \"Anyone with the link\" (Viewer).\n" +
                        "3. Tap Copy link, then paste it here.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; vm.error = null },
                    label = { Text("Google Sheets link") },
                    placeholder = { Text("https://docs.google.com/spreadsheets/d/…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.sync(text, onSuccess = onDone) }, enabled = text.isNotBlank() && !vm.loading) {
                        if (vm.loading) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Connect")
                    }
                    OutlinedButton(onClick = { clipboard.getText()?.text?.let { text = it; vm.error = null } }) { Text("Paste") }
                    if (canCancel) TextButton(onClick = { vm.error = null; onDone() }) { Text("Cancel") }
                }
            }
            Text(
                "Anyone who has this link can see the calls in the sheet, so only share it with people you trust.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun CallLogScreen(vm: ReceiverViewModel, onChangeLink: () -> Unit, onSwitchRole: () -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }

    val shown = remember(vm.calls, query, filter) {
        val q = query.trim().lowercase(Locale.getDefault())
        val digits = q.filter { it.isDigit() }
        vm.calls.filter { c ->
            filter.matches(c.kind) && (
                q.isEmpty() ||
                    c.name.lowercase(Locale.getDefault()).contains(q) ||
                    c.number.lowercase(Locale.getDefault()).contains(q) ||
                    (digits.length >= 3 && c.number.filter { it.isDigit() }.contains(digits))
                )
        }
    }
    val days = remember(shown) { shown.groupBy { it.date?.toString() ?: it.dateText } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Call Log", fontWeight = FontWeight.Bold)
                        Text(
                            subtitle(vm.calls.size, vm.lastFetch),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    FilledTonalButton(onClick = { vm.sync() }, enabled = !vm.loading, contentPadding = PaddingValues(horizontal = 14.dp)) {
                        if (vm.loading) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Sync")
                    }
                    RoleMenu(switchTo = "host", onSwitchRole = onSwitchRole) { close ->
                        DropdownMenuItem(text = { Text("Change sheet link") }, onClick = { close(); onChangeLink() })
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            vm.error?.let { message ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(message, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { vm.error = null }) { Text("OK") }
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search name or number") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, contentDescription = "Clear") }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Filter.entries.forEach { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                }
            }

            PullToRefreshBox(isRefreshing = vm.loading, onRefresh = { vm.sync() }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize()) {
                    if (shown.isEmpty()) {
                        item {
                            Text(
                                when {
                                    vm.calls.isEmpty() -> "No calls in the sheet yet. Tap Sync after the host phone has uploaded."
                                    else -> "No calls match."
                                },
                                Modifier.padding(24.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    days.forEach { (key, calls) ->
                        stickyHeader(key = "h_$key") { DayHeader(calls) }
                        items(calls) { call -> CallRow(call, context) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(calls: List<RemoteCall>) {
    val first = calls.first()
    val missed = calls.count { it.kind == Kind.MISSED }
    val talk = calls.sumOf { it.durationSec }
    val stats = buildList {
        add("${calls.size} call${if (calls.size == 1) "" else "s"}")
        if (missed > 0) add("$missed missed")
        if (talk > 0) add("talk ${formatTalk(talk)}")
    }.joinToString(" · ")
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                dayLabel(first.date, first.dateText),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(stats, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CallRow(call: RemoteCall, context: Context) {
    var menu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val missed = call.kind == Kind.MISSED || call.kind == Kind.REJECTED

    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { if (call.dialable) dial(context, call.number) else menu = true },
                    onLongClick = { menu = true },
                )
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TypeBadge(call.kind)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    call.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (missed) MISSED_RED else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val detail = listOfNotNull(
                    call.number.takeIf { call.name.isNotBlank() },
                    call.type.ifBlank { null },
                ).joinToString(" · ")
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(timeLabel(context, call), style = MaterialTheme.typography.bodySmall)
                if (call.durationSec > 0) {
                    Text(
                        formatTalk(call.durationSec),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { dial(context, call.number) }, enabled = call.dialable) {
                Icon(Icons.Default.Call, contentDescription = "Call ${call.title}", tint = if (call.dialable) MaterialTheme.colorScheme.primary else Color.Gray)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (call.dialable) {
                DropdownMenuItem(text = { Text("Call ${call.number}") }, onClick = { menu = false; dial(context, call.number) })
                DropdownMenuItem(text = { Text("Send SMS") }, onClick = { menu = false; sms(context, call.number) })
            }
            DropdownMenuItem(text = { Text("Copy number") }, onClick = {
                menu = false
                clipboard.setText(AnnotatedString(call.number))
                Toast.makeText(context, "Number copied", Toast.LENGTH_SHORT).show()
            })
        }
    }
    HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun TypeBadge(kind: Kind) {
    val (symbol, color) = when (kind) {
        Kind.INCOMING -> "↙" to INCOMING_GREEN
        Kind.OUTGOING -> "↗" to MaterialTheme.colorScheme.primary
        Kind.MISSED -> "↙" to MISSED_RED
        Kind.REJECTED -> "⊘" to MISSED_RED
        Kind.OTHER -> "•" to Color.Gray
    }
    Box(
        Modifier.size(40.dp).background(color.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

private fun dayLabel(date: LocalDate?, fallback: String): String {
    if (date == null) return fallback.ifBlank { "Unknown date" }
    val today = LocalDate.now()
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))
        else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault()))
    }
}

private fun timeLabel(context: Context, call: RemoteCall): String {
    val t = call.time ?: return call.timeText
    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return t.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

private fun formatTalk(sec: Long): String = when {
    sec >= 3600 -> "${sec / 3600}h ${(sec % 3600) / 60}m"
    sec >= 60 -> "${sec / 60}m ${sec % 60}s"
    else -> "${sec}s"
}

private fun subtitle(count: Int, lastFetch: Long): String {
    val calls = String.format(Locale.getDefault(), "%,d calls", count)
    if (lastFetch == 0L) return calls
    val ago = DateUtils.getRelativeTimeSpanString(lastFetch, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    return "$calls · updated $ago"
}

/** Opens the phone app with the number filled in; the user presses call. */
private fun dial(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No phone app found", Toast.LENGTH_SHORT).show()
    }
}

private fun sms(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No messaging app found", Toast.LENGTH_SHORT).show()
    }
}
