package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.categorize.Categories
import com.chamansahu.kuberlekh.core.categorize.MerchantNames
import com.chamansahu.kuberlekh.core.model.TxnKind
import com.chamansahu.kuberlekh.core.review.reviewReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Brand names, non-spend payees and categories the user teaches. Invented data only. */
class LearningAndBrandsTest {
    private val H = 3_600_000L
    private fun sbiTo(payee: String, rupees: Int, n: Int) =
        TestData.sms("AD-SBIUPI", "Dear UPI user A/C X1234 debited by $rupees.0 on date 21Nov26 trf to $payee Refno 4321000000$n If not u? call 1800000000. -SBI", TestData.T0 + n * H)

    @Test fun bankNamesBecomeBrands() {
        assertEquals("Swiggy", MerchantNames.brand("BUNDL TECHNOLOGIES")?.name)
        assertEquals("Swiggy Instamart", MerchantNames.brand("SWIGGYINSTAMARTE")?.name)
        assertEquals("Swiggy Instamart", MerchantNames.brand("SWIGGY INST")?.name)
        assertEquals("Swiggy", MerchantNames.brand("WWW SWIGGY IN")?.name)
        assertEquals("Flipkart", MerchantNames.brand("PYU*FLIPKART")?.name)
        assertEquals("Zomato", MerchantNames.brand("ETERNAL LIM")?.name)
        assertEquals("Myntra", MerchantNames.brand("PYU*MYNTRA DESIGNS PRI")?.name)
        assertNull(MerchantNames.brand("RAVI KUMAR"))
        assertNull(MerchantNames.brand("MOREISH FOODS"))
        assertEquals("More Supermarket", MerchantNames.brand("MORE BANGALORE")?.name)
    }

    @Test fun brandGivesNameAndCategory() {
        val e = ExpenseEngine()
        val t = (e.ingest(sbiTo("SWIGGY INST", 312, 1)) as IngestResult.Created).transaction
        assertEquals("Swiggy Instamart", t.merchant)
        assertEquals(Categories.GROCERIES_QUICK, t.categoryId)
    }

    @Test fun investmentsAndCardBillsAreNotSpending() {
        val e = ExpenseEngine()
        val inv = (e.ingest(sbiTo("SHAREMARKET", 5000, 1)) as IngestResult.Created).transaction
        assertEquals(TxnKind.TRANSFER, inv.kind)
        assertEquals(Categories.INVESTMENTS, inv.categoryId)
        val bill = (e.ingest(sbiTo("DREAMPLUG TECHN", 12000, 2)) as IngestResult.Created).transaction
        assertEquals(TxnKind.CARD_BILL_PAYMENT, bill.kind)
        assertFalse(inv.needsReview || bill.needsReview)
        assertEquals(0L, e.spendBetween(0, Long.MAX_VALUE).paise)
    }

    @Test fun shopTypeWords() {
        val e = ExpenseEngine()
        val t = (e.ingest(sbiTo("SHIVA MEDICAL AN", 240, 1)) as IngestResult.Created).transaction
        assertEquals(Categories.HEALTH_MEDICAL, t.categoryId)
    }

    @Test fun teachingACategoryAppliesToOthersAndFuture() {
        val e = ExpenseEngine()
        val a = (e.ingest(sbiTo("UDUPI GARDEN", 120, 1)) as IngestResult.Created).transaction
        e.ingest(sbiTo("UDUPI GARDEN", 90, 2))
        e.ingest(sbiTo("UDUPI GARDEN", 150, 3))
        assertEquals(3, e.toReview().size)

        assertEquals(2, e.confirmAndLearn(a.id, Categories.FOOD_EATING_OUT))
        assertTrue(e.toReview().isEmpty())

        val later = (e.ingest(sbiTo("UDUPI GARDEN", 80, 4)) as IngestResult.Created).transaction
        assertEquals(Categories.FOOD_EATING_OUT, later.categoryId)
        assertFalse(later.needsReview)
    }

    @Test fun teachingDoesNotTouchConfirmedOrOtherMerchants() {
        val e = ExpenseEngine()
        val a = (e.ingest(sbiTo("UDUPI GARDEN", 120, 1)) as IngestResult.Created).transaction
        val b = (e.ingest(sbiTo("UDUPI GARDEN", 90, 2)) as IngestResult.Created).transaction
        val other = (e.ingest(sbiTo("SAGAR STORES", 60, 3)) as IngestResult.Created).transaction
        e.confirm(b.id, Categories.GROCERIES_DAILY)
        e.confirmAndLearn(a.id, Categories.FOOD_EATING_OUT)
        assertEquals(Categories.GROCERIES_DAILY, e.transactions().single { it.id == b.id }.categoryId)
        assertNull(e.transactions().single { it.id == other.id }.categoryId)
    }

    @Test fun deleteAllDataForgetsRules() {
        val e = ExpenseEngine()
        val a = (e.ingest(sbiTo("UDUPI GARDEN", 120, 1)) as IngestResult.Created).transaction
        e.confirmAndLearn(a.id, Categories.FOOD_EATING_OUT)
        e.deleteAllData()
        val t = (e.ingest(sbiTo("UDUPI GARDEN", 80, 2)) as IngestResult.Created).transaction
        assertNull(t.categoryId)
    }

    @Test fun keysIgnoreCompanySuffixes() {
        assertEquals(MerchantNames.key("SAGAR STORES PVT LTD"), MerchantNames.key("Sagar Stores"))
        assertEquals("BRAND:FLIPKART", MerchantNames.key("FLIPKART INTERNET PVT"))
    }

    @Test fun refreshFixesOlderDrafts() {
        val store = InMemoryTransactionStore()
        val e = ExpenseEngine(store = store)
        val t = (e.ingest(sbiTo("UDUPI GARDEN", 120, 1)) as IngestResult.Created).transaction
        // Pretend an older version saved these raw.
        store.upsert(t.copy(merchant = "SHAREMARKET", categoryId = null))
        store.upsert(t.copy(id = "old2", merchant = "SWIGGY INST · Fresh Mart", categoryId = null))
        assertEquals(2, e.refreshDrafts())
        val inv = store.get(t.id)!!
        assertEquals(TxnKind.TRANSFER, inv.kind)
        assertEquals("PhonePe Share.Market", inv.merchant)
        val sw = store.get("old2")!!
        assertEquals("Swiggy Instamart · Fresh Mart", sw.merchant)
        assertEquals(Categories.GROCERIES_QUICK, sw.categoryId)
        assertEquals(0, e.refreshDrafts())
    }
}

class ReviewWindowTest {
    @Test fun onlyRecentSpendsAreAskedAbout() {
        val e = ExpenseEngine()
        val day = 86_400_000L
        val now = TestData.T0 + 100 * day
        fun sbi(payee: String, at: Long, n: Int) = TestData.sms("AD-SBIUPI",
            "Dear UPI user A/C X1234 debited by 50.0 on date 21Nov26 trf to $payee Refno 5321000000$n If not u? call 1800000000. -SBI", at)
        e.ingest(sbi("OLD SHOP", now - 60 * day, 1))
        e.ingest(sbi("OLDER SHOP", now - 45 * day, 2))
        e.ingest(sbi("NEW SHOP", now - 2 * day, 3))
        assertEquals(1, e.recentToReview(now).size)
        assertEquals(2, e.olderToReview(now).size)
        assertEquals(2, e.acceptOlder(now))
        assertEquals(1, e.toReview().size)
    }
}

class ReviewDetailsTest {
    @Test fun institutionIsKeptAndCombinedWithApp() {
        val e = ExpenseEngine()
        val t = (e.ingest(TestData.sms("VM-HDFCBK", TestData.HDFC_CC)) as IngestResult.Created).transaction
        assertEquals("HDFC Bank", t.institution)
        val merged = (e.ingest(TestData.notif("in.swiggy.android", TestData.SWIGGY_NOTIF, TestData.T0 + 60_000)) as IngestResult.Merged).transaction
        assertEquals("HDFC Bank · Swiggy", merged.institution)
    }

    @Test fun sameMessageReadTwiceIsNotCountedTwice() {
        val e = ExpenseEngine()
        val sms = TestData.sms("AD-SBIUPI", TestData.SBI_UPI)
        e.ingest(sms)
        assertTrue(e.ingest(sms) is IngestResult.Merged)
        assertEquals(1, e.transactions().size)
    }

    @Test fun reasonsAreSpecific() {
        val e = ExpenseEngine()
        val noPayee = (e.ingest(TestData.sms("AX-CENTBK", "A/c 3XXXXX1111 debited by Rs. 603 Total Bal: Rs.  4,233.97 CR Clr Bal: Rs. 4,233.97 CR. -CBoI")) as IngestResult.Created).transaction
        assertEquals(com.chamansahu.kuberlekh.core.review.ReviewReason.NO_PAYEE, noPayee.reviewReason())
        val newPayee = (e.ingest(TestData.sms("AD-SBIUPI", TestData.SBI_UPI.replace("UDUPI CAFE", "SAGAR STORES"), TestData.T0 + 3_600_000)) as IngestResult.Created).transaction
        assertEquals(com.chamansahu.kuberlekh.core.review.ReviewReason.NEW_PAYEE, newPayee.reviewReason())
    }

    @Test fun latestFirst() {
        val e = ExpenseEngine()
        fun sbi(n: Int, at: Long) = TestData.sms("AD-SBIUPI",
            "Dear UPI user A/C X1234 debited by 5$n.0 on date 21Nov26 trf to SHOP $n Refno 6321000000$n If not u? call 1800000000. -SBI", at)
        e.ingest(sbi(1, TestData.T0 + 3_600_000))
        e.ingest(sbi(2, TestData.T0 + 7_200_000))
        e.ingest(sbi(3, TestData.T0))
        val r = e.recentToReview(TestData.T0 + 10_000_000)
        assertEquals(r.sortedByDescending { it.occurredAtMillis }, r)
    }
}
