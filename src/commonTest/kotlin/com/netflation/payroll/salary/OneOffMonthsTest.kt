// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * One-time payments in different months of one year, worked out by hand.
 *
 * Tax: each month's payments are other pay (para 39b (3) EStG), taxed against the projected annual pay without them: twelve
 * months of regular pay plus the other pay already paid this year, never later other pay (R 39b.6 (2) LStR). The tax, Soli and
 * church-tax base for those PAP inputs (SONSTB, JRE4) are the answers of the BMF external interface for the 2026 program
 * (https://www.bmf-steuerrechner.de/interface/2026Version1.xhtml, code LSt2026ext, fetched 2026-10-19; the inputs are written next
 * to each case, everything else as the engine sends it). The interface takes JRE4 as given, so it checks the tax for the projected
 * pay derived here, not the derivation.
 *
 * Contributions: a one-time payment is charged up to what is left of the year-to-date ceilings after the regular pay of the months
 * so far and the one-time payments of the earlier months (para 23a (3) SGB IV). 2026: health ceiling 5,812.50 a month, pension
 * ceiling 8,450.00; health 7.3 % plus half the Zusatzbeitrag, care 1.8 % plus 0.6 % for the childless, less 0.25 % for the second
 * child, pension 9.3 %, unemployment 1.3 %, each line rounded half up on its own.
 */
class OneOffMonthsTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun pay(amount: String, month: Int) = OneOffPayment(d(amount), month)

    private fun check(
        r: OneOffResult,
        month: Int,
        tax: String,
        soli: String,
        church: String,
        health: String,
        care: String,
        pension: String,
        unemployment: String,
        net: String,
    ) {
        val what = "month $month"
        assertEquals(month, r.month, what)
        same(tax, r.taxes.lohnsteuer, "$what Lohnsteuer")
        same(soli, r.taxes.solidaritaetszuschlag, "$what Soli")
        same(church, r.taxes.kirchensteuer, "$what church tax")
        same(health, r.social.health.amount, "$what health")
        same(care, r.social.care.amount, "$what care")
        same(pension, r.social.pension.amount, "$what pension")
        same(unemployment, r.social.unemployment.amount, "$what unemployment")
        same(net, r.net, "$what net")
    }

    /** Class I, Bayern, no church tax, childless, 2.9 % Zusatzbeitrag, 5,500.00 a month. */
    private val h1 = SalaryInput(2026, 10, d("5500"), TaxClass.I, Bundesland.BY, zusatzbeitragTotal = d("0.029"))

    @Test
    fun theSecondPaymentBearsHealthContributionsOnlyOnTheRoomTheFirstLeft() {
        val r = calculator.calculate(h1.copy(oneOffs = listOf(pay("3000", 6), pay("5500", 11))))
        assertEquals(listOf(6, 11), r.oneOffs.map { it.month })
        // June, Urlaubsgeld 3,000.00. BMF: SONSTB 300000, JRE4 6600000 (12 x 5,500.00) -> STS 86300.
        // Health room 6 x (5,812.50 - 5,500.00) = 1,875.00: health 136.88 + 27.19, care 33.75 + 11.25. Pension room 6 x 2,950.00:
        // all 3,000.00, 279.00 and 39.00.
        check(r.oneOffs[0], 6, tax = "863.00", soli = "0.00", church = "0.00", health = "164.07", care = "45.00", pension = "279.00", unemployment = "39.00", net = "1609.93")
        // November, Weihnachtsgeld 5,500.00. BMF: SONSTB 550000, JRE4 6900000 (with June's 3,000.00) -> STS 183000.
        // Health room 11 x 312.50 - 1,875.00 (June) = 1,562.50: health 114.06 + 22.66, care 28.13 + 9.38. Pension: all 5,500.00.
        check(r.oneOffs[1], 11, tax = "1830.00", soli = "0.00", church = "0.00", health = "136.72", care = "37.51", pension = "511.50", unemployment = "71.50", net = "2912.77")
        // Alone, November would use the room of all eleven months, 3,437.50: 250.94 + 49.84.
        same("300.78", calculator.calculate(h1.copy(oneOffs = listOf(pay("5500", 11)))).oneOffs.single().social.health.amount, "November alone")
        same(calculator.calculate(h1).netMonthly.toPlainString(), r.netMonthly, "the regular month is unchanged")
    }

    /** With a third payment the room is what all earlier months left: April's base counts against June, both against November. */
    @Test
    fun aThirdPaymentBearsContributionsOnWhatAllEarlierMonthsLeft() {
        val r = calculator.calculate(h1.copy(oneOffs = listOf(pay("1000", 4), pay("3000", 6), pay("5500", 11))))
        assertEquals(listOf(4, 6, 11), r.oneOffs.map { it.month })
        // April: health room 4 x 312.50 = 1,250.00, all 1,000.00: 73.00 + 14.50, care 18.00 + 6.00.
        same("87.50", r.oneOffs[0].social.health.amount, "April health")
        same("24.00", r.oneOffs[0].social.care.amount, "April care")
        // June: 6 x 312.50 - 1,000.00 = 875.00: 63.88 + 12.69, care 15.75 + 5.25.
        same("76.57", r.oneOffs[1].social.health.amount, "June health")
        same("21.00", r.oneOffs[1].social.care.amount, "June care")
        // November: 11 x 312.50 - 1,875.00 = 1,562.50, as with June alone before it.
        same("136.72", r.oneOffs[2].social.health.amount, "November health")
        same("37.51", r.oneOffs[2].social.care.amount, "November care")
        // Pension: all three under the room (4 x 2,950.00 and more).
        same("93.00", r.oneOffs[0].social.pension.amount, "April pension")
        same("279.00", r.oneOffs[1].social.pension.amount, "June pension")
        same("511.50", r.oneOffs[2].social.pension.amount, "November pension")
    }

    /** Class III, Bayern, church tax 8 %, two children (care discount for the second), 2.5 % Zusatzbeitrag, 8,000.00 a month. */
    private val h2 = SalaryInput(2026, 2, d("8000"), TaxClass.III, Bundesland.BY, churchMember = true, childrenCount = 2, zusatzbeitragTotal = d("0.025"))

    @Test
    fun theSecondPaymentBearsPensionContributionsOnlyOnTheRoomTheFirstLeft() {
        val r = calculator.calculate(h2.copy(oneOffs = listOf(pay("8000", 11), pay("4000", 4))))
        // April, bonus 4,000.00. BMF: SONSTB 400000, JRE4 9600000 -> STS 115200, BKS 115200; church 8 % of it. Above the health
        // ceiling: no health or care. Pension room 4 x (8,450.00 - 8,000.00) = 1,800.00: 167.40 and 23.40.
        check(r.oneOffs[0], 4, tax = "1152.00", soli = "0.00", church = "92.16", health = "0.00", care = "0.00", pension = "167.40", unemployment = "23.40", net = "2565.04")
        // November, Weihnachtsgeld 8,000.00. BMF: SONSTB 800000, JRE4 10000000 (with April's 4,000.00) -> STS 258000, BKS 258000.
        // Pension room 11 x 450.00 - 1,800.00 (April) = 3,150.00: 292.95 and 40.95.
        check(r.oneOffs[1], 11, tax = "2580.00", soli = "0.00", church = "206.40", health = "0.00", care = "0.00", pension = "292.95", unemployment = "40.95", net = "4879.70")
        // Alone, November would use the room of eleven months, 4,950.00.
        same("460.35", calculator.calculate(h2.copy(oneOffs = listOf(pay("8000", 11)))).oneOffs.single().social.pension.amount, "November alone")
    }

    /** Class I, Nordrhein-Westfalen, church tax 9 %, childless, 2.9 % Zusatzbeitrag, 7,000.00 a month. */
    private val h3 = SalaryInput(2026, 7, d("7000"), TaxClass.I, Bundesland.NW, churchMember = true, zusatzbeitragTotal = d("0.029"))

    @Test
    fun anEarlierPaymentInTheProjectedPayCanBringTheSoliOnALaterOne() {
        val r = calculator.calculate(h3.copy(oneOffs = listOf(pay("6000", 5), pay("7000", 11))))
        // May, bonus 6,000.00. BMF: SONSTB 600000, JRE4 8400000 -> STS 227400, SOLZS 0 (the annual tax stays under the Soli
        // exemption), BKS 227400. Pension room 5 x 1,450.00: all 6,000.00.
        check(r.oneOffs[0], 5, tax = "2274.00", soli = "0.00", church = "204.66", health = "0.00", care = "0.00", pension = "558.00", unemployment = "78.00", net = "2885.34")
        // November, 13. Gehalt 7,000.00. BMF: SONSTB 700000, JRE4 9000000 (with May's 6,000.00) -> STS 266700, SOLZS 14668,
        // BKS 266700. Pension room 11 x 1,450.00 - 6,000.00 = 9,950.00: all 7,000.00.
        check(r.oneOffs[1], 11, tax = "2667.00", soli = "146.68", church = "240.03", health = "0.00", care = "0.00", pension = "651.00", unemployment = "91.00", net = "3204.29")
        // Without May in the projected pay, the November payment would bear no Soli.
        same("0.00", calculator.calculate(h3.copy(oneOffs = listOf(pay("7000", 11)))).oneOffs.single().taxes.solidaritaetszuschlag, "November alone")
    }

    /**
     * The tax on the months adds up to the tax on all payments as one at the year's projected pay, as the progression demands:
     * BMF, all in one month (JRE4 twelve months of pay): STS 269300, 373200 and 494100. The Soli does not add up (the exemption).
     */
    @Test
    fun theTaxOfTheMonthsAddsUpToTheTaxOnAllPaymentsTogether() {
        for ((input, payments, together) in listOf(
            Triple(h1, listOf(pay("3000", 6), pay("5500", 11)), "2693.00"),
            Triple(h2, listOf(pay("4000", 4), pay("8000", 11)), "3732.00"),
            Triple(h3, listOf(pay("6000", 5), pay("7000", 11)), "4941.00"),
        )) {
            val months = calculator.calculate(input.copy(oneOffs = payments)).oneOffs
            same(together, months.fold(BigDecimal.ZERO) { sum, o -> sum + o.taxes.lohnsteuer }, "${input.taxClass} months")
            val total = payments.fold(BigDecimal.ZERO) { sum, p -> sum + p.amount }
            same(together, calculator.calculate(input.copy(oneOffs = listOf(OneOffPayment(total, 12)))).oneOffs.single().taxes.lohnsteuer, "${input.taxClass} in one month")
        }
        same("271.75", calculator.calculate(h3.copy(oneOffs = listOf(pay("13000", 11)))).oneOffs.single().taxes.solidaritaetszuschlag, "Soli on both in one month")
    }

    @Test
    fun paymentsOfOneMonthAreChargedTogetherAndLaterOnesDoNotChangeEarlierMonths() {
        val split = calculator.calculate(h1.copy(oneOffs = listOf(pay("1000", 11), pay("2000", 6), pay("4500", 11))))
        val joined = calculator.calculate(h1.copy(oneOffs = listOf(pay("2000", 6), pay("5500", 11))))
        assertEquals(joined.oneOffs, split.oneOffs, "two payments in November are one Einmalzahlung of that month")
        val juneOnly = calculator.calculate(h1.copy(oneOffs = listOf(pay("2000", 6))))
        assertEquals(juneOnly.oneOffs.single(), joined.oneOffs.first(), "November does not change June")
        same("7500.00", joined.oneOffGross, "gross of the year")
        same((joined.oneOffs[0].net + joined.oneOffs[1].net).toPlainString(), joined.oneOffNet, "net of the year")
    }

    @Test
    fun theCalculationMonthDoesNotMoveThePayments() {
        val payments = listOf(pay("3000", 6), pay("5500", 11))
        val october = calculator.calculate(h1.copy(oneOffs = payments))
        for (month in listOf(1, 6, 11, 12)) {
            assertEquals(october.oneOffs, calculator.calculate(h1.copy(month = month, oneOffs = payments.reversed())).oneOffs, "calculated in month $month")
        }
    }

    @Test
    fun distributedPaymentsStayOutOfTheMonths() {
        val r = calculator.calculate(h1.copy(oneOffs = listOf(OneOffPayment(d("1200"), 11, distributed = true), pay("3000", 6))))
        same("100.00", r.benefits.distributedOneOff!!, "a twelfth joins every month")
        same("5600.00", r.grossMonthly, "gross")
        assertEquals(listOf(6), r.oneOffs.map { it.month })
        // June is taxed against twelve months of 5,600.00.
        val asGross = calculator.calculate(h1.copy(monthlyGross = d("5600"), oneOffs = listOf(pay("3000", 6))))
        assertEquals(asGross.oneOffs, r.oneOffs)
    }
}
