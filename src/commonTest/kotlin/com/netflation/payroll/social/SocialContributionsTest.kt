// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.social

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.ruleset.RulesetRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Expected values are worked out by hand from the statutory rule
 * (rate x min(gross, ceiling), half-up to cents), not copied from engine output.
 */
class SocialContributionsTest {
    private val r2026 = RulesetRegistry.bundled.byId("de-2026-01").social
    private val r2025 = RulesetRegistry.bundled.byId("de-2025-01").social

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun assertAmount(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun input(
        gross: String,
        childless: Boolean = false,
        sachsen: Boolean = false,
        kvz: String? = null,
        pkv: String? = null,
        children: Int = 0,
    ) = ContributionInput(d(gross), childless, sachsen, kvz?.let(::d), pkv?.let(::d), children)

    @Test
    fun monthlyCeilingsAreExact() {
        assertAmount("5812.5", r2026.healthBbgMonthly, "KV 2026")
        assertAmount("8450", r2026.pensionBbgMonthly, "RV 2026")
        assertAmount("5512.5", r2025.healthBbgMonthly, "KV 2025")
        assertAmount("8050", r2025.pensionBbgMonthly, "RV 2025")
    }

    @Test
    fun belowCeilings2026() {
        val r = SocialContributions.calculate(input("4000"), r2026)
        assertAmount("350.00", r.health.amount, "health")      // 4000 x (7.3 + 1.45) %
        assertAmount("372.00", r.pension.amount, "pension")    // 4000 x 9.3 %
        assertAmount("52.00", r.unemployment.amount, "unemployment") // 4000 x 1.3 %
        assertAmount("72.00", r.care.amount, "care")           // 4000 x 1.8 %
        assertAmount("846.00", r.total, "total")
        assertFalse(r.health.ceilingReached)
        assertNull(r.health.cappedSalary)
    }

    @Test
    fun healthAndCareCeilingReachedPensionNot2026() {
        val r = SocialContributions.calculate(input("6000"), r2026)
        assertAmount("508.59", r.health.amount, "health")      // 5812.50 x 8.75 % = 508.59375
        assertAmount("558.00", r.pension.amount, "pension")    // 6000 x 9.3 %
        assertAmount("78.00", r.unemployment.amount, "unemployment")
        assertAmount("104.63", r.care.amount, "care")          // 5812.50 x 1.8 % = 104.625, half-up
        assertTrue(r.health.ceilingReached)
        assertAmount("5812.5", r.health.cappedSalary!!, "capped")
        assertFalse(r.pension.ceilingReached)
    }

    @Test
    fun allCeilingsReached2026() {
        val r = SocialContributions.calculate(input("9000"), r2026)
        assertAmount("785.85", r.pension.amount, "pension")        // 8450 x 9.3 %
        assertAmount("109.85", r.unemployment.amount, "unemployment") // 8450 x 1.3 %
        assertTrue(r.pension.ceilingReached && r.unemployment.ceilingReached)
    }

    @Test
    fun exactlyAtCeilingIsNotReached() {
        val r = SocialContributions.calculate(input("5812.5"), r2026)
        assertFalse(r.health.ceilingReached)
        assertAmount("508.59", r.health.amount, "health")
    }

    @Test
    fun childlessSurchargeIsRoundedSeparately() {
        val r = SocialContributions.calculate(input("3333.33", childless = true), r2026)
        // 3333.33 x 1.8 % = 59.99994 -> 60.00 ; x 0.6 % = 19.99998 -> 20.00
        assertAmount("80.00", r.care.amount, "care")
        assertAmount("0.024", r.care.nominalRate, "rate")
    }

    @Test
    fun sachsenEmployeePaysHalfPercentMoreCare() {
        val r = SocialContributions.calculate(input("4000", sachsen = true), r2026)
        assertAmount("92.00", r.care.amount, "care") // 4000 x 2.3 %
    }

    @Test
    fun insurerZusatzbeitragReplacesAverage() {
        val r = SocialContributions.calculate(input("4000", kvz = "0.035"), r2026)
        assertAmount("362.00", r.health.amount, "health") // 4000 x (7.3 + 1.75) %
    }

    @Test
    fun year2025UsesItsOwnRates() {
        val r = SocialContributions.calculate(input("4000"), r2025)
        assertAmount("342.00", r.health.amount, "health") // 4000 x (7.3 + 1.25) %
    }

    @Test
    fun privateHealthInsuranceReplacesGkvAndCare() {
        val r = SocialContributions.calculate(input("4000", pkv = "450"), r2026)
        assertAmount("450", r.health.amount, "health")
        assertAmount("0", r.care.amount, "care")
        assertAmount("372.00", r.pension.amount, "pension")
    }

    @Test
    fun rejectsNonPositiveGross() {
        assertFailsWith<IllegalArgumentException> { SocialContributions.calculate(input("0"), r2026) }
        assertFailsWith<IllegalArgumentException> { SocialContributions.calculate(input("-1"), r2026) }
    }

    @Test
    fun careDiscountPerChildFromSecondToFifth() {
        fun care(children: Int, sachsen: Boolean = false) =
            SocialContributions.calculate(input("4000", sachsen = sachsen, children = children), r2026).care
        assertAmount("72.00", care(0).amount, "0 children, no surcharge flag") // 1.8 %
        assertAmount("72.00", care(1).amount, "1 child")
        assertAmount("62.00", care(2).amount, "2 children")  // 1.55 %
        assertAmount("32.00", care(5).amount, "5 children")  // 0.8 %
        assertAmount("32.00", care(9).amount, "9 children capped")
        assertAmount("82.00", care(2, sachsen = true).amount, "Sachsen 2 children") // 2.05 %
        assertAmount("0.0155", care(2).nominalRate, "nominal rate")
    }

    @Test
    fun childlessSurchargeAndChildrenExclude() {
        assertFailsWith<IllegalArgumentException> {
            SocialContributions.calculate(input("4000", childless = true, children = 1), r2026)
        }
    }

    // ---- Rechtskreis Ost until 2024 (SVBezGrV 2024: 90,600 EUR West, 89,400 EUR Ost, 62,100 EUR health and care) ----

    @Test
    fun aRulesetWithOneCeilingIgnoresTheRechtskreis() {
        // From 2025 there is a single ceiling and no Ost value.
        assertNull(r2025.pensionBbgAnnualEast)
        assertAmount(r2025.pensionBbgMonthly(east = false).toPlainString(), r2025.pensionBbgMonthly(east = true), "2025")
    }

    // ---- the Zusatzbeitrag is rounded apart from the general health contribution ----

    // ---- 2023 (SVBezGrV 2023: 87,600 West, 85,200 Ost, 59,850 health and care; PUEG from 2023-07-01) ----
}
