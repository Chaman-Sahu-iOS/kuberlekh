package com.chamansahu.kuberlekh.core.parse

import com.chamansahu.kuberlekh.core.model.ParsedAlert
import com.chamansahu.kuberlekh.core.model.RawEvent

/** Applies parser templates to an accepted alert. Most specific (highest confidence) template wins. */
class AlertParser(templates: List<ParserTemplate>) {
    private val ordered = templates.sortedByDescending { it.confidence }

    fun parse(event: RawEvent): ParsedAlert? {
        for (t in ordered) {
            if (t.source != event.source) continue
            if (t.sender != null && !t.sender.containsMatchIn(event.sender)) continue
            val m = t.pattern.find(event.text) ?: continue
            fun group(f: Field): String? = t.groups[f]?.let { m.groupValues.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }

            val amount = group(Field.AMOUNT)?.let(AmountParser::parse) ?: continue
            if (amount.paise <= 0) continue
            return ParsedAlert(
                eventId = event.id,
                source = event.source,
                templateId = t.id,
                amount = amount,
                direction = t.direction,
                kind = t.kind,
                mode = t.mode,
                accountLast4 = group(Field.ACCOUNT)?.filter { it.isDigit() }?.takeLast(4)?.takeIf { it.length == 4 },
                // Merchant messages often don't repeat their own name: fall back to the institution ("Swiggy").
                counterparty = group(Field.COUNTERPARTY)?.let(::cleanCounterparty)
                    ?: t.institution.takeIf { t.role == TemplateRole.ENRICH },
                reference = group(Field.REFERENCE),
                balance = group(Field.BALANCE)?.let(AmountParser::parse),
                occurredAtMillis = event.receivedAtMillis,
                confidence = t.confidence,
                enrichOnly = t.role == TemplateRole.ENRICH,
                institution = t.institution,
            )
        }
        return null
    }

    private fun cleanCounterparty(raw: String): String =
        raw.trim().trimEnd('.', ',', ';').replace(Regex("""\s+"""), " ")
}
