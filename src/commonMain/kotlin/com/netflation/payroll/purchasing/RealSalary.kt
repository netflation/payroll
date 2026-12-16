// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.purchasing

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.PapRound
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.UnsupportedRulesetException
import com.netflation.payroll.salary.ReverseCalculator
import com.netflation.payroll.salary.SalaryCalculator
import com.netflation.payroll.salary.SalaryInput

/**
 * The real-salary check: "Was ist dein Gehalt wirklich wert?" Today's gross against the gross before the last
 * raise, both calculated by the engine, and the prices of [RealSalaryCheck.priceYear] against those of the raise year.
 *
 * Factors are divided, never subtracted (review 2026-10-15, section 2): a 10 % raise against 15 % prices is
 * 1.10 / 1.15 − 1 = −4.3 %, not −5 %. Each net uses the rules of its own year: today's by [today]'s period, the earlier
 * one by the enacted ruleset of January of [RealSalaryCheck.earlierYear] ([earlierInput]). A year without an enacted
 * ruleset falls back to today's rules, and [RealSalaryCheck.earlierRulesYear] says which rules were used.
 */
class RealSalary(
    private val calculator: SalaryCalculator = SalaryCalculator(),
    private val reverse: ReverseCalculator = ReverseCalculator(calculator),
    private val prices: PriceLevels = PriceLevels.Destatis,
    private val registry: RulesetRegistry = RulesetRegistry.bundled,
) {
    /**
     * The earlier salary as the engine calculates it: today's settings with [earlierGross], in [earlierMonth] of
     * [earlierYear] when that month has an enacted ruleset, else in [today]'s period. Without a month (only the year is
     * known) January stands for a past year and [today]'s month for today's year. The insurer's Zusatzbeitrag is left to
     * that year's average in a past year (insurer rates are only known for the current year), and one-time payments are
     * not carried over. A month counts because the rules change within some years (July 2023, December 2024, ...).
     */
    fun earlierInput(today: SalaryInput, earlierGross: BigDecimal, earlierYear: Int, earlierMonth: Int? = null): SalaryInput {
        val own = today.copy(monthlyGross = earlierGross, oneOffs = emptyList())
        if (earlierYear == today.year) return if (earlierMonth == null) own else own.copy(month = earlierMonth)
        val month = earlierMonth ?: 1
        return try {
            registry.forDate(earlierYear, month)
            own.copy(year = earlierYear, month = month, zusatzbeitragTotal = null)
        } catch (_: UnsupportedRulesetException) {
            own
        }
    }

    /**
     * [today] is the current salary with every setting (tax class, state, insurer, ...); [earlierGross] is the monthly
     * gross before the last raise, from [earlierYear]. Pass today's gross again when there was no raise. Prices count
     * from [earlierMonth] to the as-of month. The earlier net is calculated as of January of [earlierYear] ([earlierInput]
     * without a month), as a saved entry is recalculated; with [byEarlierMonth] by the rules of [earlierMonth]
     * itself, for a caller that knows the month of the last raise.
     */
    fun check(
        today: SalaryInput,
        earlierGross: BigDecimal,
        earlierYear: Int,
        earlierMonth: Int = 1,
        asOfYear: Int = today.year,
        asOfMonth: Int = today.month,
        byEarlierMonth: Boolean = false,
    ): RealSalaryCheck {
        require(earlierGross.signum() > 0) { "the earlier gross must be positive" }
        val now = calculator.calculate(today)
        val earlier = earlierInput(today, earlierGross, earlierYear, if (byEarlierMonth) earlierMonth else null)
        val then = calculator.calculate(earlier)
        // The raise alone, without the rule changes between the years: both grosses by today's rules.
        val thenByTodaysRules = if (earlier.year == today.year) then else calculator.calculate(today.copy(monthlyGross = earlierGross, oneOffs = emptyList()))
        val priceYear = maxOf(earlierYear, prices.lastYear)
        val factor = prices.factor(earlierYear, earlierMonth, asOfYear, asOfMonth) ?: prices.factor(earlierYear, priceYear)
        // What the earlier net buys, in today's money: the net that keeps the purchasing power of the raise year.
        val keepNet = Money.roundHalfUp(then.netMonthly.multiply(factor), 2)
        val needed = when (val found = reverse.grossFor(keepNet, today)) {
            is ReverseCalculator.Outcome.Found -> found.input.monthlyGross
            ReverseCalculator.Outcome.NotReachable -> null
        }
        return RealSalaryCheck(
            earlierYear = earlierYear,
            priceYear = priceYear,
            rulesYear = today.year,
            earlierRulesYear = earlier.year,
            grossToday = today.monthlyGross,
            grossEarlier = earlierGross,
            netToday = now.netMonthly,
            netEarlier = then.netMonthly,
            netEarlierByTodaysRules = thenByTodaysRules.netMonthly,
            priceFactor = factor,
            netToKeepPurchasingPower = keepNet,
            grossToKeepPurchasingPower = needed,
            pricesCovered = prices.isCovered(earlierYear, priceYear),
        )
    }
}

/** The result of [RealSalary.check]. Amounts are monthly euros; changes are fractions (−0.085 is −8.5 %). */
data class RealSalaryCheck(
    val earlierYear: Int,
    /** The latest year with published prices: "heute" on the screens. */
    val priceYear: Int,
    /** The year whose rules calculated today's net (and the gross that keeps the purchasing power). */
    val rulesYear: Int,
    /** The year whose rules calculated the earlier net: [earlierYear] when it has an enacted ruleset, else [rulesYear]. */
    val earlierRulesYear: Int,
    val grossToday: BigDecimal,
    val grossEarlier: BigDecimal,
    val netToday: BigDecimal,
    val netEarlier: BigDecimal,
    /** The earlier gross by today's rules: what the raise alone adds, without the rule changes in between. */
    val netEarlierByTodaysRules: BigDecimal,
    /** Price level of [priceYear] over that of [earlierYear]; 1.182 means prices rose 18.2 %. */
    val priceFactor: BigDecimal,
    /** The net that buys today what [netEarlier] bought then. */
    val netToKeepPurchasingPower: BigDecimal,
    /** The smallest gross whose net reaches [netToKeepPurchasingPower]; null if no gross does. */
    val grossToKeepPurchasingPower: BigDecimal?,
    /** False when a year between [earlierYear] and [priceYear] has no published rate (it then counts as 0 %). */
    val pricesCovered: Boolean,
) {
    /** True when the gross went up since [earlierYear]. */
    val hadRaise: Boolean get() = grossToday > grossEarlier

    /** The change in prices, as a fraction. */
    val priceChange: BigDecimal get() = priceFactor - BigDecimal.ONE

    /** The nominal change of the net, as a fraction. */
    val netChange: BigDecimal get() = ratio(netToday, netEarlier) - BigDecimal.ONE

    /** The real change of the net: what today's net buys against what the earlier net bought. Compounded, not subtracted. */
    val realNetChange: BigDecimal get() = PapMath.divide(ratio(netToday, netEarlier), priceFactor, SCALE, PapRound.DOWN) - BigDecimal.ONE

    /** The real change of the gross, for the explanation behind the info button. */
    val realGrossChange: BigDecimal get() = PapMath.divide(ratio(grossToday, grossEarlier), priceFactor, SCALE, PapRound.DOWN) - BigDecimal.ONE

    /** The raise in gross, or zero without one. */
    val grossRaise: BigDecimal get() = (grossToday - grossEarlier).let { if (it.signum() > 0) it else BigDecimal.ZERO }

    /** What arrives of the raise after deductions, both grosses by today's rules (zero without a raise). */
    val netOfRaise: BigDecimal get() = if (hadRaise) netToday - netEarlierByTodaysRules else BigDecimal.ZERO

    /** The net a month more (positive) or less (negative) than the earlier purchasing power, in today's prices. */
    val realNetDifference: BigDecimal get() = netToday - netToKeepPurchasingPower

    /** How much more gross today's salary needs to buy what it bought then; zero or less when it already does. */
    val grossShortfall: BigDecimal? get() = grossToKeepPurchasingPower?.let { it - grossToday }

    private fun ratio(a: BigDecimal, b: BigDecimal): BigDecimal = PapMath.divide(a, b, SCALE, PapRound.DOWN)

    private companion object {
        const val SCALE = 8
    }
}

/**
 * Price levels between years. Today the Destatis annual rates compounded ([PurchasingPower]); when reviewed monthly
 * index levels replace them, only this seam changes: the factor becomes the ratio of two index levels.
 */
interface PriceLevels {
    val lastYear: Int

    /** The price level of [to] over that of [from]; one when [to] is not after [from]. */
    fun factor(from: Int, to: Int): BigDecimal

    /** The price level of a month over that of an earlier month (monthly levels), or null when they are not known. */
    fun factor(fromYear: Int, fromMonth: Int, toYear: Int, toMonth: Int): BigDecimal? = null

    fun isCovered(from: Int, to: Int): Boolean

    object Destatis : PriceLevels {
        override val lastYear: Int get() = PurchasingPower.lastYear

        override fun factor(from: Int, to: Int): BigDecimal {
            var factor = BigDecimal.ONE
            for (year in from + 1..to) factor = factor.multiply(BigDecimal.ONE + (PurchasingPower.rate(year) ?: BigDecimal.ZERO))
            return factor
        }

        override fun factor(fromYear: Int, fromMonth: Int, toYear: Int, toMonth: Int): BigDecimal? =
            PriceIndex.Destatis.factor(fromYear, fromMonth, toYear, toMonth)

        override fun isCovered(from: Int, to: Int): Boolean = PurchasingPower.isCovered(from, to)
    }
}
