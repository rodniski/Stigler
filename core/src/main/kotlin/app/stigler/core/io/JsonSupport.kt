package app.stigler.core.io

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Erro de formato: a mensagem já diz o item e o campo. */
internal class FormatException(message: String) : Exception(message)

internal fun fail(message: String): Nothing = throw FormatException(message)

/** Junta os avisos acumulados durante a leitura. */
internal class Warnings {
    val list = mutableListOf<String>()
    fun add(message: String) {
        list += message
    }
}

@OptIn(ExperimentalSerializationApi::class)
private val pretty = Json {
    prettyPrint = true
    prettyPrintIndent = "  "
}

private val jsonNumber = Regex("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?")

internal fun write(root: JsonObject): String = pretty.encodeToString(JsonElement.serializer(), root)

/**
 * Lê o texto, confere `formato` e `versao` e entrega a raiz a [read]. Nunca lança exceção por
 * causa do conteúdo do arquivo.
 */
internal fun <T> decodeDocument(
    text: String,
    format: String,
    version: Int,
    read: (Node, Warnings) -> T,
): ImportResult<T> = try {
    // Editores no Windows costumam gravar uma marca (BOM) no começo do arquivo.
    val element = Json.parseToJsonElement(text.removePrefix("\uFEFF"))
    val root = Node(element as? JsonObject ?: fail("O arquivo deve ser um objeto JSON, entre { e }."), "arquivo")
    val found = root.optString("formato")
    if (found != format) {
        fail("Campo \"formato\": esperado \"$format\", veio ${found?.let { "\"$it\"" } ?: "nada"}.")
    }
    val fileVersion = root.int("versao", min = 1)
    if (fileVersion > version) {
        fail("O arquivo é da versão $fileVersion e este app lê até a versão $version. Atualize o app.")
    }
    val warnings = Warnings()
    val value = read(root, warnings)
    ImportResult.Ok(value, warnings.list)
} catch (e: FormatException) {
    ImportResult.Error(e.message.orEmpty())
} catch (e: SerializationException) {
    ImportResult.Error("O texto não é um JSON válido. Confira vírgulas, aspas e chaves. (${e.message?.lineSequence()?.first()})")
} catch (e: StackOverflowError) {
    ImportResult.Error("O JSON tem níveis demais, um dentro do outro.")
}

/** Objeto JSON com o nome do item, para as mensagens de erro. Valor `null` conta como ausente. */
internal class Node(private val json: JsonObject, val where: String) {

    val keys: Set<String> get() = json.keys

    fun bad(key: String, problem: String): Nothing = fail("Campo \"$key\" em $where: $problem.")

    private fun get(key: String): JsonElement? = json[key]?.takeUnless { it is JsonNull }

    private fun primitive(key: String, expected: String): JsonPrimitive? =
        get(key)?.let { it as? JsonPrimitive ?: bad(key, "deve ser $expected") }

    fun optString(key: String): String? = primitive(key, "um texto")?.let {
        if (!it.isString) bad(key, "deve ser um texto entre aspas")
        it.content
    }

    fun string(key: String): String =
        optString(key)?.takeIf { it.isNotBlank() } ?: bad(key, "é obrigatório")

    fun optBoolean(key: String): Boolean? = primitive(key, "true ou false")?.let {
        if (it.isString || (it.content != "true" && it.content != "false")) bad(key, "deve ser true ou false")
        it.content == "true"
    }

    fun boolean(key: String): Boolean = optBoolean(key) ?: bad(key, "é obrigatório")

    /** Número finito e não negativo, ou `null` se ausente. */
    fun optNumber(key: String): Double? = primitive(key, "um número")?.let {
        val value = it.content.takeIf { c -> !it.isString && jsonNumber.matches(c) }?.toDouble()
        if (value == null || !value.isFinite()) bad(key, "deve ser um número (com ponto, sem aspas)")
        if (value < 0) bad(key, "não pode ser negativo")
        value
    }

    fun number(key: String): Double = optNumber(key) ?: bad(key, "é obrigatório")

    fun positive(key: String): Double = number(key).also { if (it <= 0) bad(key, "deve ser maior que zero") }

    fun optInt(key: String, min: Int = 0): Int? = optNumber(key)?.let {
        if (it != Math.rint(it) || it > Int.MAX_VALUE) bad(key, "deve ser um número inteiro")
        if (it < min) bad(key, "deve ser pelo menos $min")
        it.toInt()
    }

    fun int(key: String, min: Int = 0): Int = optInt(key, min) ?: bad(key, "é obrigatório")

    fun optObject(key: String): Node? = get(key)?.let {
        Node(it as? JsonObject ?: bad(key, "deve ser um objeto, entre { e }"), "$key de $where")
    }

    private fun optArray(key: String): JsonArray? =
        get(key)?.let { it as? JsonArray ?: bad(key, "deve ser uma lista, entre [ e ]") }

    fun array(key: String): JsonArray = optArray(key) ?: bad(key, "é obrigatório")

    fun optStrings(key: String): List<String>? = optArray(key)?.map {
        (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: bad(key, "deve ser uma lista de textos")
    }

    /** Lista de objetos; [label] e o `id` (ou a posição) identificam cada item nos erros. */
    fun objects(key: String, label: String): List<Node> = array(key).mapIndexed { i, element ->
        val obj = element as? JsonObject ?: bad(key, "o item ${i + 1} deve ser um objeto")
        val id = (obj["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val name = if (id != null) "$label \"$id\"" else "$label nº ${i + 1}"
        Node(obj, if (where == "arquivo") name else "$name ($where)")
    }
}
