package app.stigler.data

import androidx.room3.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.stigler.core.model.Meal
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Migração 4 → 5 de verdade: cria um banco como a versão 4 criava (pelo esquema versionado),
 * com um perfil e um cardápio fictícios, e abre com o app de agora. Roda só com -Pcapturas,
 * porque precisa do SQLite do Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MigracaoRefeicoesTest {
    private fun SQLiteConnection.run(sql: String) = prepare(sql).use { it.step() }

    @Test
    fun quemJaUsavaOAppFicaComAlmocoLancheEJantar() {
        val context = RuntimeEnvironment.getApplication()
        val file = context.getDatabasePath("migracao-refeicoes.db")
        file.parentFile?.mkdirs()
        file.delete()

        val schema = JSONObject(File("schemas/app.stigler.data.StiglerDatabase/4.json").readText()).getJSONObject("database")
        assertEquals(4, schema.getInt("version"))
        val old = AndroidSQLiteDriver().open(file.absolutePath)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val table = entity.getString("tableName")
            old.run(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = entity.optJSONArray("indices")
            for (j in 0 until (indices?.length() ?: 0)) old.run(indices!!.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) old.run(setup.getString(i))
        old.run("INSERT INTO profile (id, weightKg, trainingDays, allergens, avoidedGroups, done) VALUES (1, 100.0, 3, '', '', 1)")
        old.run("INSERT INTO menu_items (date, foodId, meal, portions, grams, cost, locked, eaten) VALUES ('2000-01-01', 'ex_pao', 'LANCHE', 1.0, 50.0, 0.9, 0, 0)")
        old.run("PRAGMA user_version = 4")
        old.close()

        val db = Room.databaseBuilder<StiglerDatabase>(context, file.absolutePath).setDriver(AndroidSQLiteDriver()).build()
        try {
            val repo = StiglerRepository(db, appVersion = "teste")
            val profile = runBlocking { db.stiglerDao().profile() }
            assertNotNull(profile)
            // O perfil antigo ganha as três refeições de antes, e o resto dele fica como estava.
            assertEquals("ALMOCO,LANCHE,JANTAR", profile!!.meals)
            assertEquals(Meal.LEGACY, repo.toProfile(profile).meals)
            assertEquals(100.0, profile.weightKg!!, 1e-9)
            assertEquals(true, profile.done)
            // O cardápio que já existia continua lá, na refeição em que estava.
            assertEquals(listOf("LANCHE"), runBlocking { db.stiglerDao().allMenu() }.map { it.meal })
            // Trocar as refeições grava a escolha nova; menos de duas não grava.
            assertEquals(false, runBlocking { repo.setMeals(setOf(Meal.CEIA)) })
            assertEquals(true, runBlocking { repo.setMeals(setOf(Meal.JANTAR, Meal.CAFE)) })
            assertEquals("CAFE,JANTAR", runBlocking { db.stiglerDao().profile() }!!.meals)
        } finally {
            db.close()
            file.delete()
        }
    }
}
