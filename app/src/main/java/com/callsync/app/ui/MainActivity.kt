package com.callsync.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.sync.SyncScheduler

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SyncScheduler.schedule(this, replace = false)
        setContent { AppTheme { App() } }
    }
}

@Composable
private fun App() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var role by remember { mutableStateOf(settings.role) }

    fun choose(newRole: Role?) {
        settings.role = newRole
        role = newRole
        // Starts the daily upload on a host phone, stops it otherwise.
        SyncScheduler.schedule(context, replace = true)
    }

    when (role) {
        null -> RolePickerScreen(onChoose = { choose(it) })
        Role.HOST -> HostScreen(onSwitchRole = { choose(null) })
        Role.RECEIVER -> ReceiverScreen(onSwitchRole = { choose(null) })
    }
}

/** Overflow menu with "Change phone role", confirmed by a dialog. */
@Composable
fun RoleMenu(switchTo: String, onSwitchRole: () -> Unit, extraItems: @Composable (close: () -> Unit) -> Unit = {}) {
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            extraItems { open = false }
            DropdownMenuItem(text = { Text("Change phone role") }, onClick = { open = false; confirm = true })
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Change phone role?") },
            text = {
                Text(
                    if (switchTo == "receiver") "This phone will stop uploading its calls every day. You can choose Host again at any time."
                    else "You'll go back to the role choice. Your sheet link is kept."
                )
            },
            confirmButton = { TextButton(onClick = { confirm = false; onSwitchRole() }) { Text("Change") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
