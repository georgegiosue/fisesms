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
import xyz.ggeorge.core.domain.FiseAgent
import xyz.ggeorge.core.domain.state.FiseState

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    val alias: String = Fise.DEFAULT_ALIAS,
    val serviceNumber: String = Fise.DEFAULT_SERVICE_NUMBER,
    val simSubscriptionId: Int = DEFAULT_SIM,
    val couponScanEnabled: Boolean = false,
    /** DNI o RUC del usuario; vacío si no lo ha indicado. */
    val agentDocument: String = "",
    /** Pide el saldo solo cada vez que FISE confirma un vale. Cuesta un SMS más por canje. */
    val checkBalanceAfterRedeem: Boolean = false,
) {
    /** Sirve para saber si un vale ya usado lo canjeó el propio usuario u otro agente. */
    val agent: FiseAgent? get() = FiseAgent.from(agentDocument)

    fun shouldCheckBalanceAfter(reply: FiseState): Boolean =
        checkBalanceAfterRedeem && reply == FiseState.PROCESSED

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
        val AGENT_DOCUMENT_KEY = stringPreferencesKey("agent_document")
        val CHECK_BALANCE_AFTER_REDEEM_KEY = booleanPreferencesKey("check_balance_after_redeem")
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
            agentDocument = preferences[AGENT_DOCUMENT_KEY] ?: defaults.agentDocument,
            checkBalanceAfterRedeem = preferences[CHECK_BALANCE_AFTER_REDEEM_KEY]
                ?: defaults.checkBalanceAfterRedeem,
        )
    }

    suspend fun setAlias(alias: String) = set(ALIAS_KEY, alias.trim())

    suspend fun setServiceNumber(number: String) = set(SERVICE_NUMBER_KEY, number.trim())

    suspend fun setAgentDocument(document: String) = set(AGENT_DOCUMENT_KEY, document.trim())

    suspend fun setSimSubscriptionId(id: Int) = set(SIM_SUBSCRIPTION_ID_KEY, id)

    suspend fun setCouponScanEnabled(enabled: Boolean) = set(COUPON_SCAN_KEY, enabled)

    suspend fun setCheckBalanceAfterRedeem(enabled: Boolean) =
        set(CHECK_BALANCE_AFTER_REDEEM_KEY, enabled)

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
}
