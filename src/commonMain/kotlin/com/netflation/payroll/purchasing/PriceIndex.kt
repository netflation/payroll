// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.purchasing

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.ionspin.kotlin.bignum.decimal.DecimalMode
import com.ionspin.kotlin.bignum.decimal.RoundingMode

/**
 * Price levels by month, the one price base of every Kaufkraft figure:
 * each year's annual average (Destatis rates compounded) belongs to the middle of that year, and the months between two
 * middles lie on the straight line between them, as an inflation curve joins them. Before the first and after the
 * last published middle the level stays flat: nothing is forecast.
 */
interface PriceIndex {
    /** The annual average price level of [year] relative to any fixed base; null when not published. */
    fun annual(year: Int): BigDecimal?

    object Destatis : PriceIndex {
        override fun annual(year: Int): BigDecimal? {
            val base = PurchasingPower.firstYear - 1
            if (year < base || year > PurchasingPower.lastYear) return null
            var level = BigDecimal.ONE
            for (y in base + 1..year) level *= BigDecimal.ONE + (PurchasingPower.rate(y) ?: return null)
            return level
        }
    }

    companion object {
        private val DECIMALS = DecimalMode(24, RoundingMode.ROUND_HALF_AWAY_FROM_ZERO, 12)
    }

    /** The level of month [month] of [year], taken at the middle of the month. Null before any published year. */
    fun monthly(year: Int, month: Int): BigDecimal? {
        // The middle of the month is (2m - 1) / 24 into the year; the year's middle is 12 / 24 into it.
        val (lower, twentyFourths) = if (month >= 7) year to (2 * month - 13) else (year - 1) to (2 * month + 11)
        val a = annual(lower)
        val b = annual(lower + 1)
        return when {
            a != null && b != null -> a + (b - a) * BigDecimal.fromInt(twentyFourths).divide(BigDecimal.fromInt(24), DECIMALS)
            a != null -> a
            b != null -> b
            else -> null
        }
    }

    /** The level of month ([toYear], [toMonth]) over that of ([fromYear], [fromMonth]); null when either is not published. */
    fun factor(fromYear: Int, fromMonth: Int, toYear: Int, toMonth: Int): BigDecimal? {
        val from = monthly(fromYear, fromMonth)?.takeIf { it.signum() > 0 } ?: return null
        val to = monthly(toYear, toMonth) ?: return null
        return to.divide(from, DECIMALS)
    }
}
