package xyz.ggeorge.fisesms

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import timber.log.Timber
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.database.AppDatabase
import xyz.ggeorge.fisesms.data.settings.SettingsRepository
import xyz.ggeorge.fisesms.framework.logger.ReleaseTree
import xyz.ggeorge.fisesms.framework.notifications.FiseNotificationHelper
import xyz.ggeorge.agent.VoiceAgent
import xyz.ggeorge.agent.VoiceCredential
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

    /** Null si no hay clave: entonces la función de voz no aparece. */
    val voiceAgent: VoiceAgent? by lazy {
        BuildConfig.GEMINI_API_KEY.takeIf { it.isNotEmpty() }
            ?.let { key -> GeminiVoiceAgent { VoiceCredential.ApiKey(key) } }
    }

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
