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
 * Edge cases found by the engine review of 2026-11-10: an apprentice's one-time payment above the Geringverdienergrenze
 * (para 20 (3) Satz 2 SGB IV), the employer's share in the Uebergangsbereich with private insurance, and inputs the engine
 * must refuse rather than calculate wrongly. The expected amounts are worked out by hand from the 2026 rates.
 */
class ContributionEdgeCasesTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun input(
        gross: String,
        employment: Employment = Employment.STANDARD,
        special: SpecialEmployment = SpecialEmployment.None,
        privateHealth: PrivateHealth? = null,
        benefits: Benefits = Benefits(),
        oneOffs: List<OneOffPayment> = emptyList(),
        zusatzbeitragTotal: String? = null,
    ) = SalaryInput(
        year = 2026,
        month = 6,
        monthlyGross = d(gross),
        taxClass = TaxClass.I,
        bundesland = Bundesland.BE,
        zusatzbeitragTotal = zusatzbeitragTotal?.let(::d),
        employment = employment,
        special = special,
        privateHealth = privateHealth,
        benefits = benefits,
        oneOffs = oneOffs,
    )

    // ---- care for the childless: the 2-Schritt-Methode (para 2 (1) Satz 4 BVV; GKV-Spitzenverband, 31.03.2025, 3.3) ----

    @Test
    fun theChildlessSurchargeIsRoundedOnItsOwnAndAdded() {
        // 2,409.33 x 1.8 % = 43.36794 -> 43.37 and x 0.6 % = 14.45598 -> 14.46: 57.83 (one step, 2.4 %, would give 57.82).
        same("57.83", calculator.calculate(input("2409.33")).social.care.amount, "care at 2,409.33")
        // At the 2026 ceiling of 5,812.50: 104.625 -> 104.63 and 34.875 -> 34.88: 139.51 (one step: 139.50).
        same("139.51", calculator.calculate(input("9000")).social.care.amount, "care above the ceiling")
    }

    // ---- apprentice up to 325 EUR (para 20 (3) SGB IV) ----

    @Test
    fun anApprenticesOneOffIsSharedAboveTheLimit() {
        // 300 + 500 = 800: the 475 above 325 are shared, the first 25 stay with the employer alone.
        val r = calculator.calculate(input("300", employment = Employment.AZUBI, oneOffs = listOf(OneOffPayment(d("500"), 6))))
        same("0.00", r.social.total, "the regular month stays free for the apprentice")
        val oneOff = r.oneOffs.single()
        // On 475: health 7.3 % = 34.68 and Zusatzbeitrag 1.45 % = 6.89; pension 9.3 % = 44.18; unemployment 1.3 % = 6.18;
        // care 1.8 % = 8.55 and the surcharge for the childless 0.6 % = 2.85.
        same("41.57", oneOff.social.health.amount, "health")
        same("44.18", oneOff.social.pension.amount, "pension")
        same("6.18", oneOff.social.unemployment.amount, "unemployment")
        same("11.40", oneOff.social.care.amount, "care")
        // Both shares on 500 (87.50 + 93.00 + 13.00 + 21.00 = 214.50) less the apprentice's 103.33.
        same("111.17", oneOff.employer!!.total, "employer")
    }

    @Test
    fun anApprenticesOneOffWithinTheLimitStaysWithTheEmployer() {
        val r = calculator.calculate(input("300", employment = Employment.AZUBI, oneOffs = listOf(OneOffPayment(d("25"), 6))))
        same("0.00", r.oneOffs.single().social.total, "300 + 25 does not exceed 325")
    }

    @Test
    fun theApprenticeLimitCountsBenefitsInKind() {
        // 300 in cash and 400 in kind are an Arbeitsentgelt of 700: the general contributions apply.
        val r = calculator.calculate(input("300", employment = Employment.AZUBI, benefits = Benefits(nonCashBenefit = d("400"))))
        val standard = calculator.calculate(input("300", benefits = Benefits(nonCashBenefit = d("400"))))
        assertTrue(r.social.total.signum() > 0, "contributions are due")
        same(standard.social.total.toPlainString(), r.social.total, "as for any employee with 700")
    }

    // ---- Uebergangsbereich with private insurance ----

    @Test
    fun aOneOffAboveTheZoneCostsThePrivatelyInsuredsEmployerNoNegativeHealthShare() {
        // 1,900 + 500 = 2,400 in June: above the zone's 2,000, while a twelfth of the payment keeps the regular pay inside it.
        val pkv = PrivateHealth(d("400"), d("50"), d("200"))
        val r = calculator.calculate(input("1900", special = SpecialEmployment.Uebergangsbereich, privateHealth = pkv, oneOffs = listOf(OneOffPayment(d("500"), 6))))
        same("200.00", r.employer!!.health, "the month's subsidy")
        val employer = r.oneOffs.single().employer!!
        same("0.00", employer.health, "the subsidy is monthly: nothing on the payment")
        assertTrue(employer.pension.signum() > 0 && employer.unemployment.signum() > 0, "pension and unemployment are due on it")
    }

    // ---- inputs the engine refuses ----

    @Test
    fun aMinijobWithAOneOffInItsOwnMonthIsRefused() {
        assertFailsWith<IllegalArgumentException> {
            calculator.calculate(input("400", special = SpecialEmployment.MiniJob, oneOffs = listOf(OneOffPayment(d("300"), 11))))
        }
        // Spread over the year it is part of the monthly pay, as before.
        same("425.00", calculator.calculate(input("400", special = SpecialEmployment.MiniJob, oneOffs = listOf(OneOffPayment(d("300"), 11, distributed = true)))).grossMonthly, "distributed")
    }

    @Test
    fun aZusatzbeitragOutsideItsRangeIsRefused() {
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000", zusatzbeitragTotal = "-0.01")) }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000", zusatzbeitragTotal = "0.5")) }
        calculator.calculate(input("4000", zusatzbeitragTotal = "0"))
        calculator.calculate(input("4000", zusatzbeitragTotal = "0.0999"))
    }

    @Test
    fun aPensionContributionAboveThePayIsRefused() {
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("1000", benefits = Benefits(pensionContribution = d("1500")))) }
        calculator.calculate(input("1000", benefits = Benefits(pensionContribution = d("300"))))
    }
}
