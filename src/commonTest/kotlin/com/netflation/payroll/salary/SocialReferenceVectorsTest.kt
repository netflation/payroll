// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.ruleset.EmploymentRates
import com.netflation.payroll.ruleset.Ruleset
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.SocialRates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The engine against the contribution vectors of every ruleset period (contracts/vectors/social-reference.json). Their
 * employee and employer contributions come from a second implementation written from the law without the engine. Every
 * line must agree to the cent.
 *
 * The second test is the proof that the vectors can fail: one wrong parameter in any period's ruleset makes that period's
 * vectors disagree.
 */
class SocialReferenceVectorsTest {
    private val registry = RulesetRegistry.bundled

    /** The vectors of the years this build carries (the JavaScript build carries the current years only). */
    private val vectors = SocialReferenceVectors.vectors.filter { it.inputs.getValue("year").toInt() in registry.supportedYears }

    private fun input(v: SocialReferenceVectors.Vector): SalaryInput {
        val i = v.inputs
        val children = i.getValue("children").toInt()
        val month = i.getValue("month").toInt()
        return SalaryInput(
            year = i.getValue("year").toInt(),
            month = month,
            monthlyGross = Money.parse(i.getValue("gross")),
            taxClass = TaxClass.I,
            bundesland = Bundesland.valueOf(i.getValue("land")),
            churchMember = i.getValue("church") == "true",
            childrenCount = children,
            // The engine charges the surcharge for the childless exactly to a childless person of 23 or more.
            over23 = children > 0 || i.getValue("surcharge") == "true",
            zusatzbeitragTotal = i.getValue("zusatz").takeIf { it != "avg" }?.let(Money::parse),
            special = when (i.getValue("employment")) {
                "midijob" -> SpecialEmployment.Uebergangsbereich
                "minijob" -> SpecialEmployment.MiniJob
                else -> SpecialEmployment.None
            },
            minijobPensionExempt = i.getValue("exempt") == "true",
            rechtskreis = if (i.getValue("rechtskreis") == "ost") Rechtskreis.OST else Rechtskreis.WEST,
            oneOffs = i["oneOff"]?.let { listOf(OneOffPayment(Money.parse(it), month)) } ?: emptyList(),
        )
    }

    /** Every line that differs from the vector, empty when the engine agrees. */
    private fun differences(v: SocialReferenceVectors.Vector, calculator: SalaryCalculator): List<String> {
        val r = calculator.calculate(input(v))
        val oneOff = if (v.inputs.containsKey("oneOff")) r.oneOffs.single() else null
        val social = oneOff?.social ?: r.social
        val employer = if (oneOff != null) oneOff.employer else r.employer
        val got = mutableMapOf<String, BigDecimal>(
            "health" to social.health.amount,
            "care" to social.care.amount,
            "pension" to social.pension.amount,
            "unemployment" to social.unemployment.amount,
        )
        // A Minijob's vectors carry no employer lines: the engine does not model the employer's flat rates there.
        if ("employerHealth" in v.outputs) {
            if (employer == null) return listOf("no employer contributions")
            got["employerHealth"] = employer.health
            got["employerCare"] = employer.care
            got["employerPension"] = employer.pension
            got["employerUnemployment"] = employer.unemployment
        }
        if ("net" in v.outputs) {
            got["lohnsteuer"] = r.taxes.lohnsteuer
            got["soli"] = r.taxes.solidaritaetszuschlag
            got["kirchensteuer"] = r.taxes.kirchensteuer
            got["net"] = r.netMonthly
        }
        return got.mapNotNull { (name, amount) ->
            val want = Money.parse(v.outputs.getValue(name))
            if (PapMath.cmp(amount, want) == 0) null else "$name want=${want.toPlainString()} got=${amount.toPlainString()}"
        }
    }

    @Test
    fun theCorpusCoversEveryPeriodAtBothEdges() {
        assertEquals("independent-reimplementation", SocialReferenceVectors.TIER)
        val months = vectors.map { it.inputs.getValue("year").toInt() to it.inputs.getValue("month").toInt() }.toSet()
        for (year in registry.supportedYears) for (month in 1..12) {
            val id = registry.forDate(year, month).id
            val periodMonths = (1..12).filter { registry.forDate(year, it).id == id }
            assertTrue((year to periodMonths.first()) in months && (year to periodMonths.last()) in months, "$id: no vectors at its edges")
        }
    }

    @Test
    fun theEngineReproducesEveryVector() {
        val calculator = SalaryCalculator()
        val failures = vectors.mapNotNull { v -> differences(v, calculator).takeIf { it.isNotEmpty() }?.let { "${v.id}: ${it.joinToString("; ")}" } }
        assertTrue(failures.isEmpty(), "${failures.size} of ${vectors.size} vectors differ:\n" + failures.take(25).joinToString("\n"))
    }

    private fun social(change: SocialRates.() -> SocialRates): (Ruleset) -> Ruleset = { it.copy(social = it.social.change()) }
    private fun employment(change: EmploymentRates.() -> EmploymentRates): (Ruleset) -> Ruleset = { it.copy(employment = it.employment.change()) }
    private val point = Money.parse("0.001")

    /** One parameter of the period's ruleset, set wrong as a slip in an update would: a rate or a ceiling a little off. */
    private val faults: List<Pair<String, (Ruleset) -> Ruleset>> = listOf(
        "health rate +0.1 pt" to social { copy(healthRate = healthRate + point) },
        "health ceiling +600 €/year" to social { copy(healthBbgAnnual = healthBbgAnnual + Money.parse("600")) },
        "pension rate +0.1 pt" to social { copy(pensionRate = pensionRate + point) },
        "pension ceiling +1,200 €/year" to social { copy(pensionBbgAnnual = pensionBbgAnnual + Money.parse("1200")) },
        "unemployment rate +0.1 pt" to social { copy(unemploymentRate = unemploymentRate + point) },
        "care rate +0.1 pt" to social { copy(careRate = careRate + point) },
        "childless surcharge +0.1 pt" to social { copy(careChildlessRate = careChildlessRate + point) },
        "Saxony surcharge +0.1 pt" to social { copy(careSachsenSurcharge = careSachsenSurcharge + point) },
        "average Zusatzbeitrag +0.1 pt" to social { copy(healthAdditionalRate = healthAdditionalRate + point) },
        "Midijob factor F +0.01" to employment { copy(uebergangsbereichFactor = uebergangsbereichFactor + Money.parse("0.01")) },
        "Minijob pension minimum base +10 €" to employment { copy(minijobPensionMinBaseMonthly = minijobPensionMinBaseMonthly + Money.parse("10")) },
    )

    @Test
    fun aWrongParameterInAnyPeriodMakesItsVectorsFail() {
        val bundled = registry.supportedYears.flatMap { y -> (1..12).map { registry.forDate(y, it) } }.distinctBy { it.id }
        val missed = mutableListOf<String>()
        for (period in bundled) {
            val own = vectors.filter { registry.forDate(it.inputs.getValue("year").toInt(), it.inputs.getValue("month").toInt()).id == period.id }
            for ((name, fault) in faults) {
                val calculator = SalaryCalculator(RulesetRegistry.of(bundled.map { if (it.id == period.id) fault(it) else it }))
                if (own.none { v -> runCatching { differences(v, calculator) }.getOrElse { listOf("rejected") }.isNotEmpty() }) {
                    missed += "${period.id}: $name"
                }
            }
        }
        assertTrue(missed.isEmpty(), "the vectors do not notice:\n" + missed.joinToString("\n"))
    }
}
