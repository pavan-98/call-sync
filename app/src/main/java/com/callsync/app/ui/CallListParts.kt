package com.callsync.app.ui

import android.content.Context
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import com.callsync.app.data.ThemeStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.callsync.app.data.Phone
import com.callsync.app.remote.RemoteCall
import com.callsync.app.remote.RemoteMessage
import com.callsync.app.remote.RemoteCall.Kind
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Call colours, lighter on dark backgrounds so they stay readable. */
val MISSED_RED: Color
    @Composable @ReadOnlyComposable get() = if (isDarkScheme()) Color(0xFFF28B82) else Color(0xFFD32F2F)
val INCOMING_GREEN: Color
    @Composable @ReadOnlyComposable get() = if (isDarkScheme()) Color(0xFF81C995) else Color(0xFF2E7D32)

@Composable @ReadOnlyComposable
private fun isDarkScheme() = MaterialTheme.colorScheme.background.luminance() < 0.5f
val SWIPE_CALL_GREEN = Color(0xFF2E7D32)

/** Colours that tell the followed phones apart (Source.colorIndex), lighter on dark backgrounds. */
private val SOURCE_COLORS_LIGHT = listOf(Color(0xFF1E6FD9), Color(0xFFE8710A), Color(0xFF8E3FC4), Color(0xFF00897B))
private val SOURCE_COLORS_DARK = listOf(Color(0xFF8AB4F8), Color(0xFFFCAD70), Color(0xFFD7AEFB), Color(0xFF6FD3C4))

@Composable @ReadOnlyComposable
fun sourceColor(index: Int): Color {
    val colors = if (isDarkScheme()) SOURCE_COLORS_DARK else SOURCE_COLORS_LIGHT
    return colors[index.mod(colors.size)]
}

/** Round call badges and avatars in Material 3; rounded squares in Material 3 Expressive. */
@Composable @ReadOnlyComposable
fun badgeShape(): Shape = if (LocalThemeStyle.current == ThemeStyle.EXPRESSIVE) RoundedCornerShape(32) else CircleShape

/** Fully round in Material 3 Expressive (chips, search field), the usual shape in Material 3. */
@Composable @ReadOnlyComposable
fun pillOr(standard: Shape): Shape = if (LocalThemeStyle.current == ThemeStyle.EXPRESSIVE) CircleShape else standard

/** A phone's colour dot. */
@Composable
fun SourceDot(source: Phone, size: Int = 8) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(sourceColor(source.colorIndex)))
}

/** A colour dot by colour number (e.g. in the colour choice). */
@Composable
fun ColorDot(colorIndex: Int, size: Int = 8) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(sourceColor(colorIndex)))
}

/** A phone's colour dot and name, shown on calls when the receiver follows more than one phone. */
@Composable
fun SourceTag(source: Phone) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SourceDot(source, size = 7)
        Spacer(Modifier.width(4.dp))
        Text(
            source.label,
            style = MaterialTheme.typography.labelSmall,
            color = sourceColor(source.colorIndex),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
val SWIPE_MESSAGE_BLUE = Color(0xFF1565C0)

/** Day heading with that day's totals. */
@Composable
fun DayHeader(calls: List<RemoteCall>) {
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

/**
 * One call. Tap: dial. Long-press: actions sheet. Tap the round icon: that person's history.
 * Swipe right: call. Swipe left: message (when [swipe] is on).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CallRow(
    call: RemoteCall,
    swipe: Boolean,
    onOpenContact: (() -> Unit)?,
    onShowActions: () -> Unit,
    onSwipeMessage: () -> Unit,
    showDate: Boolean = false,
    /** The phone the call came from; shown when the receiver follows more than one phone. */
    source: Phone? = null,
) {
    val context = LocalContext.current
    SwipeToAct(
        enabled = swipe && call.dialable,
        onSwipeRight = { Actions.dial(context, call.number) },
        onSwipeLeft = onSwipeMessage,
    ) {
        val missed = call.kind == Kind.MISSED || call.kind == Kind.REJECTED
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { if (call.dialable) Actions.dial(context, call.number) else onShowActions() },
                    onLongClick = onShowActions,
                )
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TypeBadge(call.kind, onClick = onOpenContact)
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
                    call.number.takeIf { call.name.isNotBlank() && (call.app.isEmpty() || call.dialable) },
                    call.type.ifBlank { null },
                    call.app.ifBlank { null },
                ).joinToString(" · ")
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (call.app.isEmpty()) 1 else 2, // number, type and app don't always fit in one
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                if (source != null) SourceTag(source)
                Text(
                    if (showDate) dayLabel(call.date, call.dateText) + ", " + timeLabel(context, call) else timeLabel(context, call),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (call.durationSec > 0) {
                    Text(
                        formatTalk(call.durationSec),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { Actions.dial(context, call.number) }, enabled = call.dialable) {
                Icon(
                    Icons.Default.Call,
                    contentDescription = "Call ${call.title}",
                    tint = if (call.dialable) MaterialTheme.colorScheme.primary else Color.Gray,
                )
            }
        }
    }
    HorizontalDivider(Modifier.padding(start = 76.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

/** Swipe right / left to trigger an action; the row always springs back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeToAct(
    enabled: Boolean,
    onSwipeRight: () -> Unit,
    onSwipeLeft: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Surface(color = MaterialTheme.colorScheme.surface) { content() }
        return
    }
    val haptic = LocalHapticFeedback.current
    val right by rememberUpdatedState(onSwipeRight)
    val left by rememberUpdatedState(onSwipeLeft)
    var lastAction by remember { mutableLongStateOf(0L) }
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            val now = SystemClock.uptimeMillis()
            if (value != SwipeToDismissBoxValue.Settled && now - lastAction > 800) {
                lastAction = now
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                if (value == SwipeToDismissBoxValue.StartToEnd) right() else left()
            }
            false // never dismiss: spring back
        },
        positionalThreshold = { width -> width * 0.3f },
    )
    SwipeToDismissBox(
        state = state,
        backgroundContent = { SwipeBackground(state.dismissDirection) },
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) { content() }
    }
}

@Composable
private fun SwipeBackground(direction: SwipeToDismissBoxValue) {
    val (color, align, label) = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> Triple(SWIPE_CALL_GREEN, Alignment.CenterStart, "Call")
        SwipeToDismissBoxValue.EndToStart -> Triple(SWIPE_MESSAGE_BLUE, Alignment.CenterEnd, "Message")
        SwipeToDismissBoxValue.Settled -> Triple(Color.Transparent, Alignment.Center, "")
    }
    Box(Modifier.fillMaxSize().background(color).padding(horizontal = 24.dp), contentAlignment = align) {
        if (label.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (direction == SwipeToDismissBoxValue.EndToStart) Text(label, color = Color.White, fontWeight = FontWeight.SemiBold)
                Icon(
                    if (direction == SwipeToDismissBoxValue.StartToEnd) Icons.Default.Call else AppIcons.Message,
                    contentDescription = null,
                    tint = Color.White,
                )
                if (direction == SwipeToDismissBoxValue.StartToEnd) Text(label, color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Round icon showing the call direction; tapping it opens the person's history. */
@Composable
fun TypeBadge(kind: Kind, onClick: (() -> Unit)? = null) {
    val (icon, color) = kindStyle(kind)
    Box(
        Modifier
            .size(BADGE_SIZE)
            .clip(badgeShape())
            .background(color.copy(alpha = 0.14f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = kind.name.lowercase(), tint = color, modifier = Modifier.size(26.dp))
    }
}

private val BADGE_SIZE = 48.dp

/** Large round avatar with the contact's initial. */
@Composable
fun Avatar(title: String, size: Int = 64) {
    val initial = title.firstOrNull { it.isLetter() }?.uppercase() ?: "#"
    Box(
        Modifier.size(size.dp).background(MaterialTheme.colorScheme.primaryContainer, badgeShape()),
        contentAlignment = Alignment.Center,
    ) {
        Text(initial, color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = (size / 2.4).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun kindStyle(kind: Kind): Pair<ImageVector, Color> = when (kind) {
    Kind.INCOMING -> AppIcons.CallIncoming to INCOMING_GREEN
    Kind.OUTGOING -> AppIcons.CallOutgoing to MaterialTheme.colorScheme.primary
    Kind.MISSED -> AppIcons.CallMissed to MISSED_RED
    Kind.REJECTED -> AppIcons.Blocked to MISSED_RED
    Kind.OTHER -> Icons.Default.Call to Color.Gray
}

fun dayLabel(date: LocalDate?, fallback: String): String {
    if (date == null) return fallback.ifBlank { "Unknown date" }
    val today = LocalDate.now()
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))
        else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault()))
    }
}

fun timeLabel(context: Context, call: RemoteCall): String = timeLabel(context, call.time, call.timeText)

fun timeLabel(context: Context, message: RemoteMessage): String = timeLabel(context, message.time, message.timeText)

private fun timeLabel(context: Context, time: java.time.LocalTime?, fallback: String): String {
    val t = time ?: return fallback
    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return t.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

/** Day heading for messages, with that day's counts. */
@Composable
fun MessageDayHeader(messages: List<RemoteMessage>) {
    val first = messages.first()
    val received = messages.count { !it.sent }
    val stats = buildList {
        add("${messages.size} message${if (messages.size == 1) "" else "s"}")
        if (received in 1 until messages.size) add("$received received")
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

/**
 * One text message: who, the text (a few lines), when and on which phone. Tap: the conversation and
 * calls with that person ([onOpenContact]); long-press: call, reply and other actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageRow(
    message: RemoteMessage,
    onOpenContact: (() -> Unit)?,
    onShowActions: () -> Unit,
    showDate: Boolean = false,
    source: Phone? = null,
    maxLines: Int = 3,
) {
    val context = LocalContext.current
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = { onOpenContact?.invoke() ?: onShowActions() }, onLongClick = onShowActions)
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            MessageBadge(sent = message.sent)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        message.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (message.sent) {
                        Text(
                            "  · Sent",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    message.text.ifBlank { "(empty message)" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                if (source != null) SourceTag(source)
                Text(
                    if (showDate) dayLabel(message.date, message.dateText) + ", " + timeLabel(context, message) else timeLabel(context, message),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    HorizontalDivider(Modifier.padding(start = 76.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

/** Icon for a message: received or sent. */
@Composable
fun MessageBadge(sent: Boolean) {
    val color = if (sent) MaterialTheme.colorScheme.primary else INCOMING_GREEN
    Box(
        Modifier.size(BADGE_SIZE).clip(badgeShape()).background(color.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.Message, contentDescription = if (sent) "sent message" else "received message", tint = color, modifier = Modifier.size(24.dp))
    }
}

fun formatTalk(sec: Long): String = when {
    sec >= 3600 -> "${sec / 3600}h ${(sec % 3600) / 60}m"
    sec >= 60 -> "${sec / 60}m ${sec % 60}s"
    else -> "${sec}s"
}

fun updatedLabel(count: Int, lastFetch: Long, messages: Int = 0): String {
    val calls = String.format(Locale.getDefault(), "%,d calls", count) +
        if (messages > 0) String.format(Locale.getDefault(), ", %,d messages", messages) else ""
    if (lastFetch == 0L) return calls
    val ago = DateUtils.getRelativeTimeSpanString(lastFetch, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    return "$calls · updated $ago"
}

