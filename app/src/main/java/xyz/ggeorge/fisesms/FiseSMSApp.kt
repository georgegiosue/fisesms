package xyz.ggeorge.fisesms

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import timber.log.Timber
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.database.AppDatabase
import xyz.ggeorge.fisesms.data.settings.AgentKeySource
import xyz.ggeorge.fisesms.data.settings.AgentLogRepository
import xyz.ggeorge.fisesms.data.settings.AgentProviderRepository
import xyz.ggeorge.fisesms.data.settings.KeystoreCipher
import xyz.ggeorge.fisesms.data.settings.SettingsRepository
import xyz.ggeorge.fisesms.data.settings.agentDataStore
import xyz.ggeorge.fisesms.data.settings.agentLogDataStore
import xyz.ggeorge.fisesms.framework.logger.ReleaseTree
import xyz.ggeorge.fisesms.framework.notifications.FiseNotificationHelper
import xyz.ggeorge.fisesms.framework.ui.lib.networkKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import xyz.ggeorge.agent.VoiceAgent
import xyz.ggeorge.agent.VoiceCredential
import xyz.ggeorge.agent.VoiceProvider
import xyz.ggeorge.agent.gemini.GeminiVoiceAgent

class FiseSMSApp : Application() {

    private val db by lazy {
        Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "fise_db"
        )
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5
            )
            .build()
    }

    val fiseRepository by lazy { FiseRepository(db.fiseDao) }

    val settingsRepository by lazy { SettingsRepository(applicationContext) }

    val agentProviderRepository by lazy {
        AgentProviderRepository(
            agentDataStore, KeystoreCipher(),
            providers = listOf(GeminiVoiceAgent.PROVIDER),
            builtIn = mapOf(GeminiVoiceAgent.PROVIDER.id to BuildConfig.GEMINI_API_KEY)
        )
    }

    val agentLogRepository by lazy {
        AgentLogRepository(agentLogDataStore, applicationScope, network = { networkKind(this) })
    }

    /** Uno por cada proveedor de [agentProviderRepository]. */
    private val voiceAgents: List<VoiceAgent> by lazy {
        listOf(GeminiVoiceAgent { credential(GeminiVoiceAgent.PROVIDER) })
    }

    /** El del proveedor elegido; null si le falta la clave. */
    val voiceAgent: Flow<VoiceAgent?> by lazy {
        agentProviderRepository.options.map { options ->
            val selected = options.first { it.isSelected }
            voiceAgents.find { it.provider == selected.provider }.takeIf { selected.key != AgentKeySource.NONE }
        }
    }

    /** Se pide al abrir cada conversación, así que cambiarla en Ajustes vale al momento. */
    private suspend fun credential(provider: VoiceProvider) = VoiceCredential.ApiKey(
        checkNotNull(agentProviderRepository.key(provider.id)) { "Falta la clave" }
    )

    /** Para trabajo que no depende de ninguna pantalla, como guardar un SMS recibido. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()

        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        } else {
            Timber.plant(ReleaseTree())
        }

        FiseNotificationHelper.createChannel(this)
    }
}
