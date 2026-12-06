package com.callsync.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * First start: what Call Sync does and the setup in a few steps, before choosing a role. Shown once;
 * the full guide stays in Settings → Google Sheets setup.
 */
@Composable
fun WelcomeScreen(onStart: () -> Unit, onOpenGuide: () -> Unit) {
    val context = LocalContext.current
    Scaffold { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text("Welcome to Call Sync", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Keep a record of a phone's calls and text messages, and see them on other phones, through a Google Sheet you own.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Step(1, "Choose what each phone does") {
                Text("Host: the phone whose calls (and, if you like, text messages) are recorded and uploaded.", style = MaterialTheme.typography.bodyMedium)
                Text("Receiver: shows a host's calls and messages as a call log, with notifications.", style = MaterialTheme.typography.bodyMedium)
            }

            Step(2, "Set up Google Sheets once (best on a computer)") {
                Text(
                    "Create a blank Google Sheet → Extensions → Apps Script → paste the Call Sync script → " +
                        "Deploy → New deployment → Web app (Execute as Me, access Anyone) → copy the URL ending in /exec " +
                        "into the host phone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { shareScript(context) }) { Text("Send script") }
                    OutlinedButton(onClick = onOpenGuide) { Text("Step-by-step guide") }
                }
            }

            Step(3, "Connect the receivers") {
                Text(
                    "In the sheet tap Share → General access: Anyone with the link (Viewer) → Copy link, and paste that link " +
                        "into each receiver phone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Step(4, "Several phones? One sheet is enough") {
                Text(
                    "Paste the same /exec URL into every host phone and give each a name. Receivers show each phone in its own " +
                        "colour (up to 3). Already have a sheet from an older version? Paste the new script into it: nothing is lost.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Text(
                "You can do the Google Sheets part later. The host also keeps an Excel, CSV or PDF file on the phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("Get started") }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Step(number: Int, title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(32.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("$number", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                content()
            }
        }
    }
}
