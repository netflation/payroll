// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.netflation.payroll.Money
import kotlin.test.Test
import com.netflation.payroll.ruleset.UnsupportedRulesetException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuleChangeTest {
    private val calculator = SalaryCalculator()

    private fun input(year: Int, gross: String = "3000", month: Int = 10) =
        SalaryInput(year, month, Money.parse(gross), TaxClass.I, Bundesland.BE, zusatzbeitragTotal = Money.parse("0.029"))

    @Test
    fun comparesTheSamePersonUnderTheRulesOfBothYears() {
        val change = assertNotNull(RuleChange.sincePreviousYear(input(2026)))
        assertEquals(2025, change.previousYear)
        assertEquals("de-2025-01", change.previousRulesetId)
        assertEquals("de-2026-01", change.currentRulesetId)
        assertEquals(calculator.calculate(input(2025)).netMonthly, change.previousNetMonthly)
        assertEquals(calculator.calculate(input(2026)).netMonthly, change.currentNetMonthly)
        assertEquals(change.currentNetMonthly - change.previousNetMonthly, change.netDifference)
    }

    @Test
    fun belowTheContributionCeilingsOnlyTheIncomeTaxChanges() {
        // 3,000 gross is under every 2025 and 2026 ceiling and the contribution rates are the same in both years,
        // so the whole difference is the income tax (and Soli, which is 0 here): the 2026 allowance changes.
        val change = assertNotNull(RuleChange.sincePreviousYear(input(2026)))
        val taxBefore = calculator.calculate(input(2025)).taxes.total
        val taxAfter = calculator.calculate(input(2026)).taxes.total
        assertTrue(taxAfter < taxBefore, "tax should fall: $taxBefore -> $taxAfter")
        assertEquals(taxBefore - taxAfter, change.netDifference)
        assertTrue(change.netDifference.signum() > 0)
    }

    @Test
    fun noComparisonWhenThePreviousYearHasNoRules() {
        assertNull(RuleChange.sincePreviousYear(input(2019)))
    }

    @Test
    fun anUnsupportedCurrentYearStillFailsLikeAnyCalculation() {
        assertFailsWith<UnsupportedRulesetException> { RuleChange.sincePreviousYear(input(2027)) }
    }
}
