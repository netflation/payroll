// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.ionspin.kotlin.bignum.integer.BigInteger
import com.ionspin.kotlin.bignum.decimal.RoundingMode

/**
 * Exact-decimal operations with the semantics of the Java BigDecimal calls
 * used in the BMF Programmablaufplan (PAP). Hand-written; the generated PAP
 * code calls only these functions.
 */
enum class PapRound { DOWN, UP }

/** Common shape of every generated PAP program (one class per BMF PAP year). */
interface PapProgram {
    fun setInput(name: String, value: String)
    fun getOutput(name: String): BigDecimal
    fun MAIN()

    /**
     * The tariff income tax of para 32a (1) EStG on [zve] (cut to whole euros), or with [splitting] twice the tax on half of
     * it (para 32a (5)), in whole euros: the program's own tariff method (UPTABnn), so its constants are never typed twice.
     * Not part of the BMF interface; for the income tax estimate (`IncomeTaxEstimate`). Call it on a fresh program. The December
     * 2024 program, which holds the old and the new tariff of 2024, gives the new one (the year's final tariff).
     */
    fun incomeTaxTariff(zve: BigDecimal, splitting: Boolean): BigDecimal =
        throw UnsupportedOperationException("this program holds no single tariff of para 32a EStG")

    /** The Solidaritätszuschlag on a year's income tax (whole euros) by the program's MSOLZ (SolZG paras 3 and 4), in cents. */
    fun solidaritySurchargeCents(incomeTax: BigDecimal, splitting: Boolean): BigDecimal =
        throw UnsupportedOperationException("this program holds no single tariff of para 32a EStG")

    /** The Arbeitnehmer-Pauschbetrag (para 9a Satz 1 Nr. 1 a EStG) and the Sonderausgaben-Pauschbetrag (para 10c) of the program's MZTABFB. */
    fun pauschbetraege(): Pair<BigDecimal, BigDecimal> =
        throw UnsupportedOperationException("this program holds no single tariff of para 32a EStG")
}

object PapMath {
    /** The decimals [divideExact] tries in turn; the last is the precision it had before (64 significant digits). */
    private val EXACT_SCALES = intArrayOf(8, 24, 64)

    val ZERO: BigDecimal = BigDecimal.ZERO
    val ONE: BigDecimal = BigDecimal.ONE

    fun bd(literal: String): BigDecimal = BigDecimal.parseString(literal.trim())

    fun bd(value: Int): BigDecimal = BigDecimal.fromInt(value)

    /** Java BigDecimal.compareTo: always -1, 0 or 1. */
    fun cmp(a: BigDecimal, b: BigDecimal): Int = a.compareTo(b).let { if (it < 0) -1 else if (it > 0) 1 else 0 }

    private fun mode(r: PapRound): RoundingMode = when (r) {
        PapRound.DOWN -> RoundingMode.TOWARDS_ZERO
        PapRound.UP -> RoundingMode.AWAY_FROM_ZERO
    }

    /** Java BigDecimal.setScale(scale, mode). */
    fun setScale(a: BigDecimal, scale: Int, r: PapRound): BigDecimal =
        a.roundToDigitPositionAfterDecimalPoint(scale.toLong(), mode(r))

    /** Power of ten of the significand's last digit: value = significand * 10^result. */
    private fun unitExponent(x: BigDecimal): Int = (x.exponent - x.precision + 1).toInt()

    /**
     * Java BigDecimal.divide(b, scale, mode), via exact integer division:
     * a/b = (sa * 10^ea) / (sb * 10^eb), scaled to [scale] decimals.
     */
    fun divide(a: BigDecimal, b: BigDecimal, scale: Int, r: PapRound): BigDecimal {
        require(b.signum() != 0) { "Division by zero" }
        val shift = unitExponent(a) - unitExponent(b) + scale
        var num = a.significand
        var den = b.significand
        if (shift >= 0) num = num * BigInteger.TEN.pow(shift) else den = den * BigInteger.TEN.pow(-shift)
        val (q0, rem) = num.divrem(den) // truncates toward zero
        var q = q0
        if (r == PapRound.UP && !rem.isZero()) {
            q = if (num.signum() * den.signum() >= 0) q + BigInteger.ONE else q - BigInteger.ONE
        }
        return BigDecimal.parseString("${q}E${-scale}")
    }

    /**
     * Java BigDecimal.divide(b) without scale: exact quotient, or an error if
     * the decimal expansion does not terminate.
     */
    fun divideExact(a: BigDecimal, b: BigDecimal): BigDecimal {
        require(b.signum() != 0) { "Division by zero" }
        // Integer division at a growing number of decimals until nothing is left over. The PAP's quotients end within a few
        // decimals, so the first step almost always answers; the library's own division at 64 digits was half of a
        // calculation's time in the browser build.
        val base = unitExponent(a) - unitExponent(b)
        for (scale in EXACT_SCALES) {
            val shift = base + scale
            var num = a.significand
            var den = b.significand
            if (shift >= 0) num = num * BigInteger.TEN.pow(shift) else den = den * BigInteger.TEN.pow(-shift)
            val (q, rem) = num.divrem(den)
            if (rem.isZero()) return BigDecimal.parseString("${q}E${-scale}")
        }
        throw IllegalStateException("Non-terminating decimal expansion: $a / $b")
    }
}
