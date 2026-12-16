// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.ruleset.RulesetRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tax class IV with factor (Faktorverfahren, para 39f EStG): the rules around the factor and one case of the BMF web
 * calculator written out.
 */
class TaxFactorTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun assertAmount(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun iv(gross: String, factor: String?, benefits: Benefits = Benefits()) = SalaryInput(
        year = 2026, month = 3, monthlyGross = d(gross), taxClass = TaxClass.IV, bundesland = Bundesland.BY,
        churchMember = true, childrenCount = 1, over23 = true, zusatzbeitragTotal = d("0.017"),
        benefits = benefits, taxFactor = factor?.let(::d),
    )

    @Test
    fun theFactorScalesLohnsteuerSoliAndTheChurchTaxBaseAsTheBmfCalculatorDoes() {
        // The BMF web calculator, 2026: 9,000 EUR a month, IV with factor 0,912, one child allowance, church tax in Bayern (8 %).
        // BMF: Lohnsteuer 2,044.66, Soli 22.97, Kirchensteuer 151.11.
        val withFactor = calculator.calculate(iv("9000", "0.912")).taxes
        assertAmount("2044.66", withFactor.lohnsteuer, "Lohnsteuer")
        assertAmount("22.97", withFactor.solidaritaetszuschlag, "Soli")
        assertAmount("151.11", withFactor.kirchensteuer, "Kirchensteuer")
        // Plain class IV is the factor 1: every part is higher.
        val plain = calculator.calculate(iv("9000", null)).taxes
        assertTrue(plain.lohnsteuer > withFactor.lohnsteuer && plain.solidaritaetszuschlag > withFactor.solidaritaetszuschlag && plain.kirchensteuer > withFactor.kirchensteuer)
    }

    @Test
    fun theFactorReachesThePapAsAfAndFAndPlainClassIVSendsAfZero() {
        val ruleset = RulesetRegistry.bundled.forDate(2026, 3)
        val with = PapAdapter.inputs(iv("4000", "0.5"), ruleset)
        assertEquals("1", with["af"])
        assertEquals("0.500", with["f"])
        // The PAP's own default is af=1 with f=1.0, so plain class IV must say af=0.
        val without = PapAdapter.inputs(iv("4000", null), ruleset)
        assertEquals("0", without["af"])
        assertNull(without["f"])
    }

    @Test
    fun aFactorOnlyAppliesWithClassIV() {
        for (taxClass in TaxClass.entries - TaxClass.IV) {
            val input = iv("4000", "0.912").copy(taxClass = taxClass)
            assertTrue(input.taxFactorProblem()!!.contains("tax class IV"), "$taxClass")
            assertFailsWith<IllegalArgumentException>("$taxClass") { calculator.calculate(input) }
        }
    }

    @Test
    fun theFactorIsBelowOneWithAtMostThreeDecimals() {
        // Para 39f (1) EStG: three decimals without rounding, entered only below 1; the BMF calculator takes 0,000 to 0,999
        // and refuses 1,000 and 1,500 ("Der Faktor muss im Bereich 0 bis 0,999 liegen!", as it answered).
        for (bad in listOf("1", "1.000", "1.5", "-0.001", "0.9125")) {
            val input = iv("4000", bad)
            assertTrue(input.taxFactorProblem() != null, bad)
            assertFailsWith<IllegalArgumentException>(bad) { calculator.calculate(input) }
        }
        for (good in listOf("0", "0.000", "0.001", "0.5", "0.999")) assertNull(iv("4000", good).taxFactorProblem(), good)
        // The factor 0 leaves no Lohnsteuer (the BMF web calculator agrees).
        assertAmount("0", calculator.calculate(iv("4000", "0.000")).taxes.total, "taxes at factor 0")
    }

    @Test
    fun aTaxAllowanceCannotStandBesideAFactor() {
        // Para 39f (1) sentence 6 EStG: the Finanzamt takes the allowances into the factor and enters none beside it.
        val both = iv("4000", "0.912", Benefits(taxAllowanceAnnual = d("1200")))
        assertTrue(both.taxFactorProblem()!!.contains("allowance"))
        assertFailsWith<IllegalArgumentException> { calculator.calculate(both) }
        assertNull(iv("4000", null, Benefits(taxAllowanceAnnual = d("1200"))).taxFactorProblem())
        assertNull(iv("4000", "0.912", Benefits(taxAllowanceAnnual = d("0"))).taxFactorProblem())
    }

    @Test
    fun theFactorIsWrittenWithThreeDecimals() {
        assertEquals("0.912", TaxFactor.format(d("0.912")))
        assertEquals("0.500", TaxFactor.format(d("0.5")))
        assertEquals("0.000", TaxFactor.format(d("0")))
        assertFailsWith<IllegalArgumentException> { TaxFactor.format(d("1")) }
    }

    @Test
    fun aOneTimePaymentIsTaxedWithTheFactorToo() {
        // The PAP multiplies the tax on other pay by f as well (STS); the BMF web form does not compute one-time payments,
        // so this checks the direction and the size against plain class IV: half the factor, half the tax (whole euros).
        fun oneOffTax(factor: String?) = calculator.calculate(iv("4000", factor).copy(oneOffs = listOf(OneOffPayment(d("5000"), month = 11)))).oneOffs.single().taxes.lohnsteuer
        val plain = oneOffTax(null)
        val half = oneOffTax("0.500")
        assertTrue((plain * d("0.5") - half).abs() <= d("1"), "plain ${plain.toPlainString()}, factor 0.5 ${half.toPlainString()}")
    }

    @Test
    fun aWunschnettoWithAFactorNeedsLessGross() {
        val reverse = ReverseCalculator(calculator)
        fun gross(factor: String?) = assertIs<ReverseCalculator.Outcome.Found>(reverse.grossFor(d("3000.00"), iv("1", factor))).input
        val withFactor = gross("0.912")
        assertEquals(d("0.912"), withFactor.taxFactor)
        assertTrue(withFactor.monthlyGross < gross(null).monthlyGross)
    }
}
