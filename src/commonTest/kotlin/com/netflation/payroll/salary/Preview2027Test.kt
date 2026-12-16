// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.netflation.payroll.Money
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.UnsupportedRulesetException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The provisional year 2027 (`de-2027-01`, proposed) through the whole calculator. There is no BMF calculator for 2027 yet,
 * so the outside figure is a rival's published example: Finanztip's "Janice" (4.000 € a month, single, no children, no church
 * tax, Techniker Krankenkasse with a Zusatzbeitrag of 2,69 %; finanztip.de/brutto-netto-rechner, read 2026-11-28): 2.608,45 €
 * in 2026 and 2.617,70 € in 2027.
 *
 * 2026 agrees to the cent. For 2027 the engine says 2.609,29 €, 8,41 € less, and the whole difference is one value: Finanztip's
 * example (dated 18 September 2026) keeps the care surcharge for the childless at 0,6 %; the BMF's draft program of 8 October
 * 2026 and this ruleset use the bill's 0,9 %. With 0,6 % the same program gives 516,50 € Lohnsteuer and 96,00 € care contribution, which
 * is Finanztip's net exactly. The surcharge costs 12,00 € more contribution and saves 3,59 € tax through the Vorsorgepauschale.
 */
class Preview2027Test {
    private val preview = SalaryCalculator(RulesetRegistry.bundled.withPreview())
    private fun m(s: String) = Money.parse(s)

    private fun janice(year: Int) =
        SalaryInput(year, 1, m("4000"), TaxClass.I, Bundesland.BE, zusatzbeitragTotal = m("0.0269"))

    @Test
    fun finanztipsExampleFor2026IsReproducedToTheCent() {
        assertEquals(m("2608.45"), preview.calculate(janice(2026)).netMonthly)
    }

    @Test
    fun finanztipsExampleFor2027DiffersByTheCareSurchargeOnly() {
        val result = preview.calculate(janice(2027))
        assertEquals("de-2027-01", result.rulesetId)
        assertEquals(m("512.91"), result.taxes.lohnsteuer)
        assertEquals(m("0"), result.taxes.solidaritaetszuschlag)
        assertEquals(m("345.80"), result.social.health.amount)
        assertEquals(m("372.00"), result.social.pension.amount)
        assertEquals(m("52.00"), result.social.unemployment.amount)
        assertEquals(m("108.00"), result.social.care.amount, "1,8 % plus the bill's 0,9 % for the childless")
        assertEquals(m("2609.29"), result.netMonthly)
        // Finanztip's 2.617,70 €: the same contributions with 0,6 % (96,00 €) and the Lohnsteuer the program gives with 0,6 % (516,50 €).
        val finanztip = m("4000") - m("516.50") - m("345.80") - m("372.00") - m("52.00") - m("96.00")
        assertEquals(m("2617.70"), finanztip)
        assertEquals(m("8.41"), finanztip - result.netMonthly)
    }

    @Test
    fun theSameSalaryWithTheAverageZusatzbeitragInBothYears() {
        // The comparison the 2027 pages show: 4.000 €, class I, no children, no church tax, 2,9 %.
        val input = { year: Int -> SalaryInput(year, 1, m("4000"), TaxClass.I, Bundesland.BE, zusatzbeitragTotal = m("0.029")) }
        assertEquals(m("2605.50"), preview.calculate(input(2026)).netMonthly)
        assertEquals(m("2606.42"), preview.calculate(input(2027)).netMonthly)
    }

    @Test
    fun payAboveEveryCeilingAndLimitIsTaxedAt47Percent() {
        // Above 280.000 € taxable income a year the draft's new step applies: 1.000 € more a month is 470 € more Lohnsteuer.
        // The contributions stand still above the ceilings, so nothing else moves. The Prüftabelle ends at 110.000 €, so this
        // holds the transcription of that step in place; it is not an outside proof.
        val tax = { gross: String, taxClass: TaxClass -> preview.calculate(SalaryInput(2027, 1, m(gross), taxClass, Bundesland.BE, zusatzbeitragTotal = m("0.029"))).taxes.lohnsteuer }
        assertEquals(m("470.00"), tax("31000", TaxClass.I) - tax("30000", TaxClass.I))
        assertEquals(m("470.00"), tax("31000", TaxClass.V) - tax("30000", TaxClass.V))
        val before = { gross: String -> preview.calculate(SalaryInput(2026, 1, m(gross), TaxClass.I, Bundesland.BE, zusatzbeitragTotal = m("0.029"))).taxes.lohnsteuer }
        assertEquals(m("450.00"), before("31000") - before("30000"))
    }

    @Test
    fun withoutThePreviewRegistry2027IsRefused() {
        assertFailsWith<UnsupportedRulesetException> { SalaryCalculator().calculate(janice(2027)) }
    }
}
