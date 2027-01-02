package app.stigler.core.io

import app.stigler.core.workout.ExercisePlan
import app.stigler.core.workout.Movement
import app.stigler.core.workout.MovementGuess
import app.stigler.core.workout.Routine
import app.stigler.core.workout.WorkoutPlan
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Formato `stigler.ficha` (ver docs/formatos.md). Chaves que o app não usa são ignoradas. */
object RoutineJson {
    private const val FORMAT = "stigler.ficha"
    private const val VERSION = 1
    private const val DEFAULT_LOAD_STEP = 2.0

    fun decode(text: String): ImportResult<Routine> = decodeDocument(text, FORMAT, VERSION, ::read)

    fun encode(routine: Routine): String = write(toJson(routine))

    internal fun read(root: Node, warnings: Warnings): Routine {
        val workoutIds = HashSet<String>()
        val workouts = root.objects("treinos", "treino").map { node ->
            val id = node.string("id")
            if (!workoutIds.add(id)) node.bad("id", "repetido; cada treino precisa de um id próprio")
            val weekday = node.optInt("dia_semana", min = 1)
            if (weekday != null && weekday > 7) node.bad("dia_semana", "vai de 1 (segunda) a 7 (domingo)")

            val exerciseIds = HashSet<String>()
            val exercises = node.objects("exercicios", "exercício").map { exercise ->
                val plan = readExercise(exercise, warnings)
                if (!exerciseIds.add(plan.id)) exercise.bad("id", "repetido no mesmo treino")
                plan
            }
            if (exercises.isEmpty()) warnings.add("${node.where}: sem exercícios.")
            WorkoutPlan(id, node.string("nome"), weekday, exercises)
        }
        if (workouts.isEmpty()) warnings.add("A ficha não tem treinos.")

        val progression = root.optObject("progressao")
        progression?.optString("tipo")?.let {
            if (it != "dupla") warnings.add("Progressão \"$it\" não é suportada; será usada a dupla progressão.")
        }
        val step = progression?.optNumber("passo_carga_kg_max") ?: DEFAULT_LOAD_STEP
        if (step <= 0) progression!!.bad("passo_carga_kg_max", "deve ser maior que zero")

        return Routine(root.string("nome"), workouts, step, root.optBoolean("exemplo") ?: false)
    }

    private fun readExercise(node: Node, warnings: Warnings): ExercisePlan {
        val id = node.string("id")
        val name = node.string("nome")
        val timed = when (node.optString("tipo")) {
            null, "repeticoes" -> false
            "tempo" -> true
            else -> node.bad("tipo", "use \"repeticoes\" ou \"tempo\"")
        }
        val repMin = node.int("min", min = 1)
        val repMax = node.int("max", min = 1)
        if (repMin > repMax) node.bad("min", "é maior que max")
        val rirMin = node.optInt("rir_min")
        val rirMax = node.optInt("rir_max")
        if (rirMin != null && rirMax != null && rirMin > rirMax) node.bad("rir_min", "é maior que rir_max")

        val movementName = node.optString("movimento")
        val movement = movementName?.let { text ->
            Movement.entries.firstOrNull { it.name.equals(text, ignoreCase = true) }
                ?: null.also { warnings.add("${node.where}: movimento \"$text\" desconhecido; deduzido pelo nome.") }
        } ?: MovementGuess.fromName(name)

        return ExercisePlan(
            id = id,
            name = name,
            sets = node.int("series", min = 1),
            repMin = repMin,
            repMax = repMax,
            timed = timed,
            perSide = node.optBoolean("por_lado") ?: false,
            rirMin = rirMin,
            rirMax = rirMax,
            restSeconds = node.optInt("descanso_s"),
            alternative = node.optString("alternativa"),
            movement = movement,
        )
    }

    internal fun toJson(routine: Routine): JsonObject = buildJsonObject {
        put("formato", FORMAT)
        put("versao", VERSION)
        put("nome", routine.name)
        put("exemplo", routine.example)
        putJsonArray("treinos") {
            routine.workouts.forEach { workout ->
                addJsonObject {
                    put("id", workout.id)
                    put("nome", workout.name)
                    workout.weekday?.let { put("dia_semana", it) }
                    putJsonArray("exercicios") {
                        workout.exercises.forEach { e ->
                            addJsonObject {
                                put("id", e.id)
                                put("nome", e.name)
                                put("tipo", if (e.timed) "tempo" else "repeticoes")
                                put("series", e.sets)
                                put("min", e.repMin)
                                put("max", e.repMax)
                                put("por_lado", e.perSide)
                                e.rirMin?.let { put("rir_min", it) }
                                e.rirMax?.let { put("rir_max", it) }
                                e.restSeconds?.let { put("descanso_s", it) }
                                e.alternative?.let { put("alternativa", it) }
                                put("movimento", e.movement.name.lowercase())
                            }
                        }
                    }
                }
            }
        }
        putJsonObject("progressao") {
            put("tipo", "dupla")
            put("passo_carga_kg_max", routine.loadStepKg)
        }
    }
}
