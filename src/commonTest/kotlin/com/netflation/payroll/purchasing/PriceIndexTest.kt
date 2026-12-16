// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.purchasing

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The monthly price levels on the Destatis rates (contracts/inflation/cpi-annual.json): 1992 +5.0 %, 1993 +4.5 %,
 * so the levels are 1 (1991, the base), 1.05 (1992) and 1.09725 (1993), each at the middle of its year. Expected values are
 * worked out by hand from those two rates.
 */
class PriceIndexTest {
    private val index = PriceIndex.Destatis

    private fun r(x: BigDecimal?) = x?.let { Money.roundHalfUp(it, 10).toPlainString() }

    private fun level(expected: String, x: BigDecimal?) =
        assertEquals(0, Money.roundHalfUp(x ?: error("no level"), 10).compareTo(Money.parse(expected)), "expected $expected, was $x")

    @Test
    fun annualLevelsCompoundTheRatesFromTheYearBeforeTheFirst() {
        assertNull(index.annual(1990))
        level("1.0000000000", index.annual(1991))
        level("1.0500000000", index.annual(1992))
        level("1.0972500000", index.annual(1993))
        val last = PurchasingPower.lastYear
        assertEquals(r(index.annual(last - 1)!! * (BigDecimal.ONE + PurchasingPower.rate(last)!!)), r(index.annual(last)))
        assertNull(index.annual(last + 1))
    }

    @Test
    fun monthsLieOnTheLineBetweenTwoYearMiddles() {
        // July is 1/24 past the year's middle, June 23/24 past the previous one, January 13/24
        level("1.0519687500", index.monthly(1992, 7))
        level("1.0716562500", index.monthly(1992, 12))
        level("1.0479166667", index.monthly(1992, 6))
        level("1.0270833333", index.monthly(1992, 1))
        level("1.0020833333", index.monthly(1991, 7))
    }

    @Test
    fun theLevelStaysFlatOutsideThePublishedYearsAndIsNullBeforeThem() {
        level("1.0000000000", index.monthly(1991, 6))
        level("1.0000000000", index.monthly(1991, 1))
        assertNull(index.monthly(1990, 6))
        val last = PurchasingPower.lastYear
        assertEquals(r(index.annual(last)), r(index.monthly(last, 7)))
        assertEquals(r(index.annual(last)), r(index.monthly(last + 1, 6)))
        assertNull(index.monthly(last + 1, 7))
    }

    @Test
    fun theFactorIsTheRatioOfTwoMonthsAndNullWhenEitherIsMissing() {
        level("1.0519687500", index.factor(1991, 6, 1992, 7))
        level("1.0000000000", index.factor(1992, 7, 1992, 7))
        // July 1993 (1.09725 + (1.12687575 − 1.09725) / 24) over July 1992 (1.05196875)
        level("1.0442177168", index.factor(1992, 7, 1993, 7))
        assertNull(index.factor(1990, 6, 1992, 7))
        assertNull(index.factor(1992, 7, 1990, 6))
        assertEquals(r(index.factor(1991, 6, 1992, 7)), r(PriceLevels.Destatis.factor(1991, 6, 1992, 7)))
    }
}
