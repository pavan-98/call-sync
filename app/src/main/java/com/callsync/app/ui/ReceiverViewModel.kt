package com.callsync.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.callsync.app.data.Phone
import com.callsync.app.data.Phones
import com.callsync.app.data.Settings
import com.callsync.app.data.Source
import com.callsync.app.diag.AppLog
import com.callsync.app.notify.Alerts
import com.callsync.app.remote.ReceiverRepository
import com.callsync.app.remote.RemoteCall
import com.callsync.app.remote.RemoteMessage
import com.callsync.app.sync.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Receiver: the sheets and phones it follows and their calls and messages, all in one list each. */
class ReceiverViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = ReceiverRepository(app)
    private val settings = Settings(app)

    /** The sheets followed, in the order they were added. */
    var sources by mutableStateOf(repo.sources); private set
    /** The phones shown: one per sheet, or each phone of a sheet several phones share. */
    var phones by mutableStateOf(Phones.of(repo.sources)); private set
    /** Every phone's calls, newest first. */
    var calls by mutableStateOf<List<RemoteCall>>(emptyList()); private set
    /** Every phone's text messages, newest first. */
    var messages by mutableStateOf<List<RemoteMessage>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    /** A problem to show: on the Connect screen, or above the call log (naming the phone when there are several). */
    var error by mutableStateOf<String?>(null)
    var lastFetch by mutableLongStateOf(settings.receiverLastFetch); private set
    /** The phone (Phone.id) the call log shows, or null for all phones. Starts on the default from Settings. */
    var selectedSource by mutableStateOf(defaultSourceOrNull()); private set
    /** Whether the main screen shows the text messages instead of the calls. */
    var showMessages by mutableStateOf(false)
    /** Settings → Open the call log on: a phone's id, or null for all phones. */
    var defaultSource by mutableStateOf(defaultSourceOrNull()); private set

    val connected: Boolean get() = sources.isNotEmpty()
    val canAddSource: Boolean get() = sources.size < Source.MAX && phones.size < Source.MAX
    /** Whether any followed sheet has text messages (a Messages tab). */
    val hasMessages: Boolean get() = messages.isNotEmpty() || sources.any { it.messagesTab }

    init {
        viewModelScope.launch { reloadLists() }
    }

    /** A sheet by its id. */
    fun source(id: String?): Source? = sources.firstOrNull { it.id == id }

    /** A phone by its id (a sheet's id, or "sheet/phone" in a shared sheet). */
    fun phone(id: String?): Phone? = phones.firstOrNull { it.id == id }

    /** The sheet a phone is in. */
    fun sourceOfPhone(id: String?): Source? = source(phone(id)?.sourceId)

    private suspend fun reloadLists() {
        val (c, m) = withContext(Dispatchers.IO) { repo.cached() to repo.cachedMessages() }
        calls = c
        messages = m
    }

    /** Downloads every phone's sheet again (the Sync button and pull-to-refresh). */
    fun sync() {
        if (loading || !connected) return
        loading = true
        error = null
        viewModelScope.launch {
            try {
                val outcomes = withContext(Dispatchers.IO) { repo.refreshAll() }
                reloadSources()
                reloadLists()
                val failed = outcomes.filter { it.error != null && source(it.source.id) != null }
                val offline = failed.isNotEmpty() && failed.all { it.error is UnknownHostException || it.error is SocketTimeoutException }
                error = when {
                    failed.isEmpty() -> null
                    sources.size == 1 || offline -> friendly(failed.first().error!!)
                    else -> failed.joinToString("\n") { "${it.source.label}: ${friendly(it.error!!)}" }
                }
            } finally {
                loading = false
            }
        }
    }

    /** Follows a new phone through the sheet in [link]. */
    fun addSource(link: String, label: String, onSuccess: () -> Unit = {}) =
        connectWith(onSuccess) { repo.add(link, label) }

    /** Points phone [id] at another sheet. */
    fun changeLink(id: String, link: String, onSuccess: () -> Unit = {}) =
        connectWith(onSuccess) { repo.changeLink(id, link) }

    private fun connectWith(onSuccess: () -> Unit, action: () -> Unit) {
        if (loading) return
        loading = true
        error = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                reloadSources()
                reloadLists()
                // Start the background check, or move it to the new sheet.
                SyncScheduler.schedule(getApplication(), replace = true)
                onSuccess()
            } catch (e: Exception) {
                AppLog.e(AppLog.RECEIVER, "Couldn't connect to a sheet", e)
                error = friendly(e)
            } finally {
                loading = false
            }
        }
    }

    // These wait for a download the background check may be running, so they run off the main thread.

    // Each changes only its own field, so a rename and a colour change made quickly one after the
    // other don't undo each other.

    /** Renames phone [id] (a sheet, or one phone of a shared sheet). */
    fun renameSource(id: String, label: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.update(id, label = label) }
            reloadSources()
        }
    }

    /** Shows the Phone IDs merged into phone [id] as phones of their own. */
    fun showSeparately(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.showSeparately(id) }
            reloadSources()
            reloadLists()
        }
    }

    /** Lets phone [id], shown separately, be merged again with the phone it belongs to. */
    fun showTogether(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.showTogether(id) }
            reloadSources()
            reloadLists()
        }
    }

    fun recolorSource(id: String, colorIndex: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.update(id, colorIndex = colorIndex) }
            reloadSources()
        }
    }

    /** Stops following sheet [id] (all its phones); its downloaded calls and messages are removed from this phone. */
    fun removeSource(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.remove(id) }
            reloadSources()
            calls = calls.filter { it.sourceId != id }
            messages = messages.filter { it.sourceId != id }
            error = null
            if (!connected) {
                SyncScheduler.schedule(getApplication(), replace = true)
                Alerts.clear(getApplication())
                lastFetch = 0L
            }
        }
    }

    /** Shows only phone [id] in the call log, or all phones for null. */
    fun selectSource(id: String?) {
        selectedSource = id?.takeIf { phone(it) != null }
    }

    /** Settings → Open the call log on. Also switches the call log to it now. */
    fun changeDefaultSource(id: String?) {
        settings.receiverDefaultSource = id.orEmpty()
        defaultSource = defaultSourceOrNull()
        selectedSource = defaultSource
    }

    /** Called when the app comes to the foreground: pull new calls if the list is more than a minute old. */
    fun syncIfStale() {
        reloadIfUpdated()
        if (settings.receiverSyncOnOpen && connected && System.currentTimeMillis() - lastFetch > 60_000) sync()
    }

    /** Shows what the background check downloaded since the list was last loaded. */
    fun reloadIfUpdated() {
        if (loading || settings.receiverLastFetch <= lastFetch) return
        viewModelScope.launch {
            reloadSources()
            reloadLists()
        }
    }

    /** All calls with the same person (from every phone), newest first. */
    fun callsWith(contactKey: String): List<RemoteCall> = calls.filter { it.contactKey == contactKey }

    /** All messages with the same person (from every phone), newest first. */
    fun messagesWith(contactKey: String): List<RemoteMessage> = messages.filter { it.contactKey == contactKey }

    private fun reloadSources() {
        sources = repo.sources
        phones = Phones.of(sources)
        lastFetch = settings.receiverLastFetch
        defaultSource = defaultSourceOrNull()
        if (selectedSource != null && phone(selectedSource) == null) selectedSource = null
    }

    private fun defaultSourceOrNull(): String? =
        settings.receiverDefaultSource.takeIf { id -> id.isNotEmpty() && Phones.of(repo.sources).any { it.id == id } }

    private fun friendly(e: Exception): String = when (e) {
        is UnknownHostException, is SocketTimeoutException ->
            "No internet connection." + if (calls.isNotEmpty()) " Showing the calls downloaded last time." else ""
        is IOException, is IllegalArgumentException, is IllegalStateException -> e.message ?: "Couldn't download the sheet."
        else -> e.message ?: "Couldn't download the sheet."
    }
}
