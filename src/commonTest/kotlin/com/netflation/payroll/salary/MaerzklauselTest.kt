// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.contract.SalaryJson
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.UnsupportedRulesetException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Maerzklausel (para 23a (4) and (5) SGB IV): a one-time payment of January to March that does not fit into this year's
 * room goes, in every branch, to December of the previous year, with that year's ceilings and rates. Sources: the statute,
 * the Deutsche Rentenversicherung's Lexikon, the Knappschaft's guide with its worked example in fictive ceilings (May 2026,
 * section 13) and the Techniker Krankenkasse's example in the 2025 and 2026 values. Contributions are each line rounded
 * half up to the cent on the payment's base, as in EmployerOneOffTest; in December 2025 the average Zusatzbeitrag of 2025
 * (2,5 %, half 1,25 %) and care 1,8 % (2,4 % for the childless).
 */
class MaerzklauselTest {
    private val calculator = SalaryCalculator()
    private fun d(s: String): BigDecimal = Money.parse(s)
    private fun assertAmount(expected: String, actual: BigDecimal?, what: String) =
        assertTrue(actual != null && PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual?.toPlainString()}")

    private fun input(gross: String, vararg payments: Pair<String, Int>, year: Int = 2026, privateHealth: PrivateHealth? = null) = SalaryInput(
        year = year, month = payments.first().second, monthlyGross = d(gross), taxClass = TaxClass.I, bundesland = Bundesland.NW,
        churchMember = false, childrenCount = 0, over23 = true, zusatzbeitragTotal = d("0.029"), privateHealth = privateHealth,
        oneOffs = payments.map { (amount, month) -> OneOffPayment(d(amount), month) },
    )

    @Test
    fun theKnappschaftExampleGoesToThePreviousYearOnlyWhenCompulsorilyInsuredInHealth() {
        // KBS section 13.1, fictive ceilings 63.000 € (health) and 93.000 € (pension): 5.000 € a month, a Tantieme of 3.000 € in
        // March. Room by March: health 15.750 − 15.000 = 750 €, pension 23.250 − 15.000 = 8.250 €. Compulsorily insured, the
        // health room decides and the Tantieme goes to the previous year; privately insured, the pension room decides and it stays.
        fun fictive(r: com.netflation.payroll.ruleset.Ruleset) = r.copy(social = r.social.copy(healthBbgAnnual = d("63000"), pensionBbgAnnual = d("93000")))
        val bundled = RulesetRegistry.bundled
        val registry = RulesetRegistry.of(listOf(fictive(bundled.forDecember(2025)), fictive(bundled.forDate(2026, 3))))
        val fictiveCalculator = SalaryCalculator(registry)
        val statutory = fictiveCalculator.calculate(input("5000", "3000" to 3)).oneOffs.single()
        assertTrue(statutory.previousYear, "compulsorily insured: the health room (750 €) is exceeded")
        // In the previous year (the same fictive ceilings) 12 × (5.250 − 5.000) = 3.000 € of room: all of it bears contributions.
        assertAmount("256.50", statutory.employer?.health, "health: 219,00 (7,3 % of 3.000 €) + 37,50 (1,25 %)")
        val private = fictiveCalculator.calculate(input("5000", "3000" to 3, privateHealth = PrivateHealth(d("500"), d("80")))).oneOffs.single()
        assertFalse(private.previousYear, "privately insured: the pension room (8.250 €) is not exceeded")
        assertAmount("279.00", private.social.pension.amount, "pension 9,3 % on 3.000 € in March")
    }

    @Test
    fun theTechnikerKrankenkasseExampleIsChargedInDecember2025() {
        // TK: 4.500 € a month in 2026, a profit share of 4.000 € in March 2026. Room by March: 17.437,50 − 13.500 = 3.937,50 €,
        // exceeded, so it goes to December 2025, where it bears contributions in full (TK: room 19.350 € with its 3.900 € of 2025;
        // the engine assumes this year's pay for the previous year: 66.150 − 54.000 = 12.150 €, the same result).
        val oneOff = calculator.calculate(input("4500", "4000" to 3)).oneOffs.single()
        assertTrue(oneOff.previousYear)
        assertAmount("342.00", oneOff.social.health.amount, "health: 292,00 (7,3 %) + 50,00 (1,25 %, the average of 2025)")
        assertAmount("96.00", oneOff.social.care.amount, "care 2,4 % (2025, childless)")
        assertAmount("372.00", oneOff.social.pension.amount, "pension 9,3 %")
        assertAmount("52.00", oneOff.social.unemployment.amount, "unemployment 1,3 %")
        assertAmount("72.00", oneOff.employer?.care, "the employer's care 1,8 %")
        // A payment that only fills the room does not exceed it ("übersteigt"): 3.937,50 € stays in March 2026.
        val fits = calculator.calculate(input("4500", "3937.50" to 3)).oneOffs.single()
        assertFalse(fits.previousYear)
        assertAmount("344.53", fits.social.health.amount, "health: 287,44 (7,3 %) + 57,09 (1,45 %) on the whole payment")
    }

    @Test
    fun theMarchTwinOfTheJuneCeilingCaseIsChargedWithTheRoomOf2025() {
        // EmployerOneOffTest's case, 5.500 € a month and 20.000 € in June, paid in March instead. 86.000 € a year is above the
        // Jahresarbeitsentgeltgrenze 2026 (77.400 €): not compulsorily insured in health, so the pension room decides; it is
        // 3 × (8.450 − 5.500) = 8.850 €, exceeded. December 2025: health 12 × (5.512,50 − 5.500) = 150 €, pension
        // 12 × (8.050 − 5.500) = 30.600 €, so the whole payment.
        val oneOff = calculator.calculate(input("5500", "20000" to 3)).oneOffs.single()
        assertTrue(oneOff.previousYear)
        val employer = oneOff.employer
        assertAmount("12.83", employer?.health, "health: 10,95 (150 × 7,3 %) + 1,88 (× 1,25 %)")
        assertAmount("2.70", employer?.care, "care: 150 × 1,8 %")
        assertAmount("1860.00", employer?.pension, "pension: 20.000 × 9,3 %")
        assertAmount("260.00", employer?.unemployment, "unemployment: 20.000 × 1,3 %")
        assertAmount("2135.53", employer?.total, "total")
        assertAmount("12.83", oneOff.social.health.amount, "the employee's health")
        assertAmount("3.60", oneOff.social.care.amount, "the employee's care: 150 × 2,4 %")
        // In April the clause no longer applies: the payment stays in its month, as in June.
        assertFalse(calculator.calculate(input("5500", "20000" to 4)).oneOffs.single().previousYear)
    }

    @Test
    fun aPreviousYearWithoutRoomStillTakesThePayment() {
        // KBS 13.1: the payment goes to the previous year even when that year's room is used up. 6.000 € a month is above the
        // health ceiling of both years: 5.000 € in February bear no health or care contribution, pension on 5.000 € (room 2025:
        // 12 × (8.050 − 6.000) = 24.600 €).
        val oneOff = calculator.calculate(input("6000", "5000" to 2)).oneOffs.single()
        assertTrue(oneOff.previousYear)
        assertAmount("0.00", oneOff.social.health.amount, "health")
        assertAmount("0.00", oneOff.social.care.amount, "care")
        assertAmount("465.00", oneOff.social.pension.amount, "pension 9,3 %")
    }

    @Test
    fun paymentsChargedToThePreviousYearShareItsRoom() {
        // 5.000 € a month; 2.000 € in January (room 812,50 €) and 5.000 € in March (room 2.437,50 €: the January payment used none
        // of this year's) both go to December 2025, whose room of 12 × (5.512,50 − 5.000) = 6.150 € the first takes 2.000 € of.
        val (january, march) = calculator.calculate(input("5000", "2000" to 1, "5000" to 3)).oneOffs
        assertTrue(january.previousYear && march.previousYear)
        assertAmount("171.00", january.social.health.amount, "January: 146,00 + 25,00 on 2.000 €")
        assertAmount("354.83", march.social.health.amount, "March: 302,95 + 51,88 on the 4.150 € left")
    }

    @Test
    fun aMarch2025PaymentIsChargedToDecember2024OnEveryPlatform() {
        // The engine carries the rulesets from 2025 and, for this alone, December 2024. 4.500 € a month in 2025, 5.000 € in
        // March: room 3 × (5.512,50 − 4.500) = 3.037,50 €, exceeded; December 2024: 12 × (5.175 − 4.500) = 8.100 €, all of it,
        // at 7,3 % plus 0,85 % (the average Zusatzbeitrag of 2024, 1,7 %) and care 2,3 % (1,7 % plus 0,6 %).
        val oneOff = calculator.calculate(input("4500", "5000" to 3, year = 2025)).oneOffs.single()
        assertTrue(oneOff.previousYear)
        assertAmount("407.50", oneOff.social.health.amount, "health: 365,00 + 42,50")
        assertAmount("115.00", oneOff.social.care.amount, "care 2,3 %")
    }

    @Test
    fun aPaymentThatWouldGoBeforeTheFirstRulesetIsRefused() {
        // March 2019 charged to December 2018: no ruleset (on the web, 2019 itself has none). Unsupported dates are an error.
        assertFailsWith<UnsupportedRulesetException> { calculator.calculate(input("6000", "10000" to 3, year = 2019)) }
    }

    @Test
    fun aResultReadBackKeepsWhereThePaymentWasCharged() {
        val result = calculator.calculate(input("5500", "20000" to 3, "3000" to 11))
        val json = SalaryJson.encodeResult(result)
        val read = SalaryJson.decodeResult(json)
        assertEquals(listOf(true, false), read.oneOffs.map { it.previousYear })
        assertEquals(1, Regex("\"previousYear\"").findAll(json).count(), "written only when true")
    }
}
