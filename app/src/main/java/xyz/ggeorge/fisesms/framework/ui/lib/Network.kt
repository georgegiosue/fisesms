package xyz.ggeorge.fisesms.framework.ui.lib

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import xyz.ggeorge.fisesms.data.settings.NetworkKind

/** Con datos móviles, solo se sabe si es 3G o 4G si ya se dio el permiso de teléfono: no se pide para esto. */
fun networkKind(context: Context): NetworkKind = try {
    readNetworkKind(context)
} catch (_: SecurityException) {
    // Algunos teléfonos lo niegan aun con el permiso. Es solo un dato del registro.
    NetworkKind.OTHER
}

private fun readNetworkKind(context: Context): NetworkKind {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return NetworkKind.OTHER
    val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return NetworkKind.NONE
    return when {
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> mobileKind(context)
        else -> NetworkKind.OTHER
    }
}

@SuppressLint("MissingPermission")
private fun mobileKind(context: Context): NetworkKind {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return NetworkKind.MOBILE
    if (!context.hasPermission(Manifest.permission.READ_PHONE_STATE)) return NetworkKind.MOBILE
    val telephony = context.getSystemService(TelephonyManager::class.java) ?: return NetworkKind.MOBILE
    val type = telephony.createForSubscriptionId(SubscriptionManager.getDefaultDataSubscriptionId())
        .dataNetworkType
    return when (type) {
        TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_GSM -> NetworkKind.MOBILE_2G

        TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_TD_SCDMA -> NetworkKind.MOBILE_3G

        TelephonyManager.NETWORK_TYPE_LTE -> NetworkKind.MOBILE_4G
        TelephonyManager.NETWORK_TYPE_NR -> NetworkKind.MOBILE_5G
        else -> NetworkKind.MOBILE
    }
}
