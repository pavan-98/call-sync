package com.callsync.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.util.Locale

/** Small card shown at the top of the main screens when a newer version is on GitHub. */
@Composable
fun UpdateBanner(appVm: AppViewModel) {
    val update = appVm.update ?: return
    Card(
        onClick = { appVm.showUpdateDialog = true },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Update available: version ${update.version}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text("Tap to see what's new and update", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
    }
}

/** Release notes plus an Update button that downloads and installs the new APK. */
@Composable
fun UpdateDialog(appVm: AppViewModel) {
    val update = appVm.update ?: return
    val context = LocalContext.current
    val progress = appVm.downloadProgress
    AlertDialog(
        onDismissRequest = { if (progress == null) appVm.showUpdateDialog = false },
        title = { Text("Update to version ${update.version}") },
        text = {
            Column {
                Text(
                    "You have version ${appVm.currentVersion}." +
                        if (update.apkSize > 0) String.format(Locale.US, " Download size: %.1f MB.", update.apkSize / 1_048_576.0) else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(renderNotes(update.notes.ifBlank { "No release notes." }), style = MaterialTheme.typography.bodyMedium)
                }
                if (progress != null) {
                    Spacer(Modifier.height(12.dp))
                    Text("Downloading… ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
                appVm.updateError?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { appVm.installUpdate(context) }, enabled = progress == null) { Text("Update") }
        },
        dismissButton = {
            TextButton(onClick = { appVm.showUpdateDialog = false }, enabled = progress == null) { Text("Later") }
        },
    )
}

/** Very small Markdown subset for release notes: headings, bullets and **bold**; stops at "---". */
fun renderNotes(markdown: String): AnnotatedString = buildAnnotatedString {
    val lines = markdown.lines().takeWhile { it.trim() != "---" }
    lines.forEachIndexed { i, raw ->
        val line = raw.trimEnd()
        when {
            line.startsWith("#") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(line.trimStart('#', ' ')) }
            line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ") ->
                appendInline("• " + line.trimStart().drop(2))
            else -> appendInline(line)
        }
        if (i < lines.lastIndex) append('\n')
    }
}

/** One line of Markdown with **bold**, `code` and [links](…) turned into plain styled text. */
fun inlineMarkdown(text: String): AnnotatedString = buildAnnotatedString { appendInline(text) }

private fun AnnotatedString.Builder.appendInline(text: String) {
    // Handles **bold** and *italic*, and strips `code` / link brackets.
    val parts = text.replace("`", "").replace(Regex("""\[([^\]]+)]\([^)]+\)"""), "$1").split("**")
    parts.forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendItalic(part) } else appendItalic(part)
    }
}

/** *Text between single asterisks* in italics. A lone asterisk, as in "5 * 3", is kept as it is. */
private fun AnnotatedString.Builder.appendItalic(text: String) {
    var last = 0
    for (m in ITALIC.findAll(text)) {
        append(text.substring(last, m.range.first))
        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(m.groupValues[1]) }
        last = m.range.last + 1
    }
    append(text.substring(last))
}

private val ITALIC = Regex("""\*([^*\s](?:[^*]*[^*\s])?)\*""")
