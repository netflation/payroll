// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll

import kotlin.test.Test
import kotlin.test.assertEquals

class MoneyTest {
    private fun d(s: String) = Money.parse(s)

    @Test
    fun noBinaryFloatingPointError() {
        assertEquals("0.3", (d("0.1") + d("0.2")).toPlainString())
    }

    @Test
    fun truncateDoesNotRound() {
        assertEquals("1234.56", Money.truncate(d("1234.569")).toPlainString())
        assertEquals("-1234.56", Money.truncate(d("-1234.569")).toPlainString())
    }

    @Test
    fun roundHalfUpTies() {
        assertEquals("0.13", Money.roundHalfUp(d("0.125")).toPlainString())
        assertEquals("-0.13", Money.roundHalfUp(d("-0.125")).toPlainString())
        assertEquals("0.12", Money.roundHalfUp(d("0.1249999")).toPlainString())
    }

    @Test
    fun floorIsTowardNegativeInfinity() {
        assertEquals("2", Money.floor(d("2.99")).toPlainString())
        assertEquals("-3", Money.floor(d("-2.01")).toPlainString())
    }

    @Test
    fun largeIntermediateProductIsExact() {
        // Expected value computed independently with Python decimal.
        val p = d("914.51") * d("98765.43210987")
        assertEquals("90321975.3187972137", p.toPlainString())
    }
}

class PapMathTest {
    private fun d(s: String) = PapMath.bd(s)

    /** Numeric equality (BigDecimal scale is not part of the value). */
    private fun assertNum(expected: String, actual: com.ionspin.kotlin.bignum.decimal.BigDecimal) =
        assertEquals(0, PapMath.cmp(d(expected), actual), "expected $expected but was ${actual.toPlainString()}")

    @Test
    fun divideScaleDown() {
        assertNum("18000.00", PapMath.divide(d("1800000"), d("100"), 2, PapRound.DOWN))
        assertNum("0.333333", PapMath.divide(d("1"), d("3"), 6, PapRound.DOWN))
        assertNum("-0.333333", PapMath.divide(d("-1"), d("3"), 6, PapRound.DOWN))
        assertNum("1.1235", PapMath.divide(d("11235"), d("10000"), 4, PapRound.DOWN))
    }

    @Test
    fun divideScaleUp() {
        assertNum("0.333334", PapMath.divide(d("1"), d("3"), 6, PapRound.UP))
        assertNum("-0.333334", PapMath.divide(d("-1"), d("3"), 6, PapRound.UP))
        assertNum("0.50", PapMath.divide(d("1"), d("2"), 2, PapRound.UP))
    }

    @Test
    fun divideWithDecimalOperands() {
        assertNum("4.40", PapMath.divide(d("12.34"), d("2.8"), 2, PapRound.DOWN))
        assertNum("4.41", PapMath.divide(d("12.34"), d("2.8"), 2, PapRound.UP))
    }

    @Test
    fun divideExactTerminating() {
        assertNum("0.0145", PapMath.divideExact(d("2.90"), d("200")))
    }

    @Test
    fun divideExactRejectsNonTerminating() {
        var failed = false
        try { PapMath.divideExact(d("1"), d("3")) } catch (e: IllegalStateException) { failed = true }
        assertEquals(true, failed)
    }

    @Test
    fun setScaleUpAndDown() {
        assertNum("2.35", PapMath.setScale(d("2.341"), 2, PapRound.UP))
        assertNum("2.34", PapMath.setScale(d("2.349"), 2, PapRound.DOWN))
        assertNum("-2.35", PapMath.setScale(d("-2.341"), 2, PapRound.UP))
    }

    @Test
    fun format2PadsToTwoDecimals() {
        assertEquals("4000.00", Money.format2(d("4000")))
        assertEquals("4000.50", Money.format2(d("4000.5")))
        assertEquals("0.00", Money.format2(d("0")))
        assertEquals("2558.29", Money.format2(d("2558.29")))
        assertEquals("12.30", Money.format2(d("12.300")))
    }

    @Test
    fun format2RefusesToRound() {
        var failed = false
        try { Money.format2(d("4000.005")) } catch (e: IllegalArgumentException) { failed = true }
        assertEquals(true, failed)
    }

    @Test
    fun formatRateTrimsTrailingZeros() {
        assertEquals("0.0875", Money.formatRate(d("0.0875")))
        assertEquals("0.024", Money.formatRate(d("0.0240")))
        assertEquals("0", Money.formatRate(d("0")))
        assertEquals("0", Money.formatRate(d("0.000")))
        assertEquals("1", Money.formatRate(d("1.0")))
    }
}
