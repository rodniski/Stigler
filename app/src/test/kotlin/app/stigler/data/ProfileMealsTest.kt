package app.stigler.data

import app.stigler.core.model.Meal
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/** As refeições do perfil como o banco guarda. A migração de verdade roda em MigracaoRefeicoesTest (-Pcapturas). */
class ProfileMealsTest {
    private fun names(meals: Set<Meal>) = Meal.entries.filter { it in meals }.joinToString(",") { it.name }

    @Test
    fun constantesDoBancoBatemComONucleo() {
        assertEquals(names(Meal.LEGACY), ProfileEntity.LEGACY_MEALS)
        assertEquals(names(Meal.DEFAULT), ProfileEntity.DEFAULT_MEALS)
        // Perfil novo nasce com o café da manhã; o de antes continua com as três.
        assertEquals(ProfileEntity.DEFAULT_MEALS, ProfileEntity().meals)
    }

    @Test
    fun esquemaNovoDaAsTresRefeicoesDeAntesAQuemJaTinhaPerfil() {
        val dir = File("schemas/app.stigler.data.StiglerDatabase")
        // O comando que cria a tabela do perfil em cada versão do esquema.
        fun profileTable(version: Int) = File(dir, "$version.json").readLines().single { "createSql" in it && "`trainingDays`" in it }
        assertTrue("`meals`" !in profileTable(4), "a versão 4 não tinha a coluna")
        // A coluna entra na migração automática com este padrão, que vale para as linhas antigas.
        assertTrue("`meals` TEXT NOT NULL DEFAULT '${ProfileEntity.LEGACY_MEALS}'" in profileTable(5), profileTable(5))
        assertEquals("ALMOCO,LANCHE,JANTAR", ProfileEntity.LEGACY_MEALS)
    }
}
