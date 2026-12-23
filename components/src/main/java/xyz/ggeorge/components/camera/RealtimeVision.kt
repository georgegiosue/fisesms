package xyz.ggeorge.components.camera

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Deprecated("El modelo que lee los vales ya no se mantiene. Se conserva en Configuración avanzada.")
@Suppress("DEPRECATION")
@Composable
fun RealtimeVision(
    modifier: Modifier = Modifier,
    isBusy: Boolean,
    onPhotoCaptured: (String?) -> Unit
) {
    CameraScreen(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(4f / 3f)
            .clip(RoundedCornerShape(16.dp)),
        isBusy = isBusy,
        onPhotoCaptured = onPhotoCaptured
    )
}
