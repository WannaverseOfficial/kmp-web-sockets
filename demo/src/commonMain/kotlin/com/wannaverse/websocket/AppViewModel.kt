package com.wannaverse.websocket

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wannaverse.websockets.WebSocketManager
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

class AppViewModel : ViewModel() {
    private var wsManager: WebSocketManager? = null

    var isLoading = mutableStateOf(false)
    var connected = mutableStateOf(false)
    val websocketURL = mutableStateOf("")
    val messages = mutableStateListOf<String>()

    fun connectToServer() = viewModelScope.launch {
        isLoading.value = true

        if (wsManager == null) {
            wsManager = WebSocketManager(websocketURL.value)
            wsManager?.incomingMessages?.onEach { message ->
                messages.add("Server: $message")
            }?.launchIn(viewModelScope)
        }

        wsManager?.connect()

        isLoading.value = false
        connected.value = true
    }

    fun sendMessage(message: String) {
        messages.add("You: $message")
        wsManager?.send(message)
    }

    fun disconnect() {
        connected.value = false
        wsManager?.disconnect()
    }

    override fun onCleared() {
        connected.value = false
        super.onCleared()
        wsManager?.clear()
    }
}
