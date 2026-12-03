package com.callsync.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.callsync.app.data.Settings
import com.callsync.app.remote.ReceiverRepository
import com.callsync.app.remote.RemoteCall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ReceiverViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = ReceiverRepository(app)
    private val settings = Settings(app)

    var calls by mutableStateOf<List<RemoteCall>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null)
    var link by mutableStateOf(settings.receiverSheetLink); private set
    var lastFetch by mutableLongStateOf(settings.receiverLastFetch); private set

    init {
        viewModelScope.launch { calls = withContext(Dispatchers.IO) { repo.cached() } }
    }

    /** Downloads the sheet again (the Sync button and pull-to-refresh), or connects to a new link. */
    fun sync(newLink: String = link, onSuccess: () -> Unit = {}) {
        if (loading || newLink.isBlank()) return
        loading = true
        error = null
        viewModelScope.launch {
            try {
                calls = withContext(Dispatchers.IO) { repo.refresh(newLink) }
                link = settings.receiverSheetLink
                lastFetch = settings.receiverLastFetch
                onSuccess()
            } catch (e: Exception) {
                error = friendly(e)
            } finally {
                loading = false
            }
        }
    }

    /** Called when the app comes to the foreground: pull new calls if the list is more than a minute old. */
    fun syncIfStale() {
        if (settings.receiverSyncOnOpen && link.isNotEmpty() && System.currentTimeMillis() - lastFetch > 60_000) sync()
    }

    /** All calls with the same person, newest first. */
    fun callsWith(contactKey: String): List<RemoteCall> = calls.filter { it.contactKey == contactKey }

    fun disconnect() {
        repo.clear()
        calls = emptyList()
        link = ""
        lastFetch = 0L
        error = null
    }

    private fun friendly(e: Exception): String = when (e) {
        is UnknownHostException, is SocketTimeoutException ->
            "No internet connection." + if (calls.isNotEmpty()) " Showing the calls downloaded last time." else ""
        is IOException, is IllegalArgumentException -> e.message ?: "Couldn't download the sheet."
        else -> e.message ?: "Couldn't download the sheet."
    }
}
