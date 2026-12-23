package xyz.ggeorge.fisesms.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import xyz.ggeorge.core.domain.Fise

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    val alias: String = Fise.DEFAULT_ALIAS,
    val serviceNumber: String = Fise.DEFAULT_SERVICE_NUMBER,
    val simSubscriptionId: Int = DEFAULT_SIM,
    val couponScanEnabled: Boolean = false,
) {
    companion object {
        /** Usa la SIM predeterminada del sistema para SMS. */
        const val DEFAULT_SIM = -1
    }
}

class SettingsRepository(private val context: Context) {

    private companion object {
        // Clave nueva a propósito: al dejar de mantenerse el escáner queda apagado para todos, aunque
        // antes estuviera activo ("realtime_vision_feature"). Se reactiva en Configuración avanzada.
        val COUPON_SCAN_KEY = booleanPreferencesKey("legacy_coupon_scan")
        val ALIAS_KEY = stringPreferencesKey("alias")
        val SERVICE_NUMBER_KEY = stringPreferencesKey("service_number")
        val SIM_SUBSCRIPTION_ID_KEY = intPreferencesKey("sim_subscription_id")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { preferences ->
        val defaults = AppSettings()
        AppSettings(
            alias = preferences[ALIAS_KEY]?.trim()?.ifEmpty { null } ?: defaults.alias,
            serviceNumber = preferences[SERVICE_NUMBER_KEY]?.trim()?.ifEmpty { null }
                ?: defaults.serviceNumber,
            simSubscriptionId = preferences[SIM_SUBSCRIPTION_ID_KEY] ?: defaults.simSubscriptionId,
            couponScanEnabled = preferences[COUPON_SCAN_KEY] ?: defaults.couponScanEnabled,
        )
    }

    suspend fun setAlias(alias: String) = set(ALIAS_KEY, alias.trim())

    suspend fun setServiceNumber(number: String) = set(SERVICE_NUMBER_KEY, number.trim())

    suspend fun setSimSubscriptionId(id: Int) = set(SIM_SUBSCRIPTION_ID_KEY, id)

    suspend fun setCouponScanEnabled(enabled: Boolean) = set(COUPON_SCAN_KEY, enabled)

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
}
