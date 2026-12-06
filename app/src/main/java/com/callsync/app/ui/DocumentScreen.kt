package com.callsync.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A bundled text file (see `bundleDocs` in app/build.gradle.kts). */
enum class Document(val title: String, val asset: String) {
    CHANGELOG("What's new", "CHANGELOG.md"),
    LICENSE("License", "LICENSE"),
    SETUP("Google Sheets setup", "google-sheets-setup.md"),
}

/** The Google Sheets script, bundled with the app so it can be copied or sent to a computer. */
const val SCRIPT_ASSET = "Code.gs"

/** Pieces of a Markdown file, enough for CHANGELOG.md. */
sealed interface Block {
    data class Version(val version: String) : Block
    data class Heading(val text: String) : Block
    data class Bullet(val text: String) : Block
    data class Numbered(val number: Int, val text: String) : Block
    data class Paragraph(val text: String) : Block
}

object Markdown {
    private val NUMBERED = Regex("""^(\d+)\.\s+(.*)$""")

    /** Splits Markdown into blocks; the document's own `# Title` line is dropped (the screen has a title bar). */
    fun parse(text: String): List<Block> {
        val blocks = mutableListOf<Block>()
        val paragraph = StringBuilder()
        fun flush() {
            if (paragraph.isNotBlank()) blocks += Block.Paragraph(paragraph.toString().trim())
            paragraph.clear()
        }
        for (raw in text.lines()) {
            val line = raw.trim()
            when {
                line.isEmpty() || line == "---" -> flush()
                line.startsWith("## ") -> { flush(); blocks += Block.Version(line.removePrefix("## ").trim('[', ']', ' ')) }
                line.startsWith("### ") -> { flush(); blocks += Block.Heading(line.removePrefix("### ").trim()) }
                line.startsWith("# ") -> flush()
                line.startsWith("- ") || line.startsWith("* ") -> { flush(); blocks += Block.Bullet(line.drop(2).trim()) }
                NUMBERED.matches(line) -> {
                    flush()
                    val m = NUMBERED.matchEntire(line)!!
                    blocks += Block.Numbered(m.groupValues[1].toInt(), m.groupValues[2].trim())
                }
                else -> paragraph.append(if (paragraph.isEmpty()) line else " $line")
            }
        }
        flush()
        return blocks
    }
}

fun readAsset(context: Context, name: String): String? =
    runCatching { context.assets.open(name).bufferedReader().use { it.readText() } }.getOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(document: Document, currentVersion: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val text = remember(document) { readAsset(context, document.asset) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(document.title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        when {
            text == null -> Text(
                "Couldn't open ${document.asset}.",
                modifier = Modifier.padding(padding).padding(24.dp),
            )
            document == Document.LICENSE -> {
                val paragraphs = remember(text) { licenseParagraphs(text) }
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                ) {
                    items(paragraphs) { p -> Text(p, style = MaterialTheme.typography.bodySmall) }
                }
            }
            document == Document.SETUP -> {
                val blocks = remember(text) { Markdown.parse(text) }
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    item { ScriptButtons() }
                    items(blocks) { block -> GuideBlockView(block) }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            else -> {
                val blocks = remember(text) { Markdown.parse(text).dropWhile { it !is Block.Version } }
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    items(blocks) { block -> BlockView(block, currentVersion, first = block === blocks.first()) }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun BlockView(block: Block, currentVersion: String, first: Boolean) {
    when (block) {
        is Block.Version -> {
            if (!first) {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
            }
            Row(
                Modifier.padding(top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Version ${block.version}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (block.version == currentVersion) SuggestionChip(onClick = {}, label = { Text("Installed") })
            }
        }
        is Block.Heading -> Text(
            block.text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        )
        is Block.Bullet -> Row(Modifier.padding(vertical = 4.dp)) {
            Text("•", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(10.dp))
            Text(inlineMarkdown(block.text), style = MaterialTheme.typography.bodyMedium)
        }
        is Block.Numbered -> NumberedItem(block)
        is Block.Paragraph -> Text(
            inlineMarkdown(block.text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

@Composable
private fun NumberedItem(block: Block.Numbered) {
    Row(Modifier.padding(vertical = 4.dp)) {
        Text("${block.number}.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
        Spacer(Modifier.width(4.dp))
        Text(inlineMarkdown(block.text), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The setup guide: "## " lines are section titles (not versions). */
@Composable
private fun GuideBlockView(block: Block) {
    when (block) {
        is Block.Version -> Text(
            block.version,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
        )
        is Block.Heading -> Text(block.text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
        is Block.Bullet -> Row(Modifier.padding(vertical = 4.dp)) {
            Text("•", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(10.dp))
            Text(inlineMarkdown(block.text), style = MaterialTheme.typography.bodyMedium)
        }
        is Block.Numbered -> NumberedItem(block)
        is Block.Paragraph -> Text(inlineMarkdown(block.text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
    }
}

/** Copy the Google Sheets script, or send it (e.g. by email to a computer), and open the full guide on GitHub. */
@Composable
fun ScriptButtons() {
    val context = LocalContext.current
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "The script is about ${scriptLines(context)} lines. Easiest: tap Share script and send it to yourself by email, then copy it on your computer.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { copyScript(context) }) { Text("Copy script") }
            OutlinedButton(onClick = { shareScript(context) }) { Text("Share script") }
        }
        TextButton(onClick = { Actions.openUrl(context, GUIDE_URL) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Text("Open this guide on GitHub")
        }
    }
}

const val GUIDE_URL = "https://github.com/pavan-98/call-sync/blob/main/docs/google-sheets-setup.md"

private fun scriptLines(context: Context): Int = readAsset(context, SCRIPT_ASSET)?.lines()?.size ?: 0

fun copyScript(context: Context) {
    val script = readAsset(context, SCRIPT_ASSET) ?: return
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Call Sync script", script))
    android.widget.Toast.makeText(context, "Script copied. Paste it into Apps Script.", android.widget.Toast.LENGTH_SHORT).show()
}

fun shareScript(context: Context) {
    val script = readAsset(context, SCRIPT_ASSET) ?: return
    val send = android.content.Intent(android.content.Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(android.content.Intent.EXTRA_SUBJECT, "Call Sync Google Sheets script")
        .putExtra(android.content.Intent.EXTRA_TEXT, script)
    runCatching { context.startActivity(android.content.Intent.createChooser(send, "Send the script")) }
}

/**
 * The license text as paragraphs: its lines are wrapped at about 72 characters for a wide screen,
 * so the lines of each paragraph are joined and the phone wraps them instead.
 */
internal fun licenseParagraphs(text: String): List<String> =
    text.replace("\r\n", "\n").split(Regex("\n\\s*\n"))
        .map { p -> p.lines().joinToString(" ") { it.trim() }.trim() }
        .filter { it.isNotEmpty() }
