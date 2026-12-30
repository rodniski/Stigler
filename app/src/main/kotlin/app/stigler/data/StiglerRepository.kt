package app.stigler.data

import androidx.room3.withWriteTransaction
import app.stigler.core.io.Backup
import app.stigler.core.io.BackupJson
import app.stigler.core.io.BackupMenuItem
import app.stigler.core.io.BackupSession
import app.stigler.core.io.BackupSet
import app.stigler.core.io.BackupWeight
import app.stigler.core.io.FoodsFile
import app.stigler.core.io.FoodsJson
import app.stigler.core.io.ImportResult
import app.stigler.core.io.RoutineJson
import app.stigler.core.menu.DayProgress
import app.stigler.core.menu.MenuGenerator
import app.stigler.core.menu.MenuRequest
import app.stigler.core.menu.MenuResult
import app.stigler.core.model.Allergen
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.FoodSource
import app.stigler.core.model.Meal
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.sample.SampleData
import app.stigler.core.solver.DietSolver
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.OjAlgoDietSolver
import app.stigler.core.workout.Routine
import app.stigler.core.workout.SetLog
import app.stigler.core.xp.DayFacts
import app.stigler.core.xp.XpEvent
import app.stigler.core.xp.XpReason
import app.stigler.core.xp.XpRules
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Resultado de uma importação, já em texto para a tela. */
sealed interface ImportOutcome {
    data class Done(val message: String, val warnings: List<String>) : ImportOutcome

    data class Rejected(val message: String) : ImportOutcome
}

/** Resultado de gerar o cardápio de vários dias. */
data class GenerateOutcome(
    val generatedDays: Int,
    val keptDays: Int,
    val infeasibleDays: Int,
    val failure: String?,
    val skippedNoPrice: List<String>,
) {
    val ok: Boolean get() = failure == null && infeasibleDays == 0 && generatedDays > 0
}

/** Guarda o que existia antes de banir um alimento, para o "Desfazer". */
class BanUndo internal constructor(
    internal val foodId: String,
    internal val lock: LockEntity?,
    internal val menuBefore: Map<String, List<MenuItemEntity>>,
)

/**
 * Única porta de entrada para os dados do app. Tudo fica no aparelho; nada sai dele a não ser
 * pelo backup que o próprio usuário exporta.
 */
class StiglerRepository(
    private val db: StiglerDatabase,
    private val appVersion: String,
    private val solver: DietSolver = OjAlgoDietSolver(),
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    private val dao = db.stiglerDao()
    private val generator = MenuGenerator(solver)

    /** Folga de custo aceita pelo gerador (0.03 = 3%). */
    @Volatile
    var optimalityTolerance: Double = 0.03

    // ---------------------------------------------------------------- leitura

    val foods: Flow<List<Food>> =
        combine(dao.observeFoods(), dao.observeFoodNutrients()) { foods, nutrients -> toFoods(foods, nutrients) }

    val bannedIds: Flow<Set<String>> =
        dao.observeFoods().map { list -> list.filter { it.banned }.map { it.id }.toSet() }

    val targets: Flow<List<NutrientConstraint>> = dao.observeTargets().map { it.map(::toConstraint) }

    val locks: Flow<Map<String, Double>> = dao.observeLocks().map { list -> list.associate { it.foodId to it.portions } }

    val routine: Flow<Routine?> = dao.observeRoutine().map { it?.let(::decodeRoutine) }

    val weights: Flow<List<WeightEntity>> = dao.observeWeights()

    val xp: Flow<List<XpEvent>> = dao.observeXp().map { list -> list.mapNotNull(::toXpEvent) }

    fun menu(from: LocalDate, to: LocalDate): Flow<List<MenuItemEntity>> = dao.observeMenu(from.toString(), to.toString())

    fun sessions(from: LocalDate, to: LocalDate): Flow<List<SessionEntity>> =
        dao.observeSessions(from.toString(), to.toString())

    fun sets(sessionId: Long): Flow<List<SetEntity>> = dao.observeSets(sessionId)

    // ------------------------------------------------------------- importação

    /** Lê um JSON do usuário e descobre o formato pelo campo `formato`. */
    suspend fun importText(text: String): ImportOutcome = withContext(Dispatchers.Default) {
        val format = FORMAT_REGEX.find(text)?.groupValues?.get(1)
        when (format) {
            "stigler.alimentos" -> when (val r = FoodsJson.decode(text)) {
                is ImportResult.Ok -> {
                    replaceFoods(r.value)
                    ImportOutcome.Done(
                        "${r.value.foods.size} alimentos e ${r.value.targets.size} metas importados." +
                            if (r.value.example) " São dados de exemplo." else "",
                        r.warnings,
                    )
                }
                is ImportResult.Error -> ImportOutcome.Rejected(r.message)
            }
            "stigler.ficha" -> when (val r = RoutineJson.decode(text)) {
                is ImportResult.Ok -> {
                    replaceRoutine(r.value)
                    ImportOutcome.Done("Ficha \"${r.value.name}\" importada: ${r.value.workouts.size} treinos.", r.warnings)
                }
                is ImportResult.Error -> ImportOutcome.Rejected(r.message)
            }
            "stigler.backup" -> when (val r = BackupJson.decode(text)) {
                is ImportResult.Ok -> {
                    restore(r.value)
                    ImportOutcome.Done("Backup de ${r.value.exportedAt.take(10)} restaurado.", r.warnings)
                }
                is ImportResult.Error -> ImportOutcome.Rejected(r.message)
            }
            null -> ImportOutcome.Rejected("Não achei o campo \"formato\". O arquivo é um JSON do Stigler?")
            else -> ImportOutcome.Rejected("Formato \"$format\" não é conhecido por esta versão do app.")
        }
    }

    /** Carrega os alimentos e a ficha de exemplo (fictícios e marcados como exemplo). */
    suspend fun loadExample() {
        replaceFoods(SampleData.foods)
        replaceRoutine(SampleData.routine)
    }

    suspend fun replaceFoods(file: FoodsFile) {
        db.withWriteTransaction {
            val bannedBefore = dao.foods().filter { it.banned }.map { it.id }.toSet()
            val ids = file.foods.map { it.id }.toSet()
            dao.clearFoods()
            dao.clearFoodNutrients()
            dao.clearTargets()
            dao.insertFoods(
                file.foods.mapIndexed { i, f ->
                    FoodEntity(
                        id = f.id,
                        name = f.name,
                        shortName = f.shortName,
                        portionGrams = f.portionGrams,
                        pricePerPortion = f.pricePerPortion,
                        meals = f.meals.joinToString(",") { it.name },
                        maxPortionsPerDay = f.maxPortionsPerDay,
                        example = f.example || file.example,
                        banned = f.id in bannedBefore,
                        position = i,
                        foodGroup = f.group?.name,
                        allergens = f.allergens.joinToString(",") { it.name },
                        priceEstimated = f.priceEstimated,
                        yieldFactor = f.yieldFactor,
                        sourceName = f.source?.name,
                        sourceItemId = f.source?.itemId,
                        sourceLicense = f.source?.license,
                        sourceUrl = f.source?.url,
                    )
                },
            )
            dao.insertFoodNutrients(
                file.foods.flatMap { f -> f.nutrients.map { (id, v) -> FoodNutrientEntity(f.id, id.value, v) } },
            )
            dao.insertTargets(file.targets.mapIndexed { i, t -> TargetEntity(t.nutrient.value, t.min, t.max, i) })
            dao.locks().filter { it.foodId !in ids }.forEach { dao.deleteLock(it.foodId) }
        }
    }

    suspend fun replaceRoutine(routine: Routine) {
        dao.insertRoutine(RoutineEntity(json = RoutineJson.encode(routine)))
    }

    // --------------------------------------------------------------- cardápio

    /**
     * Gera o cardápio de [days] dias a partir de [start]. Dias que já têm algo comido ficam como
     * estão. Para variar, cada dia evita os dois alimentos mais caros do dia anterior; se isso
     * tornar o dia inviável, tenta de novo sem evitar nada. As metas nunca são afrouxadas.
     */
    suspend fun generate(start: LocalDate = today(), days: Int = 7): GenerateOutcome = withContext(Dispatchers.Default) {
        val foods = toFoods(dao.foods(), dao.foodNutrients())
        val targets = dao.targets().map(::toConstraint)
        if (foods.isEmpty() || targets.isEmpty()) {
            return@withContext GenerateOutcome(0, 0, 0, "Importe alimentos e metas antes de gerar o cardápio.", emptyList())
        }
        val banned = dao.foods().filter { it.banned }.map { it.id }.toSet()
        val locked = dao.locks().associate { it.foodId to it.portions }.filterKeys { it !in banned }
        val existing = dao.menu(start.toString(), start.plusDays(days - 1L).toString()).groupBy { it.date }

        var generated = 0
        var kept = 0
        var infeasible = 0
        var failure: String? = null
        var skipped: List<String> = emptyList()
        var avoid: Set<String> = emptySet()

        for (i in 0 until days) {
            val date = start.plusDays(i.toLong()).toString()
            val current = existing[date].orEmpty()
            if (current.any { it.eaten }) {
                kept++
                avoid = emptySet()
                continue
            }
            fun request(avoiding: Set<String>) = MenuRequest(
                foods = foods,
                targets = targets,
                locked = locked,
                banned = banned,
                avoid = avoiding,
                optimalityTolerance = optimalityTolerance,
                timeLimitMillis = 4_000,
            )
            var result = generator.generate(request(avoid))
            if (result !is MenuResult.Ok && avoid.isNotEmpty()) result = generator.generate(request(emptySet()))
            when (result) {
                is MenuResult.Ok -> {
                    skipped = result.skippedNoPrice
                    db.withWriteTransaction {
                        dao.deleteMenu(date)
                        dao.insertMenu(
                            result.items.map {
                                MenuItemEntity(
                                    date = date,
                                    foodId = it.foodId,
                                    meal = it.meal.name,
                                    portions = it.portions,
                                    grams = it.grams,
                                    cost = it.cost,
                                    locked = it.locked,
                                    eaten = false,
                                )
                            },
                        )
                    }
                    generated++
                    avoid = result.items.filter { !it.locked }
                        .groupBy { it.foodId }
                        .mapValues { (_, v) -> v.sumOf { it.cost } }
                        .entries.sortedByDescending { it.value }
                        .take(2).map { it.key }.toSet()
                }
                is MenuResult.Infeasible -> {
                    skipped = result.skippedNoPrice
                    infeasible++
                    avoid = emptySet()
                }
                is MenuResult.Failed -> {
                    failure = result.message
                    break
                }
            }
        }
        GenerateOutcome(generated, kept, infeasible, failure, skipped)
    }

    suspend fun setEaten(itemId: Long, eaten: Boolean) = dao.setEaten(itemId, eaten)

    suspend fun setMealEaten(date: LocalDate, meal: Meal, eaten: Boolean) = dao.setMealEaten(date.toString(), meal.name, eaten)

    /** Trava o alimento: o gerador mantém pelo menos as porções que ele tem hoje no cardápio. */
    suspend fun lock(foodId: String, date: LocalDate = today()) {
        val portions = dao.menu(date.toString(), date.toString()).filter { it.foodId == foodId }.sumOf { it.portions }
        dao.insertLocks(listOf(LockEntity(foodId, if (portions > 0) portions else 1.0)))
        dao.setMenuLocked(foodId, date.toString(), true)
    }

    suspend fun unlock(foodId: String, date: LocalDate = today()) {
        dao.deleteLock(foodId)
        dao.setMenuLocked(foodId, date.toString(), false)
    }

    /**
     * Bane o alimento: sai das próximas gerações. Os dias de hoje em diante que ainda não têm nada
     * comido são gerados de novo; no dia que já tem algo comido, o alimento só sai do prato.
     */
    suspend fun ban(foodId: String, date: LocalDate = today()): BanUndo {
        val from = date.toString()
        val to = date.plusDays(13).toString()
        val before = dao.menu(from, to).groupBy { it.date }
        val lock = dao.locks().firstOrNull { it.foodId == foodId }
        dao.setBanned(foodId, true)
        dao.deleteLock(foodId)
        before.forEach { (_, items) ->
            if (items.any { it.eaten }) {
                items.filter { it.foodId == foodId && !it.eaten }.forEach { dao.deleteMenuItem(it.id) }
            }
        }
        val affected = before.filter { (_, items) -> items.none { it.eaten } && items.any { it.foodId == foodId } }
        if (affected.isNotEmpty()) generate(date, days = before.keys.size.coerceAtLeast(1))
        return BanUndo(foodId, lock, before)
    }

    suspend fun undoBan(undo: BanUndo) {
        db.withWriteTransaction {
            dao.setBanned(undo.foodId, false)
            undo.lock?.let { dao.insertLocks(listOf(it)) }
            undo.menuBefore.forEach { (date, items) ->
                dao.deleteMenu(date)
                dao.insertMenu(items)
            }
        }
    }

    suspend fun unban(foodId: String) = dao.setBanned(foodId, false)

    // ----------------------------------------------------------------- treino

    /** Sessão de hoje para o treino; cria se ainda não existe. */
    suspend fun sessionFor(workoutId: String, date: LocalDate = today()): SessionEntity {
        dao.session(date.toString(), workoutId)?.let { return it }
        val id = dao.insertSession(SessionEntity(date = date.toString(), workoutId = workoutId, finished = false))
        return SessionEntity(id, date.toString(), workoutId, false)
    }

    suspend fun logSet(sessionId: Long, exerciseId: String, setIndex: Int, loadKg: Double?, reps: Int, rir: Int?) {
        db.withWriteTransaction {
            dao.deleteSet(sessionId, exerciseId, setIndex)
            dao.insertSet(SetEntity(sessionId = sessionId, exerciseId = exerciseId, setIndex = setIndex, loadKg = loadKg, reps = reps, rir = rir))
        }
    }

    suspend fun deleteSet(sessionId: Long, exerciseId: String, setIndex: Int) = dao.deleteSet(sessionId, exerciseId, setIndex)

    suspend fun clearExercise(sessionId: Long, exerciseId: String) = dao.deleteSets(sessionId, exerciseId)

    suspend fun finishSession(sessionId: Long) = dao.finishSession(sessionId)

    /** Séries da última vez que o exercício foi feito, ou `null` se é a primeira vez. */
    suspend fun lastSession(exerciseId: String, beforeSessionId: Long): List<SetLog>? =
        dao.lastSets(exerciseId, beforeSessionId).map { SetLog(it.loadKg, it.reps, it.rir) }.ifEmpty { null }

    // ------------------------------------------------------------------- peso

    suspend fun logWeight(kg: Double, date: LocalDate = today()) = dao.insertWeights(listOf(WeightEntity(date.toString(), kg)))

    suspend fun deleteWeight(date: String) = dao.deleteWeight(date)

    // --------------------------------------------------------------------- XP

    /**
     * Confere o que o dia já rendeu e grava o XP que faltava. Devolve só os eventos novos.
     * Só existem quatro motivos de XP, e nenhum olha para peso corporal ou para comer menos.
     */
    suspend fun syncXp(date: LocalDate = today()): List<XpEvent> {
        val foods = toFoods(dao.foods(), dao.foodNutrients()).associateBy { it.id }
        val targets = dao.targets().map(::toConstraint)
        val menu = dao.menu(date.toString(), date.toString())
        val eaten = menu.filter { it.eaten }.groupBy { it.foodId }.mapValues { (_, v) -> v.sumOf { it.portions } }
        val protein = DayProgress.totals(eaten, foods, targets).firstOrNull { it.nutrient == Nutrients.PROTEIN.id }
        val proteinMin = protein?.min
        val proteinHit = protein != null && proteinMin != null && protein.knownAmount >= proteinMin

        val monday = XpRules.mondayOf(date)
        val weekSessions = dao.sessions(monday.toString(), monday.plusDays(6).toString()).filter { it.finished }
        val routine = dao.routine()?.let(::decodeRoutine)
        val weekClosed = routine != null && routine.workouts.isNotEmpty() &&
            routine.workouts.all { w -> weekSessions.any { it.workoutId == w.id } }

        val facts = DayFacts(
            date = date,
            workoutDone = weekSessions.any { it.date == date.toString() },
            proteinHit = proteinHit,
            allMealsLogged = menu.isNotEmpty() && menu.all { it.eaten },
            weekClosed = weekClosed,
        )
        val granted = dao.xp().mapNotNull(::toXpEvent).toSet()
        val due = XpRules.due(facts, granted)
        if (due.isNotEmpty()) dao.insertXp(due.map { XpEntity(it.date.toString(), it.reason.name) })
        return due
    }

    // ----------------------------------------------------------------- backup

    suspend fun exportBackup(exportedAt: String): String = withContext(Dispatchers.Default) {
        val foodEntities = dao.foods()
        val sets = dao.allSets().groupBy { it.sessionId }
        val backup = Backup(
            exportedAt = exportedAt,
            appVersion = appVersion,
            foods = toFoods(foodEntities, dao.foodNutrients()),
            targets = dao.targets().map(::toConstraint),
            banned = foodEntities.filter { it.banned }.map { it.id }.toSet(),
            routine = dao.routine()?.let(::decodeRoutine),
            menu = dao.allMenu().mapNotNull { m ->
                val meal = mealOf(m.meal) ?: return@mapNotNull null
                BackupMenuItem(m.date, m.foodId, meal, m.portions, m.locked, m.eaten)
            },
            sessions = dao.allSessions().map { s ->
                BackupSession(
                    date = s.date,
                    workoutId = s.workoutId,
                    finished = s.finished,
                    sets = sets[s.id].orEmpty().map { BackupSet(it.exerciseId, it.setIndex, it.loadKg, it.reps, it.rir) },
                )
            },
            weights = dao.weights().map { BackupWeight(it.date, it.kg) },
            xp = dao.xp().mapNotNull(::toXpEvent),
        )
        BackupJson.encode(backup)
    }

    /** Troca TUDO o que está no aparelho pelo conteúdo do backup. */
    suspend fun restore(backup: Backup) {
        replaceFoods(FoodsFile(backup.foods, backup.targets, example = backup.foods.isNotEmpty() && backup.foods.all { it.example }))
        val foods = backup.foods.associateBy { it.id }
        db.withWriteTransaction {
            dao.foods().forEach { dao.setBanned(it.id, it.id in backup.banned) }
            dao.clearRoutine()
            backup.routine?.let { dao.insertRoutine(RoutineEntity(json = RoutineJson.encode(it))) }
            dao.clearMenu()
            dao.insertMenu(
                backup.menu.map { m ->
                    val food = foods[m.foodId]
                    MenuItemEntity(
                        date = m.date,
                        foodId = m.foodId,
                        meal = m.meal.name,
                        portions = m.portions,
                        grams = (food?.portionGrams ?: 0.0) * m.portions,
                        cost = (food?.pricePerPortion ?: 0.0) * m.portions,
                        locked = m.locked,
                        eaten = m.eaten,
                    )
                },
            )
            // As travas não têm tabela própria no backup: voltam do último dia do cardápio.
            dao.clearLocks()
            val lastDay = backup.menu.maxOfOrNull { it.date }
            dao.insertLocks(
                backup.menu.filter { it.locked && it.date == lastDay }
                    .groupBy { it.foodId }
                    .map { (id, items) -> LockEntity(id, items.sumOf { it.portions }) },
            )
            dao.clearSets()
            dao.clearSessions()
            backup.sessions.forEach { s ->
                val id = dao.insertSession(SessionEntity(date = s.date, workoutId = s.workoutId, finished = s.finished))
                dao.insertSets(s.sets.map { SetEntity(sessionId = id, exerciseId = it.exerciseId, setIndex = it.index, loadKg = it.loadKg, reps = it.reps, rir = it.rir) })
            }
            dao.clearWeights()
            dao.insertWeights(backup.weights.map { WeightEntity(it.date, it.kg) })
            dao.clearXp()
            dao.insertXp(backup.xp.map { XpEntity(it.date.toString(), it.reason.name) })
        }
    }

    // ------------------------------------------------------------- conversões

    private fun toFoods(foods: List<FoodEntity>, nutrients: List<FoodNutrientEntity>): List<Food> {
        val byFood = nutrients.groupBy { it.foodId }
        return foods.map { f ->
            Food(
                id = f.id,
                name = f.name,
                shortName = f.shortName,
                portionGrams = f.portionGrams,
                pricePerPortion = f.pricePerPortion,
                nutrients = byFood[f.id].orEmpty().associate { NutrientId(it.nutrientId) to it.amount },
                meals = f.meals.split(',').mapNotNull(::mealOf).toSet().ifEmpty { Meal.entries.toSet() },
                maxPortionsPerDay = f.maxPortionsPerDay,
                example = f.example,
                group = FoodGroup.entries.firstOrNull { it.name == f.foodGroup },
                allergens = f.allergens.split(',').mapNotNull { n -> Allergen.entries.firstOrNull { it.name == n.trim() } }.toSet(),
                priceEstimated = f.priceEstimated,
                yieldFactor = f.yieldFactor,
                source = f.sourceName?.let { FoodSource(it, f.sourceItemId, f.sourceLicense ?: "", f.sourceUrl) },
            )
        }
    }

    private fun toConstraint(t: TargetEntity) = NutrientConstraint(NutrientId(t.nutrientId), t.min, t.max)

    private fun toXpEvent(e: XpEntity): XpEvent? {
        val reason = XpReason.entries.firstOrNull { it.name == e.reason } ?: return null
        val date = runCatching { LocalDate.parse(e.date) }.getOrNull() ?: return null
        return XpEvent(date, reason)
    }

    private fun decodeRoutine(e: RoutineEntity): Routine? = (RoutineJson.decode(e.json) as? ImportResult.Ok)?.value

    companion object {
        private val FORMAT_REGEX = Regex("\"formato\"\\s*:\\s*\"([^\"]+)\"")

        fun mealOf(name: String): Meal? = Meal.entries.firstOrNull { it.name == name.trim() }
    }
}
