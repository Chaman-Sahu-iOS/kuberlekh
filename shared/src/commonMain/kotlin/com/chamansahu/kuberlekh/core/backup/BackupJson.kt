package com.chamansahu.kuberlekh.core.backup

import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.categorize.CategoryInfo
import com.chamansahu.kuberlekh.core.model.Direction
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.model.PaymentMode
import com.chamansahu.kuberlekh.core.model.SourceType
import com.chamansahu.kuberlekh.core.model.Transaction
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.model.TxnStatus
import com.chamansahu.kuberlekh.core.split.Due
import com.chamansahu.kuberlekh.core.split.DueKind
import com.chamansahu.kuberlekh.core.split.Person
import com.chamansahu.kuberlekh.core.split.SplitMath
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * The backup's contents as JSON (before encryption). Field names are part of the file format:
 * never rename one; add new optional fields and bump [VERSION] only for breaking changes.
 */
object BackupJson {
    const val FORMAT = "kuberlekh-backup"
    const val VERSION = 1

    fun encode(d: BackupData): String = buildJsonObject {
        put("format", FORMAT)
        put("version", VERSION)
        put("createdAt", d.createdAtMillis)
        put("transactions", buildJsonArray { d.transactions.forEach { add(txn(it)) } })
        put("categoryRules", JsonObject(d.categoryRules.mapValues { JsonPrimitive(it.value) }))
        put("payeeNames", JsonObject(d.payeeNames.mapValues { JsonPrimitive(it.value) }))
        put("customCategories", buildJsonArray {
            d.customCategories.forEach { c -> add(buildJsonObject { put("id", c.id); put("name", c.short); put("group", c.group); c.color?.let { put("color", it) } }) }
        })
        put("ownerNames", JsonArray(d.ownerNames.map { JsonPrimitive(it) }))
        put("deletedEventIds", JsonArray(d.deletedEventIds.map { JsonPrimitive(it) }))
        put("people", buildJsonArray {
            d.people.forEach { p ->
                add(buildJsonObject {
                    put("id", p.id); put("name", p.name); put("at", p.createdAtMillis)
                    p.pairKey?.let { put("pairKey", it) }
                    p.peerDevice?.let { put("peerDevice", it) }
                    p.syncedAtMillis?.let { put("syncedAt", it) }
                })
            }
        })
        put("dues", buildJsonArray { d.dues.forEach { add(due(it)) } })
        put("dismissedSettles", JsonArray(d.dismissedSettles.map { JsonPrimitive(it) }))
        d.splitDevice?.let { put("splitDevice", it) }
    }.toString()

    /** Throws [BackupException] if this isn't a backup this version understands. */
    fun decode(text: String): BackupData {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw BackupException(BackupException.Reason.DAMAGED, "This backup file is damaged.")
        if (root.str("format") != FORMAT) throw BackupException(BackupException.Reason.NOT_A_BACKUP, "This isn't a KuberLekh backup.")
        val version = root["version"]?.jsonPrimitive?.longOrNull ?: 0
        if (version > VERSION) throw BackupException(BackupException.Reason.NEWER_VERSION, "This backup is from a newer KuberLekh. Update the app, then restore.")
        return runCatching {
            BackupData(
                createdAtMillis = root["createdAt"]?.jsonPrimitive?.longOrNull ?: 0,
                // A transaction with values this version doesn't know is skipped, not fatal.
                transactions = root.arr("transactions").mapNotNull { runCatching { txn(it.jsonObject) }.getOrNull() },
                categoryRules = root.map("categoryRules"),
                payeeNames = root.map("payeeNames"),
                customCategories = root.arr("customCategories").mapNotNull { e ->
                    val o = e.jsonObject
                    val id = o.str("id") ?: return@mapNotNull null
                    val name = o.str("name") ?: return@mapNotNull null
                    if (!CategoryCatalog.isCustom(id)) return@mapNotNull null
                    CategoryCatalog.customInfo(id, CategoryCatalog.cleanName(name).take(CategoryCatalog.MAX_NAME_LENGTH), o.str("group") ?: "other", o.str("color"))
                }.take(CategoryCatalog.MAX_CUSTOM),
                ownerNames = root.arr("ownerNames").mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe() },
                deletedEventIds = root.arr("deletedEventIds").mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe() },
                people = root.arr("people").mapNotNull { e ->
                    val o = e as? JsonObject ?: return@mapNotNull null
                    val id = o.str("id") ?: return@mapNotNull null
                    val name = o.str("name")?.let(SplitMath::cleanName)?.take(SplitMath.MAX_NAME_LENGTH)?.ifEmpty { null } ?: return@mapNotNull null
                    Person(
                        id, name, o["at"]?.jsonPrimitive?.longOrNull ?: 0,
                        pairKey = o.str("pairKey")?.takeIf { k -> k.length == 64 && k.all { it in "0123456789abcdef" } },
                        peerDevice = o.str("peerDevice")?.take(64),
                        syncedAtMillis = o["syncedAt"]?.jsonPrimitive?.longOrNull,
                    )
                }.distinctBy { it.id }.take(SplitMath.MAX_PEOPLE),
                dues = root.arr("dues").mapNotNull { runCatching { due(it.jsonObject) }.getOrNull() }.distinctBy { it.id },
                dismissedSettles = root.arr("dismissedSettles").mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe() },
                splitDevice = root.str("splitDevice")?.take(64),
            )
        }.getOrElse { throw BackupException(BackupException.Reason.DAMAGED, "This backup file is damaged.") }
    }

    private fun txn(t: Transaction): JsonObject = buildJsonObject {
        put("id", t.id)
        put("amount", t.amount.paise)
        put("myShare", t.myShare.paise)
        put("direction", t.direction.name)
        put("kind", t.kind.name)
        put("mode", t.mode.name)
        put("account", t.accountLast4)
        put("merchant", t.merchant)
        put("category", t.categoryId)
        put("at", t.occurredAtMillis)
        put("status", t.status.name)
        put("sourceEventIds", JsonArray(t.sourceEventIds.map { JsonPrimitive(it) }))
        put("sourceTypes", JsonArray(t.sourceTypes.map { JsonPrimitive(it.name) }))
        put("reference", t.reference)
        put("confidence", t.confidence)
        put("duplicateOf", t.possibleDuplicateOf)
        put("splitId", t.splitId)
        put("enriched", t.enriched)
        put("institution", t.institution)
        put("note", t.note)
        put("merchantKey", t.merchantKey)
        t.balance?.let { put("balance", it.paise) }
    }

    private fun txn(o: JsonObject) = Transaction(
        id = o.str("id")!!,
        amount = Money(o["amount"]!!.jsonPrimitive.longOrNull!!),
        myShare = Money(o["myShare"]?.jsonPrimitive?.longOrNull ?: o["amount"]!!.jsonPrimitive.longOrNull!!),
        direction = Direction.valueOf(o.str("direction")!!),
        kind = TxnKind.valueOf(o.str("kind")!!),
        mode = PaymentMode.valueOf(o.str("mode")!!),
        accountLast4 = o.str("account"),
        merchant = o.str("merchant"),
        categoryId = o.str("category"),
        occurredAtMillis = o["at"]!!.jsonPrimitive.longOrNull!!,
        status = TxnStatus.valueOf(o.str("status")!!),
        sourceEventIds = o.arr("sourceEventIds").mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe() },
        sourceTypes = o.arr("sourceTypes").mapNotNull { (it as? JsonPrimitive)?.contentOrNullSafe()?.let(SourceType::valueOf) }.toSet(),
        reference = o.str("reference"),
        confidence = o["confidence"]?.jsonPrimitive?.doubleOrNull ?: 1.0,
        possibleDuplicateOf = o.str("duplicateOf"),
        splitId = o.str("splitId"),
        enriched = o["enriched"]?.jsonPrimitive?.booleanOrNull ?: false,
        institution = o.str("institution"),
        note = o.str("note"),
        merchantKey = o.str("merchantKey"),
        balance = o["balance"]?.jsonPrimitive?.longOrNull?.let(::Money),
    )

    private fun due(d: Due): JsonObject = buildJsonObject {
        put("id", d.id)
        put("person", d.personId)
        put("amount", d.amount.paise)
        put("kind", d.kind.name)
        put("txn", d.txnId)
        put("note", d.note)
        put("at", d.atMillis)
        d.removedAtMillis?.let { put("removedAt", it) }
        d.origin?.let { put("origin", it) }
        d.twinOf?.let { put("twinOf", it) }
    }

    private fun due(o: JsonObject) = Due(
        id = o.str("id")!!,
        personId = o.str("person")!!,
        amount = Money(o["amount"]!!.jsonPrimitive.longOrNull!!),
        kind = DueKind.valueOf(o.str("kind")!!),
        txnId = o.str("txn"),
        note = o.str("note"),
        atMillis = o["at"]!!.jsonPrimitive.longOrNull!!,
        removedAtMillis = o["removedAt"]?.jsonPrimitive?.longOrNull,
        origin = o.str("origin"),
        twinOf = o.str("twinOf"),
    )

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNullSafe()
    private fun JsonObject.arr(key: String): List<JsonElement> = (this[key] as? JsonArray) ?: emptyList()
    private fun JsonObject.map(key: String): Map<String, String> =
        (this[key] as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNullSafe()?.let { k to it } }?.toMap() ?: emptyMap()
    private fun JsonPrimitive.contentOrNullSafe(): String? = if (this is JsonNull) null else content
}
