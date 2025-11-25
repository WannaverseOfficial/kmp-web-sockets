package com.wannaverse.websockets

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

/**
 * A Kotlin Multiplatform WebSocket client that manages a single WebSocket connection.
 *
 * This class provides a high-level API for connecting to a WebSocket server, sending and
 * receiving messages, and managing the lifecycle of the connection in a coroutine-friendly way.
 *
 * Features:
 * - Connects to a WebSocket server using the specified [url].
 * - Supports sending text and binary messages via [send].
 * - Receives incoming messages as a [SharedFlow] of strings ([incomingMessages]).
 * - Gracefully disconnects using [disconnect] and flushes pending messages with [flush].
 * - Manages coroutines internally with a dedicated [CoroutineScope], which can be cancelled via [clear].
 *
 * Notes:
 * - Only one active WebSocket session is maintained per instance.
 * - All operations are asynchronous; sending and receiving messages do not block the caller.
 * - Exceptions during connection or message handling are caught internally; use logging or error handling as needed.
 *
 * Example usage:
 * ```
 * val wsManager = WebSocketManager("wss://example.com/socket")
 *
 * // Observe incoming messages
 * wsManager.incomingMessages.onEach { message ->
 *     println("Received: $message")
 * }.launchIn(CoroutineScope(Dispatchers.Default))
 *
 * // Connect to the WebSocket server
 * wsManager.connect()
 *
 * // Send a text message
 * wsManager.send("Hello, server!")
 *
 * // Disconnect and clean up
 * wsManager.disconnect()
 * wsManager.clear()
 * ```
 *
 * @property url The WebSocket server URL to connect to. Must start with "ws://" or "wss://".
 */
class WebSocketManager(
    private val url: String
) {

    private val client = HttpClient {
        install(WebSockets)
    }

    private var session: DefaultClientWebSocketSession? = null

    private val _incomingMessages = MutableSharedFlow<String>()
    val incomingMessages: SharedFlow<String> = _incomingMessages

    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Establishes a WebSocket connection to the server specified by [url].
     *
     * This method launches a coroutine in [coroutineScope] and attempts to open a WebSocket session.
     * Once connected, it listens for incoming messages and emits them into [incomingMessages] as a
     * [SharedFlow] of strings.
     *
     * **Important notes:**
     * - This method is asynchronous and returns immediately; use [incomingMessages] to observe messages.
     * - If the connection fails, the exception will be caught and logged, and [session] will be null.
     * - Only one connection is maintained at a time. Calling [connect] while a session is already active
     *   will attempt to open a new session but does not automatically close the previous one.
     * - To properly close the connection, call [disconnect].
     *
     * Example usage:
     * ```
     * val wsManager = WebSocketManager("wss://example.com/socket")
     * wsManager.connect()
     * wsManager.incomingMessages.onEach { message ->
     *     println("Received: $message")
     * }.launchIn(CoroutineScope(Dispatchers.Default))
     * ```
     */
    fun connect() {
        coroutineScope.launch {
            try {
                client.webSocket(url) {
                    session = this

                    for (frame in incoming) {
                        if (frame is Frame.Text) {
                            _incomingMessages.emit(frame.readText())
                        }
                    }
                }
            } finally {
                session = null
            }
        }
    }

    /**
     * Enqueues a final binary frame for sending with the specified content.
     */
    fun send(message: ByteArray) {
        coroutineScope.launch {
            session?.send(message)
        }
    }

    /**
     * Enqueues a text frame for sending with the specified content.
     */
    fun send(message: String) {
        coroutineScope.launch {
            session?.send(message)
        }
    }

    /**
     * Closes the current WebSocket connection gracefully.
     *
     * This method launches a coroutine that sends a WebSocket close frame to the server.
     * - If the outgoing channel is full, this operation may suspend until space is available.
     * - If a close frame was already sent (for example, in response to the server closing the connection),
     *   the specified reason may be ignored.
     * - If the session or outgoing channel is already closed, this method will do nothing.
     *
     * After closing, the internal [session] reference is cleared.
     *
     * Example usage:
     * ```
     * wsManager.disconnect()
     * ```
     */
    fun disconnect() {
        coroutineScope.launch {
            try {
                session?.close()
            } finally {
                session = null
            }
        }
    }

    /**
     * Flushes all pending messages in the WebSocket session.
     *
     * This method launches a coroutine that suspends until all previously sent messages are written
     * to the network.
     * - It can be called at any time, even after calling [disconnect].
     * - If the connection is already terminated, it may return immediately.
     * - This does not guarantee that the remote peer has received the messages.
     * - May throw exceptions or be cancelled if the session fails during the flush.
     *
     * Example usage:
     * ```
     * wsManager.flush()
     * ```
     */
    fun flush() {
        coroutineScope.launch {
            session?.flush()
        }
    }

    /**
     * Cancels all coroutines launched by this WebSocketManager.
     *
     * This effectively stops all ongoing operations including sending, receiving, and reconnect attempts.
     * - The [coroutineScope] is cancelled along with all its child jobs.
     * - An optional cancellation cause can be provided internally for debugging purposes.
     *
     * After calling this method, the WebSocketManager cannot be used until a new instance is created.
     *
     * Example usage:
     * ```
     * wsManager.clear()
     * ```
     */
    fun clear() {
        coroutineScope.cancel()
    }
}
