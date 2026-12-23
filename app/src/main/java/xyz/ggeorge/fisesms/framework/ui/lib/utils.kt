package xyz.ggeorge.fisesms.framework.ui.lib

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult

fun navigateToAppSettings(context: Context) {
    context.startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) // Que al volver a la app no aparezcan los ajustes.
    )
}

/** Explica para qué hacía falta el permiso; si ya no se puede pedir, ofrece ir a los ajustes. */
suspend fun SnackbarHostState.showPermissionDenied(
    context: Context,
    message: String,
    permanently: Boolean
) {
    val result = showSnackbar(
        message = message,
        actionLabel = if (permanently) "Abrir ajustes" else null
    )
    if (result == SnackbarResult.ActionPerformed) navigateToAppSettings(context)
}
