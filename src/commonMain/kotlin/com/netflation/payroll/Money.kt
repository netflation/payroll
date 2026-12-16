// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.ionspin.kotlin.bignum.decimal.RoundingMode

/** Spike: exact decimal helpers. Money is never constructed from Double. */
object Money {
    fun parse(value: String): BigDecimal = BigDecimal.parseString(value)

    /** Truncate toward zero to [scale] decimals (PAP "ROUND_DOWN"). */
    fun truncate(value: BigDecimal, scale: Long = 2): BigDecimal =
        value.roundToDigitPositionAfterDecimalPoint(scale, RoundingMode.TOWARDS_ZERO)

    /** Round half up (away from zero on ties) to [scale] decimals. */
    fun roundHalfUp(value: BigDecimal, scale: Long = 2): BigDecimal =
        value.roundToDigitPositionAfterDecimalPoint(scale, RoundingMode.ROUND_HALF_AWAY_FROM_ZERO)

    /**
     * Plain decimal string with exactly two decimals. Fails instead of rounding,
     * so a value that is not whole cents can never be written out silently.
     */
    fun format2(value: BigDecimal): String {
        require(PapMath.cmp(roundHalfUp(value, 2), value) == 0) { "not whole cents: ${value.toPlainString()}" }
        val s = value.toPlainString()
        val dot = s.indexOf('.')
        return when {
            dot < 0 -> "$s.00"
            s.length - dot - 1 == 1 -> "${s}0"
            else -> s
        }
    }

    /** Plain decimal string without trailing zeros ("0.0875", "0"). */
    fun formatRate(value: BigDecimal): String {
        val s = value.toPlainString()
        if (!s.contains('.')) return s
        return s.trimEnd('0').trimEnd('.')
    }

    /** Floor toward negative infinity to whole units. */
    fun floor(value: BigDecimal): BigDecimal =
        value.roundToDigitPositionAfterDecimalPoint(0, RoundingMode.FLOOR)
}
