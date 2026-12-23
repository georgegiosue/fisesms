package xyz.ggeorge.fisesms.previews

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import xyz.ggeorge.components.VoiceEdgeGlow
import xyz.ggeorge.components.VoiceGlowState
import xyz.ggeorge.theme.FisesmsTheme

// Aquí y no en :components, que no depende de las herramientas de vista previa.

@Preview(name = "Conectando", widthDp = 360, heightDp = 640)
@Composable
private fun Connecting() = Glow(VoiceGlowState.CONNECTING)

@Preview(name = "Escuchando", widthDp = 360, heightDp = 640)
@Composable
private fun Listening() = Glow(VoiceGlowState.LISTENING)

@Preview(name = "Hablando", widthDp = 360, heightDp = 640)
@Composable
private fun Speaking() = Glow(VoiceGlowState.SPEAKING)

@Preview(name = "Hablando, modo oscuro", widthDp = 360, heightDp = 640)
@Composable
private fun SpeakingDark() = Glow(VoiceGlowState.SPEAKING, darkTheme = true)

@Preview(name = "Apagado", widthDp = 360, heightDp = 640)
@Composable
private fun Off() = Glow(VoiceGlowState.OFF)

@Composable
private fun Glow(state: VoiceGlowState, darkTheme: Boolean = false) {
    FisesmsTheme(darkTheme) {
        Surface(Modifier.fillMaxSize()) {
            VoiceEdgeGlow(state = state, level = { 0.5f }, modifier = Modifier.fillMaxSize())
        }
    }
}
