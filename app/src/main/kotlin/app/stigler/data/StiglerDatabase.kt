package app.stigler.data

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

// Sem migração destrutiva: os dados nunca podem ser apagados em silêncio.
// O esquema de cada versão fica em app/schemas e serve de base para as migrações.
@Database(
    entities = [
        SolveRunEntity::class,
        FoodEntity::class,
        FoodNutrientEntity::class,
        TargetEntity::class,
        LockEntity::class,
        MenuItemEntity::class,
        RoutineEntity::class,
        SessionEntity::class,
        SetEntity::class,
        WeightEntity::class,
        XpEntity::class,
        ProfileEntity::class,
    ],
    version = 5,
    exportSchema = true,
    // 1 → 2 só cria tabelas novas; a tabela da Fase 1 fica como está.
    // 2 → 3 cria a tabela do perfil e colunas novas, com valor padrão, em alimentos.
    // 4 → 5 cria a coluna das refeições que a pessoa faz; quem já tinha perfil fica com almoço,
    // lanche e jantar, que é o padrão da coluna.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
    ],
)
abstract class StiglerDatabase : RoomDatabase() {
    abstract fun solveRunDao(): SolveRunDao

    abstract fun stiglerDao(): StiglerDao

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
