package com.callsync.app.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.callsync.app.BuildConfig
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.data.ThemeMode
import com.callsync.app.data.ThemeStyle
import com.callsync.app.sync.SyncScheduler
import com.callsync.app.update.ReleaseInfo
import com.callsync.app.update.UpdateChecker
import com.callsync.app.update.Versions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** App-wide state: role, theme and app updates. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)

    val currentVersion: String = BuildConfig.VERSION_NAME
    val isReleaseBuild: Boolean = Versions.isRelease(currentVersion) && !BuildConfig.DEBUG

    var role by mutableStateOf(settings.role); private set
    var theme by mutableStateOf(settings.theme); private set
    var themeStyle by mutableStateOf(settings.themeStyle); private set
    /** Whether the first-start welcome has been seen. Phones set up before it existed have a role already. */
    var onboarded by mutableStateOf(settings.onboarded || settings.role != null); private set

    /** A newer release than this app, if one was found. */
    var update by mutableStateOf<ReleaseInfo?>(null); private set
    var showUpdateDialog by mutableStateOf(false)

    /** Contact to open once the screens are ready (set when a notification is tapped). */
    var openContact by mutableStateOf<String?>(null)
    /** A message notification was tapped: show the messages. */
    var openMessages by mutableStateOf(false)
    var checking by mutableStateOf(false); private set
    /** Result of the last check, shown in Settings. */
    var checkMessage by mutableStateOf<String?>(null); private set
    /** 0..1 while an update downloads, null otherwise. */
    var downloadProgress by mutableStateOf<Float?>(null); private set
    var updateError by mutableStateOf<String?>(null)

    init {
        if (!settings.hasCountryCode) settings.countryCode = defaultCountryCode(app)
        if (settings.autoUpdateCheck && isReleaseBuild) check(manual = false)
    }

    /** Country calling code from the SIM (no permission needed), e.g. "+91". */
    private fun defaultCountryCode(context: Context): String {
        val tm = context.getSystemService(android.telephony.TelephonyManager::class.java)
        val iso = tm?.simCountryIso?.ifBlank { null } ?: tm?.networkCountryIso?.ifBlank { null }
            ?: java.util.Locale.getDefault().country
        return com.callsync.app.contact.PhoneNumbers.callingCode(iso)
    }

    fun changeRole(newRole: Role?) {
        settings.role = newRole
        role = newRole
        // Starts the daily upload on a host phone, stops it otherwise.
        SyncScheduler.schedule(getApplication(), replace = true)
    }

    fun finishOnboarding() {
        settings.onboarded = true
        onboarded = true
    }

    fun changeTheme(mode: ThemeMode) {
        settings.theme = mode
        theme = mode
    }

    fun changeThemeStyle(style: ThemeStyle) {
        settings.themeStyle = style
        themeStyle = style
    }

    fun check(manual: Boolean) {
        if (checking) return
        checking = true
        if (manual) checkMessage = null
        viewModelScope.launch {
            try {
                val latest = withContext(Dispatchers.IO) { UpdateChecker.latest() }
                settings.lastUpdateCheck = System.currentTimeMillis()
                when {
                    Versions.isNewer(latest.version, currentVersion) && isReleaseBuild -> {
                        update = latest
                        checkMessage = "Version ${latest.version} is available."
                        if (manual) showUpdateDialog = true
                    }
                    !isReleaseBuild -> {
                        update = null
                        checkMessage = "Latest release is ${latest.version}. This is a development build, so it isn't updated automatically."
                    }
                    else -> {
                        update = null
                        checkMessage = "You're up to date (version $currentVersion)."
                    }
                }
            } catch (e: Exception) {
                if (manual) checkMessage = "Couldn't check for updates: ${e.message ?: "no connection"}"
            } finally {
                checking = false
            }
        }
    }

    /** Downloads the update and opens Android's installer. */
    fun installUpdate(context: Context) {
        val info = update ?: return
        val url = info.apkUrl
        if (url == null) {
            Actions.openUrl(context, info.pageUrl)
            return
        }
        if (downloadProgress != null) return
        updateError = null
        downloadProgress = 0f
        viewModelScope.launch {
            try {
                val file = File(context.cacheDir, "updates/CallSync-${info.version}.apk")
                withContext(Dispatchers.IO) {
                    // A finished download is kept, so backing out of the installer and tapping Update
                    // again doesn't fetch the APK a second time. Older versions' files are removed, and
                    // so is a kept file that no longer matches the release (an APK uploaded again).
                    file.parentFile?.listFiles()?.filter { it != file }?.forEach { it.delete() }
                    if (file.exists() && info.apkSize > 0 && file.length() != info.apkSize) file.delete()
                    if (!file.exists()) {
                        UpdateChecker.download(url, file) { p -> viewModelScope.launch { downloadProgress = p } }
                    }
                }
                // Make sure it really is Call Sync before handing it to the installer.
                val pkg = context.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName
                if (pkg != context.packageName) {
                    file.delete()
                    throw IllegalStateException("The downloaded file isn't a Call Sync update.")
                }
                // Hand the APK straight to Android's installer, even if Call Sync isn't yet allowed to
                // install apps: the installer then shows its own pop-up with a Settings switch, and once
                // it's turned on it goes on to the install prompt by itself. No trip through Settings
                // and no second tap on Update.
                Actions.installApk(context, file)
            } catch (e: Exception) {
                updateError = "Update failed: ${e.message ?: "unknown error"}"
            } finally {
                downloadProgress = null
            }
        }
    }
}
