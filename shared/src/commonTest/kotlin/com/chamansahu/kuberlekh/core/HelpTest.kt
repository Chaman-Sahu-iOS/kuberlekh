package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.app.UiHelp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HelpTest {
    @Test fun quickHelpIsShortAndCoversTheCommonProblems() {
        val qs = UiHelp.items.map { it.question }
        assertEquals(qs.size, qs.toSet().size)
        assertTrue(UiHelp.items.size in 6..12)
        assertTrue(UiHelp.items.all { it.answer.length < 400 })
        listOf("missing", "twice", "new phone", "password", "sent anywhere").forEach { want ->
            assertTrue(qs.any { it.contains(want, ignoreCase = true) }, "no help for: $want")
        }
    }

    @Test fun questionEmailHoldsOnlyVersionAndPhone() {
        val body = UiHelp.questionBody("0.1.1 (2) Android", "Android 15 · Google Pixel 8")
        assertTrue(body.contains("0.1.1 (2) Android"))
        assertTrue(body.contains("Pixel 8"))
        assertFalse(Regex("₹|[0-9]{6,}|@").containsMatchIn(body)) // no amounts, account numbers or emails
    }
}
