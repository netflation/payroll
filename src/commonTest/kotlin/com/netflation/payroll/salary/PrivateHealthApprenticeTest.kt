// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * An apprentice with a private health and care premium (engine review, 12 November 2026).
 *
 * The rule: para 20 (3) Satz 1 Nr. 1 SGB IV makes the employer bear the Gesamtsozialversicherungsbeitrag alone while the pay is at most
 * 325 EUR a month, and para 28d SGB IV defines that as the contributions to health, care, pension and unemployment insurance paid to the
 * Einzugsstelle. A private premium is paid to the insurer, so it stays the apprentice's own and comes off the net; the employer's line
 * carries pension and unemployment (both shares) and, only where one is typed, the subsidy of para 257 (2) SGB V / para 61 (2) SGB XI.
 * Above 325 EUR the apprentice is an ordinary employee. A one-time payment that lifts the month above the limit is shared as for any
 * employee for the part above it (para 20 (3) Satz 2 SGB IV); the monthly premium is not shared by it.
 *
 * Month 5 of 2026, tax class I, Berlin, no church tax; 2026 rates: pension 9.3 % and unemployment 1.3 % a share. The premium is
 * 130.00 health + 25.00 care = 155.00 a month; with a typed subsidy of 60.00 the apprentice's own premium is 95.00. At these pays there
 * is no Lohnsteuer.
 */
class PrivateHealthApprenticeTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private val premium = PrivateHealth(d("130.00"), d("25.00"))
    private val premiumWithSubsidy = PrivateHealth(d("130.00"), d("25.00"), employerSubsidy = d("60.00"))

    private fun input(gross: String, privateHealth: PrivateHealth? = premium, oneOffs: List<OneOffPayment> = emptyList(), month: Int = 5) = SalaryInput(
        year = 2026,
        month = month,
        monthlyGross = d(gross),
        taxClass = TaxClass.I,
        bundesland = Bundesland.BE,
        employment = Employment.AZUBI,
        privateHealth = privateHealth,
        oneOffs = oneOffs,
    )

    @Test
    fun at300TheApprenticePaysThePremiumAndTheEmployerThePensionAndUnemployment() {
        val r = calculator.calculate(input("300"))
        // Before: net 300.00 (no premium taken off) and employer health 155.00 (the whole premium).
        same("155.00", r.social.health.amount, "health line is the premium")
        same("0.00", r.social.pension.amount + r.social.unemployment.amount + r.social.care.amount, "no other line")
        same("155.00", r.benefits.privateHealthNet!!, "privateHealthNet")
        same("0.00", r.taxes.total, "tax")
        same("145.00", r.netMonthly, "net = 300.00 - 155.00")
        // Employer: pension 2 x 27.90 = 55.80, unemployment 2 x 3.90 = 7.80, no subsidy.
        same("0.00", r.employer!!.health, "employer health")
        same("55.80", r.employer!!.pension, "employer pension")
        same("7.80", r.employer!!.unemployment, "employer unemployment")
        same("63.60", r.employer!!.total, "employer total")
    }

    @Test
    fun at300WithATypedSubsidyTheEmployerCarriesTheSubsidyOnly() {
        val r = calculator.calculate(input("300", premiumWithSubsidy))
        same("95.00", r.social.health.amount, "health line is the premium less the subsidy")
        same("95.00", r.benefits.privateHealthNet!!, "privateHealthNet")
        same("205.00", r.netMonthly, "net = 300.00 - 95.00")
        same("60.00", r.employer!!.health, "employer health is the subsidy")
        same("123.60", r.employer!!.total, "employer: 60.00 subsidy + 55.80 pension + 7.80 unemployment")
    }

    @Test
    fun atTheLimitOf325ItIsTheSame() {
        val r = calculator.calculate(input("325"))
        same("155.00", r.social.total, "contributions are the premium only")
        same("170.00", r.netMonthly, "net = 325.00 - 155.00")
        // Pension 325 x 9.3 % = 30.225 -> 30.23 a share, unemployment 325 x 1.3 % = 4.225 -> 4.23 a share.
        same("0.00", r.employer!!.health, "employer health")
        same("68.92", r.employer!!.total, "employer: 2 x 30.23 + 2 x 4.23")
        val s = calculator.calculate(input("325", premiumWithSubsidy))
        same("230.00", s.netMonthly, "net with a subsidy = 325.00 - 95.00")
        same("128.92", s.employer!!.total, "employer total with 60.00 subsidy")
    }

    @Test
    fun at326TheApprenticeIsAnOrdinaryEmployeeAndNothingChangesFromBefore() {
        val r = calculator.calculate(input("326"))
        // Pension 326 x 9.3 % = 30.318 -> 30.32, unemployment 326 x 1.3 % = 4.238 -> 4.24.
        same("155.00", r.social.health.amount, "health line")
        same("30.32", r.social.pension.amount, "pension")
        same("4.24", r.social.unemployment.amount, "unemployment")
        same("189.56", r.social.total, "contributions")
        same("136.44", r.netMonthly, "net = 326.00 - 189.56")
        same("0.00", r.employer!!.health, "employer health")
        same("34.56", r.employer!!.total, "employer: 30.32 pension + 4.24 unemployment")
        val s = calculator.calculate(input("326", premiumWithSubsidy))
        same("95.00", s.social.health.amount, "health line with a subsidy")
        same("60.00", s.employer!!.health, "employer subsidy")
        same("94.56", s.employer!!.total, "employer: 60.00 + 30.32 + 4.24")
    }

    @Test
    fun withoutAPremiumTheApprenticeBelowTheLimitIsUnchanged() {
        val r = calculator.calculate(input("300", null))
        same("0.00", r.social.total, "no contributions")
        same("300.00", r.netMonthly, "net")
        // Both shares of all four branches: health 2 x 26.25, care 2 x 5.40 plus the childless surcharge 1.80 (0.6 % x 300.00, the
        // apprentice's own share, borne by the employer here), pension 2 x 27.90, unemployment 2 x 3.90.
        same("128.70", r.employer!!.total, "employer: 52.50 health + 12.60 care + 55.80 pension + 7.80 unemployment")
    }

    @Test
    fun aOneTimePaymentLiftingTheMonthAbove325SharesOnlyThePartAboveTheLimit() {
        // 300.00 + 1,000.00 = 1,300.00; the part above 325.00 is 975.00, shared by halves: pension 975 x 9.3 % = 90.675 -> 90.68,
        // unemployment 975 x 1.3 % = 12.675 -> 12.68 for the apprentice; the monthly premium is not on the payment.
        val payment = listOf(OneOffPayment(d("1000"), 11))
        val r = calculator.calculate(input("300", oneOffs = payment, month = 11))
        val month = r.oneOffs.single()
        same("0.00", month.social.health.amount, "no premium on the payment")
        same("90.68", month.social.pension.amount, "apprentice's pension on the part above the limit")
        same("12.68", month.social.unemployment.amount, "apprentice's unemployment on the part above the limit")
        // Employer: 1,000.00 x 9.3 % = 93.00 and 1,000.00 x 1.3 % = 13.00 own shares plus the apprentice's 2.32 and 0.32 under the limit.
        same("0.00", month.employer!!.health, "no subsidy on the payment")
        same("95.32", month.employer!!.pension, "employer pension")
        same("13.32", month.employer!!.unemployment, "employer unemployment")
        same("145.00", r.netMonthly, "the regular month")
    }
}
