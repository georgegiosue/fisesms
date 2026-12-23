package xyz.ggeorge.components.camera

import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.util.concurrent.Executors

/**
 * Vista previa de la cámara con captura. [onPhotoCaptured] recibe null si la captura falla y se
 * llama desde el hilo principal.
 */
@Deprecated("El modelo que lee los vales ya no se mantiene. Se conserva en Configuración avanzada.")
@Composable
fun CameraScreen(
    modifier: Modifier = Modifier,
    isBusy: Boolean,
    onPhotoCaptured: (String?) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val previewView = remember { PreviewView(context) }
    val imageCapture = remember { ImageCapture.Builder().build() }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var isUnavailable by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var zoomedIn by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val preview = Preview.Builder().build()
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var disposed = false

        providerFuture.addListener({
            if (!disposed) {
                try {
                    preview.surfaceProvider = previewView.surfaceProvider
                    camera = providerFuture.get().bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageCapture
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                    isUnavailable = true
                }
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            if (camera != null) providerFuture.get().unbind(preview, imageCapture)
            camera = null
        }
    }

    DisposableEffect(Unit) {
        onDispose { cameraExecutor.shutdown() }
    }

    Box(modifier = modifier.background(Color.Black)) {
        if (isUnavailable) {
            Text(
                text = "No se pudo abrir la cámara",
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
            return@Box
        }

        AndroidView(modifier = Modifier.fillMaxSize(), factory = { previewView })

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                    IconButton(onClick = {
                        torchEnabled = !torchEnabled
                        camera?.cameraControl?.enableTorch(torchEnabled)
                    }) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                            contentDescription = if (torchEnabled) "Apagar linterna" else "Encender linterna",
                            tint = if (torchEnabled) Color.Yellow else Color.White
                        )
                    }
                }
                TextButton(onClick = {
                    zoomedIn = !zoomedIn
                    camera?.cameraControl?.setZoomRatio(if (zoomedIn) 2f else 1f)
                }) {
                    Text(text = if (zoomedIn) "Zoom 2x" else "Zoom 1x", color = Color.White)
                }
            }

            Button(
                enabled = camera != null && !isBusy && !isCapturing,
                onClick = {
                    isCapturing = true
                    val mainExecutor = ContextCompat.getMainExecutor(context)
                    val photo = File(context.cacheDir, "vale_${System.currentTimeMillis()}.jpg")

                    fun finish(path: String?) {
                        photo.delete()
                        mainExecutor.execute {
                            isCapturing = false
                            onPhotoCaptured(path)
                        }
                    }

                    imageCapture.takePicture(
                        ImageCapture.OutputFileOptions.Builder(photo).build(),
                        cameraExecutor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                val compressed = try {
                                    compressImage(photo)
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                    null
                                }
                                finish(compressed?.absolutePath)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                exception.printStackTrace()
                                finish(null)
                            }
                        }
                    )
                }
            ) {
                Text(if (isBusy) "Leyendo…" else "Capturar")
            }
        }
    }
}
