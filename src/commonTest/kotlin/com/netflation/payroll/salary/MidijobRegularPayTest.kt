// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The engine review of 10 December 2026: whether a job is a Minijob or in the Uebergangsbereich is decided on its regular pay, the
 * month's with a twelfth of the year's one-time payments (Geringfuegigkeits-Richtlinien of 5 January 2026, B 2.2.1.1; joint
 * circular on the Uebergangsbereich of 20 December 2022, 4.2). A month at or below the zone's floor in such a job is charged on F
 * times its pay, the employer bearing the contribution except the surcharge for the childless (para 2 (2) Satz 2 BVV; the circular,
 * 4.3.3.2 and Beispiel 18: 480 EUR a month and 480 EUR Weihnachtsgeld in 2023).
 *
 * The 2026 analogue of Beispiel 18: 580 EUR a month and 580 EUR in December, regular pay 580 + 580 / 12 = 628.33, above 603.
 * Figures worked from the law with the half rates of 2026 (health 7.3 %, average Zusatzbeitrag 1.45 %, pension 9.3 %,
 * unemployment 1.3 %, care 1.8 %, surcharge 0.6 %; F 0.6619, G 603, OG 2,000), not from the engine:
 * - a regular month: BE = 580 x 0.6619 = 383.90. The employer pays each branch's total, 2 x round(383.90 x half rate): health
 *   56.04 + 11.14 = 67.18, pension 71.40, unemployment 9.98, care 13.82. The employee pays nothing, without a child the surcharge
 *   round(383.90 x 0.6 %) = 2.30.
 * - December, 1,160 EUR within the zone: BE GSV 1,037.41, BE AN 797.42 (para 20 (2a) SGB IV). Employee 58.21 + 11.56 = 69.77,
 *   74.16, 10.37, 14.35; employer totals less those, 93.25 + 18.52 = 111.77, 118.80, 16.61, 22.99. The payment bears the
 *   difference to the regular month: employee 69.77 / 74.16 / 10.37 / 14.35, employer 44.59 / 47.40 / 6.63 / 9.17.
 */
class MidijobRegularPayTest {
    private val calculator = SalaryCalculator()

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(Money.parse(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun input(
        special: SpecialEmployment = SpecialEmployment.Uebergangsbereich,
        children: Int = 1,
        oneOffs: List<OneOffPayment> = listOf(OneOffPayment(Money.parse("580.00"), 12)),
    ) = SalaryInput(
        year = 2026,
        month = 6,
        monthlyGross = Money.parse("580.00"),
        taxClass = TaxClass.I,
        bundesland = Bundesland.NW,
        childrenCount = children,
        special = special,
        oneOffs = oneOffs,
    )

    @Test
    fun aMonthBelowTheFloorOfAJobInTheZoneIsChargedOnFTimesItsPayByTheEmployer() {
        val r = calculator.calculate(input())
        same("0.00", r.social.total, "employee")
        same("580.00", r.netMonthly, "net")
        val e = r.employer!!
        same("67.18", e.health, "employer health")
        same("71.40", e.pension, "employer pension")
        same("9.98", e.unemployment, "employer unemployment")
        same("13.82", e.care, "employer care")
        // Without a child the surcharge stays the employee's.
        val childless = calculator.calculate(input(children = 0))
        same("2.30", childless.social.care.amount, "surcharge")
        same("2.30", childless.social.total, "employee without a child")
        same("13.82", childless.employer!!.care, "employer care without a child")
    }

    @Test
    fun theDecemberPaymentIsChargedAsTheZoneMonthItMakes() {
        val december = calculator.calculate(input()).oneOffs.single()
        same("69.77", december.social.health.amount, "employee health")
        same("74.16", december.social.pension.amount, "employee pension")
        same("10.37", december.social.unemployment.amount, "employee unemployment")
        same("14.35", december.social.care.amount, "employee care")
        val e = december.employer!!
        same("44.59", e.health, "employer health")
        same("47.40", e.pension, "employer pension")
        same("6.63", e.unemployment, "employer unemployment")
        same("9.17", e.care, "employer care")
    }

    @Test
    fun aMinijobIsTestedOnItsRegularPayWithTheOneTimePayments() {
        // 628.33 a month: not a Minijob, whatever the month's pay.
        val e = assertFailsWith<IllegalArgumentException> { calculator.calculate(input(special = SpecialEmployment.MiniJob)) }
        assertTrue(e.message!!.contains("must not exceed 603"), e.message)
        // Without the payment it is one.
        same("580.00", calculator.calculate(input(special = SpecialEmployment.MiniJob, oneOffs = emptyList())).grossMonthly, "Minijob")
    }

    @Test
    fun aWorkingStudentAboveTheMinijobLimitByAPaymentPaysTheZonesPensionShare() {
        val student = SpecialEmployment.Werkstudent(hoursPerWeek = 15, duringSemester = true)
        // Spread over the year: 580 + 83.33 = 663.33 a month, in the zone. BE AN = 2000 / 1397 x 60.33 = 86.37, pension
        // round(86.37 x 9.3 %) = 8.03; BE GSV 2 x round(BE GSV x 9.3 %) less that for the employer, 79.07. Before: 9.3 % of 663.33 = 61.69.
        val spread = calculator.calculate(input(special = student, oneOffs = listOf(OneOffPayment(Money.parse("1000.00"), 12, distributed = true))))
        same("8.03", spread.social.pension.amount, "student pension, spread payment")
        same("79.07", spread.employer!!.pension, "employer pension, spread payment")
        // Paid in December: 628.33 regular, so no Minijob; June's 580 is below the floor and the employer pays the pension on 383.90.
        val paid = calculator.calculate(input(special = student))
        same("0.00", paid.social.pension.amount, "student pension, June")
        same("71.40", paid.employer!!.pension, "employer pension, June")
        same("74.16", paid.oneOffs.single().social.pension.amount, "student pension on the December payment")
    }
}
