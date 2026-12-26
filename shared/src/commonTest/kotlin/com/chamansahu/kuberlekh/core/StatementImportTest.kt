package com.chamansahu.kuberlekh.core

import com.chamansahu.kuberlekh.core.model.*
import com.chamansahu.kuberlekh.core.statement.Narration
import com.chamansahu.kuberlekh.core.statement.StatementReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A bank statement fills in what the SMS missed, and never counts anything twice. */
class StatementImportTest {
    private val ist = 330
    private val csv = """
        Account Statement,,,,,
        Name: XXXX,,,,,
        Date,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance
        24/12/26,UPI-UDUPI CAFE-udupi@okicici-UTIB0000123-412345678901-UPI,412345678901,24/12/26,240.00,,"9,760.00"
        25/12/26,UPI/DR/412345678902/SHARMA KIRANA/SBIN/sharma@ybl/Payment,412345678902,25/12/26,120.00,,"9,640.00"
        25/12/26,ATM CASH WDL NWD-123456,000000,25/12/26,"2,000.00",,"7,640.00"
        26/12/26,UPI/CR/412345678903/RAVI KUMAR/HDFC/ravi@okaxis/rent share,412345678903,26/12/26,,"1,500.00","9,140.00"
        ,Closing balance,,,,,9140.00
    """.trimIndent()

    @Test fun readsAnIndianBankCsv() {
        val p = StatementReader.read(StatementReader.csv(csv), ist)
        assertEquals(4, p.rows.size)
        assertEquals(Money(24_000), p.rows[0].amount)
        assertEquals(Direction.DEBIT, p.rows[0].direction)
        assertEquals(Money(976_000), p.rows[0].balance)
        assertEquals(Direction.CREDIT, p.rows[3].direction)
        assertEquals(Money(150_000), p.rows[3].amount)
    }

    @Test fun matchesWhatSmsAlreadyHadAndAddsOnlyTheMissing() {
        val e = ExpenseEngine()
        // the ₹240 came by SMS; the ₹120 (under ₹500) didn't
        e.ingest(TestData.sms("AD-HDFCBK", "Spent Rs.240.00 On HDFC Bank Card 4521 At UDUPI CAFE On 2026-12-24:19:42:10.Not You? Call 18002586161", TestData.T0))
        val before = e.transactions().size
        val rows = StatementReader.read(StatementReader.csv(csv), ist).rows.map { it.copy(atMillis = TestData.T0 + (it.atMillis - StatementReader.read(StatementReader.csv(csv), ist).rows[0].atMillis)) }
        val r = e.importStatement(rows, null, "HDFC Bank")
        assertEquals(1, r.matched)
        assertEquals(3, r.added.size)
        assertEquals(before + 3, e.transactions().size)
        val kirana = r.added.first { it.amount == Money(12_000) }
        assertEquals("Sharma Kirana", kirana.merchant)
        assertEquals(TxnStatus.DRAFT, kirana.status)               // to review, never confirmed on its own
        assertEquals(PaymentMode.UPI, kirana.mode)
        assertEquals(TxnKind.TRANSFER, r.added.first { it.amount == Money(200_000) }.kind)   // ATM cash: not spending
        assertEquals(TxnKind.INCOME, r.added.first { it.direction == Direction.CREDIT }.kind)
        // the same statement again adds nothing
        val again = e.importStatement(rows, null, "HDFC Bank")
        assertTrue(again.added.isEmpty())
        assertEquals(4, again.alreadyImported)
    }

    @Test fun deletedRowsStayDeleted() {
        val e = ExpenseEngine()
        val rows = StatementReader.read(StatementReader.csv(csv), ist).rows
        val added = e.importStatement(rows, "1234", "HDFC Bank").added
        e.delete(added.first().id)
        val again = e.importStatement(rows, "1234", "HDFC Bank")
        assertEquals(1, again.deleted)
        assertTrue(again.added.isEmpty())
    }

    @Test fun datesAndAmountsInBankFormats() {
        assertEquals(24, StatementReader.parseDate("24-Dec-2026")!!.day)
        assertEquals(12, StatementReader.parseDate("24 Dec 2026")!!.month)
        assertEquals(2026, StatementReader.parseDate("24/12/26")!!.year)
        assertEquals(24, StatementReader.parseDate("2026-12-24")!!.day)
        assertNull(StatementReader.parseDate("Opening balance"))
        assertEquals(StatementReader.parseDate("24/12/2026"), StatementReader.parseDate("46380"))   // Excel day number
        assertEquals(Money(12_345_678), StatementReader.parseAmount("1,23,456.78"))
        assertNull(StatementReader.parseAmount(""))
        assertEquals("Udupi Cafe", Narration.payee("UPI-UDUPI CAFE-udupi@okicici-UTIB0000123-412345678901-UPI"))
    }

    @Test fun oneAmountColumnWithDrCr() {
        val t = StatementReader.csv("Txn Date,Description,Amount,Dr/Cr,Balance\n01-12-2026,POS AMAZON,499.00,DR,1000.00\n02-12-2026,NEFT SALARY,50000.00,CR,51000.00\n03-12-2026,ODD LINE,10.00,,51000.00")
        val p = StatementReader.read(t, ist)
        assertEquals(2, p.rows.size)               // no Dr/Cr: skipped, never guessed
        assertEquals(Direction.CREDIT, p.rows[1].direction)
        assertEquals(1, p.skippedLines)
    }

    private val day = 86_400_000L
    private fun rows(text: String) = StatementReader.read(StatementReader.csv(text), ist).rows
    private val head = "Date,Narration,Ref No,Withdrawal Amt.,Deposit Amt.,Closing Balance\n"

    @Test fun sameStatementAsCsvAndAsExcelAddsNothingTheSecondTime() {
        val e = ExpenseEngine()
        val csvRows = rows(head + "24/12/26,UPI/DR/0412345678/SHARMA KIRANA/SBIN,0412345678,120.00,,9640.00\n")
        // Excel: the date as a day number, leading zero dropped from the ref, number without commas, different spacing
        val xlsRows = rows(head + "46380,UPI/DR/0412345678/SHARMA  KIRANA/SBIN,412345678,120,,9640\n")
        assertEquals(1, e.importStatement(csvRows, "1234", "SBI").added.size)
        val second = e.importStatement(xlsRows, "1234", "SBI")
        assertTrue(second.added.isEmpty())
        assertEquals(1, e.transactions().size)
    }

    @Test fun overlappingStatementsDontDuplicate() {
        val e = ExpenseEngine()
        val dec = rows(head + "20/12/26,UPI-CHAI POINT-x@ybl,1,20.00,,1000.00\n24/12/26,UPI-AUTO-y@ybl,2,80.00,,920.00\n")
        val mid = rows(head + "24/12/26,UPI-AUTO-y@ybl,2,80.00,,920.00\n03/01/27,UPI-KIRANA-z@ybl,3,300.00,,620.00\n")
        e.importStatement(dec, "1234", "SBI")
        val r = e.importStatement(mid, "1234", "SBI")
        assertEquals(1, r.added.size)
        assertEquals(3, e.transactions().size)
    }

    @Test fun bankPostsTwoDaysAfterTheSmsAndItStillMatches() {
        val e = ExpenseEngine()
        e.ingest(TestData.sms("AD-HDFCBK", "Spent Rs.240.00 On HDFC Bank Card 4521 At UDUPI CAFE On 2026-12-24:19:42:10.Not You? Call 18002586161", TestData.T0))
        val r0 = rows(head + "26/12/26,POS UDUPI CAFE,9,240.00,,5000.00\n")
        val shifted = r0.map { it.copy(atMillis = TestData.T0 + 2 * day) }
        val r = e.importStatement(shifted, null, "HDFC Bank")
        assertEquals(1, r.matched)
        assertTrue(r.added.isEmpty())
    }

    @Test fun anSmsArrivingAfterTheImportJoinsTheStatementEntry() {
        val e = ExpenseEngine()
        val r0 = rows(head + "24/12/26,POS UDUPI CAFE,9,240.00,,5000.00\n").map { it.copy(atMillis = TestData.T0) }
        e.importStatement(r0, "4521", "HDFC Bank")
        e.ingest(TestData.sms("AD-HDFCBK", "Spent Rs.240.00 On HDFC Bank Card 4521 At UDUPI CAFE On 2026-12-24:19:42:10.Not You? Call 18002586161", TestData.T0 + 3 * 3_600_000))
        assertEquals(1, e.transactions().size)
        assertTrue(SourceType.SMS in e.transactions().single().sourceTypes)
    }

    @Test fun twoIdenticalSmallPaymentsTheSameDayAreBothKept() {
        val e = ExpenseEngine()
        val r = rows("Date,Narration,Withdrawal Amt.,Deposit Amt.\n24/12/26,UPI-CHAI-x@ybl,20.00,\n24/12/26,UPI-CHAI-x@ybl,20.00,\n")
        assertEquals(2, e.importStatement(r, "1234", "SBI").added.size)
        assertTrue(e.importStatement(r, "1234", "SBI").added.isEmpty())   // and still nothing twice
    }

    @Test fun aSpentWithNoSmsEntryIsReplacedByTheRealPayments() {
        val store = InMemoryTransactionStore()
        val e = ExpenseEngine(store = store)
        // what a balance gap added earlier: one ₹100 entry for money that left with no SMS
        store.upsert(Transaction(id = "g1", amount = Money(10_000), myShare = Money(10_000), direction = Direction.DEBIT, kind = TxnKind.SPEND,
            mode = PaymentMode.UNKNOWN, accountLast4 = "1234", merchant = GAP_NAME, categoryId = null, occurredAtMillis = TestData.T0 + day,
            status = TxnStatus.DRAFT, sourceEventIds = emptyList(), sourceTypes = setOf(SourceType.MANUAL), reference = null, confidence = 1.0))
        val r0 = rows("Date,Narration,Withdrawal Amt.,Deposit Amt.\n24/12/26,UPI-CHAI-x@ybl,20.00,\n24/12/26,UPI-AUTO-y@ybl,80.00,\n").map { it.copy(atMillis = TestData.T0) }
        val r = e.importStatement(r0, "1234", "SBI")
        assertEquals(2, r.added.size)
        assertEquals(1, r.replacedGapEntries)
        assertEquals(10_000L, e.transactions().sumOf { it.amount.paise })   // ₹100 once, not twice
    }
}
