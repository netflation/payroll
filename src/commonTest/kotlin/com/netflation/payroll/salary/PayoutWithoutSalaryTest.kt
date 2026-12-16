// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.contract.SalaryJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * A month whose only pay is an Entschädigung ([SalaryInput.monthlyGross] 0): what is allowed and what stays refused. The tax
 * itself is held to the BMF interface (2026, proof/cases) and to the 2027 program run as Java in
 * Entschaedigung2027JavaTest.
 */
class PayoutWithoutSalaryTest {
    private val calculator = SalaryCalculator()
    private fun d(s: String): BigDecimal = Money.parse(s)
    private fun abfindung(amount: String = "50000", month: Int = 1) = OneOffPayment(d(amount), month, entschaedigung = true)
    private fun input(vararg payments: OneOffPayment, taxClass: TaxClass = TaxClass.I) =
        SalaryInput(2026, 1, d("0"), taxClass, Bundesland.NW, oneOffs = payments.toList())

    @Test
    fun everyTaxClassIsAllowed() {
        for (c in TaxClass.entries) {
            val r = calculator.calculate(input(abfindung(), taxClass = c))
            assertTrue(r.oneOffs.single().taxes.lohnsteuer.signum() >= 0, "$c")
            assertEquals(0, r.grossMonthly.signum())
        }
    }

    @Test
    fun theOneOffsNetIsTheAbfindungLessItsTaxes() {
        val one = calculator.calculate(input(abfindung())).oneOffs.single()
        assertTrue(one.net.compareTo(one.gross - one.taxes.total) == 0, one.net.toPlainString())
    }

    @Test
    fun theContractCarriesAMonthlyGrossOf0() {
        val decoded = SalaryJson.decodeInput(SalaryJson.encodeInput(input(abfindung())))
        assertEquals(0, decoded.monthlyGross.signum())
        val result = SalaryJson.encodeResult(calculator.calculate(decoded))
        assertTrue("\"grossMonthly\":\"0.00\"" in result && "\"netMonthly\":\"0.00\"" in result, result)
    }

    @Test
    fun everythingElseWithAMonthlyGrossOf0IsRefused() {
        fun refused(input: SalaryInput, words: String) {
            val e = assertFailsWith<IllegalArgumentException> { calculator.calculate(input) }
            assertTrue(words in e.message.orEmpty(), "${e.message}")
        }
        refused(input(), "monthlyGross must be positive")
        refused(input(abfindung(), OneOffPayment(d("3000"), 1)), "monthlyGross must be positive")
        refused(input(abfindung()).copy(employment = Employment.AZUBI), "ordinary employment")
        refused(input(abfindung()).copy(special = SpecialEmployment.MiniJob), "ordinary employment")
        refused(input(abfindung()).copy(benefits = Benefits(nonCashBenefit = d("50"))), "benefits")
        refused(input(abfindung()).copy(privateHealth = PrivateHealth(d("500"), d("80"), d("250"))), "statutorily insured")
        refused(SalaryInput(2024, 12, d("0"), TaxClass.I, Bundesland.NW, oneOffs = listOf(abfindung(month = 12))), "2025")
        refused(SalaryInput(2026, 1, d("-1"), TaxClass.I, Bundesland.NW), "monthlyGross must be positive")
    }
}
