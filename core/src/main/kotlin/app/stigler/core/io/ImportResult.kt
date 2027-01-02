package app.stigler.core.io

/** Resultado de uma importação. Mensagens em português, para mostrar ao usuário. */
sealed interface ImportResult<out T> {
    data class Ok<T>(val value: T, val warnings: List<String>) : ImportResult<T>
    data class Error(val message: String) : ImportResult<Nothing>
}
