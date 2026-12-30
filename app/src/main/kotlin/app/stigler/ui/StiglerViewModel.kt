package app.stigler.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.stigler.data.BanUndo
import app.stigler.data.ImportOutcome
import app.stigler.data.MenuItemEntity
import app.stigler.data.SessionEntity
import app.stigler.data.SetEntity
import app.stigler.data.StiglerRepository
import app.stigler.data.WeightEntity
import app.stigler.core.menu.DayProgress
import app.stigler.core.menu.Ray
import app.stigler.core.menu.RayState
import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.workout.DoubleProgression
import app.stigler.core.workout.ExercisePlan
import app.stigler.core.workout.Routine
import app.stigler.core.workout.SetLog
import app.stigler.core.workout.Suggestion
import app.stigler.core.workout.WorkoutPlan
import app.stigler.core.xp.LevelState
import app.stigler.core.xp.XpEvent
import app.stigler.core.xp.XpReason
import app.stigler.core.xp.XpRules
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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

data class MealUi(val meal: Meal, val lines: List<MenuLine>) {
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
) {
    val hasMenu: Boolean get() = meals.any { !it.empty }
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
) {
    val hasFoods: Boolean get() = foods.isNotEmpty()
    val day: DayUi? get() = days.firstOrNull()
    val hasMenuToday: Boolean get() = day?.hasMenu == true
    /** Sol inteiro: toda meta com dado está fechada e pelo menos uma existe. */
    val full: Boolean get() = rays.any { it.state == RayState.CLOSED } && rays.none { it.state == RayState.IN_PROGRESS || it.state == RayState.OVER }
    val nextMeal: Meal? get() = day?.meals?.firstOrNull { !it.empty && !it.eaten }?.meal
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

class StiglerViewModel(private val repo: StiglerRepository) : ViewModel() {
    private val today = MutableStateFlow(LocalDate.now())
    private val busyState = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = busyState

    private val eventFlow = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = eventFlow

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

    val ui: StateFlow<AppUi> = combine(base, logs) { b, l -> build(b, l) }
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
                )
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
            )
        }
        val todayItems = byDate[l.date.toString()].orEmpty()
        val eaten = todayItems.filter { it.eaten }.groupBy { it.foodId }.mapValues { (_, v) -> v.sumOf { it.portions } }
        val rays = if (b.targets.isEmpty()) emptyList() else DayProgress.rays(DayProgress.totals(eaten, foods, b.targets), todayItems.map { it.foodId }.toSet(), foods)

        val monday = XpRules.mondayOf(l.date)
        val weekDone = finished.filter { it.date >= monday.toString() && it.date <= monday.plusDays(6).toString() }.map { it.workoutId }.toSet()
        val routine = b.routine
        val todayWorkout = routine?.let { r ->
            r.workouts.firstOrNull { w -> finished.any { it.date == l.date.toString() && it.workoutId == w.id } }
                ?: r.workouts.firstOrNull { it.weekday == l.date.dayOfWeek.value && it.id !in weekDone }
                ?: r.workouts.firstOrNull { it.id !in weekDone }
        }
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
        val r = repo.generate(today.value, DAYS)
        val text = when {
            r.failure != null -> r.failure
            r.generatedDays == 0 && r.infeasibleDays > 0 -> "Não existe cardápio que feche todas as metas com esses alimentos. Nada foi afrouxado."
            r.generatedDays == 0 -> "Nenhum dia foi gerado: os dias já têm refeição registrada."
            else -> buildString {
                append("Cardápio de ${r.generatedDays} ${if (r.generatedDays == 1) "dia" else "dias"} pronto.")
                if (r.keptDays > 0) append(" ${r.keptDays} com registro ficaram como estavam.")
                if (r.infeasibleDays > 0) append(" ${r.infeasibleDays} sem solução.")
                if (r.skippedNoPrice.isNotEmpty()) append(" Sem preço, ficaram de fora: ${r.skippedNoPrice.size}.")
            }
        }
        eventFlow.tryEmit(UiEvent.Message(text))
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

        fun factory(repo: StiglerRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { StiglerViewModel(repo) }
        }
    }
}
