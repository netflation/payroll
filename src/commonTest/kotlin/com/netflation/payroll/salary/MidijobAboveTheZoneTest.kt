// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The engine review of 10 December 2026: a one-time payment that lifts a month of a Midijob above the zone's upper limit puts that
 * month under the general rules (joint circular on the Uebergangsbereich of 20 December 2022, 4.3.3.3), and under them a one-time
 * payment bears contributions up to the room the year so far has left under each ceiling (para 23a (3) SGB IV), not up to the
 * month's ceiling.
 *
 * 1,000 EUR a month in 2026 and 6,000 EUR in November: regular pay 1,500, in the zone. November's 7,000 is above it. Worked from the
 * law with the half rates of 2026 (health 7.3 % + average Zusatzbeitrag 1.45 %, pension 9.3 %, unemployment 1.3 %, care 1.8 %, one
 * child), not from the engine:
 * - the health room to November: 11 x (5,812.50 - 1,000) = 52,937.50, the pension room larger: the whole 6,000 bears contributions.
 *   On it 438.00 + 87.00, 558.00, 78.00, 108.00; on the regular 1,000 at the general rates 73.00 + 14.50, 93.00, 13.00, 18.00.
 * - the zone month the payment is measured against: BE AN 568.36 (employee 41.49 + 8.24, 52.86, 7.39, 10.23), BE GSV 854.06
 *   (employer 83.21 + 16.52, 106.00, 14.81, 20.51).
 * - the payment's employee lines: 562.77, 598.14, 83.61, 115.77 (1,360.29); employer: 512.77, 545.00, 76.19, 105.49 (1,239.45).
 *   Capped at the month's ceiling of 5,812.50 instead, each side was 125.28 lower.
 */
class MidijobAboveTheZoneTest {
    private val calculator = SalaryCalculator()

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(Money.parse(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    @Test
    fun aPaymentAboveTheZoneUsesTheYearsRoomNotTheMonthsCeiling() {
        val result = calculator.calculate(
            SalaryInput(
                year = 2026,
                month = 6,
                monthlyGross = Money.parse("1000.00"),
                taxClass = TaxClass.I,
                bundesland = Bundesland.NW,
                childrenCount = 1,
                special = SpecialEmployment.Uebergangsbereich,
                oneOffs = listOf(OneOffPayment(Money.parse("6000.00"), 11)),
            ),
        )
        val november = result.oneOffs.single()
        same("562.77", november.social.health.amount, "employee health")
        same("598.14", november.social.pension.amount, "employee pension")
        same("83.61", november.social.unemployment.amount, "employee unemployment")
        same("115.77", november.social.care.amount, "employee care")
        val e = november.employer!!
        same("512.77", e.health, "employer health")
        same("545.00", e.pension, "employer pension")
        same("76.19", e.unemployment, "employer unemployment")
        same("105.49", e.care, "employer care")
    }
}
