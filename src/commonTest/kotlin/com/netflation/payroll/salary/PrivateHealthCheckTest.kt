// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.social.HealthLimitKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Who can be privately insured (para 5 to 8 SGB V and the GKV-Spitzenverband's Grundsätzliche Hinweise of 20 March 2019). The limits
 * of 2026 are typed in from the SVBezGrV 2026 (77,400 and 69,750 EUR), not read from the ruleset.
 */
class PrivateHealthCheckTest {
    private val calculator = SalaryCalculator()
    private fun d(s: String): BigDecimal = Money.parse(s)
    private val premium = PrivateHealth(d("500"), d("80"))

    private fun input(
        gross: String,
        employment: Employment = Employment.STANDARD,
        special: SpecialEmployment = SpecialEmployment.None,
        private: Boolean = true,
        benefits: Benefits = Benefits(),
        oneOffs: List<OneOffPayment> = emptyList(),
    ) = SalaryInput(
        2026, 6, d(gross), TaxClass.I, Bundesland.NW, employment = employment, special = special,
        privateHealth = if (private) premium else null, benefits = benefits, oneOffs = oneOffs,
    )

    private fun assertAmount(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    @Test
    fun statutoryInsuranceIsNotTested() {
        assertEquals(PrivateHealthCheck.NotPrivate, calculator.privateHealthCheck(input("3000", private = false)))
    }

    @Test
    fun anEmployeeBelowTheLimitIsRefused() {
        // The Zeit oder Geld example at 36 hours: 6,300 a month, 75,600 a year, at or below 77,400: compulsorily insured.
        val refused = assertIs<PrivateHealthCheck.Refused>(calculator.privateHealthCheck(input("6300")))
        assertFalse(refused.allowed)
        assertAmount("-1800", refused.limit.margin, "margin")
        // Exactly at the limit is not above (para 6 (1) Nr. 1 SGB V: "übersteigt").
        assertIs<PrivateHealthCheck.Refused>(calculator.privateHealthCheck(input("6450")))
        assertIs<PrivateHealthCheck.AboveLimit>(calculator.privateHealthCheck(input("6450.01")))
        assertIs<PrivateHealthCheck.AboveLimit>(calculator.privateHealthCheck(input("7000")))
    }

    @Test
    fun everyStatedBasisAllowsItBelowTheLimit() {
        for (basis in PrivateHealthBasis.entries - PrivateHealthBasis.PRIVATE_SINCE_2002) {
            val check = assertIs<PrivateHealthCheck.Exception>(calculator.privateHealthCheck(input("6300"), basis), "$basis")
            assertEquals(basis, check.basis)
            assertTrue(check.allowed)
        }
    }

    @Test
    fun privateSince2002HasTheLowerLimitOnly() {
        // 6,000 a month = 72,000: above 69,750, so allowed; 5,000 = 60,000 is below that limit too, so refused.
        val above = assertIs<PrivateHealthCheck.AboveLimit>(calculator.privateHealthCheck(input("6000"), PrivateHealthBasis.PRIVATE_SINCE_2002))
        assertEquals(HealthLimitKind.SPECIAL_2002, above.limit.limitKind)
        assertAmount("69750", above.limit.limitAnnual, "special limit")
        assertIs<PrivateHealthCheck.Refused>(calculator.privateHealthCheck(input("5000"), PrivateHealthBasis.PRIVATE_SINCE_2002))
        // Exactly at the special limit (5,812.50 a month) is not above it.
        assertIs<PrivateHealthCheck.Refused>(calculator.privateHealthCheck(input("5812.50"), PrivateHealthBasis.PRIVATE_SINCE_2002))
    }

    @Test
    fun jobsWithoutCompulsoryInsuranceAreNeverRefused() {
        assertEquals(NotCompulsoryReason.CIVIL_SERVANT, assertIs<PrivateHealthCheck.NotCompulsory>(calculator.privateHealthCheck(input("3000", Employment.BEAMTE))).reason)
        assertEquals(NotCompulsoryReason.NO_STATUTORY_CONTRIBUTIONS, assertIs<PrivateHealthCheck.NotCompulsory>(calculator.privateHealthCheck(input("3000", Employment.SONSTIGE))).reason)
        assertEquals(NotCompulsoryReason.MINIJOB, assertIs<PrivateHealthCheck.NotCompulsory>(calculator.privateHealthCheck(input("500", special = SpecialEmployment.MiniJob))).reason)
        assertEquals(NotCompulsoryReason.WERKSTUDENT, assertIs<PrivateHealthCheck.NotCompulsory>(calculator.privateHealthCheck(input("1500", special = SpecialEmployment.Werkstudent(20)))).reason)
    }

    @Test
    fun aWerkstudentOutsideThePrivilegeIsTested() {
        // Above 20 hours a week in the lecture period a working student is an ordinary employee (para 6 (1) Nr. 3 SGB V).
        assertIs<PrivateHealthCheck.Refused>(calculator.privateHealthCheck(input("1500", special = SpecialEmployment.Werkstudent(25))))
    }

    @Test
    fun aWerkstudentKeepsThePrivilegeInTheSemesterBreakAtAnyHours() {
        // Joint circular on students of 23 November 2016, 1.2.1 b: hours widened only in the lecture-free time keep the status.
        assertEquals(NotCompulsoryReason.WERKSTUDENT, assertIs<PrivateHealthCheck.NotCompulsory>(calculator.privateHealthCheck(input("1500", special = SpecialEmployment.Werkstudent(35, duringSemester = false)))).reason)
    }

    @Test
    fun apprenticesAreNeverFreeByPay() {
        // Para 5 (1) Nr. 1 SGB V names apprentices beside Arbeiter und Angestellte; para 6 (1) Nr. 1 frees only the latter above the limit.
        // Up to 325 EUR the employer pays the contributions, but the insurance is compulsory.
        assertIs<PrivateHealthCheck.Refused>(calculator.privateHealthCheck(input("300", Employment.AZUBI)))
        assertIs<PrivateHealthCheck.Exception>(calculator.privateHealthCheck(input("300", Employment.AZUBI), PrivateHealthBasis.EXEMPT_PENSION_OR_STUDY))
        // 7,000 a month is above the limit for an employee, not for an apprentice.
        assertIs<PrivateHealthCheck.Refused>(calculator.privateHealthCheck(input("7000", Employment.AZUBI)))
        // Free in a main job held at the same time, carried in by para 6 (3) SGB V.
        assertIs<PrivateHealthCheck.Exception>(calculator.privateHealthCheck(input("7000", Employment.AZUBI), PrivateHealthBasis.OTHER_FREE_STATUS))
        // The lower limit of 2002 and a short cut only keep a freedom by pay, which an apprenticeship never gives.
        for (basis in listOf(PrivateHealthBasis.PRIVATE_SINCE_2002, PrivateHealthBasis.TEMPORARY_CUT)) {
            assertFalse(basis in PrivateHealthBasis.offeredFor(Employment.AZUBI), "$basis")
            assertIs<PrivateHealthCheck.Refused>(calculator.privateHealthCheck(input("7000", Employment.AZUBI), basis), "$basis")
        }
        assertEquals(PrivateHealthBasis.entries, PrivateHealthBasis.offeredFor(Employment.STANDARD))
    }

    @Test
    fun theBasisStatedInTheInputCounts() {
        val stated = input("6300").let { it.copy(privateHealth = it.privateHealth!!.copy(basis = PrivateHealthBasis.AGE_55)) }
        assertEquals(PrivateHealthBasis.AGE_55, assertIs<PrivateHealthCheck.Exception>(calculator.privateHealthCheck(stated)).basis)
        // A basis passed in wins over the stated one.
        assertIs<PrivateHealthCheck.Refused>(calculator.privateHealthCheck(stated, basis = null))
        // The basis changes no figure.
        assertTrue(PapMath.cmp(calculator.calculate(stated).netMonthly, calculator.calculate(input("6300")).netMonthly) == 0)
    }

    @Test
    fun benefitsInKindAndOneTimePaymentsCount() {
        // A company car (40,000 EUR list price, combustion, no commute: 1 % = 400 a month) is Arbeitsentgelt: 6,300 + 400 = 6,700, 80,400 a year.
        val car = Benefits(companyCar = CompanyCar(d("40000"), DriveType.COMBUSTION, 0))
        val withCar = assertIs<PrivateHealthCheck.AboveLimit>(calculator.privateHealthCheck(input("6300", benefits = car)))
        assertAmount("80400", withCar.limit.regularAnnualPay, "with the car")
        // A one-time payment of 2,000 brings 75,600 to 77,600: the input cannot tell a contractual payment from a bonus, so it counts.
        val withPayment = assertIs<PrivateHealthCheck.AboveLimit>(calculator.privateHealthCheck(input("6300", oneOffs = listOf(OneOffPayment(d("2000"), 11)))))
        assertAmount("77600", withPayment.limit.regularAnnualPay, "with the payment")
    }

    @Test
    fun theCalculationItselfIsUnchanged() {
        // The check refuses nothing by itself: the form does.
        val result = calculator.calculate(input("6300"))
        assertAmount("580", result.social.health.amount, "both private premiums as entered, no subsidy given")
    }
}
