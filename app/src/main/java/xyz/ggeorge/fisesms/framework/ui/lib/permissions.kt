package xyz.ggeorge.fisesms.framework.ui.lib

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Permisos sin los que no se puede enviar un SMS ni leer la respuesta. */
val SMS_PERMISSIONS: List<String> = buildList {
    add(Manifest.permission.SEND_SMS)
    add(Manifest.permission.RECEIVE_SMS)
    // Android 8.0 exige este permiso para enviar SMS por un error de esa versión.
    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.O) add(Manifest.permission.READ_PHONE_STATE)
}

/** Las notificaciones avisan de la respuesta, pero la app funciona sin ellas. */
val NOTIFICATION_PERMISSIONS: List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(Manifest.permission.POST_NOTIFICATIONS)
    } else emptyList()

fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/**
 * Devuelve una función que ejecuta una acción que necesita permisos. Si faltan, muestra
 * directamente el diálogo del sistema y ejecuta la acción solo si se conceden los [required].
 *
 * @param optional se piden junto con los obligatorios, pero no bloquean la acción.
 * @param onDenied recibe true si Android ya no volverá a preguntar y hay que ir a los ajustes.
 */
@Composable
fun rememberPermissionGate(
    required: List<String>,
    optional: List<String> = emptyList(),
    onDenied: (permanently: Boolean) -> Unit
): (action: () -> Unit) -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val denied = required.filterNot(context::hasPermission)
        if (denied.isEmpty()) {
            pending?.invoke()
        } else {
            onDenied(activity != null && denied.none {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
            })
        }
        pending = null
    }

    return { action ->
        if (required.all(context::hasPermission)) {
            action()
        } else {
            pending = action
            launcher.launch((required + optional).toTypedArray())
        }
    }
}

/** Se actualiza al volver a la app, por si el permiso cambió en los ajustes del teléfono. */
@Composable
fun rememberPermissionGranted(permission: String): Boolean {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.hasPermission(permission)) }
    LifecycleResumeEffect(permission) {
        granted = context.hasPermission(permission)
        onPauseOrDispose { }
    }
    return granted
}
