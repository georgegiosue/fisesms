package xyz.ggeorge.fisesms.framework.ui.lib

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager

/** SIM activas; null si falta el permiso para verlas. */
@SuppressLint("MissingPermission")
fun activeSims(context: Context): List<SubscriptionInfo>? {
    if (!context.hasPermission(Manifest.permission.READ_PHONE_STATE)) return null
    @Suppress("DEPRECATION")
    return SubscriptionManager.from(context).activeSubscriptionInfoList.orEmpty()
}
