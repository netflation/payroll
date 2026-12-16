// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.ruleset.UnsupportedRulesetException

/**
 * What changed for the same person between the rules of the previous year and the rules of the
 * input's year: the same gross, tax class, family and benefits calculated twice, once with each
 * year's rules. It isolates the effect of tax and social-insurance changes; it says nothing about
 * a raise.
 */
data class RuleChange(
    /** The earlier year whose rules are compared. */
    val previousYear: Int,
    val previousRulesetId: String,
    val currentRulesetId: String,
    val previousNetMonthly: BigDecimal,
    val currentNetMonthly: BigDecimal,
) {
    /** Positive: the newer rules leave more net pay. */
    val netDifference: BigDecimal get() = currentNetMonthly - previousNetMonthly

    companion object {
        /**
         * The change from the same month of the previous year to [input]'s month, or null when the
         * previous year has no enacted ruleset (the comparison is then not offered, never guessed).
         * Both results are calculated now with [calculator]; stored snapshots are not touched.
         */
        fun sincePreviousYear(input: SalaryInput, calculator: SalaryCalculator = SalaryCalculator()): RuleChange? {
            val previous = try {
                calculator.calculate(input.copy(year = input.year - 1))
            } catch (_: UnsupportedRulesetException) {
                return null
            }
            val current = calculator.calculate(input)
            return RuleChange(input.year - 1, previous.rulesetId, current.rulesetId, previous.netMonthly, current.netMonthly)
        }
    }
}
