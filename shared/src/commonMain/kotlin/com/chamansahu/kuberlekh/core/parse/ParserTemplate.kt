package com.chamansahu.kuberlekh.core.parse

import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.TxnKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class Field { AMOUNT, ACCOUNT, COUNTERPARTY, REFERENCE, BALANCE }

/**
 * TRANSACTION: the message reports money moving (bank, card, wallet).
 * ENRICH: a merchant's confirmation or refund notice ("Swiggy order paid", "Zepto refund processed").
 * It never creates a transaction on its own; it names the merchant on the matching bank transaction.
 */
enum class TemplateRole { TRANSACTION, ENRICH }

/**
 * One message format from one institution. Templates are data (JSON), so new bank formats
 * can ship without an app release. Capture groups are referenced by number, not name,
 * so the same regex works on Android, iOS (Kotlin/Native) and in the Python tools.
 */
data class ParserTemplate(
    val id: String,
    val institution: String,
    val source: SourceType,
    val sender: Regex?,
    val pattern: Regex,
    val direction: Direction,
    val kind: TxnKind,
    val mode: PaymentMode,
    val groups: Map<Field, Int>,
    val confidence: Double,
    val verified: Boolean,
    val role: TemplateRole = TemplateRole.TRANSACTION,
)

/** A message that mentions money but is not a transaction (payment request, AutoPay reminder, statement, bill due...). */
data class IgnoreRule(val id: String, val sender: Regex?, val pattern: Regex) {
    fun matches(sender: String, text: String): Boolean =
        (this.sender == null || this.sender.containsMatchIn(sender)) && pattern.containsMatchIn(text)
}

data class TemplateSet(val version: Int, val templates: List<ParserTemplate>, val ignore: List<IgnoreRule> = emptyList())

class TemplateFormatException(message: String) : IllegalArgumentException(message)

object TemplateLoader {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * SECURITY: remote template updates must be signature-checked before calling this (Phase 1).
     * This loader validates shape and rejects anything malformed rather than guessing.
     */
    fun parse(text: String): TemplateSet {
        val root = json.parseToJsonElement(text).jsonObject
        val version = root["version"]?.jsonPrimitive?.int ?: throw TemplateFormatException("missing version")
        val list = root["templates"]?.jsonArray ?: throw TemplateFormatException("missing templates")
        val templates = list.map { parseOne(it.jsonObject) }
        val duplicate = templates.groupBy { it.id }.filterValues { it.size > 1 }.keys
        if (duplicate.isNotEmpty()) throw TemplateFormatException("duplicate template ids: $duplicate")
        val ignore = root["ignore"]?.jsonArray?.map { el ->
            val o = el.jsonObject
            val id = o["id"]?.jsonPrimitive?.content ?: throw TemplateFormatException("ignore rule missing id")
            IgnoreRule(
                id = id,
                sender = o["sender"]?.jsonPrimitive?.content?.let { Regex(it, setOf(RegexOption.IGNORE_CASE)) },
                pattern = Regex(o["pattern"]?.jsonPrimitive?.content ?: throw TemplateFormatException("$id: missing pattern"), setOf(RegexOption.IGNORE_CASE)),
            )
        } ?: emptyList()
        return TemplateSet(version, templates, ignore)
    }

    private fun parseOne(o: JsonObject): ParserTemplate {
        fun str(key: String) = o[key]?.jsonPrimitive?.content ?: throw TemplateFormatException("template missing '$key'")
        val id = str("id")
        val ignoreCase = o["ignoreCase"]?.jsonPrimitive?.booleanOrNull ?: true
        val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        val groupsObj = o["groups"]?.jsonObject ?: throw TemplateFormatException("$id: missing groups")
        val groups = groupsObj.entries.associate { (k, v) ->
            val field = runCatching { Field.valueOf(k.uppercase()) }.getOrElse { throw TemplateFormatException("$id: unknown group '$k'") }
            field to v.jsonPrimitive.int
        }
        if (Field.AMOUNT !in groups) throw TemplateFormatException("$id: groups must include amount")
        val confidence = o["confidence"]?.jsonPrimitive?.double ?: 0.5
        if (confidence !in 0.0..1.0) throw TemplateFormatException("$id: confidence out of range")
        return ParserTemplate(
            id = id,
            institution = str("institution"),
            source = enumOf(id, "source", str("source")),
            sender = o["sender"]?.jsonPrimitive?.content?.let { Regex(it, setOf(RegexOption.IGNORE_CASE)) },
            pattern = Regex(str("pattern"), options),
            direction = enumOf(id, "direction", str("direction")),
            kind = enumOf(id, "kind", str("kind")),
            mode = enumOf(id, "mode", str("mode")),
            groups = groups,
            confidence = confidence,
            verified = o["verified"]?.jsonPrimitive?.boolean ?: false,
            role = o["role"]?.jsonPrimitive?.content?.let { enumOf<TemplateRole>(id, "role", it) } ?: TemplateRole.TRANSACTION,
        )
    }

    private inline fun <reified E : Enum<E>> enumOf(id: String, key: String, value: String): E =
        enumValues<E>().firstOrNull { it.name == value.uppercase() }
            ?: throw TemplateFormatException("$id: bad $key '$value'")
}
