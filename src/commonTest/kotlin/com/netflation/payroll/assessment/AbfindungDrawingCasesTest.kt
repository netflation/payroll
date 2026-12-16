// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.assessment

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.salary.Bundesland
import com.netflation.payroll.salary.OneOffPayment
import com.netflation.payroll.salary.SalaryCalculator
import com.netflation.payroll.salary.SalaryInput
import com.netflation.payroll.salary.TaxClass
import com.netflation.payroll.social.SocialContributionsResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The three cases of the Abfindungsrechner's worked example as regression vectors.
 *
 * The person: 4,000 euros a month until 31 December 2026, an Abfindung of 50,000 euros, tax class I, NRW, no church tax,
 * Zusatzbeitrag 2.9 %, over 23 and childless. Each case: what the payslip of the payout month withholds on the Abfindung (the
 * engine, a sonstiger Bezug without the Fünftelregelung, para 39b (3) EStG since 2025), the Abfindung's share of the year's
 * assessment with the Fünftelregelung (para 34 (1) EStG, [IncomeTaxEstimate]), and what comes back: the withholding minus that share.
 *
 * - December 2026: paid with the last salary. The year: 12 x 4,000 euros of wages and the employee's contributions of that
 *   month twelve times ([IncomeTaxEstimate.fromWages]).
 * - January 2027, new job: a new employer pays 4,000 euros a month in class I from January; the former employer pays the
 *   Abfindung in January with no wage of its own in 2027 (monthlyGross 0) and withholds in class VI. The year: the new job's
 *   12 x 4,000 euros and its contributions, on the 2027 preview ruleset (its tariff and Pauschbeträge are a bill).
 * - January 2027, Arbeitslosengeld: no wage in 2027, 6 months of Arbeitslosengeld at 1,563 euros (9,378 euros, under the
 *   Progressionsvorbehalt), the former employer withholding in class I; on the 2027 preview ruleset.
 *
 * The draft that first computed these used the 2026 tariff for 2027, the
 * Arbeitnehmer-Pauschbetrag of 1,230 euros against the remaining income in every case, and the whole Arbeitslosengeld in the
 * special rate. Where it used the same rules, the engine gives its figures to the cent ([theDraftsFiguresFollowWhereItsRulesAgree]).
 */
class AbfindungDrawingCasesTest {
    private fun d(s: String): BigDecimal = Money.parse(s)
    private val twelve = BigDecimal.fromInt(12)
    private val preview = RulesetRegistry.bundled.withPreview()
    private val estimate2026 = IncomeTaxEstimate()
    private val estimate2027 = IncomeTaxEstimate(preview)

    private fun eq(expected: String, actual: BigDecimal, what: String) =
        assertTrue(actual.compareTo(d(expected)) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun person(year: Int, month: Int, gross: String, taxClass: TaxClass, abfindung: String?) = SalaryInput(
        year, month, d(gross), taxClass, Bundesland.NW, zusatzbeitragTotal = d("0.029"),
        oneOffs = abfindung?.let { listOf(OneOffPayment(d(it), month, entschaedigung = true)) } ?: emptyList(),
    )

    private fun wageYear(year: Int, social: SocialContributionsResult) = WageYear(
        year, d("48000"), d("50000"),
        pensionContributions = social.pension.amount * twelve,
        healthContributions = social.health.amount * twelve,
        careContributions = social.care.amount * twelve,
        unemploymentContributions = social.unemployment.amount * twelve,
    )

    private class Case(val withheld: BigDecimal, val share: BigDecimal) {
        val back: BigDecimal get() = withheld - share
    }

    private fun december(): Case {
        val payslip = SalaryCalculator().calculate(person(2026, 12, "4000", TaxClass.I, "50000"))
        val incomes = estimate2026.fromWages(wageYear(2026, payslip.social))
        eq("37086", incomes.taxableIncome, "remaining income 2026: 48,000 - 1,230 - 36 - 9,648 Vorsorge")
        val year = estimate2026.estimate(IncomeTaxInput(2026, incomes.taxableIncome, incomes.extraordinaryIncome, incomes.progressionIncome))
        return Case(payslip.oneOffs.single().taxes.total, year.extraordinaryShare.total)
    }

    private fun januaryWithNewJob(): Pair<Case, TaxableFromWages> {
        val payslip = SalaryCalculator(preview).calculate(person(2027, 1, "0", TaxClass.VI, "50000"))
        val job = SalaryCalculator(preview).calculate(person(2027, 1, "4000", TaxClass.I, null))
        val incomes = estimate2027.fromWages(wageYear(2027, job.social))
        val year = estimate2027.estimate(IncomeTaxInput(2027, incomes.taxableIncome, incomes.extraordinaryIncome, incomes.progressionIncome))
        assertTrue(year.preview)
        return Case(payslip.oneOffs.single().taxes.total, year.extraordinaryShare.total) to incomes
    }

    private fun januaryWithAlg(): Case {
        val payslip = SalaryCalculator(preview).calculate(person(2027, 1, "0", TaxClass.I, "50000"))
        val incomes = estimate2027.fromWages(WageYear(2027, BigDecimal.ZERO, d("50000"), wageReplacement = d("9378")))
        // No wage: the Arbeitnehmer-Pauschbetrag (1,430 euros in the 2027 PAP draft) falls on the Abfindung (H 34.1).
        eq("-36", incomes.taxableIncome, "remaining income")
        eq("48570", incomes.extraordinaryIncome, "Abfindung after the Pauschbetrag")
        eq("9378", incomes.progressionIncome, "Arbeitslosengeld")
        val year = estimate2027.estimate(IncomeTaxInput(2027, incomes.taxableIncome, incomes.extraordinaryIncome, incomes.progressionIncome))
        assertEquals(FifthRule.NEGATIVE_REMAINDER, year.fifthRule)
        return Case(payslip.oneOffs.single().taxes.total, year.extraordinaryShare.total)
    }

    /** December 2026: withheld 20,188.48, the Abfindung's share of the year 16,444.77 (Soli included), back 3,743.71 euros. */
    @Test
    fun december2026() {
        val c = december()
        eq("20188.48", c.withheld, "withheld")
        eq("16444.77", c.share, "share with the Fünftelregelung")
        eq("3743.71", c.back, "back")
    }

    /** January 2027 with a new job (class VI): withheld 16,744.00, share 16,292.17, back 451.83 euros (preview). */
    @Test
    fun january2027WithANewJob() {
        val (c, _) = januaryWithNewJob()
        eq("16744.00", c.withheld, "withheld")
        eq("16292.17", c.share, "share with the Fünftelregelung")
        eq("451.83", c.back, "back")
    }

    /** January 2027 with six months of Arbeitslosengeld (class I): withheld 9,973.00, share 3,295.00, back 6,678.00 euros (preview). */
    @Test
    fun january2027WithArbeitslosengeld() {
        val c = januaryWithAlg()
        eq("9973.00", c.withheld, "withheld")
        eq("3295.00", c.share, "share with the Fünftelregelung")
        eq("6678.00", c.back, "back")
    }

    /**
     * The draft's figures follow from the engine wherever the draft's rules are the law: December in full; the new job with the
     * 2026 tariff and a Pauschbetrag of 1,230 euros, 332.44 euros back. The differences, step by step:
     * - New job: the 2027 tariff +72.97 (405.41), the 2027 Arbeitnehmer-Pauschbetrag of 1,430 euros +46.42 (451.83).
     * - Arbeitslosengeld (draft 6,523): the Pauschbetrag on the Abfindung (H 34.1), the Progressionsvorbehalt only beyond the
     *   negative remaining income (BFH IX R 23/11) and the rate cut to four decimals of a percent, +15 (6,538, 2026 tariff); the
     *   Pauschbetrag of 1,430 euros +35 (6,573); the 2027 tariff +105 (6,678).
     */
    @Test
    fun theDraftsFiguresFollowWhereItsRulesAgree() {
        eq("3743.71", december().back, "December")
        val (job, incomes) = januaryWithNewJob()
        val anp1230 = incomes.taxableIncome + d("200")
        val on2026 = estimate2026.estimate(IncomeTaxInput(2026, anp1230, incomes.extraordinaryIncome))
        eq("332.44", job.withheld - on2026.extraordinaryShare.total, "new job, the draft's rules")
        val on2027 = estimate2027.estimate(IncomeTaxInput(2027, anp1230, incomes.extraordinaryIncome))
        eq("405.41", job.withheld - on2027.extraordinaryShare.total, "new job, 2027 tariff, Pauschbetrag 1,230")

        val alg = januaryWithAlg()
        fun back(year: Int, abfindung: String) = alg.withheld -
            (if (year == 2027) estimate2027 else estimate2026).estimate(IncomeTaxInput(year, d("-36"), d(abfindung), d("9378"))).extraordinaryShare.total
        eq("6538", back(2026, "48770"), "Arbeitslosengeld, 2026 tariff, Pauschbetrag 1,230 on the Abfindung")
        eq("6573", back(2026, "48570"), "Arbeitslosengeld, 2026 tariff, Pauschbetrag 1,430")
        eq("6678", back(2027, "48570"), "Arbeitslosengeld, 2027")
    }
}
