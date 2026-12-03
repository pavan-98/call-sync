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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A bundled text file (see `bundleDocs` in app/build.gradle.kts). */
enum class Document(val title: String, val asset: String) {
    CHANGELOG("What's new", "CHANGELOG.md"),
    LICENSE("License", "LICENSE"),
}

/** Pieces of a Markdown file, enough for CHANGELOG.md. */
sealed interface Block {
    data class Version(val version: String) : Block
    data class Heading(val text: String) : Block
    data class Bullet(val text: String) : Block
    data class Paragraph(val text: String) : Block
}

object Markdown {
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
            document == Document.LICENSE -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(20.dp),
                    )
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
        is Block.Paragraph -> Text(
            inlineMarkdown(block.text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}
