// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A private health and care premium the person entered comes off the net for every employment that carries no statutory health
 * contribution: civil servants, "other" employment and a working student in the semester (engine review, 11 November 2026).
 *
 * The rule: the premium is the person's own out-of-pocket cost, as for a regular privately insured employee, where it is the health
 * line of [SalaryResult.social] and [BenefitsBreakdown.privateHealthNet]. The employer's subsidy is a claim of those who would
 * otherwise be compulsorily insured (para 257 (2) SGB V: insured-free for exceeding the Jahresarbeitsentgeltgrenze or para 6 (3a), or
 * exempted); a civil servant has Beihilfe instead, a student is insured-free under para 6 (1) Nr. 3 SGB V, and "other" employment
 * has no statutory contributions at all. A subsidy entered for them is dropped, so the whole premium is theirs.
 *
 * Month 5 of 2026, tax class I, Berlin, no church tax. The premium is 350.00 health + 80.00 care = 430.00 a month. The Lohnsteuer figures
 * are those the PAP already returned with this premium (the tax side is unchanged; 4,000 without a premium is the BMF interface value 784.91).
 */
class PrivateHealthEmploymentTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private val premium = PrivateHealth(d("350.00"), d("80.00"))
    private val premiumWithSubsidy = PrivateHealth(d("350.00"), d("80.00"), employerSubsidy = d("100.00"))
    private val student = SpecialEmployment.Werkstudent(15)

    private fun input(
        gross: String,
        employment: Employment = Employment.STANDARD,
        special: SpecialEmployment = SpecialEmployment.None,
        privateHealth: PrivateHealth? = null,
        oneOffs: List<OneOffPayment> = emptyList(),
    ) = SalaryInput(
        year = 2026,
        month = 5,
        monthlyGross = d(gross),
        taxClass = TaxClass.I,
        bundesland = Bundesland.BE,
        employment = employment,
        special = special,
        privateHealth = privateHealth,
        oneOffs = oneOffs,
    )

    // ---- civil servants and "other" employment ----

    @Test
    fun civilServantPaysThePremiumOutOfTheNet() {
        val r = calculator.calculate(input("4000", Employment.BEAMTE, privateHealth = premium))
        // Net = 4,000.00 - Lohnsteuer 642.66 - premium 430.00 = 2,927.34 (before: 3,357.34, the premium ignored).
        same("642.66", r.taxes.lohnsteuer, "Lohnsteuer")
        same("430.00", r.social.health.amount, "health line is the premium")
        same("0.00", r.social.pension.amount + r.social.unemployment.amount + r.social.care.amount, "no other line")
        same("430.00", r.social.total, "contributions total")
        same("430.00", r.benefits.privateHealthNet!!, "privateHealthNet")
        same("2927.34", r.netMonthly, "net")
        same("0.00", r.employer!!.total, "the employer pays nothing through payroll")
    }

    @Test
    fun civilServantsEnteredSubsidyIsDroppedBecauseBeihilfeReplacesIt() {
        // Without the fix: net 3,324.92, premium shown as 330.00 (430 - 100) but not deducted; the PAP got the subsidy too (Lohnsteuer 675.08).
        val r = calculator.calculate(input("4000", Employment.BEAMTE, privateHealth = premiumWithSubsidy))
        val without = calculator.calculate(input("4000", Employment.BEAMTE, privateHealth = premium))
        same("430.00", r.benefits.privateHealthNet!!, "the whole premium is theirs")
        same("430.00", r.social.health.amount, "health line")
        same("642.66", r.taxes.lohnsteuer, "Lohnsteuer as without a subsidy")
        same("2927.34", r.netMonthly, "net")
        same("0.00", r.employer!!.health, "no employer subsidy")
        same(without.netMonthly.toPlainString(), r.netMonthly, "the same as without an entered subsidy")
    }

    @Test
    fun otherEmploymentPaysThePremiumOutOfTheNetToo() {
        for (subsidy in listOf(premium, premiumWithSubsidy)) {
            val r = calculator.calculate(input("4000", Employment.SONSTIGE, privateHealth = subsidy))
            same("430.00", r.social.health.amount, "health line")
            same("430.00", r.benefits.privateHealthNet!!, "privateHealthNet")
            same("2927.34", r.netMonthly, "net")
            same("0.00", r.employer!!.total, "employer")
        }
    }

    @Test
    fun civilServantWithoutAPremiumIsUnchanged() {
        // 4,000.00 - Lohnsteuer 784.91 (BMF interface 2026, STKL 1, KRV 1, PKV 1, ALV 1) = 3,215.09.
        for (e in listOf(Employment.BEAMTE, Employment.SONSTIGE)) {
            val r = calculator.calculate(input("4000", e))
            same("784.91", r.taxes.lohnsteuer, "$e Lohnsteuer")
            same("0.00", r.social.total, "$e contributions")
            same("3215.09", r.netMonthly, "$e net")
            assertNull(r.benefits.privateHealthNet, "$e has no premium")
        }
    }

    // ---- working student in the semester ----

    @Test
    fun workingStudentPaysThePremiumNextToThePensionShare() {
        val r = calculator.calculate(input("1100", special = student, privateHealth = premium))
        // 1,100.00 is in the Uebergangsbereich (WerkstudentTest): pension on the employee base 2000 / 1397 x 497 = 711.52, x 9.3 % = 66.17;
        // health line = the premium 430.00; no tax at this pay. Net = 1,100.00 - 66.17 - 430.00 = 603.83.
        same("66.17", r.social.pension.amount, "pension")
        same("430.00", r.social.health.amount, "health line is the premium")
        same("0.00", r.social.unemployment.amount + r.social.care.amount, "no unemployment or care line")
        same("496.17", r.social.total, "contributions total")
        same("430.00", r.benefits.privateHealthNet!!, "privateHealthNet")
        same("0.00", r.taxes.total, "tax")
        same("603.83", r.netMonthly, "net")
        // The employer pays the pension share only: total base 399.1257 + 1.145937 x 497 = 968.66, x 9.3 % = 90.09, twice 180.18, less 66.17.
        same("114.01", r.employer!!.total, "employer total")
        same("0.00", r.employer!!.health, "employer health")
    }

    @Test
    fun workingStudentGetsNoEmployerSubsidy() {
        // A student is insured-free under para 6 (1) Nr. 3 SGB V, not for exceeding the limit: para 257 (2) SGB V does not reach them.
        val r = calculator.calculate(input("1100", special = student, privateHealth = premiumWithSubsidy))
        same("430.00", r.benefits.privateHealthNet!!, "the whole premium is theirs")
        same("430.00", r.social.health.amount, "health line")
        same("603.83", r.netMonthly, "net")
        same("114.01", r.employer!!.total, "employer total is the pension share")
        same("0.00", r.employer!!.health, "employer health")
    }

    @Test
    fun workingStudentWithoutAPremiumIsUnchanged() {
        val r = calculator.calculate(input("1100", special = student))
        same("66.17", r.social.total, "contributions")
        same("1033.83", r.netMonthly, "net")
        assertNull(r.benefits.privateHealthNet)
    }

    // ---- one-time payments: the premium is monthly ----

    @Test
    fun aOneTimePaymentOfACivilServantCarriesNoPremium() {
        val payment = listOf(OneOffPayment(d("3000"), 11))
        val r = calculator.calculate(input("4000", Employment.BEAMTE, privateHealth = premium, oneOffs = payment))
        val month = r.oneOffs.single()
        same("0.00", month.social.total, "no contribution on the payment")
        same("0.00", month.employer!!.total, "no employer share on the payment")
        same("2927.34", r.netMonthly, "the regular month")
    }

    @Test
    fun aOneTimePaymentOfAWorkingStudentCarriesPensionOnly() {
        // The regular pay 1,100.00 + 3,000.00 / 12 stays in the zone; the month, charged as one pay of 4,100.00, is above it (joint
        // circular on the Uebergangsbereich, 4.3.3.3): 9.3 % x 4,100.00 = 381.30, less the month's 66.17 = 315.13; the employer
        // 381.30 less its 114.01 = 267.29. Nothing for health, as nothing of the premium.
        val payment = listOf(OneOffPayment(d("3000"), 11))
        val r = calculator.calculate(input("1100", special = student, privateHealth = premium, oneOffs = payment))
        val month = r.oneOffs.single()
        same("315.13", month.social.total, "pension share only")
        same("0.00", month.social.health.amount, "no premium on the payment")
        same("267.29", month.employer!!.total, "employer pension share")
        same("603.83", r.netMonthly, "the regular month")
    }

    // ---- a regular privately insured employee: exactly as before ----

    @Test
    fun regularEmployeeWithAPremiumIsUnchanged() {
        val r = calculator.calculate(input("4000", privateHealth = premium))
        same("430.00", r.social.health.amount, "health line")
        same("372.00", r.social.pension.amount, "pension 9.3 % x 4,000")
        same("854.00", r.social.total, "contributions")
        same("525.75", r.taxes.lohnsteuer, "Lohnsteuer")
        same("2620.25", r.netMonthly, "net")
        same("424.00", r.employer!!.total, "employer: 372.00 pension + 52.00 unemployment")
    }

    @Test
    fun regularEmployeeWithASubsidyIsUnchanged() {
        val r = calculator.calculate(input("4000", privateHealth = premiumWithSubsidy))
        same("330.00", r.social.health.amount, "health line is the net premium")
        same("330.00", r.benefits.privateHealthNet!!, "privateHealthNet")
        same("556.58", r.taxes.lohnsteuer, "Lohnsteuer")
        same("2689.42", r.netMonthly, "net")
        same("100.00", r.employer!!.health, "the subsidy")
        same("524.00", r.employer!!.total, "employer: 100.00 subsidy + 372.00 pension + 52.00 unemployment")
    }
}
