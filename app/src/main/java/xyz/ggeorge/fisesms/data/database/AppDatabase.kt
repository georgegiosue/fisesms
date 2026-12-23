package xyz.ggeorge.fisesms.data.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import xyz.ggeorge.core.util.FiseStateResolver
import xyz.ggeorge.fisesms.data.dao.FiseDao
import xyz.ggeorge.fisesms.data.entities.AwaitingReplyEntity
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import xyz.ggeorge.fisesms.data.entities.UnmatchedRejectionEntity

@Database(
    entities = [
        FiseEntity::class,
        ProcessingResultEntity::class,
        BalanceEntity::class,
        AwaitingReplyEntity::class,
        UnmatchedRejectionEntity::class
    ],
    version = 5
)
abstract class AppDatabase : RoomDatabase() {

    abstract val fiseDao: FiseDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `processing_result` (
                        `id` INTEGER NOT NULL PRIMARY KEY,
                        `state` TEXT NOT NULL,
                        `smsBody` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /** El saldo pasa a tener historial; el último que se conocía es su primer punto. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `balance` (
                        `amount` REAL NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL
                    )
                    """.trimIndent()
                )
                // Se busca por estado y no por id: las primeras versiones guardaban el saldo en la
                // fila del vale.
                db.query(
                    "SELECT smsBody, timestamp FROM processing_result " +
                            "WHERE state = 'CHECK_BALANCE' ORDER BY timestamp"
                ).use { rows ->
                    while (rows.moveToNext()) {
                        val amount = FiseStateResolver.balanceAmount(rows.getString(0)) ?: continue
                        db.execSQL(
                            "INSERT INTO balance (amount, timestamp) VALUES (?, ?)",
                            arrayOf<Any>(amount, rows.getLong(1))
                        )
                    }
                }
                db.execSQL("DELETE FROM processing_result WHERE state = 'CHECK_BALANCE'")
            }
        }

        /** La respuesta guarda también el vale enviado. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // En las primeras versiones la fila 2 era el saldo; ahora es el vale en espera.
                db.execSQL("DELETE FROM processing_result WHERE id = 2")
                db.execSQL("ALTER TABLE `processing_result` ADD COLUMN `dni` TEXT")
                db.execSQL("ALTER TABLE `processing_result` ADD COLUMN `code` TEXT")
            }
        }

        /** Puede haber varios vales en espera, y una respuesta que no se sabe de cuál es. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `awaiting_reply` (
                        `dni` TEXT NOT NULL,
                        `code` TEXT NOT NULL,
                        `sentAt` INTEGER NOT NULL,
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `unmatched_rejection` (
                        `receivedAt` INTEGER NOT NULL,
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `processing_result` ADD COLUMN `candidates` TEXT")
                db.execSQL("ALTER TABLE `processing_result` ADD COLUMN `isSettled` INTEGER NOT NULL DEFAULT 0")
                // El vale en espera era la fila 2 de esta tabla.
                db.execSQL(
                    "INSERT INTO awaiting_reply (dni, code, sentAt) SELECT dni, code, timestamp " +
                            "FROM processing_result WHERE id = 2 AND dni IS NOT NULL AND code IS NOT NULL"
                )
                db.execSQL("DELETE FROM processing_result WHERE id = 2")
            }
        }
    }
}
