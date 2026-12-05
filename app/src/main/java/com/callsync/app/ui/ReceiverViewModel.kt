package com.callsync.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.callsync.app.data.Settings
import com.callsync.app.data.Source
import com.callsync.app.notify.Alerts
import com.callsync.app.remote.ReceiverRepository
import com.callsync.app.remote.RemoteCall
import com.callsync.app.sync.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Receiver: the phones it follows and their calls, all in one list. */
class ReceiverViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = ReceiverRepository(app)
    private val settings = Settings(app)

    /** The phones followed, in the order they were added. */
    var sources by mutableStateOf(repo.sources); private set
    /** Every phone's calls, newest first. */
    var calls by mutableStateOf<List<RemoteCall>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    /** A problem to show: on the Connect screen, or above the call log (naming the phone when there are several). */
    var error by mutableStateOf<String?>(null)
    var lastFetch by mutableLongStateOf(settings.receiverLastFetch); private set
    /** The phone the call log shows, or null for all phones. Starts on the default from Settings. */
    var selectedSource by mutableStateOf(defaultSourceOrNull()); private set
    /** Settings → Open the call log on: a phone's id, or null for all phones. */
    var defaultSource by mutableStateOf(defaultSourceOrNull()); private set

    val connected: Boolean get() = sources.isNotEmpty()
    val canAddSource: Boolean get() = sources.size < Source.MAX

    init {
        viewModelScope.launch { calls = withContext(Dispatchers.IO) { repo.cached() } }
    }

    fun source(id: String?): Source? = sources.firstOrNull { it.id == id }

    /** Downloads every phone's sheet again (the Sync button and pull-to-refresh). */
    fun sync() {
        if (loading || !connected) return
        loading = true
        error = null
        viewModelScope.launch {
            try {
                val outcomes = withContext(Dispatchers.IO) { repo.refreshAll() }
                calls = withContext(Dispatchers.IO) { repo.cached() }
                reloadSources()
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
                calls = withContext(Dispatchers.IO) { repo.cached() }
                reloadSources()
                // Start the background check, or move it to the new sheet.
                SyncScheduler.schedule(getApplication(), replace = true)
                onSuccess()
            } catch (e: Exception) {
                error = friendly(e)
            } finally {
                loading = false
            }
        }
    }

    // These wait for a download the background check may be running, so they run off the main thread.

    // Each changes only its own field, so a rename and a colour change made quickly one after the
    // other don't undo each other.

    fun renameSource(id: String, label: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.update(id, label = label) }
            reloadSources()
        }
    }

    fun recolorSource(id: String, colorIndex: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.update(id, colorIndex = colorIndex) }
            reloadSources()
        }
    }

    /** Stops following phone [id]; its downloaded calls are removed from this phone. */
    fun removeSource(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.remove(id) }
            reloadSources()
            calls = calls.filter { it.sourceId != id }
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
        selectedSource = id?.takeIf { source(it) != null }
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
            calls = withContext(Dispatchers.IO) { repo.cached() }
            reloadSources()
        }
    }

    /** All calls with the same person (from every phone), newest first. */
    fun callsWith(contactKey: String): List<RemoteCall> = calls.filter { it.contactKey == contactKey }

    private fun reloadSources() {
        sources = repo.sources
        lastFetch = settings.receiverLastFetch
        defaultSource = defaultSourceOrNull()
        if (selectedSource != null && source(selectedSource) == null) selectedSource = null
    }

    private fun defaultSourceOrNull(): String? =
        settings.receiverDefaultSource.takeIf { id -> id.isNotEmpty() && repo.sources.any { it.id == id } }

    private fun friendly(e: Exception): String = when (e) {
        is UnknownHostException, is SocketTimeoutException ->
            "No internet connection." + if (calls.isNotEmpty()) " Showing the calls downloaded last time." else ""
        is IOException, is IllegalArgumentException, is IllegalStateException -> e.message ?: "Couldn't download the sheet."
        else -> e.message ?: "Couldn't download the sheet."
    }
}
