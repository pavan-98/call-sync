package com.callsync.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import com.callsync.app.data.ThemeStyle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.callsync.app.data.Role
import com.callsync.app.sync.SyncScheduler

class MainActivity : ComponentActivity() {
    private val appVm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SyncScheduler.schedule(this, replace = false)
        if (savedInstanceState == null) {
            appVm.openContact = intent.getStringExtra(EXTRA_CONTACT)
            appVm.openMessages = intent.getBooleanExtra(EXTRA_MESSAGES, false)
        }
        setContent { App(appVm) }
    }

    /** A notification was tapped while the app was open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_CONTACT)?.let { appVm.openContact = it }
        if (intent.getBooleanExtra(EXTRA_MESSAGES, false)) appVm.openMessages = true
    }

    companion object {
        /** Contact key to open (from a missed-call notification). */
        const val EXTRA_CONTACT = "contact_key"
        /** Opened from a notification about new text messages. */
        const val EXTRA_MESSAGES = "messages"
    }
}

@Composable
private fun App(appVm: AppViewModel) {
    AppTheme(appVm.theme, appVm.themeStyle) {
        SideEffect { Motion.springy = appVm.themeStyle == ThemeStyle.EXPRESSIVE }
        val nav = rememberNavController()
        val receiverVm: ReceiverViewModel = viewModel()
        val banner: @Composable () -> Unit = { UpdateBanner(appVm) }
        val back: () -> Unit = { nav.popBackStack() }

        // Opened from a notification about one call: show that person's calls.
        LaunchedEffect(appVm.openContact) {
            val key = appVm.openContact ?: return@LaunchedEffect
            appVm.openContact = null
            if (appVm.role == Role.RECEIVER) nav.navigate("contact/" + Uri.encode(key)) { launchSingleTop = true }
        }
        LaunchedEffect(appVm.openMessages) {
            if (!appVm.openMessages) return@LaunchedEffect
            appVm.openMessages = false
            receiverVm.showMessages = true
        }
        val openGuide: () -> Unit = { nav.navigate("document/${Document.SETUP.name}") }

        NavHost(
            navController = nav,
            startDestination = "home",
            enterTransition = Motion.enter,
            exitTransition = Motion.exit,
            popEnterTransition = Motion.popEnter,
            popExitTransition = Motion.popExit,
        ) {
            composable("home") {
                AnimatedContent(appVm.role, transitionSpec = Motion.forward(), label = "role") { role ->
                    when (role) {
                        null -> if (!appVm.onboarded) {
                            WelcomeScreen(onStart = { appVm.finishOnboarding() }, onOpenGuide = openGuide)
                        } else {
                            RolePickerScreen(onChoose = { appVm.changeRole(it) })
                        }
                        Role.HOST -> HostScreen(onOpenSettings = { nav.navigate("settings") }, onOpenGuide = openGuide, banner = banner)
                        Role.RECEIVER -> ReceiverScreen(
                            vm = receiverVm,
                            banner = banner,
                            onOpenSettings = { nav.navigate("settings") },
                            onOpenContact = { key -> nav.navigate("contact/" + Uri.encode(key)) },
                            onEditQuickTexts = { nav.navigate("quickTexts") },
                        )
                    }
                }
            }
            composable("settings") {
                SettingsScreen(
                    appVm = appVm,
                    receiverVm = receiverVm,
                    onBack = back,
                    onRoleChanged = { nav.popBackStack("home", inclusive = false) },
                    onOpenPhone = { id -> nav.navigate("phone/" + Uri.encode(id)) },
                    onAddPhone = { nav.navigate("connect") },
                    onOpenQuickTexts = { nav.navigate("quickTexts") },
                    onOpenAbout = { nav.navigate("about") },
                    onOpenGuide = openGuide,
                )
            }
            // Connecting can finish after the user has gone back; then there is nothing to close.
            val connected: () -> Unit = {
                if (nav.currentBackStackEntry?.destination?.route?.startsWith("connect") == true) nav.popBackStack()
            }
            composable("connect") { ConnectScreen(vm = receiverVm, sourceId = null, onDone = connected, onBack = back, onOpenSettings = null) }
            composable("connect/{source}") { entry ->
                ConnectScreen(vm = receiverVm, sourceId = entry.arguments?.getString("source"), onDone = connected, onBack = back, onOpenSettings = null)
            }
            composable("phone/{source}") { entry ->
                val id = entry.arguments?.getString("source").orEmpty()
                PhoneScreen(receiverVm, id, onBack = back, onChangeLink = {
                    receiverVm.sourceOfPhone(id)?.let { nav.navigate("connect/${it.id}") }
                })
            }
            composable("quickTexts") { QuickTextsScreen(onBack = back) }
            composable("about") { AboutScreen(appVm, onBack = back, onOpenDocument = { nav.navigate("document/${it.name}") }) }
            composable("document/{name}") { entry ->
                val document = Document.entries.firstOrNull { it.name == entry.arguments?.getString("name") } ?: Document.CHANGELOG
                DocumentScreen(document, appVm.currentVersion, onBack = back)
            }
            composable("contact/{key}") { entry ->
                ContactScreen(
                    vm = receiverVm,
                    contactKey = entry.arguments?.getString("key").orEmpty(),
                    onBack = back,
                    onEditQuickTexts = { nav.navigate("quickTexts") },
                )
            }
        }

        if (appVm.showUpdateDialog) UpdateDialog(appVm)
    }
}
