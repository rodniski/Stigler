package app.stigler.data

import androidx.room3.withWriteTransaction
import app.stigler.core.io.Backup
import app.stigler.core.io.BackupJson
import app.stigler.core.price.PriceMath
import app.stigler.core.io.BackupProfile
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
import app.stigler.core.foods.BaseUpgrade
import app.stigler.core.foods.FoodBase
import app.stigler.core.menu.InfeasibilityDiagnosis
import app.stigler.core.menu.MealShape
import app.stigler.core.menu.MenuShape
import app.stigler.core.menu.Side
import app.stigler.core.model.Allergen
import app.stigler.core.profile.Goal
import app.stigler.core.profile.MenuStyle
import app.stigler.core.profile.Profile
import app.stigler.core.profile.ProfileFilter
import app.stigler.core.profile.ReferenceIntakes
import app.stigler.core.profile.Sex
import app.stigler.core.profile.TargetCalculator
import app.stigler.core.profile.TargetPlan
import app.stigler.core.workout.RoutineGenerator
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.FoodSource
import app.stigler.core.model.Meal
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.sample.SampleData
import app.stigler.core.today.FinishedWorkout
import app.stigler.core.today.TodayItem
import app.stigler.core.today.TodaySummary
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
    /** Quando algum dia não fechou: os limites que travaram, em texto para o usuário. */
    val blocking: List<String> = emptyList(),
    /** Dias que saíram sem a comida de alguma refeição ([MealShape]), em texto para o usuário. */
    val mealNotes: List<String> = emptyList(),
) {
    val ok: Boolean get() = failure == null && infeasibleDays == 0 && generatedDays > 0
}

/**
 * O que [StiglerRepository.syncBase] acrescentou ao aparelho.
 *
 * @property newFoods alimentos da base que não existiam.
 * @property filledNutrients valores de nutriente acrescentados a alimentos da base já instalados.
 * @property newTargets metas acrescentadas (nutrientes que ainda não tinham meta).
 */
data class BaseSync(val newFoods: Int = 0, val filledNutrients: Int = 0, val newTargets: Int = 0) {
    val changed: Boolean get() = newFoods > 0 || filledNutrients > 0 || newTargets > 0
}

/** Resultado de [StiglerRepository.bringUpToDate]. [menu] `null` = o cardápio não precisou ser refeito. */
data class UpgradeOutcome(val sync: BaseSync, val menu: GenerateOutcome?)

/** Resultado de montar o plano inteiro a partir do perfil. */
data class SetupOutcome(val menu: GenerateOutcome, val workouts: Int, val weekCost: Double?)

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
    private val baseFoods: () -> List<Food> = { FoodBase.load() },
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

    /** Respostas do onboarding; `null` enquanto o usuário não passou por ele. */
    val profile: Flow<ProfileEntity?> = dao.observeProfile()

    val xp: Flow<List<XpEvent>> = dao.observeXp().map { list -> list.mapNotNull(::toXpEvent) }

    fun menu(from: LocalDate, to: LocalDate): Flow<List<MenuItemEntity>> = dao.observeMenu(from.toString(), to.toString())

    fun sessions(from: LocalDate, to: LocalDate): Flow<List<SessionEntity>> =
        dao.observeSessions(from.toString(), to.toString())

    fun sets(sessionId: Long): Flow<List<SetEntity>> = dao.observeSets(sessionId)

    /** Emite ao assinar e a cada gravação no que o resumo de hoje mostra. */
    val dataChanges: Flow<Unit> = db.invalidationTracker
        .createFlow("profile", "menu_items", "foods", "food_nutrients", "targets", "routine", "sessions", "xp_events")
        .map { }

    /** O dia de hoje numa leitura só, para o widget. */
    suspend fun todaySummary(date: LocalDate = today()): TodaySummary = withContext(Dispatchers.Default) {
        val monday = XpRules.mondayOf(date)
        TodaySummary.of(
            date = date,
            onboarded = dao.profile()?.done == true,
            menu = dao.menu(date.toString(), date.toString()).mapNotNull { m ->
                mealOf(m.meal)?.let { TodayItem(it, m.foodId, m.portions, m.grams, m.eaten) }
            },
            foods = toFoods(dao.foods(), dao.foodNutrients()).associateBy { it.id },
            targets = dao.targets().map(::toConstraint),
            routine = dao.routine()?.let(::decodeRoutine),
            finished = dao.sessions(monday.toString(), monday.plusDays(6).toString())
                .filter { it.finished }
                .map { FinishedWorkout(LocalDate.parse(it.date), it.workoutId) },
            closedWeeks = dao.xp().mapNotNull(::toXpEvent).filter { it.reason == XpReason.WEEK_CLOSED }.map { it.date }.toSet(),
        )
    }

    // ------------------------------------------------------------- importação

    /** Lê um JSON do usuário e descobre o formato pelo campo `formato`. */
    suspend fun importText(text: String): ImportOutcome = withContext(Dispatchers.Default) {
        val format = FORMAT_REGEX.find(text)?.groupValues?.get(1)
        when (format) {
            "stigler.alimentos" -> when (val r = FoodsJson.decode(text)) {
                is ImportResult.Ok -> {
                    replaceFoods(r.value)
                    val upgrade = bringUpToDate()
                    ImportOutcome.Done(
                        "${r.value.foods.size} alimentos e ${r.value.targets.size} metas importados." +
                            (if (r.value.example) " São dados de exemplo." else "") + upgradeNote(upgrade),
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
                    // Backup de versão antiga do app: chega sem os nutrientes e as metas mais novos.
                    val upgrade = bringUpToDate()
                    ImportOutcome.Done("Backup de ${r.value.exportedAt.take(10)} restaurado." + upgradeNote(upgrade), r.warnings)
                }
                is ImportResult.Error -> ImportOutcome.Rejected(r.message)
            }
            null -> ImportOutcome.Rejected("Não achei o campo \"formato\". O arquivo é um JSON do Stigler?")
            else -> ImportOutcome.Rejected("Formato \"$format\" não é conhecido por esta versão do app.")
        }
    }

    /** Frase para juntar à mensagem de importação quando o arquivo era de antes das metas novas. */
    private fun upgradeNote(upgrade: UpgradeOutcome): String = when {
        upgrade.sync.newTargets == 0 -> ""
        upgrade.menu == null -> " O arquivo é de antes das metas novas de vitaminas e minerais: elas foram acrescentadas."
        else -> " O arquivo é de antes das metas novas de vitaminas e minerais: elas foram acrescentadas, e os dias " +
            "sem refeição registrada foram refeitos."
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
            dao.insertFoods(file.foods.mapIndexed { i, f -> toEntity(f, i, f.example || file.example, f.id in bannedBefore) })
            dao.insertFoodNutrients(file.foods.flatMap(::toNutrientEntities))
            dao.insertTargets(file.targets.mapIndexed { i, t -> TargetEntity(t.nutrient.value, t.min, t.max, i) })
            dao.locks().filter { it.foodId !in ids }.forEach { dao.deleteLock(it.foodId) }
        }
    }

    /**
     * Traz para o aparelho o que entrou na base embarcada e nas metas depois da instalação:
     *
     * - alimentos da base que não existiam;
     * - nutrientes que a base passou a ter, nos alimentos da base já instalados (o mesmo item, pela
     *   fonte e pela porção; ver [BaseUpgrade.isSameItem]);
     * - metas dos nutrientes que ainda não tinham meta, calculadas pelo perfil, se o onboarding já
     *   terminou.
     *
     * Só acrescenta: preço, banido, travado, valor de nutriente já gravado, metas que já existem e
     * alimentos importados pela pessoa ficam como estão. Rodar de novo não muda nada. Não faz nada
     * se o app não usa a base (vazio, só exemplo ou só alimentos importados). Não mexe no cardápio:
     * isso é com [bringUpToDate].
     */
    suspend fun syncBase(): BaseSync = withContext(Dispatchers.Default) {
        val current = dao.foods()
        if (current.isEmpty() || current.all { it.example }) return@withContext BaseSync()
        val base = baseFoods()
        val have = current.map { it.id }.toSet()
        if (base.none { it.id in have }) return@withContext BaseSync()

        val missing = base.filter { it.id !in have }
        val fills = BaseUpgrade.missingNutrients(toFoods(current, dao.foodNutrients()), base)
        val profile = dao.profile()
        val stored = dao.targets()
        val targets = if (profile?.done == true && stored.isNotEmpty()) {
            BaseUpgrade.withMissingTargets(stored.map(::toConstraint), plan(profile).targets)
        } else {
            null
        }
        if (missing.isEmpty() && fills.isEmpty() && targets == null) return@withContext BaseSync()

        val next = (current.maxOfOrNull { it.position } ?: -1) + 1
        db.withWriteTransaction {
            if (missing.isNotEmpty()) {
                dao.insertFoods(missing.mapIndexed { i, f -> toEntity(f, next + i, example = false, banned = false) })
                dao.insertFoodNutrients(missing.flatMap(::toNutrientEntities))
            }
            if (fills.isNotEmpty()) dao.insertFoodNutrients(fills.map { FoodNutrientEntity(it.foodId, it.nutrient.value, it.amount) })
            // Só a posição das metas antigas muda, para as novas entrarem na ordem da tela.
            if (targets != null) dao.insertTargets(targets.mapIndexed { i, t -> TargetEntity(t.nutrient.value, t.min, t.max, i) })
        }
        BaseSync(missing.size, fills.size, targets?.let { it.size - stored.size } ?: 0)
    }

    /**
     * [syncBase] e, se entraram metas novas, o cardápio de [days] dias a partir de [date] refeito
     * pela regra de sempre: dia que já tem refeição registrada fica como está. Sem meta nova, o
     * cardápio não é tocado. [onRegenerate] é chamado logo antes de refazer, para a tela avisar que
     * está ocupada.
     */
    suspend fun bringUpToDate(date: LocalDate = today(), days: Int = 7, onRegenerate: () -> Unit = {}): UpgradeOutcome {
        val sync = syncBase()
        val hasMenu = sync.newTargets > 0 && dao.menu(date.toString(), date.plusDays(days - 1L).toString()).isNotEmpty()
        if (!hasMenu) return UpgradeOutcome(sync, null)
        onRegenerate()
        return UpgradeOutcome(sync, generate(date, days, diagnose = true))
    }

    private val STAPLES = setOf(FoodGroup.CEREAIS, FoodGroup.TUBERCULOS, FoodGroup.LEGUMINOSAS)

    /**
     * Grava o preço que a pessoa paga, em R$ por kg como se compra. O preço deixa de ser
     * estimativa e o custo do cardápio ainda não comido é refeito. O cardápio em si não muda:
     * para o Stig escolher de novo com o preço novo, é preciso gerar outra vez.
     *
     * @return `false` se o alimento não existe ou o preço está fora de [PriceMath.KG_PRICE_RANGE].
     */
    suspend fun setKgPrice(foodId: String, pricePerKgBought: Double): Boolean = withContext(Dispatchers.Default) {
        if (pricePerKgBought !in PriceMath.KG_PRICE_RANGE) return@withContext false
        val food = toFoods(dao.foods().filter { it.id == foodId }, emptyList()).firstOrNull() ?: return@withContext false
        val portion = PriceMath.portionPrice(food, pricePerKgBought)
        db.withWriteTransaction {
            dao.setPrice(foodId, portion, estimated = false)
            dao.repriceMenu(foodId, portion)
        }
        true
    }

    private fun toEntity(f: Food, position: Int, example: Boolean, banned: Boolean) = FoodEntity(
        id = f.id,
        name = f.name,
        shortName = f.shortName,
        portionGrams = f.portionGrams,
        pricePerPortion = f.pricePerPortion,
        meals = f.meals.joinToString(",") { it.name },
        maxPortionsPerDay = f.maxPortionsPerDay,
        example = example,
        banned = banned,
        position = position,
        foodGroup = f.group?.name,
        allergens = f.allergens.joinToString(",") { it.name },
        priceEstimated = f.priceEstimated,
        yieldFactor = f.yieldFactor,
        sourceName = f.source?.name,
        sourceItemId = f.source?.itemId,
        sourceLicense = f.source?.license,
        sourceUrl = f.source?.url,
    )

    private fun toNutrientEntities(f: Food) = f.nutrients.map { (id, v) -> FoodNutrientEntity(f.id, id.value, v) }

    // ----------------------------------------------------------------- perfil

    suspend fun profileNow(): ProfileEntity? = dao.profile()

    /** A conta das metas para um perfil, sem gravar nada. */
    fun plan(entity: ProfileEntity): TargetPlan = TargetCalculator.calculate(toProfile(entity), today())

    /**
     * Monta tudo a partir das respostas: metas, alimentos, cardápio da semana e ficha.
     *
     * - Alimentos: a base embarcada entra se o app está vazio ou só com dados de exemplo. Alimentos
     *   que o usuário já tem (com os preços dele) ficam como estão.
     * - Ficha: é gerada na primeira vez, quando a atual é de exemplo ou quando os dias de treino
     *   mudaram. Uma ficha importada não é trocada sem motivo.
     * - Cardápio: dias com refeição registrada ficam como estão.
     *
     * [onStage] recebe o índice da etapa (0 a 4), para a tela mostrar o andamento.
     */
    suspend fun setup(entity: ProfileEntity, onStage: (Int) -> Unit = {}): SetupOutcome = withContext(Dispatchers.Default) {
        onStage(0)
        val before = dao.profile()
        val plan = plan(entity)
        onStage(1)
        val current = dao.foods()
        if (current.isEmpty() || current.all { it.example }) {
            replaceFoods(FoodsFile(baseFoods(), plan.targets, example = false))
        } else {
            db.withWriteTransaction {
                dao.clearTargets()
                dao.insertTargets(plan.targets.mapIndexed { i, t -> TargetEntity(t.nutrient.value, t.min, t.max, i) })
            }
        }
        dao.insertProfile(entity.copy(id = 1, done = true))
        onStage(2)
        val menu = generate(today(), 7, diagnose = true)
        onStage(3)
        val routine = dao.routine()?.let(::decodeRoutine)
        val days = entity.trainingDays ?: Profile().trainingDays
        val daysChanged = before?.done == true && (before.trainingDays ?: Profile().trainingDays) != days
        if (routine == null || routine.example || before?.done != true || daysChanged) {
            replaceRoutine(RoutineGenerator.generate(days))
        }
        onStage(4)
        val items = dao.menu(today().toString(), today().plusDays(6).toString())
        SetupOutcome(
            menu = menu,
            workouts = dao.routine()?.let(::decodeRoutine)?.workouts?.size ?: 0,
            weekCost = items.takeIf { it.isNotEmpty() }?.sumOf { it.cost },
        )
    }

    /**
     * Grava as refeições que a pessoa faz. Não mexe no cardápio: os dias já gerados ficam como
     * estão até a pessoa gerar de novo. Com menos de [Meal.MIN_SELECTED], não grava.
     *
     * @return `true` se gravou.
     */
    suspend fun setMeals(meals: Set<Meal>): Boolean {
        if (meals.size < Meal.MIN_SELECTED) return false
        dao.insertProfile((dao.profile() ?: ProfileEntity()).copy(id = 1, meals = mealNames(meals)))
        return true
    }

    /** Marca o onboarding como visto sem mudar alimentos, metas nem ficha. */
    suspend fun markProfileDone() {
        dao.insertProfile((dao.profile() ?: ProfileEntity()).copy(id = 1, done = true))
    }

    /** Troca os nomes de treino de fichas geradas por versões antigas; ver [RoutineGenerator.renamed]. */
    suspend fun syncRoutineNames() {
        dao.routine()?.let(::decodeRoutine)?.let(RoutineGenerator::renamed)?.let { replaceRoutine(it) }
    }

    suspend fun replaceRoutine(routine: Routine) {
        dao.insertRoutine(RoutineEntity(json = RoutineJson.encode(routine)))
    }

    // --------------------------------------------------------------- cardápio

    /**
     * Gera o cardápio de [days] dias a partir de [start]. Dias que já têm algo comido ficam como
     * estão. Para variar, cada dia evita os dois alimentos mais caros e as duas bases do prato
     * do dia anterior; se isso tornar o dia inviável, tenta de novo sem evitar nada. As metas nunca são afrouxadas.
     */
    suspend fun generate(start: LocalDate = today(), days: Int = 7, diagnose: Boolean = false): GenerateOutcome = withContext(Dispatchers.Default) {
        val profile = toProfile(dao.profile())
        // Alergia e "não como" tiram o alimento antes de o solver ver; os limites por grupo
        // entram como metas a mais, só para a conta, e não são gravados.
        val allFoods = ProfileFilter.allowed(toFoods(dao.foods(), dao.foodNutrients()), profile)
        // O solver só recebe o que ele tem de cumprir: o mínimo das metas acompanhadas fica de fora.
        val realTargets = ReferenceIntakes.solverTargets(dao.targets().map(::toConstraint))
        if (allFoods.isEmpty() || realTargets.isEmpty()) {
            return@withContext GenerateOutcome(0, 0, 0, "Sem alimentos ou sem metas: refaça as perguntas em Ajustes.", emptyList())
        }
        val (grouped, targets) = MenuShape.apply(allFoods, realTargets, profile.menuStyle)
        // Comida de cada refeição escolhida: prato de proteína no almoço e no jantar, comida de
        // café e de lanche nas leves. É preferência: o dia que não fecha com ela sai sem, e o
        // aviso vai em mealNotes.
        val mealShape = MealShape.apply(grouped, targets, profile.meals)
        val foods = mealShape.foods
        val allowedIds = foods.map { it.id }.toSet()
        val structure = MenuShape.structure(foods)
        val banned = dao.foods().filter { it.banned }.map { it.id }.toSet()
        val locked = dao.locks().associate { it.foodId to it.portions }.filterKeys { it !in banned && it in allowedIds }
        var blocking: List<String> = emptyList()
        val existing = dao.menu(start.toString(), start.plusDays(days - 1L).toString()).groupBy { it.date }

        var generated = 0
        var kept = 0
        var infeasible = 0
        var failure: String? = null
        var skipped: List<String> = emptyList()
        var avoid: Set<String> = emptySet()
        val droppedDays = LinkedHashMap<NutrientId, Int>()

        for (i in 0 until days) {
            val date = start.plusDays(i.toLong()).toString()
            val current = existing[date].orEmpty()
            if (current.any { it.eaten }) {
                kept++
                avoid = emptySet()
                continue
            }
            fun request(avoiding: Set<String>, shaped: Boolean) = MenuRequest(
                foods = foods,
                targets = targets,
                locked = locked,
                banned = banned,
                avoid = avoiding,
                optimalityTolerance = optimalityTolerance,
                timeLimitMillis = 4_000,
                minPortionsIfUsed = if (shaped) structure.minPortionsIfUsed else emptyMap(),
                countLimits = if (shaped) structure.countLimits else emptyList(),
                meals = profile.meals,
                mealTargets = mealShape.targets,
            )
            // Com cara de prato (porção mínima, pouca variedade por tipo). Isso é preferência:
            // se não fechar assim, generateShaped devolve o cardápio sem essa estrutura. As
            // metas e os limites de segurança valem sempre.
            // Evitar os alimentos de ontem vale menos que fechar o dia e que a comida das
            // refeições: generateVaried tenta de novo sem evitar nada quando precisa.
            val outcome = generator.generateVaried(request(emptySet(), shaped = true), avoid)
            when (val result = outcome.result) {
                is MenuResult.Ok -> {
                    outcome.droppedMealTargets.forEach { droppedDays.merge(it, 1, Int::plus) }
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
                    // Para o dia seguinte não repetir: saem os dois alimentos mais caros e as
                    // duas bases do prato (cereal, raiz ou leguminosa) que mais pesaram hoje.
                    val free = result.items.filter { !it.locked }.groupBy { it.foodId }
                    val priciest = free.mapValues { (_, v) -> v.sumOf { it.cost } }
                        .entries.sortedByDescending { it.value }.take(2).map { it.key }
                    val groups = foods.associate { it.id to it.group }
                    val staples = free.filterKeys { groups[it] in STAPLES }
                        .mapValues { (_, v) -> v.sumOf { it.grams } }
                        .entries.sortedByDescending { it.value }.take(2).map { it.key }
                    avoid = (priciest + staples).toSet()
                }
                is MenuResult.Infeasible -> {
                    skipped = result.skippedNoPrice
                    infeasible++
                    avoid = emptySet()
                    // A comida das refeições já saiu da conta e o dia continuou sem solução:
                    // o que trava são as metas de verdade, e é delas o diagnóstico.
                    if (diagnose && blocking.isEmpty()) blocking = explain(request(emptySet(), shaped = false).copy(mealTargets = emptyList()), profile.menuStyle)
                }
                is MenuResult.Failed -> {
                    failure = result.message
                    break
                }
            }
        }
        val mealNotes = droppedDays.mapNotNull { (id, n) -> MealShape.droppedNote(id, profile.meals, n) }
        GenerateOutcome(generated, kept, infeasible, failure, skipped, blocking, mealNotes)
    }

    /** Quais limites travaram um dia sem solução, em texto para o usuário. */
    private fun explain(request: MenuRequest, style: MenuStyle): List<String> {
        val diagnosis = InfeasibilityDiagnosis.diagnose(request, solver)
        val lines = diagnosis.blocking.map { limit ->
            limit.nutrient?.let { MenuShape.describe(it, limit.side == Side.MIN, request.foods, style) } ?: limit.text
        }
        return lines.ifEmpty { listOf(diagnosis.summary) }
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
            profile = dao.profile()?.let { p ->
                BackupProfile(
                    weightKg = p.weightKg,
                    heightCm = p.heightCm,
                    birthDate = p.birthDate,
                    sex = Sex.entries.firstOrNull { it.name == p.sex },
                    goal = Goal.entries.firstOrNull { it.name == p.goal },
                    trainingDays = p.trainingDays,
                    allergens = names(p.allergens, Allergen.entries),
                    avoidedGroups = names(p.avoidedGroups, FoodGroup.entries),
                    done = p.done,
                    menuStyle = MenuStyle.entries.firstOrNull { it.name == p.menuStyle },
                    meals = toProfile(p).meals,
                )
            },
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
            // Backup antigo não tem perfil: as respostas do aparelho ficam, e o onboarding não
            // reabre, porque o backup já traz alimentos, metas e ficha.
            val p = backup.profile
            dao.insertProfile(
                if (p == null) {
                    // Sem perfil no aparelho, valem as três refeições do cardápio que o backup traz.
                    (dao.profile() ?: ProfileEntity(meals = ProfileEntity.LEGACY_MEALS)).copy(id = 1, done = true)
                } else {
                    ProfileEntity(
                        id = 1,
                        weightKg = p.weightKg,
                        heightCm = p.heightCm,
                        birthDate = p.birthDate,
                        sex = p.sex?.name,
                        goal = p.goal?.name,
                        trainingDays = p.trainingDays,
                        allergens = p.allergens.joinToString(",") { it.name },
                        avoidedGroups = p.avoidedGroups.joinToString(",") { it.name },
                        done = p.done,
                        menuStyle = p.menuStyle?.name,
                        meals = mealNames(p.mealsOrLegacy),
                    )
                },
            )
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

    private fun <E : Enum<E>> names(text: String, values: List<E>): Set<E> =
        text.split(',').mapNotNull { n -> values.firstOrNull { it.name == n.trim() } }.toSet()

    /** Perfil do núcleo a partir das respostas gravadas. Sem resposta, valem os padrões. */
    fun toProfile(e: ProfileEntity?): Profile {
        if (e == null) return Profile()
        val default = Profile()
        return Profile(
            weightKg = e.weightKg,
            heightCm = e.heightCm,
            birthDate = e.birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            sex = Sex.entries.firstOrNull { it.name == e.sex },
            goal = Goal.entries.firstOrNull { it.name == e.goal } ?: default.goal,
            trainingDays = e.trainingDays ?: default.trainingDays,
            allergens = names(e.allergens, Allergen.entries),
            avoidedGroups = names(e.avoidedGroups, FoodGroup.entries),
            menuStyle = MenuStyle.entries.firstOrNull { it.name == e.menuStyle } ?: default.menuStyle,
            meals = Meal.selection(names(e.meals, Meal.entries)),
        )
    }

    /** Refeições como o banco guarda: nomes na ordem do dia, separados por vírgula. */
    private fun mealNames(meals: Set<Meal>): String = Meal.entries.filter { it in meals }.joinToString(",") { it.name }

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
