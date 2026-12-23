package xyz.ggeorge.fisesms.voice.gemini

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import timber.log.Timber
import xyz.ggeorge.fisesms.voice.VoiceAgent
import xyz.ggeorge.fisesms.voice.VoiceAudioFormat
import xyz.ggeorge.fisesms.voice.VoiceCloseReason
import xyz.ggeorge.fisesms.voice.VoiceCredential
import xyz.ggeorge.fisesms.voice.VoiceCredentialProvider
import xyz.ggeorge.fisesms.voice.VoiceEvent
import xyz.ggeorge.fisesms.voice.VoiceSession
import xyz.ggeorge.fisesms.voice.VoiceSessionConfig
import xyz.ggeorge.fisesms.voice.VoiceToolResult
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Alternativa: "gemini-4-live". */
private const val MODEL = "gemini-live-1"

private const val SERVICE = "https://generativelanguage.googleapis.com/ws/" +
        "google.ai.generativelanguage.v1beta.GenerativeService."

/** Unos 0,7 s de audio en base64: a partir de ahí la red no da abasto. */
private const val MAX_QUEUED_BYTES = 32_000L

class GeminiVoiceAgent(private val credentials: VoiceCredentialProvider) : VoiceAgent {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            // Sin esto, perder la señal no se nota hasta que vence TCP, minutos después.
            .pingInterval(10, TimeUnit.SECONDS)
            .build()
    }

    override val audioFormat = VoiceAudioFormat(
        inputSampleRate = GeminiMessages.INPUT_SAMPLE_RATE,
        outputSampleRate = GeminiMessages.OUTPUT_SAMPLE_RATE
    )

    override fun openSession(config: VoiceSessionConfig): VoiceSession =
        GeminiVoiceSession(client, credentials, config)
}

private class GeminiVoiceSession(
    private val client: OkHttpClient,
    private val credentials: VoiceCredentialProvider,
    private val config: VoiceSessionConfig
) : VoiceSession {

    private val closeRequest = CompletableDeferred<Unit>()

    /** Solo existe mientras la sesión acepta mensajes: entre `setupComplete` y el cierre. */
    @Volatile
    private var readySocket: WebSocket? = null

    override val events: Flow<VoiceEvent> = callbackFlow {
        val closer = launch {
            closeRequest.await()
            channel.close()
        }

        fun finish(reason: VoiceCloseReason) {
            readySocket = null
            trySend(VoiceEvent.Closed(reason))
            channel.close()
        }

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(GeminiMessages.setup(MODEL, config))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                for (event in GeminiMessages.parse(text)) {
                    if (event is VoiceEvent.Closed) return finish(event.reason)
                    if (event == VoiceEvent.Ready) readySocket = webSocket
                    trySend(event)
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) =
                onMessage(webSocket, bytes.utf8())

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                // El texto del servidor no se registra: podría repetir parte de lo enviado.
                logger.w("El servidor cerró la sesión de voz: %d", code)
                finish(GeminiMessages.closeReason(code, reason))
            }

            // La excepción no se registra: puede llevar la URL, y la URL lleva la clave.
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = finish(
                response?.let { GeminiMessages.closeReason(it.code) } ?: VoiceCloseReason.NO_NETWORK
            )
        }

        val socket = try {
            val request = Request.Builder().url(url(credentials.credential())).build()
            client.newWebSocket(request, listener)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            finish(VoiceCloseReason.NO_NETWORK)
            null
        } catch (_: Exception) {
            finish(VoiceCloseReason.INVALID_CREDENTIAL)
            null
        }

        awaitClose {
            closer.cancel()
            readySocket = null
            socket?.close(NORMAL_CLOSURE, null)
        }
    }.buffer(Channel.UNLIMITED) // Perder un evento dejaría una herramienta sin respuesta.

    override fun sendAudio(pcm: ByteArray) {
        val socket = readySocket ?: return
        if (socket.queueSize() < MAX_QUEUED_BYTES) socket.send(GeminiMessages.audio(pcm))
    }

    override fun sendText(text: String) {
        readySocket?.send(GeminiMessages.text(text))
    }

    override fun respondToTool(call: VoiceEvent.ToolCall, result: VoiceToolResult) {
        readySocket?.send(GeminiMessages.toolResponse(call, result))
    }

    override fun close() {
        readySocket = null
        closeRequest.complete(Unit)
    }

    private fun url(credential: VoiceCredential): HttpUrl = when (credential) {
        is VoiceCredential.ApiKey -> "${SERVICE}BidiGenerateContent".toHttpUrl().newBuilder()
            .addQueryParameter("key", credential.value).build()

        is VoiceCredential.TemporaryToken -> "${SERVICE}BidiGenerateContentConstrained".toHttpUrl()
            .newBuilder().addQueryParameter("access_token", credential.value).build()
    }

    private companion object {
        const val NORMAL_CLOSURE = 1000
        val logger get() = Timber.tag("GeminiVoice")
    }
}
