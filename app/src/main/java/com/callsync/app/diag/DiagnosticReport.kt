package com.callsync.app.diag

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import androidx.work.WorkInfo
import com.callsync.app.BuildConfig
import com.callsync.app.appcalls.AppCallNumbers
import com.callsync.app.appcalls.WhatsAppCallListener
import com.callsync.app.data.AlertMode
import com.callsync.app.data.CallDatabase
import com.callsync.app.data.CallLogReader
import com.callsync.app.data.Role
import com.callsync.app.data.Settings
import com.callsync.app.data.SmsReader
import com.callsync.app.data.Source
import com.callsync.app.notify.Alerts
import com.callsync.app.remote.CsvParser
import com.callsync.app.remote.MessageTable
import com.callsync.app.remote.ReceiverRepository
import com.callsync.app.remote.RemoteCall
import com.callsync.app.remote.RemoteMessage
import com.callsync.app.remote.SheetDownloader
import com.callsync.app.remote.SheetRef
import com.callsync.app.sync.SheetsUploader
import com.callsync.app.sync.SyncManager
import com.callsync.app.sync.SyncScheduler
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The text of the diagnostic log a user saves and sends: what looks wrong ([findings]), the state of
 * the phone, of Android's background work and of the sheet right now, and then the log itself.
 * Making it goes online (host: asks the script; receiver: updates and reads the sheets), so call it off
 * the main thread.
 */
class DiagnosticReport private constructor(val text: String, val findings: List<String>) {

    private class Builder(private val context: Context) {
        private val settings = Settings(context)
        private val out = StringBuilder()
        private val findings = mutableListOf<String>()

        fun build(): DiagnosticReport {
            // Each part on its own: one that fails must not cost the rest of the log.
            part("App and phone") { device() }
            when (settings.role) {
                Role.HOST -> part("Host") { host() }
                Role.RECEIVER -> part("Receiver") { receiver() }
                null -> findings += "This phone hasn't been set up yet: choose Host or Receiver first."
            }
            part("Background work queued in Android") { work() }
            part("Why Android stopped the app before") { exits() }
            val head = buildString {
                appendLine("Call Sync diagnostic log")
                appendLine("Saved ${ZonedDateTime.now().format(TIME_ZONE)}")
                appendLine("Phone numbers, names, message texts and links are left out.")
                appendLine()
                appendLine("== What looks wrong ==")
                if (findings.isEmpty()) appendLine("Nothing on this phone.") else findings.forEach { appendLine("- $it") }
            }
            val log = AppLog.read().ifEmpty { "(empty)\n" }
            return DiagnosticReport(Redact.text(head + out) + "\n== Log, oldest first ==\n" + log, findings.map(Redact::text))
        }

        private fun part(title: String, body: () -> Unit) {
            out.append("\n== ").append(title).append(" ==\n")
            try {
                body()
            } catch (e: Exception) {
                AppLog.w(AppLog.APP, "Diagnostic log: \"$title\" failed", e)
                line("Couldn't be read", "${e.javaClass.simpleName}: ${e.message}")
            }
        }

        private fun line(name: String, value: Any?) {
            out.append(name).append(": ").append(value ?: "unknown").append('\n')
        }

        private fun device() {
            line("Role", settings.role?.name?.lowercase() ?: "not chosen")
            line("App", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), ${BuildConfig.BUILD_TYPE}")
            line("Phone", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            line("Installed", "${time(info.firstInstallTime)}, updated ${time(info.lastUpdateTime)}")
            val global = android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.AUTO_TIME, -1)
            line("Clock set automatically", when (global) { 1 -> "yes"; 0 -> "no"; else -> null })
            line("Free space", "${context.filesDir.usableSpace / 1_048_576} MB")

            val power = context.getSystemService(PowerManager::class.java)
            line("Battery usage unrestricted", yes(power.isIgnoringBatteryOptimizations(context.packageName)))
            line("Battery saver on", yes(power.isPowerSaveMode))
            line("Background work restricted by the user", yes(backgroundRestricted()))
            if (Build.VERSION.SDK_INT >= 28) {
                val bucket = context.getSystemService(UsageStatsManager::class.java).appStandbyBucket
                // Android delays background work more the lower the group.
                line(
                    "Android's activity group",
                    when {
                        bucket <= UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "active"
                        bucket <= UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "working set"
                        bucket <= UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "frequent"
                        bucket <= UsageStatsManager.STANDBY_BUCKET_RARE -> "rare"
                        else -> "restricted"
                    } + " ($bucket)",
                )
            }
            val net = context.getSystemService(ConnectivityManager::class.java)
            val caps = net.getNetworkCapabilities(net.activeNetwork)
            line(
                "Internet",
                if (caps == null) "no connection" else listOfNotNull(
                    "Wi-Fi".takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) },
                    "mobile data".takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) },
                    "VPN".takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) },
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) "working" else "connected but not reaching the internet",
                ).joinToString(", "),
            )
            line(
                "Data saver blocks background data",
                yes(net.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED),
            )
        }

        private fun backgroundRestricted(): Boolean =
            Build.VERSION.SDK_INT >= 28 && context.getSystemService(ActivityManager::class.java).isBackgroundRestricted

        private fun host() {
            val db = CallDatabase.get(context)
            val allowed = SyncManager(context).hasPermission()
            val smsAllowed = SmsReader.hasPermission(context)
            val url = settings.sheetsUrl
            val now = System.currentTimeMillis()
            val newestInLog = if (allowed) CallLogReader.newest(context, now) else null
            val hours = (settings.uploadInterval.minutes ?: (24 * 60)) / 60L
            line("Phone ID", settings.phoneId)
            line("Call log allowed", yes(allowed))
            line("Newest call in Android's call log", time(newestInLog))
            line("Newest call stored by Call Sync", "${time(db.latestDate(now))}, dated in the future: ${db.callsAfter(now)}")
            line("Calls stored", "${db.count()}, waiting to be uploaded: ${db.pendingCount()}")
            line("Text messages to the sheet", "${on(settings.syncMessages)}, SMS allowed: ${yes(smsAllowed)}")
            line("Messages stored", "${db.messageCount()}, newest ${time(db.latestMessageDate(now))}, dated in the future: ${db.messagesAfter(now)}, waiting to be uploaded: ${db.pendingMessageCount()}")
            val whatsAppAllowed = WhatsAppCallListener.allowed(context)
            line(
                "WhatsApp calls",
                "${on(settings.syncWhatsAppCalls)}, notification access: ${yes(whatsAppAllowed)}, last connected ${time(settings.notificationsConnectedAt)}, " +
                    "contacts allowed: ${yes(AppCallNumbers.contactsAllowed(context))}, stored: ${db.appCallCount()}, waiting to be uploaded: ${db.pendingAppCallCount()}",
            )
            line("Automatic updates", "${on(settings.autoSync)}, ${settings.uploadInterval.label.lowercase()}, after each call: ${on(settings.uploadAfterCall)}")
            line("Last sync", "${time(settings.lastSyncAt)}, ${if (settings.lastSyncOk) "ok" else "had a problem"}: ${settings.lastSyncMessage}")
            line("File saved to a chosen folder", yes(settings.folderUri != null))
            line("Google Sheets URL", if (url.isEmpty()) "not set" else "set, ends in /${url.substringBefore('?').substringAfterLast('/').take(10)}, token: ${yes("token=" in url)}")
            line("Script version at the last sync", settings.scriptVersion)

            val answer = if (url.isEmpty()) null else try {
                val reply = SheetsUploader.probe(url, SheetsUploader.Phone(settings.phoneName, settings.phoneId))
                line("Script asked now", reply.describe())
                if (reply.sheet == null) {
                    line("Note", "this copy of the script doesn't say which sheet it writes to; paste the current script (Settings → Google Sheets setup) to see it here")
                } else {
                    line("Note", "the receiver's log must show the same sheet, ${reply.sheet}")
                }
                Checks.ScriptAnswer(ok = true, callRows = reply.callRows)
            } catch (e: Exception) {
                line("Script asked now", "failed: ${e.javaClass.simpleName}: ${e.message}")
                AppLog.w(AppLog.HOST, "Diagnostic log: the script didn't answer properly", e)
                Checks.ScriptAnswer(ok = false, error = reason(e))
            }

            val queued = runCatching { SyncScheduler.queued(context)[SyncScheduler.HOST_UPLOAD].orEmpty() }.getOrNull()
            findings += Checks.host(
                Checks.Host(
                    now = now,
                    callLogAllowed = allowed,
                    sheetsUrl = url,
                    autoSync = settings.autoSync,
                    uploadEveryHours = hours,
                    lastSyncAt = settings.lastSyncAt,
                    lastSyncOk = settings.lastSyncOk,
                    lastSyncMessage = settings.lastSyncMessage,
                    newestInCallLog = newestInLog,
                    newestStored = db.latestDate(now),
                    futureCalls = db.callsAfter(now),
                    futureMessages = db.messagesAfter(now),
                    storedCalls = db.count(),
                    pendingCalls = db.pendingCount(),
                    messagesOn = settings.syncMessages,
                    smsAllowed = smsAllowed,
                    pendingMessages = db.pendingMessageCount(),
                    script = answer,
                    backgroundRestricted = backgroundRestricted(),
                    uploadQueued = queued == null || queued.any { !it.state.isFinished },
                    whatsAppOn = settings.syncWhatsAppCalls,
                    notificationsAllowed = whatsAppAllowed,
                    appCallsWaitForScript = if (url.isNotEmpty() && settings.scriptVersion in 1 until SheetsUploader.APP_CALLS_VERSION) db.pendingAppCallCount() else 0,
                ),
            )
        }

        private fun receiver() {
            val repo = ReceiverRepository(context)
            line("Sync when the app opens", on(settings.receiverSyncOnOpen))
            line("Checks in the background", settings.checkInterval.label.lowercase())
            line("Notifications", "calls: ${settings.alertMode.label.lowercase()}, messages: ${on(settings.messageAlerts)}, allowed by Android: ${yes(Alerts.canNotify(context))}")
            line("Call log opens on", if (settings.receiverDefaultSource.isEmpty()) "all phones" else "one phone only")
            line("Sheets followed", repo.sources.size)
            if (repo.sources.isEmpty()) findings += "No sheet is connected on this phone, so there is nothing to show."
            if (backgroundRestricted()) findings += "Android's battery settings stop Call Sync from checking in the background. Set its battery usage to Unrestricted."
            if (settings.alertMode == AlertMode.OFF && !settings.messageAlerts) {
                findings += "All notifications are off, so the sheet is only checked while the app is open."
            }
            if (settings.receiverDefaultSource.isNotEmpty()) findings += "The call log is set to open on one phone; other phones' calls show under All phones."
            repo.sources.forEach { sheet(repo, it) }
        }

        private fun sheet(repo: ReceiverRepository, source: Source) {
            val ref = SheetRef.parse(source.link)
            val name = "Sheet " + (ref?.let { SheetTag.of(it.id) } ?: "(unreadable link)")
            out.append('\n').append(name).append('\n')
            line("  Last updated", "${time(source.lastFetch)}, last read in full ${time(source.lastFullFetch)}")
            line("  Tab", source.tabParam.ifEmpty { "first tab" } + ", Messages tab: ${yes(source.messagesTab)}")
            describe("  On this phone before", repo.rawCached(source), repo.rawCachedMessages(source))

            // What the Sync button does, then the whole sheet, to see whether the update missed anything.
            var updateError: String? = null
            try {
                repo.refresh(source.id)
            } catch (e: Exception) {
                updateError = reason(e)
                line("  Updated now", "failed: ${e.javaClass.simpleName}: ${e.message}")
                AppLog.w(AppLog.RECEIVER, "Diagnostic log: $name couldn't be updated", e)
            }
            val after = repo.sources.firstOrNull { it.id == source.id } ?: source
            val calls = repo.rawCached(after)
            val messages = repo.rawCachedMessages(after)
            if (updateError == null) describe("  On this phone after updating now", calls, messages)

            var fullError: String? = null
            var sheetCalls: List<RemoteCall>? = null
            var sheetMessages: List<RemoteMessage>? = null
            if (ref != null) try {
                sheetCalls = SheetDownloader.fetch(ref).calls
                sheetMessages = SheetDownloader.fetchMessages(ref)?.let { MessageTable.toMessages(CsvParser.parse(it)) }
                describe("  In the whole sheet", sheetCalls, sheetMessages.orEmpty())
            } catch (e: Exception) {
                fullError = reason(e)
                line("  In the whole sheet", "failed: ${e.javaClass.simpleName}: ${e.message}")
            }
            sheetCalls?.groupBy { it.phoneKey }?.forEach { (key, list) ->
                val shown = after.canonical(key).let { if (it == key) "" else ", shown as $it" }
                line("    from ${key.ifEmpty { "rows without a Phone ID" }}", "${list.size} calls, newest ${at(list.first())}$shown")
            }
            sheetCalls?.let { list ->
                line(
                    "    rows with a problem",
                    "no readable date ${list.count { it.date == null }}, no number ${list.count { it.number.isBlank() }}, " +
                        "dated after today ${list.count { it.date != null && it.date > LocalDate.now() }}",
                )
            }
            findings += Checks.sheet(Checks.Sheet(name, LocalDate.now(), updateError, fullError, calls, messages, sheetCalls, sheetMessages))
        }

        private fun describe(title: String, calls: List<RemoteCall>, messages: List<RemoteMessage>) = line(
            title,
            "${calls.size} calls, newest ${calls.firstOrNull()?.let(::at) ?: "none"}; " +
                "${messages.size} messages, newest ${messages.firstOrNull()?.let { "${it.dateText} ${it.timeText}" } ?: "none"}",
        )

        private fun at(c: RemoteCall) = "${c.dateText} ${c.timeText}"

        private fun work() {
            SyncScheduler.queued(context).forEach { (name, infos) ->
                if (infos.isEmpty()) line(name, "not queued")
                infos.forEach { w ->
                    val parts = mutableListOf(w.state.name.lowercase())
                    if (w.runAttemptCount > 0) parts += "attempt ${w.runAttemptCount}"
                    if (w.state == WorkInfo.State.ENQUEUED && w.nextScheduleTimeMillis in 1 until Long.MAX_VALUE) {
                        parts += "due ${time(w.nextScheduleTimeMillis)}"
                    }
                    if (Build.VERSION.SDK_INT >= 31 && w.stopReason != WorkInfo.STOP_REASON_NOT_STOPPED) {
                        parts += "stopped by Android last time (reason ${w.stopReason})"
                    }
                    line(name, parts.joinToString(", "))
                }
            }
        }

        private fun exits() {
            if (Build.VERSION.SDK_INT < 30) {
                line("Not available", "Android 11 or newer is needed")
                return
            }
            val exits = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10)
            if (exits.isEmpty()) line("None", "Android has no record")
            exits.forEach { e ->
                val why = when (e.reason) {
                    ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash"
                    ApplicationExitInfo.REASON_ANR -> "not responding"
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
                    ApplicationExitInfo.REASON_USER_REQUESTED -> "closed or force-stopped by the user"
                    ApplicationExitInfo.REASON_USER_STOPPED -> "user stopped"
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "too much battery or processor use"
                    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "a permission changed"
                    ApplicationExitInfo.REASON_SIGNALED -> "ended by the system"
                    ApplicationExitInfo.REASON_EXIT_SELF -> "ended itself"
                    else -> "reason ${e.reason}"
                }
                line(time(e.timestamp), why + (e.description?.let { " ($it)" } ?: ""))
            }
        }

        private fun reason(e: Exception): String = when (e) {
            is java.net.UnknownHostException, is java.net.SocketTimeoutException, is java.net.ConnectException -> "no internet connection, or Google didn't answer"
            else -> e.message ?: e.javaClass.simpleName
        }

        private fun yes(b: Boolean) = if (b) "yes" else "no"

        private fun on(b: Boolean) = if (b) "on" else "off"

        private fun time(millis: Long?): String =
            if (millis == null || millis <= 0L) "never" else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(TIME)
    }

    companion object {
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
        private val TIME_ZONE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss xxx VV", Locale.US)

        fun create(context: Context): DiagnosticReport = Builder(context.applicationContext).build()
    }
}
