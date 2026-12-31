package app.stigler.core.io

import app.stigler.core.io.FoodsJson.putFoods
import app.stigler.core.io.FoodsJson.putTargets
import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.workout.Routine
import app.stigler.core.xp.XpEvent
import app.stigler.core.xp.XpReason
import app.stigler.core.model.Allergen
import app.stigler.core.model.FoodGroup
import app.stigler.core.profile.Goal
import app.stigler.core.profile.MenuStyle
import app.stigler.core.profile.Sex
import java.time.LocalDate
import kotlinx.serialization.json.putJsonObject
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Tudo o que o app guarda. Datas como "AAAA-MM-DD". */
data class Backup(
    val exportedAt: String,
    val appVersion: String,
    val foods: List<Food>,
    val targets: List<NutrientConstraint>,
    val banned: Set<String>,
    val routine: Routine?,
    val menu: List<BackupMenuItem>,
    val sessions: List<BackupSession>,
    val weights: List<BackupWeight>,
    val xp: List<XpEvent>,
    /** Respostas do onboarding. `null` = backup antigo, sem perfil. */
    val profile: BackupProfile? = null,
)

/** Respostas do onboarding. Campo `null` = não respondido. [done] = onboarding terminado. */
data class BackupProfile(
    val weightKg: Double?,
    val heightCm: Double?,
    val birthDate: String?,
    val sex: Sex?,
    val goal: Goal?,
    val trainingDays: Int?,
    val allergens: Set<Allergen>,
    val avoidedGroups: Set<FoodGroup>,
    val done: Boolean,
    /** `null` = não escolhido (equilibrado). */
    val menuStyle: MenuStyle? = null,
    /**
     * Refeições que a pessoa faz. `null` = backup de antes de existir a escolha: valem almoço,
     * lanche e jantar ([Meal.LEGACY]), que são as do cardápio que ele traz.
     */
    val meals: Set<Meal>? = null,
) {
    /** As refeições que valem ao restaurar este perfil. */
    val mealsOrLegacy: Set<Meal> get() = if (meals == null) Meal.LEGACY else Meal.selection(meals)
}

data class BackupMenuItem(
    val date: String,
    val foodId: String,
    val meal: Meal,
    val portions: Double,
    val locked: Boolean,
    val eaten: Boolean,
)

data class BackupSession(val date: String, val workoutId: String, val finished: Boolean, val sets: List<BackupSet>)

data class BackupSet(val exerciseId: String, val index: Int, val loadKg: Double?, val reps: Int, val rir: Int?)

data class BackupWeight(val date: String, val kg: Double)

/** Formato `stigler.backup` (ver docs/formatos.md). */
object BackupJson {
    const val VERSION = 1
    private const val FORMAT = "stigler.backup"

    fun decode(text: String): ImportResult<Backup> = decodeDocument(text, FORMAT, VERSION) { root, warnings ->
        Backup(
            exportedAt = root.optString("exportado_em") ?: root.bad("exportado_em", "é obrigatório"),
            appVersion = root.optString("versao_app") ?: root.bad("versao_app", "é obrigatório"),
            foods = FoodsJson.readFoods(root, false, warnings),
            targets = FoodsJson.readTargets(root, warnings),
            banned = (root.optStrings("banidos") ?: root.bad("banidos", "é obrigatório")).toSet(),
            routine = root.optObject("ficha")?.let { RoutineJson.read(it, warnings) },
            menu = root.objects("cardapio", "item do cardápio").map { node ->
                BackupMenuItem(
                    date = node.date("data"),
                    foodId = node.string("alimento"),
                    meal = FoodsJson.readMeal(node, "refeicao", node.string("refeicao")),
                    portions = node.number("porcoes"),
                    locked = node.boolean("travado"),
                    eaten = node.boolean("comido"),
                )
            },
            sessions = root.objects("sessoes", "sessão").map { node ->
                BackupSession(
                    date = node.date("data"),
                    workoutId = node.string("treino"),
                    finished = node.boolean("terminada"),
                    sets = node.objects("series", "série").map { set ->
                        BackupSet(
                            exerciseId = set.string("exercicio"),
                            index = set.int("indice"),
                            loadKg = set.optNumber("carga_kg"),
                            reps = set.int("repeticoes"),
                            rir = set.optInt("rir"),
                        )
                    },
                )
            },
            weights = root.objects("pesos", "peso").map { BackupWeight(it.date("data"), it.positive("kg")) },
            xp = root.objects("xp", "registro de xp").mapNotNull { node ->
                val name = node.string("motivo")
                val reason = XpReason.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                val date = LocalDate.parse(node.date("data"))
                if (reason == null) {
                    warnings.add("${node.where}: motivo de XP desconhecido \"$name\", ignorado.")
                }
                reason?.let { XpEvent(date, it) }
            },
            profile = root.optObject("perfil")?.let { node ->
                fun <T : Enum<T>> one(key: String, all: List<T>): T? = node.optString(key)?.let { text ->
                    all.firstOrNull { it.name.equals(text.trim(), ignoreCase = true) }
                        ?: null.also { warnings.add("${node.where}: valor desconhecido \"$text\" em \"$key\", ignorado.") }
                }
                fun <T : Enum<T>> many(key: String, all: List<T>): Set<T> = node.optStrings(key).orEmpty().mapNotNull { text ->
                    all.firstOrNull { it.name.equals(text.trim(), ignoreCase = true) }
                        ?: null.also { warnings.add("${node.where}: valor desconhecido \"$text\" em \"$key\", ignorado.") }
                }.toSet()
                BackupProfile(
                    weightKg = node.optNumber("peso_kg"),
                    heightCm = node.optNumber("altura_cm"),
                    birthDate = node.optString("nascimento")?.also { node.date("nascimento") },
                    sex = one("sexo", Sex.entries),
                    goal = one("objetivo", Goal.entries),
                    trainingDays = node.optInt("dias_treino"),
                    allergens = many("alergias", Allergen.entries),
                    avoidedGroups = many("nao_come", FoodGroup.entries),
                    done = node.optBoolean("concluido") ?: true,
                    menuStyle = one("estilo", MenuStyle.entries),
                    meals = node.optStrings("refeicoes")?.let { many("refeicoes", Meal.entries) },
                )
            },
        )
    }

    fun encode(backup: Backup): String = write(
        buildJsonObject {
            put("formato", FORMAT)
            put("versao", VERSION)
            put("exportado_em", backup.exportedAt)
            put("versao_app", backup.appVersion)
            putFoods(backup.foods, false)
            putTargets(backup.targets)
            putJsonArray("banidos") { backup.banned.sorted().forEach { add(it) } }
            put("ficha", backup.routine?.let { RoutineJson.toJson(it) } ?: JsonNull)
            putJsonArray("cardapio") {
                backup.menu.forEach {
                    addJsonObject {
                        put("data", it.date)
                        put("alimento", it.foodId)
                        put("refeicao", FoodsJson.mealKey(it.meal))
                        put("porcoes", it.portions)
                        put("travado", it.locked)
                        put("comido", it.eaten)
                    }
                }
            }
            putJsonArray("sessoes") {
                backup.sessions.forEach { session ->
                    addJsonObject {
                        put("data", session.date)
                        put("treino", session.workoutId)
                        put("terminada", session.finished)
                        putJsonArray("series") {
                            session.sets.forEach {
                                addJsonObject {
                                    put("exercicio", it.exerciseId)
                                    put("indice", it.index)
                                    put("carga_kg", it.loadKg)
                                    put("repeticoes", it.reps)
                                    put("rir", it.rir)
                                }
                            }
                        }
                    }
                }
            }
            putJsonArray("pesos") {
                backup.weights.forEach {
                    addJsonObject {
                        put("data", it.date)
                        put("kg", it.kg)
                    }
                }
            }
            putJsonArray("xp") {
                backup.xp.forEach {
                    addJsonObject {
                        put("data", it.date.toString())
                        put("motivo", it.reason.name.lowercase())
                    }
                }
            }
            backup.profile?.let { profile ->
                putJsonObject("perfil") {
                    put("peso_kg", profile.weightKg)
                    put("altura_cm", profile.heightCm)
                    put("nascimento", profile.birthDate)
                    put("sexo", profile.sex?.name?.lowercase())
                    put("objetivo", profile.goal?.name?.lowercase())
                    put("dias_treino", profile.trainingDays)
                    putJsonArray("alergias") { Allergen.entries.filter { it in profile.allergens }.forEach { add(it.name.lowercase()) } }
                    putJsonArray("nao_come") { FoodGroup.entries.filter { it in profile.avoidedGroups }.forEach { add(it.name.lowercase()) } }
                    put("concluido", profile.done)
                    profile.menuStyle?.let { put("estilo", it.name.lowercase()) }
                    profile.meals?.let { meals -> putJsonArray("refeicoes") { Meal.entries.filter { it in meals }.forEach { add(FoodsJson.mealKey(it)) } } }
                }
            }
        },
    )

    private fun Node.date(key: String): String {
        val text = string(key)
        try {
            LocalDate.parse(text)
        } catch (e: DateTimeParseException) {
            bad(key, "data inválida \"$text\" (use AAAA-MM-DD)")
        }
        return text
    }
}
