// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.ruleset.RulesetRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A civil servant's health insurance ([CivilServantHealth]): a voluntary member of the statutory insurance or privately insured, with
 * the pauschale Beihilfe or the individual one.
 *
 * The contributions are worked by hand from the law (para 243 and 240 (4) SGB V, para 55 (1) and (3) SGB XI) and two official worked
 * examples (the LSF Sachsen's and the Personalamt Hamburg's, both quoted below).
 */
class CivilServantHealthTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private val gkvPauschal = CivilServantHealth(statutory = true, pauschaleBeihilfe = true)
    private val gkvIndividual = CivilServantHealth(statutory = true, pauschaleBeihilfe = false)
    private val pkvPauschal = CivilServantHealth(statutory = false, pauschaleBeihilfe = true)

    private fun beamter(
        year: Int,
        month: Int,
        gross: String,
        health: CivilServantHealth?,
        zusatz: String? = null,
        privateHealth: PrivateHealth? = null,
        children: Int = 1,
        bundesland: Bundesland = Bundesland.HH,
        oneOffs: List<OneOffPayment> = emptyList(),
    ) = SalaryInput(
        year = year,
        month = month,
        monthlyGross = d(gross),
        taxClass = TaxClass.I,
        bundesland = bundesland,
        childrenCount = children,
        zusatzbeitragTotal = zusatz?.let(::d),
        employment = Employment.BEAMTE,
        privateHealth = privateHealth,
        civilServantHealth = health,
        oneOffs = oneOffs,
    )

    // ---- statutory insurance ----

    @Test
    fun theWorkedExampleOfTheLsfSachsen() {
        // LSF Sachsen, FAQ Pauschale Beihilfe, Q20: "Einkommen aus Besoldung in Höhe von 4.500 € ... ermäßigte Beitragssatz 14,0 %,
        // ... Zusatzbeitrag von 1,1 %: Der Beitrag beträgt 679,50 € monatlich. Die pauschale Beihilfe beträgt die Hälfte (339,75 €)."
        // The example is of 2024; the formula is the same in 2025.
        val r = calculator.calculate(beamter(2025, 3, "4500", gkvPauschal, zusatz = "0.011", bundesland = Bundesland.SN))
        same("339.75", r.social.health.amount, "health line, the Beamter's half")
        same("339.75", r.employer!!.health, "pauschale Beihilfe")
        // Care 2025: half of 3.6 % (para 55 (1) Satz 3 SGB XI), one child, no Saxon split for one who pays alone: 4,500 x 1.8 %.
        same("81.00", r.social.care.amount, "care")
        same("0.00", r.social.pension.amount, "pension")
        same("0.00", r.social.unemployment.amount, "unemployment")
    }

    @Test
    fun theWorkedExampleOfThePersonalamtHamburg() {
        // Personalamt Hamburg FAQ (quoted in Bundestag WD 6-3000-038/25): 4,500 EUR, 14 % plus 2.5 % Zusatzbeitrag: 742.50 EUR, half 371.25 EUR.
        val r = calculator.calculate(beamter(2025, 6, "4500", gkvPauschal, zusatz = "0.025"))
        same("371.25", r.social.health.amount, "health line")
        same("371.25", r.employer!!.health, "pauschale Beihilfe")
    }

    @Test
    fun aboveTheCeilingTheContributionStopsAndTheAverageZusatzbeitragApplies() {
        // 2026: ceiling 5,812.50, average Zusatzbeitrag 2.9 %: 5,812.50 x 16.9 % = 982.3125 -> 982.31; half 491.155 -> 491.16.
        val r = calculator.calculate(beamter(2026, 4, "7000", gkvPauschal, children = 0))
        same("491.15", r.social.health.amount, "health line")
        same("491.16", r.employer!!.health, "pauschale Beihilfe")
        assertTrue(r.social.health.ceilingReached)
        // Care, childless over 23: 5,812.50 x 1.8 % = 104.625 -> 104.63, plus 0.6 % = 34.875 -> 34.88 (para 55 (3): the full surcharge).
        same("139.51", r.social.care.amount, "care")
    }

    @Test
    fun withoutPauschaleBeihilfeTheMemberPaysTheWholeContribution() {
        // TK 2026 2.69 %: 4,500 x 16.69 % = 751.05, all the Beamter's; the Dienstherr pays nothing.
        val r = calculator.calculate(beamter(2026, 4, "4500", gkvIndividual, zusatz = "0.0269"))
        same("751.05", r.social.health.amount, "health line")
        same("0.00", r.employer!!.total, "nothing from the Dienstherr")
        val net = r.grossMonthly - r.taxes.total - r.social.total
        same(net.toPlainString(), r.netMonthly, "net")
    }

    @Test
    fun aVoluntaryMemberPaysOnAtLeastAThirdOfTheBezugsgroesse() {
        // Para 240 (4) SGB V: 3,955 / 3 = 1,318.33 in 2026; x 16.69 % = 220.029 -> 220.03; care with one child 1,318.33 x 1.8 % = 23.73.
        val r = calculator.calculate(beamter(2026, 4, "1000", gkvIndividual, zusatz = "0.0269"))
        same("220.03", r.social.health.amount, "health on the minimum base")
        same("23.73", r.social.care.amount, "care on the minimum base")
    }

    @Test
    fun theStatutoryCaseSendsTheTypedShareToThePap() {
        val input = beamter(2026, 4, "4500", gkvPauschal, zusatz = "0.0269")
        val rules = RulesetRegistry.bundled.forDate(2026, 4)
        val pap = PapAdapter.inputs(input, rules, PapPlan(input.monthlyGross, HealthMode.Statutory, pensionInsured = false, unemploymentInsured = false))
        assertEquals("0", pap["PKV"])
        assertEquals("2.69", pap["KVZ"])
        assertEquals("1", pap["KRV"])
        assertEquals("1", pap["ALV"])
    }

    @Test
    fun aOneTimePaymentBearsTheSameRatesAndTheBeihilfeHalvesItsHealthPart() {
        // November 2026, 4,000 a month plus 2,000: the health room is wide (11 x (5,812.50 - 4,000)); 2,000 x 16.69 % = 333.80, half 166.90.
        val r = calculator.calculate(beamter(2026, 11, "4000", gkvPauschal, zusatz = "0.0269", oneOffs = listOf(OneOffPayment(d("2000"), 11))))
        val oneOff = r.oneOffs.single()
        same("166.90", oneOff.social.health.amount, "health on the payment")
        same("166.90", oneOff.employer!!.health, "pauschale Beihilfe on the payment")
        same("36.00", oneOff.social.care.amount, "care on the payment: 2,000 x 1.8 %")
        same("0.00", oneOff.social.pension.amount, "no pension")
    }

    // ---- private insurance ----

    @Test
    fun privatelyInsuredTheBeihilfeLowersThePremiumAndTheVorsorgepauschale() {
        val premium = PrivateHealth(d("420.00"), d("35.00"), employerSubsidy = d("210.00"))
        val r = calculator.calculate(beamter(2026, 4, "4500", pkvPauschal, privateHealth = premium))
        same("245.00", r.social.health.amount, "what the Beamter bears")
        same("210.00", r.employer!!.health, "pauschale Beihilfe")
        val rules = RulesetRegistry.bundled.forDate(2026, 4)
        val pap = PapAdapter.inputs(beamter(2026, 4, "4500", pkvPauschal, privateHealth = premium), rules, PapPlan(d("4500"), HealthMode.Private(premium), pensionInsured = false, unemploymentInsured = false))
        assertEquals("45500", pap["PKPV"])
        assertEquals("21000", pap["PKPVAGZ"])
        assertEquals("1", pap["PKV"])
    }

    @Test
    fun until2025ThePapTypesTheSubsidy() {
        val premium = PrivateHealth(d("420.00"), d("35.00"), employerSubsidy = d("210.00"))
        val rules = RulesetRegistry.bundled.forDate(2025, 4)
        val pap = PapAdapter.inputs(beamter(2025, 4, "4500", pkvPauschal, privateHealth = premium), rules, PapPlan(d("4500"), HealthMode.Private(premium), pensionInsured = false))
        assertEquals("2", pap["PKV"])
        assertNull(pap["PKPVAGZ"])
    }

    @Test
    fun withoutTheChoiceASubsidyIsStillDropped() {
        // Unset keeps the reading of 11 November 2026: a civil servant has no employer's subsidy, the whole premium is theirs.
        val premium = PrivateHealth(d("420.00"), d("35.00"), employerSubsidy = d("210.00"))
        val r = calculator.calculate(beamter(2026, 4, "4500", null, privateHealth = premium))
        same("455.00", r.social.health.amount, "the whole premium")
        same("0.00", r.employer!!.total, "nothing from the Dienstherr")
        val individual = calculator.calculate(beamter(2026, 4, "4500", CivilServantHealth(false, false), privateHealth = premium))
        same("455.00", individual.social.health.amount, "individual Beihilfe: the whole premium")
        same(r.netMonthly.toPlainString(), individual.netMonthly, "the same as unset")
    }

    @Test
    fun theInputIsChecked() {
        assertFailsWith<IllegalArgumentException> { calculator.calculate(beamter(2026, 4, "4500", gkvPauschal).copy(employment = Employment.STANDARD)) }
        assertFailsWith<IllegalArgumentException> {
            calculator.calculate(beamter(2026, 4, "4500", gkvPauschal, privateHealth = PrivateHealth(d("400"), d("30"))))
        }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(beamter(2026, 4, "4500", pkvPauschal)) }
    }
}
