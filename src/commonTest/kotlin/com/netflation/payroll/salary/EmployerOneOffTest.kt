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
 * The employer's shares of the contributions on a one-time payment (para 23a SGB IV) and the year's cost to the employer.
 * No outside calculator shows them (31 October 2026: oeffentlicher-dienst.info shows no employer figures, the payslips record
 * none), so the expected values are derived by hand from the 2026 ruleset: health 7,3 % plus half the Zusatzbeitrag, pension
 * 9,3 %, unemployment 1,3 %, care 1,8 % (Sachsen 1,3 %), each on the payment's part under the year-to-date ceilings
 * (health 69.750 €, pension 101.400 € a year), each line rounded half up to the cent. Health is two lines, the general rate and
 * the Zusatzbeitrag rounded each on their own as on the Beitragsnachweis: on 1.875 € that is 136,88 + 27,19 = 164,07, where 8,75 % rounded once
 * would give 164,06.
 */
class EmployerOneOffTest {
    private val calculator = SalaryCalculator()
    private fun d(s: String): BigDecimal = Money.parse(s)
    private fun assertAmount(expected: String, actual: BigDecimal?, what: String) =
        assertTrue(actual != null && PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual?.toPlainString()}")

    private fun input(gross: String, oneOff: String, month: Int, bundesland: Bundesland = Bundesland.NW) = SalaryInput(
        year = 2026, month = month, monthlyGross = d(gross), taxClass = TaxClass.I, bundesland = bundesland,
        churchMember = false, childrenCount = 0, over23 = true, zusatzbeitragTotal = d("0.029"),
        oneOffs = listOf(OneOffPayment(d(oneOff), month)),
    )

    @Test
    fun underTheCeilingsTheEmployerPaysItsRatesOnTheWholePayment() {
        // 4.000 € a month, 3.000 € in November: 11 × (5.812,50 − 4.000) leaves room for all of it.
        val result = calculator.calculate(input("4000", "3000", 11))
        val employer = result.oneOffs.single().employer
        assertAmount("262.50", employer?.health, "health: 219,00 (7,3 %) + 43,50 (1,45 %)")
        assertAmount("279.00", employer?.pension, "pension 9,3 %")
        assertAmount("39.00", employer?.unemployment, "unemployment 1,3 %")
        assertAmount("54.00", employer?.care, "care 1,8 %, without the childless surcharge the employee pays")
        assertAmount("634.50", employer?.total, "total")
        // The employee's care is 2,4 % (with the surcharge for the childless): the rates differ, the base is the same.
        assertAmount("72.00", result.oneOffs.single().social.care.amount, "the employee's care")
        // The year: twelve months and the payment with the employer's shares on it.
        val month = result.employerCost!!
        assertAmount((month * BigDecimal.fromInt(12) + d("3000") + d("634.50")).toPlainString(), result.employerCostYear, "the year's cost")
    }

    @Test
    fun aPaymentAboveTheCeilingsBearsEachLineOnlyOnTheRoomLeft() {
        // 5.500 € a month, 20.000 € in June (after March, so the Märzklausel of para 23a (4) SGB IV cannot apply; its March twin is
        // in MaerzklauselTest): health and care on 6 × (5.812,50 − 5.500) = 1.875 €; pension and unemployment on
        // 6 × (8.450 − 5.500) = 17.700 €; the rest of the payment bears nothing.
        val oneOff = calculator.calculate(input("5500", "20000", 6)).oneOffs.single()
        val employer = oneOff.employer
        assertAmount("164.07", employer?.health, "health: 136,88 (1.875 × 7,3 %) + 27,19 (× 1,45 %)")
        assertAmount("33.75", employer?.care, "care: 1.875 × 1,8 %")
        assertAmount("1646.10", employer?.pension, "pension: 17.700 × 9,3 %")
        assertAmount("230.10", employer?.unemployment, "unemployment: 17.700 × 1,3 %")
        assertAmount("2074.02", employer?.total, "total")
        // The employee pays the same health on the same capped base.
        assertAmount("164.07", oneOff.social.health.amount, "the employee's health")
    }

    @Test
    fun inSachsenTheEmployerPaysTheLowerCareRate() {
        // The employee carries the Saxon surcharge (0,5 %): the employer's care is 1,3 %.
        val employer = calculator.calculate(input("4000", "3000", 11, Bundesland.SN)).oneOffs.single().employer
        assertAmount("39.00", employer?.care, "care 1,3 % in Sachsen")
    }

    @Test
    fun aResultReadBackKeepsTheEmployerSharesAndItsCosts() {
        val result = calculator.calculate(input("5500", "20000", 6))
        val read = com.netflation.payroll.contract.SalaryJson.decodeResult(com.netflation.payroll.contract.SalaryJson.encodeResult(result))
        assertEquals(result.oneOffs.single().employer, read.oneOffs.single().employer)
        assertAmount(result.employerCostYear!!.toPlainString(), read.employerCostYear, "the year's cost read back")
    }
}
