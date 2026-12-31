package app.stigler.widget

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Fundo do widget. Quem escolhe é a pessoa, por widget, na tela de configuração. */
enum class WidgetBackground(val label: String) {
    /** A cor chapada que o início do app tem agora. */
    COLOR("Colorido"),

    /** Fundo noite, texto creme. */
    DARK("Escuro"),

    /** Transparente: só o Stig e o texto sobre o papel de parede. */
    NONE("Sem fundo"),
}

/** Aparência de um widget. [opacity], de 0 a 1, vale para os fundos pintados. */
data class WidgetLook(val background: WidgetBackground = WidgetBackground.DARK, val opacity: Float = 1f)

/** Guarda a aparência de cada widget pelo `appWidgetId`. */
internal object WidgetLookStore {
    private const val FILE = "widget_hoje"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun backgroundKey(id: Int) = "fundo_$id"

    private fun opacityKey(id: Int) = "opacidade_$id"

    fun read(context: Context, appWidgetId: Int): WidgetLook {
        val prefs = prefs(context)
        val default = WidgetLook()
        val name = prefs.getString(backgroundKey(appWidgetId), null)
        return WidgetLook(
            background = WidgetBackground.entries.firstOrNull { it.name == name } ?: default.background,
            opacity = prefs.getFloat(opacityKey(appWidgetId), default.opacity).coerceIn(0f, 1f),
        )
    }

    fun save(context: Context, appWidgetId: Int, look: WidgetLook) {
        prefs(context).edit()
            .putString(backgroundKey(appWidgetId), look.background.name)
            .putFloat(opacityKey(appWidgetId), look.opacity.coerceIn(0f, 1f))
            .apply()
    }

    /** O widget saiu da tela inicial: a escolha dele não fica para trás. */
    fun delete(context: Context, appWidgetIds: IntArray) {
        val edit = prefs(context).edit()
        for (id in appWidgetIds) edit.remove(backgroundKey(id)).remove(opacityKey(id))
        edit.apply()
    }

    /** A aparência de um widget, a cada gravação. Não emite o valor inicial. */
    fun changes(context: Context, appWidgetId: Int): Flow<WidgetLook> = callbackFlow {
        val prefs = prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read(context, appWidgetId)) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()
}
