package app.stigler.data

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

// Sem migração destrutiva: os dados nunca podem ser apagados em silêncio.
// O esquema de cada versão fica em app/schemas e serve de base para as migrações.
@Database(entities = [SolveRunEntity::class], version = 1, exportSchema = true)
abstract class StiglerDatabase : RoomDatabase() {
    abstract fun solveRunDao(): SolveRunDao

    companion object {
        const val FILE_NAME = "stigler.db"

        fun create(context: Context): StiglerDatabase =
            Room.databaseBuilder<StiglerDatabase>(
                context = context.applicationContext,
                name = context.applicationContext.getDatabasePath(FILE_NAME).absolutePath,
            )
                .setDriver(BundledSQLiteDriver())
                .build()
    }
}
