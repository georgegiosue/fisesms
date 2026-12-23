package xyz.ggeorge.components.camera

import android.content.Context
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy

@Deprecated("El modelo que lee los vales ya no se mantiene. Se conserva en Configuración avanzada.")
class InferenceCouponFiseAnalyzer(ctx: Context) : ImageAnalysis.Analyzer {

    override fun analyze(image: ImageProxy) {
        // Perform inference here
    }
}
