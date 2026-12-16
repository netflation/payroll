// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.ruleset

import com.ionspin.kotlin.bignum.decimal.BigDecimal

/**
 * The aktueller Rentenwert (para 68 SGB VI): the monthly pension, before health and care insurance and tax, that one
 * Entgeltpunkt is worth. Set each 1 July by the Rentenwertbestimmungsverordnung; one value for the whole country since
 * 1 July 2023. The values are generated from `contracts/pension/rentenwert.json`, each checked against its
 * archived ordinance.
 */
object Rentenwert {
    /** [value] holds from the first day of [month] of [year]; [source] is the archived ordinance's id. */
    data class Value(val year: Int, val month: Int, val value: BigDecimal, val source: String)

    val values: List<Value> get() = GeneratedRentenwert.values

    /** The value in force in [month] of [year]; null before the first value the engine carries (July 2023). */
    fun at(year: Int, month: Int): Value? =
        GeneratedRentenwert.values.lastOrNull { it.year < year || (it.year == year && it.month <= month) }
}
