// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.social

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.UnsupportedRulesetException
import com.netflation.payroll.salary.Bundesland
import com.netflation.payroll.salary.PrivateHealth
import com.netflation.payroll.salary.SalaryCalculator
import com.netflation.payroll.salary.SalaryInput
import com.netflation.payroll.salary.TaxClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The limits are typed in from the Sozialversicherungs-Rechengrößen-Verordnung of each year (para 2 (1) and (2); the DRV's summa
 * summarum Lexikon lists the same figures), not read from the
 * rulesets; the rules from para 6 SGB V and the GKV-Spitzenverband's Grundsätzliche Hinweise of 20 March 2019.
 */
class HealthInsuranceLimitTest {
    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun assertAmount(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    /** year to (para 6 (6), para 6 (7)) */
    private val limits = mapOf(
        2025 to ("73800" to "66150"),
        2026 to ("77400" to "69750"),
    )

    @Test
    fun theLimitOfEveryYearInEveryMonth() {
        // Every year the build carries; a new year fails here until its limits are typed in.
        val years = RulesetRegistry.bundled.supportedYears
        assertTrue(years.all { it in limits }, "type in the limits of ${years - limits.keys}")
        for ((year, pair) in limits.filterKeys { it in years }) {
            for (month in 1..12) {
                val general = HealthInsuranceLimit.check(year, month, d("1000"))
                assertEquals(HealthLimitKind.GENERAL, general.limitKind)
                assertAmount(pair.first, general.limitAnnual, "general $year-$month")
                val special = HealthInsuranceLimit.check(year, month, d("1000"), freeAndPrivateOn31Dec2002 = true)
                assertEquals(HealthLimitKind.SPECIAL_2002, special.limitKind)
                assertAmount(pair.second, special.limitAnnual, "special $year-$month")
            }
        }
    }

    @Test
    fun payExactlyAtTheLimitIsNotAbove() {
        // 77,400 / 12 = 6,450.00: "übersteigt" (para 6 (1) Nr. 1 SGB V) is strict; the circular counts "exactly at" as below.
        val at = HealthInsuranceLimit.check(2026, 6, d("6450.00"))
        assertAmount("77400", at.regularAnnualPay, "at the limit")
        assertFalse(at.exceedsLimit)
        assertAmount("0", at.margin, "margin at the limit")

        val cent = HealthInsuranceLimit.check(2026, 6, d("6450.01"))
        assertTrue(cent.exceedsLimit)
        assertAmount("0.12", cent.margin, "one cent a month above")

        // The special limit 2026: 69,750 / 12 = 5,812.50.
        assertFalse(HealthInsuranceLimit.check(2026, 1, d("5812.50"), freeAndPrivateOn31Dec2002 = true).exceedsLimit)
        assertTrue(HealthInsuranceLimit.check(2026, 1, d("5812.51"), freeAndPrivateOn31Dec2002 = true).exceedsLimit)
    }

    @Test
    fun onlyRegularOneTimePaymentsCount() {
        // 6,000 a month = 72,000. A contractual Weihnachtsgeld of 6,000 counts (circular 2.2): 78,000, above 77,400.
        val withChristmas = HealthInsuranceLimit.check(2026, 3, d("6000"), listOf(AnnualOneOff(d("6000"), regular = true)))
        assertAmount("78000", withChristmas.regularAnnualPay, "with a regular payment")
        assertAmount("6000", withChristmas.regularOneOffs, "counted")
        assertAmount("0", withChristmas.ignoredOneOffs, "ignored")
        assertTrue(withChristmas.exceedsLimit)
        assertAmount("600", withChristmas.margin, "margin")

        // The same amount as a bonus on the year's result does not count (circular 2.3): 72,000, below.
        val withBonus = HealthInsuranceLimit.check(2026, 3, d("6000"), listOf(AnnualOneOff(d("6000"), regular = false)))
        assertAmount("72000", withBonus.regularAnnualPay, "with a variable payment")
        assertAmount("6000", withBonus.ignoredOneOffs, "ignored")
        assertFalse(withBonus.exceedsLimit)
        assertAmount("-5400", withBonus.margin, "margin")

        val both = HealthInsuranceLimit.check(
            2026, 3, d("6000"),
            listOf(AnnualOneOff(d("3000"), regular = true), AnnualOneOff(d("1500"), regular = false), AnnualOneOff(d("400"), regular = true)),
        )
        assertAmount("75400", both.regularAnnualPay, "two regular, one variable")
        assertAmount("3400", both.regularOneOffs, "counted")
        assertAmount("1500", both.ignoredOneOffs, "ignored")
    }

    @Test
    fun theSpecialLimitOfThoseInsuredPrivatelyIn2002() {
        // 6,000 a month in 2026: below the general limit (77,400), above the special one (69,750).
        val general = HealthInsuranceLimit.check(2026, 1, d("6000"))
        assertFalse(general.exceedsLimit)
        assertAmount("-5400", general.margin, "general")
        val special = HealthInsuranceLimit.check(2026, 1, d("6000"), freeAndPrivateOn31Dec2002 = true)
        assertTrue(special.exceedsLimit)
        assertAmount("2250", special.margin, "special")
    }

    @Test
    fun theZeitOderGeldExample() {
        // 7,000 a month at 40 hours, privately insured, 2026: 84,000 a year, above 77,400 by 6,600.
        val full = HealthInsuranceLimit.check(2026, 1, d("7000"))
        assertTrue(full.exceedsLimit)
        assertAmount("6600", full.margin, "40 hours")
        // 36 hours: 7,000 x 36 / 40 = 6,300 a month, 75,600 a year, below by 1,800: compulsory insurance from the cut.
        val reduced = HealthInsuranceLimit.check(2026, 1, d("6300"))
        assertFalse(reduced.exceedsLimit)
        assertAmount("75600", reduced.regularAnnualPay, "36 hours")
        assertAmount("-1800", reduced.margin, "36 hours")
    }

    @Test
    fun theCalculatorIsUnchanged() {
        // The calculator takes the premium as entered (6,300 a month, 75,600 a year, below 77,400).
        val result = SalaryCalculator().calculate(
            SalaryInput(2026, 1, d("6300"), TaxClass.I, Bundesland.NW, privateHealth = PrivateHealth(d("500"), d("80"), employerSubsidy = d("290"))),
        )
        assertAmount("290", result.social.health.amount, "the private premium net of the subsidy")
    }

    @Test
    fun badInputs() {
        assertFailsWith<IllegalArgumentException> { HealthInsuranceLimit.check(2026, 1, d("-1")) }
        assertFailsWith<IllegalArgumentException> { AnnualOneOff(d("-1"), regular = true) }
        assertFailsWith<UnsupportedRulesetException> { HealthInsuranceLimit.check(2018, 12, d("5000")) }
    }
}
