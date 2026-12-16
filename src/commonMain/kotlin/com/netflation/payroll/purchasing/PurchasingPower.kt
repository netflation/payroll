// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.purchasing

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money

/**
 * The "Kaufkraft" reference: what an amount from [baseYear] would have to be
 * worth in a later year to buy the same, given the annual inflation rates in
 * contracts/inflation.
 *
 * It only compounds published annual rates. A year without a published rate
 * adds nothing, so [isCovered] says whether the answer rests on data for
 * every year; screens must say so when it does not instead of implying the
 * line is a forecast.
 *
 * The latest year is usually still open: its rate is the mean of the monthly year-on-year rates Destatis
 * has published so far ([yearToDate]) and becomes the final annual rate once December is out. Screens that
 * draw that year must say it is provisional ([isProvisional]).
 */
object PurchasingPower {
    /** An open year: [year]'s rate is the mean of the [monthsPublished] finished months (1 to 12) of that year. */
    data class YearToDate(val year: Int, val monthsPublished: Int)

    /** The open year, or null when every year with a rate is final. */
    val yearToDate: YearToDate? get() = GeneratedInflation.yearToDate

    /** True when [year]'s rate is only the mean of the months published so far. */
    fun isProvisional(year: Int): Boolean = yearToDate?.year == year

    /** The first year that has a published rate. */
    val firstYear: Int get() = GeneratedInflation.annualRates.keys.min()

    /** The latest year that has a published rate. */
    val lastYear: Int get() = GeneratedInflation.annualRates.keys.max()

    /** Where the rates come from, for the screen's source line. */
    val source: String get() = GeneratedInflation.SOURCE

    /** The day the rates were read from the source, as yyyy-MM-dd. */
    val retrieved: String get() = GeneratedInflation.RETRIEVED

    /** Whether a person has checked the rates against the source table. */
    val reviewed: Boolean get() = GeneratedInflation.REVIEWED

    /** The rate for [year] as a fraction (0.022 is 2.2 %), or null when none is published. */
    fun rate(year: Int): BigDecimal? = GeneratedInflation.annualRates[year]

    /**
     * [amount] from [baseYear] expressed in [targetYear] money, rounded to whole
     * cents at the end only. A target before the base year returns [amount].
     */
    fun adjust(amount: BigDecimal, baseYear: Int, targetYear: Int): BigDecimal {
        var factor = BigDecimal.ONE
        for (year in baseYear + 1..targetYear) {
            val rate = rate(year) ?: continue
            factor = factor.multiply(BigDecimal.ONE.add(rate))
        }
        return Money.roundHalfUp(amount.multiply(factor), 2)
    }

    /** True when every year after [baseYear] up to [targetYear] has a published rate. */
    fun isCovered(baseYear: Int, targetYear: Int): Boolean =
        (baseYear + 1..targetYear).all { GeneratedInflation.annualRates.containsKey(it) }
}
