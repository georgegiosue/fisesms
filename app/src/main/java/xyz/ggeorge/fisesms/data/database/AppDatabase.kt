package xyz.ggeorge.fisesms.data.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import xyz.ggeorge.core.util.FiseStateResolver
import xyz.ggeorge.fisesms.data.dao.FiseDao
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity

@Database(
    entities = [FiseEntity::class, ProcessingResultEntity::class, BalanceEntity::class],
    version = 4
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
    }
}
