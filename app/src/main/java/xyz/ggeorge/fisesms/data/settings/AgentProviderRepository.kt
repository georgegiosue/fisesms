package xyz.ggeorge.fisesms.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import timber.log.Timber
import xyz.ggeorge.agent.VoiceProvider

/** Aparte de los demás ajustes: así las claves no viajan con ellos ni las puede leer el agente. */
val Context.agentDataStore: DataStore<Preferences> by preferencesDataStore(name = "agent")

enum class AgentKeySource { NONE, BUILT_IN, SAVED }

/** Un proveedor que la app sabe usar. Dice si tiene clave, nunca cuál es. */
data class AgentProviderOption(
    val provider: VoiceProvider,
    val key: AgentKeySource = AgentKeySource.NONE,
    val isSelected: Boolean = false
)

/**
 * Qué proveedor de voz se usa y la clave de cada uno. Manda la clave que el usuario guarda en Ajustes,
 * cifrada; si no hay, se usa la que trae la app ([builtIn], por id), que solo existe en debug.
 */
class AgentProviderRepository(
    private val store: DataStore<Preferences>,
    private val cipher: SecretCipher,
    private val providers: List<VoiceProvider>,
    private val builtIn: Map<String, String>
) {
    private companion object {
        val SELECTED = stringPreferencesKey("provider")
        fun secret(id: String) = stringPreferencesKey("secret_$id")
    }

    /** Siempre hay uno elegido: el primero, si no se eligió o el elegido ya no existe. */
    val options: Flow<List<AgentProviderOption>> = store.data.map { preferences ->
        val selected = providers.find { it.id == preferences[SELECTED] } ?: providers.first()
        providers.map {
            val source = when {
                preferences.savedKey(it.id) != null -> AgentKeySource.SAVED
                builtInKey(it.id) != null -> AgentKeySource.BUILT_IN
                else -> AgentKeySource.NONE
            }
            AgentProviderOption(it, source, isSelected = it == selected)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** Null si no hay ninguna. */
    suspend fun key(id: String): String? = withContext(Dispatchers.IO) {
        store.data.first().savedKey(id) ?: builtInKey(id)
    }

    /**
     * Elige el proveedor [id]. [key] es su clave: null conserva la que hubiera y vacía la quita.
     * Devuelve false, sin cambiar nada, si el teléfono no pudo cifrarla: sin cifrar no se guarda.
     */
    suspend fun select(id: String, key: String? = null): Boolean = withContext(Dispatchers.IO) {
        try {
            val secret = key?.trim()?.ifEmpty { null }?.let(cipher::encrypt)
            store.edit {
                it[SELECTED] = id
                if (secret != null) it[secret(id)] = secret
                else if (key != null) it.remove(secret(id))
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("AgentProvider").e("No se pudo guardar la clave: %s", e.javaClass.simpleName)
            false
        }
    }

    private fun builtInKey(id: String) = builtIn[id]?.ifEmpty { null }

    /** Android puede perder la llave de cifrado; entonces es como si no hubiera clave. */
    private fun Preferences.savedKey(id: String): String? = this[secret(id)]?.let {
        try {
            cipher.decrypt(it)
        } catch (e: Exception) {
            Timber.tag("AgentProvider").w("No se pudo leer la clave: %s", e.javaClass.simpleName)
            null
        }
    }
}
