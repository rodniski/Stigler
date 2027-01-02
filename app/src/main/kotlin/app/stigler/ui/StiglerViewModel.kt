package app.stigler.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.stigler.data.BanUndo
import app.stigler.data.ImportOutcome
import app.stigler.data.MenuItemEntity
import app.stigler.data.ProfileEntity
import app.stigler.data.SessionEntity
import app.stigler.data.SetEntity
import app.stigler.data.StiglerRepository
import app.stigler.data.WeightEntity
import app.stigler.core.menu.DayProgress
import app.stigler.core.menu.OffTarget
import app.stigler.core.menu.Ray
import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.ReferenceIntakes
import app.stigler.core.profile.TargetPlan
import app.stigler.core.recipe.Recipe
import app.stigler.core.solver.NutrientConstraint
import app.stigler.ui.app.CalcLine
import app.stigler.ui.app.OnboardingAnswers
import app.stigler.ui.app.PlanNote
import app.stigler.ui.app.PlanUi
import app.stigler.ui.app.SetupUi
import app.stigler.core.workout.DoubleProgression
import app.stigler.core.workout.ExercisePlan
import app.stigler.core.workout.Routine
import app.stigler.core.workout.SetLog
import app.stigler.core.workout.TodayWorkout
import app.stigler.core.workout.Suggestion
import app.stigler.core.workout.WorkoutPlan
import app.stigler.core.xp.LevelState
import app.stigler.core.xp.XpEvent
import app.stigler.core.xp.XpReason
import app.stigler.core.xp.XpRules
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Um alimento numa refeição, pronto para a tela. */
data class MenuLine(
    val itemId: Long,
    val foodId: String,
    val name: String,
    val shortName: String,
    val grams: Int,
    val portions: Double,
    val cost: Double,
    val locked: Boolean,
    val eaten: Boolean,
)

data class MealUi(val meal: Meal, val lines: List<MenuLine>, val recipe: Recipe? = null) {
    val empty: Boolean get() = lines.isEmpty()
    val eaten: Boolean get() = lines.isNotEmpty() && lines.all { it.eaten }
}

data class DayUi(
    val date: LocalDate,
    val meals: List<MealUi>,
    val cost: Double,
    /** `null` = nenhum alimento do dia tem esse dado. Nunca zero no lugar de desconhecido. */
    val kcal: Double?,
    val protein: Double?,
    val logged: Boolean,
    val workoutDone: Boolean,
    /** Metas de hoje que o cardápio deste dia não cumpre: o dia ficou de um plano anterior. */
    val offTargets: List<OffTarget> = emptyList(),
) {
    val hasMenu: Boolean get() = meals.any { !it.empty }
    val anyEaten: Boolean get() = meals.any { m -> m.lines.any { it.eaten } }
}

data class ShopLine(val name: String, val grams: Int, val cost: Double)

/** Tudo o que as telas precisam, num objeto só. */
data class AppUi(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val foods: Map<String, Food> = emptyMap(),
    val targets: List<NutrientConstraint> = emptyList(),
    val exampleData: Boolean = false,
    val days: List<DayUi> = emptyList(),
    val rays: List<Ray> = emptyList(),
    val banned: List<Food> = emptyList(),
    val locks: Map<String, Double> = emptyMap(),
    val routine: Routine? = null,
    val todayWorkout: WorkoutPlan? = null,
    val weekWorkoutsDone: Set<String> = emptySet(),
    val level: LevelState = XpRules.level(0),
    val streakWeeks: Int = 0,
    val xpToday: Set<XpReason> = emptySet(),
    val weights: List<WeightEntity> = emptyList(),
    val shopping: List<ShopLine> = emptyList(),
    /** `true` depois que o onboarding terminou (respondido ou pulado). */
    val profileDone: Boolean = false,
    val profile: ProfileEntity? = null,
    /** Quantos alimentos ainda estão com preço estimado. */
    val estimatedPrices: Int = 0,
    /** Refeições que a pessoa faz. Um dia só mostra as que têm alimento. */
    val meals: Set<Meal> = Meal.DEFAULT,
) {
    val hasFoods: Boolean get() = foods.isNotEmpty()
    val day: DayUi? get() = days.firstOrNull()
    val hasMenuToday: Boolean get() = day?.hasMenu == true
    /** Sol inteiro: toda meta com dado está fechada e pelo menos uma existe. */
    val full: Boolean get() = DayProgress.full(rays)
    val nextMeal: Meal? get() = DayProgress.nextMeal(day?.meals.orEmpty().filter { !it.empty && !it.eaten }.map { it.meal })
    val workoutDoneToday: Boolean get() = day?.workoutDone == true
}

/** Estado da tela de treino. */
data class GymUi(
    val workout: WorkoutPlan,
    val sessionId: Long,
    val index: Int = 0,
    val alternative: Set<String> = emptySet(),
    val sets: List<SetEntity> = emptyList(),
    val suggestion: Suggestion? = null,
    val last: List<SetLog>? = null,
    val loadKg: Double? = null,
    val reps: Int = 0,
    val rir: Int? = null,
    val finished: Boolean = false,
) {
    val plan: ExercisePlan get() = workout.exercises[index]
    val usingAlternative: Boolean get() = plan.id in alternative
    /** Histórico e séries da alternativa ficam separados do exercício da ficha. */
    val exerciseKey: String get() = if (usingAlternative) plan.id + ALT_SUFFIX else plan.id
    val displayName: String get() = if (usingAlternative) plan.alternative ?: plan.name else plan.name
    val setsDone: List<SetEntity> get() = sets.filter { it.exerciseId == exerciseKey }.sortedBy { it.setIndex }
    val exerciseDone: Boolean get() = setsDone.size >= plan.sets
    fun doneCount(e: ExercisePlan): Int = sets.count { it.exerciseId == e.id || it.exerciseId == e.id + ALT_SUFFIX }
    val allDone: Boolean get() = workout.exercises.all { doneCount(it) >= it.sets }

    companion object {
        const val ALT_SUFFIX = "~alt"
    }
}

sealed interface UiEvent {
    data class Xp(val events: List<XpEvent>) : UiEvent

    data class Message(val text: String) : UiEvent

    data class Banned(val foodName: String, val undo: BanUndo) : UiEvent

    data class Backup(val json: String, val fileName: String) : UiEvent
}

class StiglerViewModel(
    private val repo: StiglerRepository,
    onDataChanged: suspend () -> Unit = {},
) : ViewModel() {
    private val today = MutableStateFlow(LocalDate.now())
    private val busyState = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = busyState

    private val eventFlow = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = eventFlow

    init {
        // Alimentos, nutrientes e metas novos chegam a quem já tinha o app instalado. Com meta nova,
        // os dias sem refeição registrada são refeitos, e a pessoa é avisada.
        viewModelScope.launch {
            runCatching { repo.syncRoutineNames() }
            var regenerating = false
            val upgrade = try {
                runCatching {
                    repo.bringUpToDate(today.value, DAYS) {
                        regenerating = true
                        busyState.value = true
                    }
                }.getOrNull()
            } finally {
                if (regenerating) busyState.value = false
            } ?: return@launch
            val menu = upgrade.menu
            if (upgrade.sync.newTargets > 0) {
                eventFlow.emit(
                    UiEvent.Message(
                        "Agora o Stig acompanha mais vitaminas e minerais." + when {
                            menu == null -> ""
                            menu.failure != null || (menu.generatedDays == 0 && menu.infeasibleDays > 0) ->
                                " O cardápio não fechou com as metas novas: abra a Semana e toque em Gerar de novo para ver o que travou."
                            menu.generatedDays == 0 -> ""
                            else -> " Refiz o cardápio dos dias sem refeição registrada."
                        },
                    ),
                )
            }
        }
        // O widget acompanha qualquer gravação: refeição, cardápio, treino, perfil, XP.
        viewModelScope.launch { repo.dataChanges.conflate().collect { runCatching { onDataChanged() } } }
    }

    private val gymState = MutableStateFlow<GymUi?>(null)
    val gym: StateFlow<GymUi?> = gymState
    private var gymJob: Job? = null

    private data class Base(val foods: List<Food>, val targets: List<NutrientConstraint>, val banned: Set<String>, val locks: Map<String, Double>, val routine: Routine?)

    private data class Logs(val menu: List<MenuItemEntity>, val sessions: List<SessionEntity>, val xp: List<XpEvent>, val weights: List<WeightEntity>, val date: LocalDate)

    private val base = combine(repo.foods, repo.targets, repo.bannedIds, repo.locks, repo.routine) { f, t, b, l, r -> Base(f, t, b, l, r) }

    private val logs = today.flatMapLatest { d ->
        val monday = XpRules.mondayOf(d)
        combine(repo.menu(d, d.plusDays(DAYS - 1L)), repo.sessions(monday, d.plusDays(DAYS - 1L)), repo.xp, repo.weights) { m, s, x, w -> Logs(m, s, x, w, d) }
    }

    val ui: StateFlow<AppUi> = combine(base, logs, repo.profile) { b, l, p ->
        build(b, l).copy(
            profileDone = p?.done == true,
            profile = p,
            estimatedPrices = b.foods.count { it.priceEstimated && it.pricePerPortion != null },
            meals = repo.toProfile(p).meals,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppUi())

    private fun build(b: Base, l: Logs): AppUi {
        val foods = b.foods.associateBy { it.id }
        val byDate = l.menu.groupBy { it.date }
        val finished = l.sessions.filter { it.finished }
        val days = (0 until DAYS).map { i ->
            val date = l.date.plusDays(i.toLong())
            val items = byDate[date.toString()].orEmpty()
            val meals = Meal.entries.map { meal ->
                MealUi(
                    meal,
                    items.filter { it.meal == meal.name }.map { m ->
                        val f = foods[m.foodId]
                        MenuLine(m.id, m.foodId, f?.name ?: m.foodId, f?.shortName ?: m.foodId, m.grams.toInt(), m.portions, m.cost, m.locked, m.eaten)
                    },
                ).withRecipe(foods)
            }
            val planned = DayProgress.totals(items.groupBy { it.foodId }.mapValues { (_, v) -> v.sumOf { it.portions } }, foods, b.targets)
            fun known(id: String): Double? {
                val any = items.any { foods[it.foodId]?.nutrients?.get(app.stigler.core.model.NutrientId(id)) != null }
                return if (any) planned.firstOrNull { it.nutrient.value == id }?.knownAmount else null
            }
            DayUi(
                date = date,
                meals = meals,
                cost = items.sumOf { it.cost },
                kcal = known(Nutrients.ENERGY.id.value),
                protein = known(Nutrients.PROTEIN.id.value),
                logged = items.isNotEmpty() && items.all { it.eaten },
                workoutDone = finished.any { it.date == date.toString() },
                offTargets = if (items.isEmpty()) emptyList() else DayProgress.offTargets(planned),
            )
        }
        val todayItems = byDate[l.date.toString()].orEmpty()
        val eaten = todayItems.filter { it.eaten }.groupBy { it.foodId }.mapValues { (_, v) -> v.sumOf { it.portions } }
        val rays = if (b.targets.isEmpty()) emptyList() else DayProgress.rays(DayProgress.totals(eaten, foods, b.targets), todayItems.map { it.foodId }.toSet(), foods)

        val monday = XpRules.mondayOf(l.date)
        val weekDone = finished.filter { it.date >= monday.toString() && it.date <= monday.plusDays(6).toString() }.map { it.workoutId }.toSet()
        val routine = b.routine
        val doneToday = finished.filter { it.date == l.date.toString() }.map { it.workoutId }.toSet()
        val todayWorkout = routine?.let { TodayWorkout.suggested(it, l.date, doneToday, weekDone) }
        val total = l.xp.sumOf { it.reason.points }
        val closedWeeks = l.xp.filter { it.reason == XpReason.WEEK_CLOSED }.map { it.date }.toSet()
        val shop = l.menu.filter { !it.eaten }.groupBy { it.foodId }.map { (id, v) ->
            ShopLine(foods[id]?.name ?: id, v.sumOf { it.grams }.toInt(), v.sumOf { it.cost })
        }.sortedByDescending { it.cost }

        return AppUi(
            loaded = true,
            today = l.date,
            foods = foods,
            targets = b.targets,
            exampleData = b.foods.any { it.example } || routine?.example == true,
            days = days,
            rays = rays,
            banned = b.foods.filter { it.id in b.banned },
            locks = b.locks,
            routine = routine,
            todayWorkout = todayWorkout,
            weekWorkoutsDone = weekDone,
            level = XpRules.level(total),
            streakWeeks = XpRules.weeklyStreak(closedWeeks, l.date),
            xpToday = l.xp.filter { it.date == l.date }.map { it.reason }.toSet(),
            weights = l.weights,
            shopping = shop,
        )
    }

    /** Chame quando o app volta para a frente: o dia pode ter virado. */
    fun refreshDate() {
        today.value = LocalDate.now()
    }

    private fun work(block: suspend () -> Unit) {
        viewModelScope.launch {
            busyState.value = true
            try {
                block()
            } catch (e: Exception) {
                eventFlow.tryEmit(UiEvent.Message("Não deu certo: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                busyState.value = false
            }
        }
    }

    private suspend fun grantXp() {
        val gained = repo.syncXp(today.value)
        if (gained.isNotEmpty()) eventFlow.tryEmit(UiEvent.Xp(gained))
    }

    // ------------------------------------------------------------ onboarding

    private val answersState = MutableStateFlow(OnboardingAnswers())
    val answers: StateFlow<OnboardingAnswers> = answersState

    private val planState = MutableStateFlow<PlanUi?>(null)
    val plan: StateFlow<PlanUi?> = planState

    private val setupState = MutableStateFlow(SetupUi())
    val setup: StateFlow<SetupUi> = setupState

    /** Abre o onboarding com as respostas já gravadas, se houver. */
    fun startOnboarding() {
        planState.value = null
        setupState.value = SetupUi()
        viewModelScope.launch { answersState.value = repo.profileNow()?.let(::toAnswers) ?: OnboardingAnswers() }
    }

    fun setAnswers(answers: OnboardingAnswers) {
        answersState.value = answers
    }

    private fun entity(a: OnboardingAnswers) = ProfileEntity(
        weightKg = a.weightKg,
        heightCm = a.heightCm,
        birthDate = a.birthDate(today.value)?.toString(),
        sex = a.sex,
        goal = a.goal,
        trainingDays = a.trainingDays,
        allergens = a.allergens.joinToString(",") { it.name },
        avoidedGroups = a.avoided.joinToString(",") { it.name },
        menuStyle = a.style,
        meals = Meal.entries.filter { it in Meal.selection(a.meals) }.joinToString(",") { it.name },
    )

    private fun toAnswers(e: ProfileEntity): OnboardingAnswers {
        val p = repo.toProfile(e)
        return OnboardingAnswers(
            weight = e.weightKg?.let { if (it % 1.0 == 0.0) it.toInt().toString() else "%.1f".format(Locale.ROOT, it).replace('.', ',') } ?: "",
            height = e.heightCm?.toInt()?.toString() ?: "",
            birth = p.birthDate?.let { "%02d%02d%04d".format(it.dayOfMonth, it.monthValue, it.year) } ?: "",
            sex = p.sex?.name,
            goal = e.goal,
            trainingDays = e.trainingDays,
            allergens = p.allergens,
            avoided = p.avoidedGroups,
            style = e.menuStyle,
            meals = p.meals,
        )
    }

    private fun toPlanUi(plan: TargetPlan): PlanUi {
        // Metas pequenas (2,4 µg de B12, 0,9 mg de cobre) precisam da casa decimal.
        fun n(v: Double) = String.format(Locale.forLanguageTag("pt-BR"), if (v >= 100 || v % 1.0 == 0.0) "%,.0f" else "%.1f", v)
        return PlanUi(
            lines = plan.steps.map { CalcLine(it.title, it.formula, it.result) },
            targets = plan.targets.mapNotNull { t ->
                val nutrient = Nutrients.find(t.nutrient) ?: return@mapNotNull null
                val min = t.min
                val max = t.max
                val text = when {
                    min != null && max != null -> "${n(min)}–${n(max)} ${nutrient.unit}"
                    min != null -> "≥ ${n(min)} ${nutrient.unit}"
                    max != null -> "≤ ${n(max)} ${nutrient.unit}"
                    else -> return@mapNotNull null
                }
                (if (ReferenceIntakes.isTracked(t.nutrient)) "${nutrient.name} · só acompanha" else nutrient.name) to text
            },
            notes = plan.notes.map { PlanNote(it.text, it.limited) },
            usedDefaults = plan.usedDefaults,
        )
    }

    /** Faz a conta das metas com as respostas atuais, sem gravar nada. */
    fun computePlan() {
        planState.value = toPlanUi(repo.plan(entity(answersState.value)))
    }

    /** A conta das metas do perfil gravado, para a tela de Ajustes. */
    fun savedPlan(profile: ProfileEntity?): PlanUi = toPlanUi(repo.plan(profile ?: ProfileEntity()))

    /** Grava as respostas e monta metas, alimentos, cardápio e ficha. */
    fun buildPlan() {
        if (setupState.value.state == SetupUi.State.RUNNING) return
        setupState.value = SetupUi(SetupUi.State.RUNNING)
        viewModelScope.launch {
            try {
                val out = repo.setup(entity(answersState.value)) { stage -> setupState.update { it.copy(stageIndex = stage) } }
                val menu = out.menu
                val days = menu.generatedDays + menu.keptDays
                setupState.value = when {
                    menu.failure != null -> SetupUi(SetupUi.State.FAILED, message = menu.failure, workouts = out.workouts)
                    menu.infeasibleDays > 0 -> SetupUi(SetupUi.State.BLOCKED, blocking = menu.blocking, workouts = out.workouts)
                    else -> SetupUi(SetupUi.State.DONE, stageIndex = SetupUi.stages.size, menuDays = days, weekCost = out.weekCost, workouts = out.workouts)
                }
            } catch (e: Exception) {
                setupState.value = SetupUi(SetupUi.State.FAILED, message = "Não consegui montar o plano: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Pula todas as perguntas: monta o plano com os valores de referência. */
    fun skipAll() {
        answersState.value = OnboardingAnswers()
        buildPlan()
    }

    // ----------------------------------------------------------------- dados

    fun loadExample() = work {
        repo.loadExample()
        generateNow()
        eventFlow.tryEmit(UiEvent.Message("Dados de exemplo carregados. São fictícios, só para conhecer o app."))
    }

    fun import(text: String) = work {
        when (val r = repo.importText(text)) {
            is ImportOutcome.Done -> eventFlow.tryEmit(UiEvent.Message((listOf(r.message) + r.warnings.take(2)).joinToString(" ")))
            is ImportOutcome.Rejected -> eventFlow.tryEmit(UiEvent.Message("Arquivo recusado: ${r.message}"))
        }
    }

    fun exportBackup() = work {
        val now = LocalDateTime.now().withNano(0)
        eventFlow.tryEmit(UiEvent.Backup(repo.exportBackup(now.toString()), "stigler-backup-${now.toLocalDate()}.json"))
    }

    fun setTolerance(percent: Int) {
        repo.optimalityTolerance = percent.coerceIn(0, 20) / 100.0
    }

    val tolerancePercent: Int get() = Math.round(repo.optimalityTolerance * 100).toInt()

    // -------------------------------------------------------------- cardápio

    fun generate() = work { generateNow() }

    private suspend fun generateNow() {
        val r = repo.generate(today.value, DAYS, diagnose = true)
        val text = when {
            r.failure != null -> r.failure
            r.generatedDays == 0 && r.infeasibleDays > 0 ->
                "Não existe cardápio que feche todas as metas com esses alimentos. Não afrouxei nenhuma meta. " + r.blocking.take(2).joinToString(" ")
            r.generatedDays == 0 -> "Não montei nenhum dia: todos já têm refeição registrada."
            else -> buildString {
                append("Cardápio de ${r.generatedDays} ${if (r.generatedDays == 1) "dia" else "dias"} pronto.")
                if (r.keptDays > 0) append(" Dias com registro, que ficaram como estavam: ${r.keptDays}.")
                if (r.infeasibleDays > 0) append(" Dias em que as metas não fecharam: ${r.infeasibleDays}.")
                if (r.skippedNoPrice.isNotEmpty()) append(" Alimentos sem preço, que ficaram de fora: ${r.skippedNoPrice.size}.")
                r.mealNotes.forEach { append(" $it") }
            }
        }
        eventFlow.tryEmit(UiEvent.Message(text))
    }

    /** Troca as refeições que a pessoa faz. O cardápio só muda quando ela gerar de novo. */
    fun setMeals(meals: Set<Meal>) {
        viewModelScope.launch { runCatching { repo.setMeals(meals) } }
    }

    fun eat(itemId: Long) = work {
        repo.setEaten(itemId, true)
        grantXp()
    }

    fun eatMeal(meal: Meal) = work {
        repo.setMealEaten(today.value, meal, true)
        grantXp()
    }

    fun uneatMeal(meal: Meal) = work { repo.setMealEaten(today.value, meal, false) }

    fun toggleLock(foodId: String) = work {
        if (ui.value.locks.containsKey(foodId)) repo.unlock(foodId, today.value) else repo.lock(foodId, today.value)
    }

    fun ban(foodId: String) = work {
        val name = ui.value.foods[foodId]?.name ?: foodId
        eventFlow.tryEmit(UiEvent.Banned(name, repo.ban(foodId, today.value)))
    }

    fun undoBan(undo: BanUndo) = work { repo.undoBan(undo) }

    /** Preço que a pessoa paga, em R$ por kg como se compra. */
    fun setKgPrice(foodId: String, pricePerKg: Double) = work {
        val name = ui.value.foods[foodId]?.shortName ?: foodId
        eventFlow.tryEmit(
            UiEvent.Message(
                if (repo.setKgPrice(foodId, pricePerKg)) "Preço de $name salvo. Monte o cardápio de novo para ele entrar na conta." else "Preço fora do intervalo esperado.",
            ),
        )
    }

    fun unban(foodId: String) = work { repo.unban(foodId) }

    // ----------------------------------------------------------------- treino

    fun openWorkout(workout: WorkoutPlan) {
        gymJob?.cancel()
        gymJob = viewModelScope.launch {
            val session = repo.sessionFor(workout.id, today.value)
            val firstOpen = workout.exercises.indexOfFirst { true }.coerceAtLeast(0)
            gymState.value = GymUi(workout = workout, sessionId = session.id, index = firstOpen, finished = session.finished)
            launch {
                repo.sets(session.id).collect { sets ->
                    gymState.update { g -> g?.copy(sets = sets) }
                }
            }
            prepareExercise()
        }
    }

    fun closeWorkout() {
        gymJob?.cancel()
        gymState.value = null
    }

    fun goToExercise(index: Int) {
        val g = gymState.value ?: return
        if (index !in g.workout.exercises.indices) return
        gymState.value = g.copy(index = index)
        viewModelScope.launch { prepareExercise() }
    }

    fun toggleAlternative() {
        val g = gymState.value ?: return
        if (g.plan.alternative == null) return
        gymState.value = g.copy(alternative = if (g.usingAlternative) g.alternative - g.plan.id else g.alternative + g.plan.id)
        viewModelScope.launch { prepareExercise() }
    }

    /** Busca a última vez do exercício e deixa carga e repetições sugeridas pela dupla progressão. */
    private suspend fun prepareExercise() {
        val g = gymState.value ?: return
        val last = repo.lastSession(g.exerciseKey, g.sessionId)
        val step = ui.value.routine?.loadStepKg ?: 2.0
        val s = DoubleProgression.next(g.plan, last, step)
        val current = g.setsDone.lastOrNull()
        gymState.update {
            it?.copy(
                last = last,
                suggestion = s,
                loadKg = current?.loadKg ?: s.loadKg,
                reps = current?.reps ?: s.targetReps,
                rir = current?.rir ?: g.plan.rirMax,
            )
        }
    }

    fun setLoad(kg: Double?) = gymState.update { it?.copy(loadKg = kg?.coerceIn(0.0, 500.0)) }

    fun setReps(reps: Int) = gymState.update { it?.copy(reps = reps.coerceIn(0, 600)) }

    fun setRir(rir: Int?) = gymState.update { it?.copy(rir = rir) }

    /** Registra a próxima série do exercício atual. */
    fun logSet() {
        val g = gymState.value ?: return
        if (g.exerciseDone || g.reps <= 0) return
        viewModelScope.launch { repo.logSet(g.sessionId, g.exerciseKey, g.setsDone.size, g.loadKg, g.reps, g.rir) }
    }

    fun undoLastSet() {
        val g = gymState.value ?: return
        val last = g.setsDone.lastOrNull() ?: return
        viewModelScope.launch { repo.deleteSet(g.sessionId, g.exerciseKey, last.setIndex) }
    }

    /** Só conclui com todas as séries de todos os exercícios feitas. */
    fun finishWorkout() {
        val g = gymState.value ?: return
        if (!g.allDone || g.finished) return
        work {
            repo.finishSession(g.sessionId)
            gymState.update { it?.copy(finished = true) }
            grantXp()
        }
    }

    // ------------------------------------------------------------------- peso

    fun logWeight(kg: Double) = work {
        if (kg in 20.0..400.0) repo.logWeight(kg, today.value) else eventFlow.tryEmit(UiEvent.Message("Peso fora do intervalo esperado."))
    }

    fun deleteWeight(date: String) = work { repo.deleteWeight(date) }

    companion object {
        const val DAYS = 7

        fun factory(repo: StiglerRepository, onDataChanged: suspend () -> Unit = {}): ViewModelProvider.Factory = viewModelFactory {
            initializer { StiglerViewModel(repo, onDataChanged) }
        }
    }
}
