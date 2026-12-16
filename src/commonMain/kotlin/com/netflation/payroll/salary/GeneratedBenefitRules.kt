// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// GENERATED from contracts/benefits/company-vehicles.json. DO NOT EDIT.
package com.netflation.payroll.salary

import com.netflation.payroll.Money

/** A list-price limit for electric cars acquired from the month [acquiredFrom] (yyyymm) until the next entry. */
internal data class ListPriceLimit(val acquiredFrom: Int, val limit: com.ionspin.kotlin.bignum.decimal.BigDecimal)

internal object GeneratedBenefitRules {
    const val ELECTRIC_ACQUIRED_FROM = 201901
    const val ELECTRIC_ACQUIRED_UNTIL = 203012
    const val QUARTER_APPLIES_FROM_PAYROLL_YEAR = 2020
    val ELECTRIC_HALF = Money.parse("0.5")
    val ELECTRIC_QUARTER = Money.parse("0.25")
    val ELECTRIC_LIMITS: List<ListPriceLimit> = listOf(
        ListPriceLimit(201901, Money.parse("60000")),
        ListPriceLimit(202401, Money.parse("70000")),
        ListPriceLimit(202507, Money.parse("100000")),
    )

    const val HYBRID_ACQUIRED_FROM = 201901
    const val HYBRID_ACQUIRED_UNTIL = 203012
    val HYBRID_SHARE = Money.parse("0.5")

    const val BIKE_FIRST_PROVIDED_FROM = 201901
    const val BIKE_FIRST_PROVIDED_UNTIL = 203012
    val BIKE_SHARE_BEFORE = Money.parse("1")
    val BIKE_SHARE_2019 = Money.parse("0.5")
    val BIKE_SHARE_FROM_2020 = Money.parse("0.25")
    val BIKE_PERCENT = Money.parse("0.01")
}
