package com.callsync.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.callsync.app.data.Settings

/** Add, edit and delete the ready-made messages offered in the message options. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickTextsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var texts by remember { mutableStateOf(settings.quickTexts) }
    // Index being edited; -1 = adding a new one; null = no dialog.
    var editing by remember { mutableStateOf<Int?>(null) }

    fun save(list: List<String>) {
        settings.quickTexts = list
        texts = settings.quickTexts
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Quick texts") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { TextButton(onClick = { settings.resetQuickTexts(); texts = settings.quickTexts }) { Text("Reset") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { editing = -1 }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Add") })
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(
                    "These messages appear when you swipe a call left or long-press it. Tap one to open it in SMS or WhatsApp, ready to send.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            if (texts.isEmpty()) {
                item { Text("No quick texts. Tap Add to create one.", Modifier.padding(16.dp)) }
            }
            itemsIndexed(texts) { i, text ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) {
                    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(text, Modifier.weight(1f).padding(vertical = 12.dp))
                        IconButton(onClick = { editing = i }) { Icon(Icons.Default.Edit, "Edit") }
                        IconButton(onClick = { save(texts.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Default.Delete, "Delete") }
                    }
                }
            }
            item { Column(Modifier.padding(40.dp)) {} }
        }
    }

    editing?.let { index ->
        TextDialog(
            title = if (index < 0) "New quick text" else "Edit quick text",
            label = "Message",
            initial = if (index < 0) "" else texts[index],
            singleLine = false,
            onDismiss = { editing = null },
            onSave = { value ->
                if (value.isNotBlank()) {
                    save(if (index < 0) texts + value.trim() else texts.mapIndexed { j, t -> if (j == index) value.trim() else t })
                }
                editing = null
            },
        )
    }
}
