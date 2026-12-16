// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.PapRound

/**
 * The two contribution bases of the Uebergangsbereich (para 20 (2a) SGB IV, in force with an
 * upper limit above the Minijob limit since 2022-10; the earlier Gleitzone knew only the first base, see
 * [com.netflation.payroll.ruleset.UebergangsbereichMethod]). With
 * `G` the Minijob limit, `U` the upper limit, `F` the factor and `AE` the monthly pay:
 *
 * - [totalBase] (sentence 1): `F * G + (U / (U - G) - G / (U - G) * F) * (AE - G)`.
 *   The total contribution of all branches is charged on this base.
 * - [employeeBase] (sentence 6): `U / (U - G) * (AE - G)`. The employee's share is charged
 *   on this lower base; the employer pays the rest of the total.
 *
 * Both are rounded half-up to cents. Pay below `G` (possible when a bAV conversion lowers the
 * contribution base) is treated as `G`, so a base is never negative. Checked against the official table in the DRV
 * Lexikon "Uebergangsbereich" (2026: F 0.6619, G 603, U 2,000).
 */
internal object Uebergangsbereich {
    fun totalBase(pay: BigDecimal, lower: BigDecimal, upper: BigDecimal, f: BigDecimal): BigDecimal {
        val span = upper - lower
        val numerator = f * lower * span + (upper - lower * f) * (maxOf(pay, lower) - lower)
        return Money.roundHalfUp(PapMath.divide(numerator, span, 6, PapRound.DOWN), 2)
    }

    /**
     * The base of a month whose pay is at or below `G` in an employment that is in the zone by its regular pay (the year's one-time
     * payments with a twelfth, or pay that varies): `F * AE`, rounded half-up to cents (para 2 (2) Satz 2 BVV; joint circular of
     * 20 December 2022, 4.3.3.2 and Beispiel 18; of 21 March 2019, 5.3.5). The employer bears the whole contribution on it, except
     * the surcharge for the childless, which stays the employee's; until 2022-09 the employer paid its half rate on the pay.
     */
    fun belowFloorBase(pay: BigDecimal, f: BigDecimal): BigDecimal = Money.roundHalfUp(pay * f, 2)

    fun employeeBase(pay: BigDecimal, lower: BigDecimal, upper: BigDecimal): BigDecimal {
        val span = upper - lower
        return Money.roundHalfUp(PapMath.divide(upper * (maxOf(pay, lower) - lower), span, 6, PapRound.DOWN), 2)
    }
}
