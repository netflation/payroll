// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * The working student's contributions by pay and by period, 2026 (Minijob limit 603.00, Uebergangsbereich to 2,000.00, factor F
 * 0.6619, pension rate 18.6 %). Every expected figure is worked by hand from the sources, not read from the engine:
 *
 * - The Werkstudentenprivileg frees health, care and unemployment insurance, never the pension insurance (joint circular of
 *   GKV-Spitzenverband, DRV Bund and BA on students, 23 November 2016, 1.2.1).
 * - Para 20 (2) SGB IV names no exception for students; where a branch is insurance-free, the zone's rules apply to those that
 *   remain (joint circular on the Uebergangsbereich, 20 December 2022, 4.3.3.6); 4.3.6.1 excepts only those employed for their
 *   vocational training, students only in an internship their study prescribes. Employee base 2000 / (2000 - 603) x (pay - 603),
 *   total base F x 603 + (2000 / 1397 - 603 / 1397 x F) x (pay - 603); the total is twice the half-rate share of the total base.
 * - At or below the Minijob limit the job is a Minijob (the circular on students, 1.2.1): 18.6 % of the pay, less the employer's
 *   flat 15 %, is the employee's.
 * - In the lecture-free time the hours may exceed 20 without losing the status (the circular on students, 1.2.1 b; TK employer FAQ,
 *   15 June 2026), unless such weeks add up to more than 26 in a year (1.2.1 d), when the person is an ordinary employee.
 */
class WerkstudentTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertEquals(0, d(expected).compareTo(actual), "$what: expected $expected, got ${actual.toPlainString()}")

    private fun student(
        gross: String,
        hours: Int = 15,
        duringSemester: Boolean = true,
        oneOffs: List<OneOffPayment> = emptyList(),
        privateHealth: PrivateHealth? = null,
    ) = calculator.calculate(
        SalaryInput(
            year = 2026, month = 1, monthlyGross = d(gross), taxClass = TaxClass.I, bundesland = Bundesland.BE,
            special = SpecialEmployment.Werkstudent(hours, duringSemester), oneOffs = oneOffs, privateHealth = privateHealth,
        ),
    )

    private fun onlyPension(r: SalaryResult) =
        same("0.00", r.social.health.amount + r.social.unemployment.amount + r.social.care.amount, "no other lines")

    @Test
    fun inTheUebergangsbereichThePensionShareFollowsTheZoneFormulas() {
        // 1,000: employee base 2000 / 1397 x 397 = 568.36, x 9.3 % = 52.86. Total base 854.06 (lohn-info.de's worked example of the
        // year), x 9.3 % = 79.43, twice 158.86, the employer 158.86 - 52.86 = 106.00 (the Midijob's pension line, the same figures).
        val r = student("1000")
        same("52.86", r.social.pension.amount, "employee pension at 1,000")
        same("106.00", r.employer!!.pension, "employer pension at 1,000")
        same("106.00", r.employer!!.total, "employer total at 1,000")
        onlyPension(r)
        // 700: employee base 2000 / 1397 x 97 = 138.87, x 9.3 % = 12.91. Total base 399.1257 + 1.145937 x 97 = 510.28, x 9.3 % = 47.46,
        // twice 94.92, the employer 82.01.
        val low = student("700")
        same("12.91", low.social.pension.amount, "employee pension at 700")
        same("82.01", low.employer!!.pension, "employer pension at 700")
        onlyPension(low)
    }

    @Test
    fun atTheZonesUpperLimitBothBasesAreThePayItself() {
        // 2,000: both bases 2,000, 9.3 % each: the zone meets the whole-pay pension without a step.
        val r = student("2000")
        same("186.00", r.social.pension.amount, "employee pension at 2,000")
        same("186.00", r.employer!!.pension, "employer pension at 2,000")
        same("186.00", student("2000.01").social.pension.amount, "employee pension at 2,000.01")
    }

    @Test
    fun theWageTaxHasNoHealthPartInTheVorsorgepauschale() {
        // BMF 14 August 2025 (Vorsorgepauschale from 2026), Rn. 16: no health part for students who pay no employee share; PKV 1.
        // BMF web calculator 2026, recorded 1 December 2026: 2,000.00, class I, pension insured, no unemployment insurance, private
        // with no premium, care surcharge -> Lohnsteuer 141.25.
        same("141.25", student("2000").taxes.lohnsteuer, "Lohnsteuer at 2,000")
    }

    @Test
    fun atOrBelowTheMinijobLimitTheJobIsAMinijob() {
        // 500: 18.6 % = 93.00, the employer's 15 % = 75.00, the employee 18.00; no tax (the employer's flat tax).
        val r = student("500")
        same("18.00", r.social.pension.amount, "employee pension at 500")
        same("482.00", r.netMonthly, "net at 500")
        same("0.00", r.taxes.total, "no tax")
        assertNull(r.employer, "a Minijob's flat employer contributions are not modelled")
        // 603.00, the limit itself: 112.16 - 90.45 = 21.71.
        same("21.71", student("603").social.pension.amount, "employee pension at 603")
        // 603.01: the zone's first cent, employee base 2000 / 1397 x 0.01 = 0.01, pension 0.00.
        same("0.00", student("603.01").social.pension.amount, "employee pension at 603.01")
    }

    @Test
    fun aPrivatelyInsuredStudentInAMinijobPaysTheirPremium() {
        val r = student("500", privateHealth = PrivateHealth(d("110"), d("25"), employerSubsidy = d("50")))
        same("135.00", r.social.health.amount, "the whole premium, no subsidy")
        same("347.00", r.netMonthly, "net: 500 - 18 - 135")
    }

    @Test
    fun aOneTimePaymentInTheZoneChargesTheMonthAsOnePay() {
        // 1,000 and 500 in January: regular pay 1,041.67 stays in the zone, the month is charged as 1,500 (joint circular 4.3.3.3):
        // employee base 2000 / 1397 x 897 = 1,284.18, x 9.3 % = 119.43, less the month's 52.86 = 66.57.
        val r = student("1000", oneOffs = listOf(OneOffPayment(d("500"), month = 1)))
        same("66.57", r.oneOffs.single().social.pension.amount, "employee pension on the payment")
        same("0.00", r.oneOffs.single().social.health.amount + r.oneOffs.single().social.unemployment.amount, "no other lines")
    }

    @Test
    fun aMinijobPaymentMustBeDistributed() {
        assertFailsWith<IllegalArgumentException> { student("500", oneOffs = listOf(OneOffPayment(d("300"), month = 6))) }
    }

    @Test
    fun inTheSemesterBreakMoreHoursKeepThePrivilege() {
        // 35 hours in the lecture-free time: still pension only (1.2.1 b), not full contributions.
        val r = student("2500", hours = 35, duringSemester = false)
        same("232.50", r.social.pension.amount, "pension 9.3 %")
        onlyPension(r)
        same("0.00", student("1000", hours = 35, duringSemester = false).social.health.amount, "no health in the zone either")
    }

    @Test
    fun inTheLecturePeriodMoreThanTheLimitIsRefused() {
        assertFailsWith<IllegalArgumentException> { student("2500", hours = 21) }
        assertFailsWith<IllegalArgumentException> { student("500", hours = 21) }
    }
}
