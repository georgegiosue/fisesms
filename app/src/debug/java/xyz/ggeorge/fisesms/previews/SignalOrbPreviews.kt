package xyz.ggeorge.fisesms.previews

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import xyz.ggeorge.components.OrbState
import xyz.ggeorge.components.SignalOrb
import xyz.ggeorge.theme.FisesmsTheme

@Preview(name = "En reposo")
@Composable
private fun Idle() = Orb(OrbState.IDLE)

@Preview(name = "Escuchando")
@Composable
private fun Listening() = Orb(OrbState.LISTENING)

@Preview(name = "Pensando")
@Composable
private fun Thinking() = Orb(OrbState.THINKING)

@Preview(name = "Hablando, modo oscuro")
@Composable
private fun Speaking() = Orb(OrbState.SPEAKING, darkTheme = true)

@Composable
private fun Orb(state: OrbState, darkTheme: Boolean = false) {
    FisesmsTheme(darkTheme) {
        Surface { SignalOrb(state, level = { 0.5f }, modifier = Modifier.size(280.dp)) }
    }
}
