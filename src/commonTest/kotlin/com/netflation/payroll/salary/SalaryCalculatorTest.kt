// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Engine
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.UnsupportedRulesetException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SalaryCalculatorTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun assertAmount(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun input(
        gross: String,
        taxClass: TaxClass = TaxClass.I,
        land: Bundesland = Bundesland.BE,
        church: Boolean = false,
        children: Int = 0,
        over23: Boolean = true,
        zusatz: String? = null,
        year: Int = 2026,
        month: Int = 1,
    ) = SalaryInput(year, month, d(gross), taxClass, land, church, children, over23, zusatz?.let(::d))

    // Lohnsteuer and Soli below are the BMF interface's answers for the same case (its id first);
    // everything else is worked out by hand.

    @Test
    fun churchTaxIsRateOnPapBase_BerlinNineProzent() {
        // BL_BE_CHURCH_2026: LSt 524.50, BK 524.50. KiSt 9 % = 47.205 -> 47.20 (fractions of a cent are dropped, as in the
        // BMF web calculator; before 2026-10 the engine rounded half up to 47.21).
        // SV: KV 350 + RV 372 + AV 52 + PV (1.8 + 0.6 childless) % = 96 -> 870.
        val r = calculator.calculate(input("4000", church = true))
        assertAmount("524.50", r.taxes.lohnsteuer, "LSt")
        assertAmount("47.20", r.taxes.kirchensteuer, "KiSt")
        assertAmount("870.00", r.social.total, "SV")
        assertAmount("2558.30", r.netMonthly, "net") // 4000 - 524.50 - 47.20 - 870
    }

    @Test
    fun churchTaxIsEightProzentInBayernAndBadenWuerttemberg() {
        assertAmount("41.96", calculator.calculate(input("4000", land = Bundesland.BY, church = true)).taxes.kirchensteuer, "BY") // 524.50 x 8 %
        assertAmount("41.96", calculator.calculate(input("4000", land = Bundesland.BW, church = true)).taxes.kirchensteuer, "BW")
    }

    @Test
    fun churchTaxUsesBaseAfterChildAllowancesNotLohnsteuer() {
        // COMBO_TK3_BY_CHURCH_2026: LSt 630.33, BK 412.33. KiSt = 412.33 x 8 % = 32.9864 -> 32.98 (fractions of a cent dropped).
        // (An earlier calculator took 8 % of the Lohnsteuer: 50.43.)
        val r = calculator.calculate(input("6000", TaxClass.III, Bundesland.BY, church = true, children = 1))
        assertAmount("630.33", r.taxes.lohnsteuer, "LSt")
        assertAmount("412.33", r.taxes.kirchensteuerBasis, "BK")
        assertAmount("32.98", r.taxes.kirchensteuer, "KiSt")
    }

    @Test
    fun noChurchMemberMeansNoChurchTax() {
        val r = calculator.calculate(input("4000"))
        assertAmount("0", r.taxes.kirchensteuer, "KiSt")
        assertAmount("0", r.taxes.kirchensteuerBasis, "BK")
    }

    @Test
    fun threeChildrenGetTwoCareDiscounts() {
        // CHILDREN_3_2026: LSt 538.00. Care 1.8 % - 2 x 0.25 % = 1.3 % of 4000 = 52.
        // SV 350 + 372 + 52 + 52 = 826.
        val r = calculator.calculate(input("4000", children = 3))
        assertAmount("538.00", r.taxes.lohnsteuer, "LSt")
        assertAmount("52.00", r.social.care.amount, "care")
        assertAmount("826.00", r.social.total, "SV")
        assertAmount("2636.00", r.netMonthly, "net")
    }

    @Test
    fun careDiscountStartsAtSecondChildAndStopsAtFifth() {
        fun care(children: Int) = calculator.calculate(input("4000", children = children)).social.care.amount
        assertAmount("72.00", care(1), "1 child: no discount, no childless surcharge") // 1.8 %
        assertAmount("62.00", care(2), "2 children") // 1.55 %
        assertAmount("32.00", care(5), "5 children") // 0.8 %
        assertAmount("32.00", care(8), "8 children: discount capped at the 5th child")
    }

    @Test
    fun childlessUnder23PaysNoSurcharge() {
        // UNDER23_CHILDLESS_2026: care 1.8 % = 72.
        val r = calculator.calculate(input("4000", over23 = false))
        assertAmount("72.00", r.social.care.amount, "care")
    }

    @Test
    fun resultCarriesEngineAndRulesetIdentity() {
        val r = calculator.calculate(input("4000"))
        assertEquals(Engine.VERSION, r.engineVersion)
        assertEquals("de-2026-01", r.rulesetId)
        assertEquals("de-2025-01", calculator.calculate(input("4000", year = 2025, month = 6)).rulesetId)
    }

    @Test
    fun rejectsDatesWithoutRuleset() {
        assertFailsWith<UnsupportedRulesetException> { calculator.calculate(input("4000", year = 2027)) }
        assertFailsWith<UnsupportedRulesetException> { calculator.calculate(input("4000", year = 2018, month = 12)) }
    }

    @Test
    fun rejectsInvalidInput() {
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("0")) }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("-100")) }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000.005")) } // not whole cents
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000", children = -1)) }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000", zusatz = "0.02695")) } // 2.695 %
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000", month = 13)) }
    }

    @Test
    fun insurerZusatzbeitragChangesHealthAndTax() {
        // ZUSATZBEITRAG_CUSTOM_2026: 2.69 % total, LSt 525.75 (official). KV = 4000 x (7.3 + 1.345) % = 345.80.
        val r = calculator.calculate(input("4000", zusatz = "0.0269"))
        assertAmount("525.75", r.taxes.lohnsteuer, "LSt")
        assertAmount("345.80", r.social.health.amount, "KV")
    }

    @Test
    fun netIsGrossMinusTaxesMinusSocialAlways() {
        for (gross in listOf("1100", "2500.55", "5812.50", "9000", "25000")) {
            for (tc in TaxClass.entries) {
                val r = calculator.calculate(input(gross, tc, church = true, children = if (tc == TaxClass.III) 2 else 0))
                assertAmount(
                    (d(gross) - r.taxes.total - r.social.total).toPlainString(),
                    r.netMonthly,
                    "net $gross $tc",
                )
                assertTrue(r.netMonthly.signum() > 0 && r.netMonthly < d(gross), "net within (0, gross) for $gross $tc")
            }
        }
    }

    @Test
    fun netNeverFallsAsGrossRises() {
        for (tc in listOf(TaxClass.I, TaxClass.III, TaxClass.V)) {
            var previous = BigDecimal.ZERO
            var gross = 1000
            while (gross <= 14000) {
                val net = calculator.calculate(input(gross.toString(), tc)).netMonthly
                assertTrue(net >= previous, "net fell at gross $gross for $tc: $previous -> ${net.toPlainString()}")
                previous = net
                gross += 100
            }
        }
    }

    @Test
    fun everyBundledYearCalculates() {
        for (year in RulesetRegistry.bundled.supportedYears) {
            val r = calculator.calculate(input("4000", year = year))
            assertTrue(r.netMonthly > d("2000"), "plausible net for $year")
        }
    }
}
