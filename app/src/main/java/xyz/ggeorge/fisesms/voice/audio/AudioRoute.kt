package xyz.ggeorge.fisesms.voice.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/** Pone el teléfono en modo conversación por el altavoz y guarda cómo estaba para restaurarlo. */
internal class AudioRoute(context: Context, private val onFocusLost: () -> Unit) {

    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var restore: (() -> Unit)? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        // Un aviso corto solo baja el volumen; una llamada quita el foco.
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            onFocusLost()
        }
    }

    /** False si otra app, como una llamada en curso, no cede el audio. */
    fun acquire(): Boolean {
        val releaseFocus = requestFocus() ?: return false
        val previousMode = manager.mode
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        val restoreSpeaker = useSpeaker()
        restore = {
            restoreSpeaker()
            manager.mode = previousMode
            releaseFocus()
        }
        return true
    }

    fun release() {
        restore?.invoke()
        restore = null
    }

    private fun requestFocus(): (() -> Unit)? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            if (manager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return null
            return { manager.abandonAudioFocusRequest(request) }
        }
        @Suppress("DEPRECATION")
        val result = manager.requestAudioFocus(
            focusListener, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
        )
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return null
        @Suppress("DEPRECATION")
        return { manager.abandonAudioFocus(focusListener) }
    }

    private fun useSpeaker(): () -> Unit {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let(manager::setCommunicationDevice)
            return { manager.clearCommunicationDevice() }
        }
        @Suppress("DEPRECATION")
        val wasOn = manager.isSpeakerphoneOn
        @Suppress("DEPRECATION")
        manager.isSpeakerphoneOn = true
        @Suppress("DEPRECATION")
        return { manager.isSpeakerphoneOn = wasOn }
    }
}
