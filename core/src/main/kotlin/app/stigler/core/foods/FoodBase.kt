package app.stigler.core.foods

import app.stigler.core.io.FoodsJson
import app.stigler.core.io.ImportResult
import app.stigler.core.model.Food

/**
 * Base de alimentos que vem dentro do app, para gerar cardápio sem importar nada.
 *
 * A composição nutricional vem de duas fontes, indicadas em cada item ([Food.source]): o USDA
 * FoodData Central (SR Legacy, abril de 2018), de domínio público, e a TACO, 4ª edição
 * (NEPA/Unicamp, 2011), que permite reprodução com citação da fonte. Nomes em português, grupos,
 * alergênicos, porções e limites são do projeto, e os preços são ESTIMATIVAS
 * ([Food.priceEstimated]). O arquivo é gerado por `tools/base-alimentos/gera.py`; não é editado
 * à mão.
 */
object FoodBase {
    const val SOURCE_NAME = "USDA FoodData Central, SR Legacy"
    const val SOURCE_LICENSE = "Domínio público (CC0 1.0)"
    const val SOURCE_URL = "https://fdc.nal.usda.gov/"

    /** Citação sugerida pela USDA, como está na página do FoodData Central. */
    const val SOURCE_CITATION =
        "U.S. Department of Agriculture, Agricultural Research Service, Beltsville Human Nutrition " +
            "Research Center. FoodData Central. [Internet]. [cited (enter date)]. Available from " +
            "https://fdc.nal.usda.gov/."

    const val TACO_NAME = "TACO, 4ª edição (NEPA/Unicamp, 2011)"
    const val TACO_LICENSE = "Reprodução permitida com citação da fonte"
    const val TACO_URL =
        "https://nepa.unicamp.br/wp-content/uploads/sites/27/2023/10/" +
            "taco_4_edicao_ampliada_e_revisada.pdf"

    /** Texto para o app mostrar junto dos alimentos da base. */
    val sourceNote: String =
        "Composição nutricional, com a fonte indicada em cada alimento: $SOURCE_NAME (abril de " +
            "2018), de domínio público (CC0 1.0), $SOURCE_URL; e $TACO_NAME, reprodução permitida " +
            "com citação da fonte, https://nepa.unicamp.br/. Os nomes em português e a " +
            "correspondência com os alimentos brasileiros são do Stigler e podem ser " +
            "aproximados. Os preços são estimativas até você informar os seus."

    private const val RESOURCE = "/alimentos/base.json"

    private val foods: List<Food> by lazy { read() }

    /**
     * Alimentos da base, na ordem do arquivo. Todos têm [Food.source], [Food.group], preço
     * estimado e rendimento.
     *
     * @throws IllegalStateException se o recurso faltar ou estiver inválido (erro de programação,
     *   não de uso: o arquivo vai dentro do app).
     */
    fun load(): List<Food> = foods

    private fun read(): List<Food> {
        val stream = FoodBase::class.java.getResourceAsStream(RESOURCE)
            ?: error("Base de alimentos não encontrada no app (recurso $RESOURCE).")
        val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
        val file = when (val result = FoodsJson.decode(text)) {
            is ImportResult.Error -> error("Base de alimentos inválida ($RESOURCE): ${result.message}")
            is ImportResult.Ok -> {
                // Aviso aqui é dado ignorado (grupo ou alergênico com grafia errada, item sem preço).
                check(result.warnings.isEmpty()) {
                    "Base de alimentos com avisos ($RESOURCE): ${result.warnings.joinToString(" ")}"
                }
                result.value
            }
        }
        check(!file.example) { "A base de alimentos ($RESOURCE) está marcada como exemplo." }
        check(file.foods.isNotEmpty()) { "A base de alimentos ($RESOURCE) está vazia." }
        for (food in file.foods) {
            check(food.source != null && food.group != null && food.yieldFactor != null && food.priceEstimated) {
                "Alimento \"${food.id}\" da base ($RESOURCE) sem fonte, grupo, rendimento ou marca de preço estimado."
            }
        }
        return file.foods
    }
}
