package com.debtledger.app

import com.debtledger.app.data.local.Party
import com.debtledger.app.data.local.PartyType
import com.debtledger.app.data.local.PartyWithBalance
import com.debtledger.app.data.usecase.summarize
import com.debtledger.app.export.CsvUtil
import com.debtledger.app.ui.util.normalizeDigits
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountingTest {
    private fun item(type: PartyType, balance: Double) =
        PartyWithBalance(Party("p$balance$type", "name", type, createdAt = 0L), 1L, balance, null)

    @Test
    fun customerDebtAndSupplierDebtDoNotAddUp() {
        val r = summarize(listOf(item(PartyType.CUSTOMER, 10000.0), item(PartyType.SUPPLIER, 10000.0)))
        assertEquals(10000.0, r.receivable, 0.001)
        assertEquals(10000.0, r.payable, 0.001)
        assertEquals(0.0, r.net, 0.001)
    }

    @Test
    fun netIsReceivableMinusPayable() {
        val r = summarize(listOf(item(PartyType.CUSTOMER, 7000.0), item(PartyType.SUPPLIER, 2500.0)))
        assertEquals(4500.0, r.net, 0.001)
    }

    @Test
    fun csvFormulaPrefixIsNeutralized() {
        assertEquals("'=SUM(A1)", CsvUtil.text("=SUM(A1)"))
        assertEquals("'@cmd", CsvUtil.text("@cmd"))
        assertEquals("+967771234567", CsvUtil.text("+967771234567"))
        assertEquals("hello", CsvUtil.text("hello"))
    }

    @Test
    fun arabicDigitsAreNormalized() {
        assertEquals("1200.5", normalizeDigits("\u0661\u0662\u0660\u0660.\u0665"))
    }
}
