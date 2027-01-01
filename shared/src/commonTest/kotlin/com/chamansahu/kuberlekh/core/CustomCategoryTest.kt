package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.categorize.CategoryCatalog
import com.chamansahu.kuberlekh.core.categorize.InMemoryCategoryRuleStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Categories the user makes: create, use, learn, delete, survive a restart, wiped with all data. */
class CustomCategoryTest {
    private val H = 3_600_000L
    private fun sbiTo(payee: String, rupees: Int, n: Int) =
        TestData.sms("AD-SBIUPI", "Dear UPI user A/C X1234 debited by $rupees.0 on date 21Nov26 trf to $payee Refno 7321000000$n If not u? call 1800000000. -SBI", TestData.T0 + n * H)

    @Test fun createdCategoryAppearsInTheCatalogueUnderItsGroup() {
        val e = ExpenseEngine()
        val pet = assertNotNull(e.addCategory("  Pet   care ", "home"))
        assertTrue(pet.id.startsWith(CategoryCatalog.CUSTOM_PREFIX))
        assertEquals("Pet care", pet.short)
        assertEquals("Home › Pet care", pet.name)
        assertEquals("home", CategoryCatalog.groupOf(pet.id))
        assertTrue(CategoryCatalog.all.any { it.id == pet.id })
        assertEquals(CategoryCatalog.UNCATEGORISED, CategoryCatalog.all.last().id)
    }

    @Test fun badNamesAreRefused() {
        val e = ExpenseEngine()
        assertNull(e.addCategory("   ", "home"))
        assertNull(e.addCategory("x".repeat(CategoryCatalog.MAX_NAME_LENGTH + 1), "home"))
        assertNull(e.addCategory("rent", "home")) // a built-in already has that name
        assertNotNull(e.addCategory("Gym", "personal"))
        assertNull(e.addCategory("GYM", "health"))
        assertEquals("other", assertNotNull(e.addCategory("Misc", "no-such-group")).group)
    }

    @Test fun usingItTeachesThePayeeLikeAnyCategory() {
        val e = ExpenseEngine()
        val gym = assertNotNull(e.addCategory("Gym", "personal"))
        val a = (e.ingest(sbiTo("CULT FIT KORAMANGALA", 1500, 1)) as IngestResult.Created).transaction
        e.confirmAndLearn(a.id, gym.id)
        val next = (e.ingest(sbiTo("CULT FIT KORAMANGALA", 1500, 2)) as IngestResult.Created).transaction
        assertEquals(gym.id, next.categoryId)
    }

    @Test fun deletingMakesItsSpendsUncategorisedAndForgetsThePayeeRule() {
        val e = ExpenseEngine()
        val gym = assertNotNull(e.addCategory("Gym", "personal"))
        val a = (e.ingest(sbiTo("CULT FIT KORAMANGALA", 1500, 1)) as IngestResult.Created).transaction
        e.confirmAndLearn(a.id, gym.id)
        assertEquals(1, e.countIn(gym.id))
        assertEquals(1, e.deleteCategory(gym.id))
        assertNull(e.transactions().single().categoryId)
        assertTrue(CategoryCatalog.all.none { it.id == gym.id })
        assertEquals(CategoryCatalog.UNCATEGORISED, CategoryCatalog.info(gym.id).id)
        val next = (e.ingest(sbiTo("CULT FIT KORAMANGALA", 1500, 2)) as IngestResult.Created).transaction
        assertTrue(next.categoryId != gym.id)
    }

    @Test fun builtInCategoriesCannotBeDeleted() {
        val e = ExpenseEngine()
        assertEquals(0, e.deleteCategory(CategoryCatalog.builtIn.first().id))
        assertTrue(CategoryCatalog.all.any { it.id == CategoryCatalog.builtIn.first().id })
    }

    @Test fun survivesRestartAndIsWipedWithAllData() {
        val rules = InMemoryCategoryRuleStore()
        val store = InMemoryTransactionStore()
        val pet = assertNotNull(ExpenseEngine(store = store, rules = rules).addCategory("Pet care", "home"))
        CategoryCatalog.setCustom(emptyList()) // as if the process died
        val again = ExpenseEngine(store = store, rules = rules)
        assertEquals("Pet care", CategoryCatalog.info(pet.id).short)
        again.deleteAllData()
        assertTrue(CategoryCatalog.customCategories.isEmpty())
        assertTrue(rules.customCategories().isEmpty())
    }

    @Test fun ownCategoriesCanHaveAColourThatSurvivesBackup() {
        val e = ExpenseEngine()
        val pets = e.addCategory("Pet care", "home", "#b0478f")!!
        assertEquals("#B0478F", pets.color)
        assertEquals("#B0478F", com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.colorOf(pets.id))
        assertTrue(e.setCategoryColor(pets.id, "#17865A"))
        assertFalse(e.setCategoryColor(pets.id, "#123456")) // not one of the colours
        val colours = com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.COLORS
        assertEquals(30, colours.size)
        assertEquals(colours.size, colours.toSet().size) // no repeats
        assertTrue(colours.all { Regex("#[0-9A-F]{6}").matches(it) })
        assertEquals("#D9831F", colours.first()) // first 12 unchanged, so saved choices still work
        assertTrue(e.setCategoryColor(pets.id, "#37474F")) // a new one at the end
        assertTrue(e.setCategoryColor(pets.id, "#17865A"))
        assertFalse(e.setCategoryColor("food.delivery", "#17865A")) // built-in keeps its group colour
        val json = com.chamansahu.kuberlekh.core.backup.BackupJson.encode(e.backupData(emptyList(), TestData.T0))
        val restored = ExpenseEngine()
        restored.restoreBackup(com.chamansahu.kuberlekh.core.backup.BackupJson.decode(json))
        assertEquals("#17865A", com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.colorOf(pets.id))
        assertTrue(restored.setCategoryColor(pets.id, null))
        assertEquals(null, com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.colorOf(pets.id))
    }
}
