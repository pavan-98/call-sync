package com.callsync.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.LocalTextStyle
import com.callsync.app.data.ThemeStyle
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.callsync.app.data.Settings
import com.callsync.app.data.SwipeLeftAction
import com.callsync.app.remote.RemoteCall
import com.callsync.app.remote.RemoteCall.Kind
import java.util.Locale
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.lifecycle.repeatOnLifecycle
import com.callsync.app.data.AlertMode
import com.callsync.app.notify.Alerts
import java.time.LocalDate

private enum class MessageFilter(val label: String, val matches: (Boolean) -> Boolean) {
    ALL("All", { true }),
    RECEIVED("Received", { sent -> !sent }),
    SENT("Sent", { sent -> sent }),
}

private enum class Filter(val label: String, val matches: (Kind) -> Boolean) {
    ALL("All", { true }),
    MISSED("Missed", { it == Kind.MISSED || it == Kind.REJECTED }),
    INCOMING("Incoming", { it == Kind.INCOMING }),
    OUTGOING("Outgoing", { it == Kind.OUTGOING }),
}

@Composable
fun ReceiverScreen(
    vm: ReceiverViewModel,
    banner: @Composable () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenContact: (String) -> Unit,
    onEditQuickTexts: () -> Unit,
) {
    // Pull new calls whenever the app is opened or brought back to the screen, and every minute while it's open.
    LifecycleResumeEffect(Unit) {
        vm.syncIfStale()
        onPauseOrDispose { }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                vm.syncIfStale()
            }
        }
    }
    if (!vm.connected) {
        ConnectScreen(vm = vm, sourceId = null, onDone = {}, onBack = null, onOpenSettings = onOpenSettings, banner = banner)
    } else {
        CallLogScreen(vm, banner, onOpenSettings, onOpenContact, onEditQuickTexts)
    }
}

/**
 * Paste a phone's Google Sheets share link: on first start, from Settings → Add phone, or (with
 * [sourceId]) to change the sheet of a phone already followed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectScreen(
    vm: ReceiverViewModel,
    sourceId: String?,
    onDone: () -> Unit,
    onBack: (() -> Unit)?,
    onOpenSettings: (() -> Unit)?,
    banner: @Composable () -> Unit = {},
) {
    val editing = remember(sourceId) { vm.source(sourceId) }
    val firstPhone = remember { !vm.connected }
    var text by rememberSaveable { mutableStateOf(editing?.link.orEmpty()) }
    val defaultName = remember { com.callsync.app.data.Source.defaultLabel(vm.sources) }
    var name by rememberSaveable { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    // Errors from another screen (e.g. a failed sync) don't belong here, and this screen's don't belong elsewhere.
    DisposableEffect(Unit) {
        vm.error = null
        onDispose { vm.error = null }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            onBack == null -> "Call Sync"
                            editing != null -> editing.label
                            else -> "Add a phone"
                        },
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (onOpenSettings != null) IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "Settings") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            banner()
            Section(
                when {
                    editing != null -> "Change the Google Sheet"
                    firstPhone -> "Connect a Google Sheet"
                    else -> "Connect another phone's sheet"
                },
            ) {
                if (!firstPhone && editing == null) {
                    Text(
                        "Each host phone uploads to its own Google Sheet, or several phones share one sheet. You can follow up to " +
                            "${com.callsync.app.data.Source.MAX} phones and see their calls together.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(if (firstPhone) "On the host's Google Sheet:" else "On that host phone's Google Sheet:", style = MaterialTheme.typography.bodyMedium)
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
                if (editing == null) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name this phone (optional)") },
                        placeholder = { Text(defaultName) },
                        supportingText = { Text("Shown on its calls, e.g. Shop or Home. A sheet shared by several phones uses their own names.") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            if (editing != null) vm.changeLink(editing.id, text, onSuccess = onDone)
                            else vm.addSource(text, name, onSuccess = onDone)
                        },
                        enabled = text.isNotBlank() && !vm.loading,
                    ) {
                        if (vm.loading) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Connect")
                    }
                    OutlinedButton(onClick = { clipboard.getText()?.text?.let { text = it; vm.error = null } }) { Text("Paste") }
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
private fun CallLogScreen(
    vm: ReceiverViewModel,
    banner: @Composable () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenContact: (String) -> Unit,
    onEditQuickTexts: () -> Unit,
) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val swipe = remember { settings.swipeActions }
    val swipeLeft = remember { settings.swipeLeftAction }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    /** Only calls made with WhatsApp; the button shows once the sheet has any. */
    var appOnly by rememberSaveable { mutableStateOf(false) }
    var dateFilter by rememberSaveable(saver = DATE_FILTER_SAVER) { mutableStateOf(DateFilter()) }
    var sheetCall by remember { mutableStateOf<RemoteCall?>(null) }
    var messageFilter by rememberSaveable { mutableStateOf(MessageFilter.ALL) }
    val showMessages = vm.showMessages && vm.hasMessages

    // Opening the call log counts as seeing the calls the notification announced (and the messages list, the messages).
    LifecycleResumeEffect(showMessages) {
        Alerts.clear(context)
        if (showMessages) Alerts.clearMessages(context)
        onPauseOrDispose { }
    }
    // Ask once for permission to show missed-call notifications (Android 13+).
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && settings.alertMode != AlertMode.OFF &&
            !settings.askedNotificationPermission && !Alerts.canNotify(context)
        ) {
            settings.askedNotificationPermission = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // With more than one phone: the phone shown (null = all), its calls, and each call's phone tag.
    val multiPhone = vm.phones.size > 1
    val scoped = remember(vm.calls, vm.selectedSource) {
        vm.selectedSource?.let { id -> vm.calls.filter { it.phoneId == id } } ?: vm.calls
    }
    val sourcesById = remember(vm.phones) { vm.phones.associateBy { it.id } }
    val scopedMessages = remember(vm.messages, vm.selectedSource) {
        vm.selectedSource?.let { id -> vm.messages.filter { it.phoneId == id } } ?: vm.messages
    }
    val shownMessages = remember(scopedMessages, query, messageFilter, dateFilter) {
        val today = LocalDate.now()
        val q = query.trim().lowercase(Locale.getDefault())
        val digits = q.filter { it.isDigit() }
        scopedMessages.filter { m ->
            messageFilter.matches(m.sent) && dateFilter.matches(m.date, today) && (
                q.isEmpty() ||
                    m.name.lowercase(Locale.getDefault()).contains(q) ||
                    m.number.lowercase(Locale.getDefault()).contains(q) ||
                    m.text.lowercase(Locale.getDefault()).contains(q) ||
                    (digits.length >= 3 && m.number.filter { it.isDigit() }.contains(digits))
                )
        }
    }
    val messageDays = remember(shownMessages) { shownMessages.groupBy { it.date?.toString() ?: it.dateText } }
    val hasAppCalls = remember(scoped) { scoped.any { it.app.isNotEmpty() } }
    val onlyApps = appOnly && hasAppCalls
    val shown = remember(scoped, query, filter, dateFilter, onlyApps) {
        val today = LocalDate.now()
        val q = query.trim().lowercase(Locale.getDefault())
        val digits = q.filter { it.isDigit() }
        scoped.filter { c ->
            filter.matches(c.kind) && (!onlyApps || c.app.isNotEmpty()) && dateFilter.matches(c.date, today) && (
                q.isEmpty() ||
                    c.name.lowercase(Locale.getDefault()).contains(q) ||
                    c.number.lowercase(Locale.getDefault()).contains(q) ||
                    (digits.length >= 3 && c.number.filter { it.isDigit() }.contains(digits))
                )
        }
    }
    val days = remember(shown) { shown.groupBy { it.date?.toString() ?: it.dateText } }

    fun swipeMessage(call: RemoteCall) = when (swipeLeft) {
        SwipeLeftAction.OPTIONS -> sheetCall = call
        SwipeLeftAction.SMS -> Actions.sms(context, call.number)
        SwipeLeftAction.WHATSAPP -> Actions.whatsapp(context, call.number)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            if (showMessages) "Messages" else "Call Log",
                            fontWeight = FontWeight.Bold,
                            style = if (LocalThemeStyle.current == ThemeStyle.EXPRESSIVE) MaterialTheme.typography.headlineSmall
                            else LocalTextStyle.current,
                        )
                        Text(
                            listOfNotNull(
                                vm.phone(vm.selectedSource)?.label,
                                if (showMessages) updatedLabel(scoped.size, vm.lastFetch, scopedMessages.size).substringAfter(", ")
                                else updatedLabel(scoped.size, vm.lastFetch),
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    FilledTonalButton(onClick = { vm.sync() }, enabled = !vm.loading, contentPadding = PaddingValues(horizontal = 14.dp)) {
                        SpinningRefresh(spinning = vm.loading)
                        Spacer(Modifier.width(6.dp))
                        Text(if (vm.loading) "Syncing" else "Sync")
                    }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.padding(horizontal = 16.dp)) { banner() }
            vm.error?.let { message ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(message, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { vm.error = null }) { Text("OK") }
                    }
                }
            }
            if (vm.hasMessages) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    listOf(false to "Calls", true to "Messages").forEachIndexed { i, (messages, label) ->
                        SegmentedButton(
                            selected = showMessages == messages,
                            onClick = { vm.showMessages = messages },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                            icon = {},
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (messages) AppIcons.Message else Icons.Default.Call,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(label)
                            }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(if (showMessages) "Search name, number or text" else "Search name or number") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, contentDescription = "Clear") }
                    }
                },
                singleLine = true,
                shape = pillOr(OutlinedTextFieldDefaults.shape),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            if (multiPhone) PhoneChips(vm)
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DateChip(dateFilter, onChange = { dateFilter = it })
                if (showMessages) {
                    MessageFilter.entries.forEach { f ->
                        FilterChip(selected = messageFilter == f, onClick = { messageFilter = f }, label = { Text(f.label) }, shape = pillOr(FilterChipDefaults.shape))
                    }
                } else {
                    Filter.entries.forEach { f ->
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }, shape = pillOr(FilterChipDefaults.shape))
                    }
                    if (hasAppCalls) {
                        FilterChip(selected = onlyApps, onClick = { appOnly = !onlyApps }, label = { Text("WhatsApp") }, shape = pillOr(FilterChipDefaults.shape))
                    }
                }
            }

            if (showMessages) {
                val messageIds = remember(vm.messages) {
                    java.util.IdentityHashMap<com.callsync.app.remote.RemoteMessage, Int>().apply { vm.messages.forEachIndexed { i, m -> put(m, i) } }
                }
                PullToRefreshBox(isRefreshing = vm.loading, onRefresh = { vm.sync() }, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (shownMessages.isEmpty()) {
                            item {
                                Text(
                                    when {
                                        scopedMessages.isEmpty() -> "No messages in the sheet yet. Turn on Sync text messages on the host phone."
                                        dateFilter.active -> "No messages match on these dates."
                                        else -> "No messages match."
                                    },
                                    Modifier.padding(24.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        messageDays.forEach { (day, list) ->
                            stickyHeader(key = "mh_$day") { MessageDayHeader(list) }
                            items(list, key = { m -> "m_" + (messageIds[m] ?: m.hashCode()) }) { m ->
                                Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                                    MessageRow(
                                        message = m,
                                        onOpenContact = { onOpenContact(m.contactKey) },
                                        onShowActions = { sheetCall = m.asCall() },
                                        source = if (multiPhone) sourcesById[m.phoneId] else null,
                                    )
                                }
                            }
                        }
                    }
                }
                return@Column
            }

            val ids = remember(vm.calls) {
                java.util.IdentityHashMap<RemoteCall, Int>().apply { vm.calls.forEachIndexed { i, c -> put(c, i) } }
            }
            PullToRefreshBox(isRefreshing = vm.loading, onRefresh = { vm.sync() }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize()) {
                    if (shown.isEmpty()) {
                        item {
                            Text(
                                when {
                                    scoped.isEmpty() -> "No calls in the sheet yet. Tap Sync after the host phone has uploaded."
                                    dateFilter.active -> "No calls match on these dates."
                                    else -> "No calls match."
                                },
                                Modifier.padding(24.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    days.forEach { (day, calls) ->
                        stickyHeader(key = "h_$day") { DayHeader(calls) }
                        // Keys follow the call (not its position), so rows glide into place when you search or filter.
                        items(calls, key = { call -> "c_" + (ids[call] ?: call.hashCode()) }) { call ->
                            Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                                CallRow(
                                    call = call,
                                    swipe = swipe,
                                    onOpenContact = { onOpenContact(call.contactKey) },
                                    onShowActions = { sheetCall = call },
                                    onSwipeMessage = { swipeMessage(call) },
                                    source = if (multiPhone) sourcesById[call.phoneId] else null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    sheetCall?.let { call ->
        ActionsSheet(
            call = call,
            callCount = remember(call, vm.calls, vm.messages) { vm.callsWith(call.contactKey).size + vm.messagesWith(call.contactKey).size },
            onDismiss = { sheetCall = null },
            onOpenHistory = { onOpenContact(call.contactKey) },
            onEditQuickTexts = onEditQuickTexts,
        )
    }
}

/** Which phone the call log shows: all of them, or one. */
@Composable
private fun PhoneChips(vm: ReceiverViewModel) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = vm.selectedSource == null,
            onClick = { vm.selectSource(null) },
            label = { Text("All phones") },
            shape = pillOr(FilterChipDefaults.shape),
        )
        vm.phones.forEach { source ->
            FilterChip(
                selected = vm.selectedSource == source.id,
                onClick = { vm.selectSource(source.id) },
                label = { Text(source.label) },
                leadingIcon = { SourceDot(source, size = 10) },
                shape = pillOr(FilterChipDefaults.shape),
            )
        }
    }
}

/** The Sync button's icon: turns while a sync runs and eases to a stop when it ends. */
@Composable
private fun SpinningRefresh(spinning: Boolean) {
    val rotation = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(spinning) {
        if (spinning) {
            while (true) {
                rotation.animateTo(rotation.value + 360f, androidx.compose.animation.core.tween(800, easing = androidx.compose.animation.core.LinearEasing))
            }
        } else {
            // Finish the current turn smoothly instead of stopping mid-way.
            val target = kotlin.math.ceil(rotation.value / 360f) * 360f
            rotation.animateTo(target, androidx.compose.animation.core.tween(400))
            rotation.snapTo(0f)
        }
    }
    Icon(
        Icons.Default.Refresh,
        contentDescription = null,
        modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = rotation.value },
    )
}

private val DATE_FILTER_SAVER = androidx.compose.runtime.saveable.Saver<androidx.compose.runtime.MutableState<DateFilter>, List<String>>(
    save = { it.value.save() },
    restore = { mutableStateOf(DateFilter.restore(it)) },
)

/** "Date" chip: a menu of common ranges, or pick days in a calendar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateChip(value: DateFilter, onChange: (DateFilter) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = value.active,
            onClick = { menu = true },
            label = { Text(value.label()) },
            leadingIcon = { Icon(AppIcons.Calendar, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (value.active) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Clear date",
                        modifier = Modifier.size(18.dp).clickable { onChange(DateFilter()) },
                    )
                } else {
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            },
            shape = pillOr(FilterChipDefaults.shape),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DatePreset.entries.forEach { preset ->
                DropdownMenuItem(
                    text = { Text(preset.label) },
                    trailingIcon = if (value.preset == preset) ({ Icon(Icons.Default.Check, contentDescription = "Selected") }) else null,
                    onClick = {
                        menu = false
                        if (preset == DatePreset.CUSTOM) picker = true else onChange(DateFilter(preset))
                    },
                )
            }
        }
    }
    if (picker) {
        val zone = java.time.ZoneOffset.UTC
        val todayMillis = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
        val range = value.range()
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = range?.start?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            initialSelectedEndDateMillis = range?.endInclusive?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayMillis
            },
        )
        fun day(millis: Long?) = millis?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        DatePickerDialog(
            onDismissRequest = { picker = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        picker = false
                        onChange(DateFilter(DatePreset.CUSTOM, day(state.selectedStartDateMillis), day(state.selectedEndDateMillis)))
                    },
                ) { Text("Show") }
            },
            dismissButton = { TextButton(onClick = { picker = false }) { Text("Cancel") } },
        ) {
            DateRangePicker(
                state = state,
                title = { Text("Pick a day or a range", Modifier.padding(start = 24.dp, top = 16.dp)) },
                showModeToggle = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
