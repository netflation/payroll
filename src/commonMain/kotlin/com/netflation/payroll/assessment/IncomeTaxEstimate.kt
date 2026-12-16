// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.assessment

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.PapProgram
import com.netflation.payroll.PapRound
import com.netflation.payroll.bundledPapProgram
import com.netflation.payroll.ruleset.Ruleset
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.RulesetStatus

/**
 * What the income tax assessment of a year is estimated from.
 *
 * [taxableIncome]: the zu versteuerndes Einkommen without the extraordinary income, the "verbleibende zu versteuernde
 * Einkommen" of para 34 (1) Satz 2 EStG; in euros, may be negative (para 34 (1) Satz 3). [extraordinaryIncome]: the
 * außerordentliche Einkünfte of para 34 (1) and (2) Nr. 2 EStG (an Entschädigung under para 24 Nr. 1, such as an Abfindung for
 * the loss of the job), as they enter the zvE (after the Arbeitnehmer-Pauschbetrag where it falls on them, see
 * [IncomeTaxEstimate.fromWages]); 0 or more. [progressionIncome]: the income under the Progressionsvorbehalt (para 32b EStG,
 * such as Arbeitslosengeld), as para 32b (2) Satz 1 Nr. 1 counts it; 0 or more (a negative Progressionsvorbehalt is refused).
 * [joint]: joint assessment of spouses (para 26b), the Splittingtarif (para 32a (5)); otherwise the Grundtarif.
 * [churchTaxRate]: the church tax as a fraction of the income tax (0.09; 0.08 in Bavaria and Baden-Württemberg); null for none.
 */
data class IncomeTaxInput(
    val year: Int,
    val taxableIncome: BigDecimal,
    val extraordinaryIncome: BigDecimal = BigDecimal.ZERO,
    val progressionIncome: BigDecimal = BigDecimal.ZERO,
    val joint: Boolean = false,
    val churchTaxRate: BigDecimal? = null,
)

/** Income tax (whole euros), Solidaritätszuschlag and church tax (cents) of one computation, and their sum. */
data class AssessedTax(val incomeTax: BigDecimal, val solidaritaetszuschlag: BigDecimal, val kirchensteuer: BigDecimal) {
    val total: BigDecimal get() = incomeTax + solidaritaetszuschlag + kirchensteuer

    operator fun minus(other: AssessedTax) = AssessedTax(
        incomeTax - other.incomeTax,
        solidaritaetszuschlag - other.solidaritaetszuschlag,
        kirchensteuer - other.kirchensteuer,
    )
}

/**
 * How para 34 (1) EStG was applied. NONE: no extraordinary income, the tariff alone. REMAINING_INCOME: Satz 2, the remaining
 * income is 0 or more. NEGATIVE_REMAINDER: Satz 3, the remaining income is negative and the whole zvE positive.
 */
enum class FifthRule { NONE, REMAINING_INCOME, NEGATIVE_REMAINDER }

/**
 * The estimate of a year's assessment.
 *
 * [assessed]: the year's tax with para 34 (1) on the extraordinary income. [withoutExtraordinary]: the tax on the remaining
 * income alone (with the same Progressionsvorbehalt), what the year would cost without the extraordinary income.
 * [extraordinaryShare]: their difference, line by line, the tax that falls on the extraordinary income with the Fünftelregelung
 * (an Abfindung's „Steuer mit Fünftelregelung“), Soli and church tax included. [withoutFifthRule]: the same year with the
 * extraordinary income taxed at the full tariff, for comparison only; the assessment applies para 34 (1), which gives no choice.
 * [specialRateRemaining] and [specialRateWithFifth]: the special rates of para 32b (as a fraction, cut to six decimals) used on
 * the remaining income and on the remaining income plus a fifth (Satz 3: on a fifth of the zvE); null where none was used.
 * [preview]: the year's ruleset is proposed, not law (its tariff is a bill), and the result must be labelled so.
 */
data class IncomeTaxResult(
    val year: Int,
    val rulesetId: String,
    val preview: Boolean,
    val fifthRule: FifthRule,
    val taxableIncome: BigDecimal,
    val assessed: AssessedTax,
    val withoutExtraordinary: AssessedTax,
    val extraordinaryShare: AssessedTax,
    val withoutFifthRule: AssessedTax,
    val specialRateRemaining: BigDecimal?,
    val specialRateWithFifth: BigDecimal?,
)

/**
 * A year of wages, for [IncomeTaxEstimate.fromWages]: amounts of the year in euros, each 0 or more.
 *
 * [wages]: the Arbeitslohn taxed at the full tariff. [extraordinaryWages]: an Entschädigung under para 24 Nr. 1 EStG taxed with
 * para 34 (1) (an Abfindung). [wageReplacement]: Lohnersatzleistungen under the Progressionsvorbehalt (para 32b (1) Satz 1 Nr. 1:
 * Arbeitslosengeld, Krankengeld, Elterngeld). The employee's own social contributions of the year: [pensionContributions],
 * [healthContributions] (with the Zusatzbeitrag), [careContributions] and [unemploymentContributions]. [sickPayEntitlement]: the
 * health insurance includes Krankengeld, which cuts the deductible basic health contribution by 4 % (para 10 (1) Nr. 3 a Satz 4).
 */
data class WageYear(
    val year: Int,
    val wages: BigDecimal,
    val extraordinaryWages: BigDecimal = BigDecimal.ZERO,
    val wageReplacement: BigDecimal = BigDecimal.ZERO,
    val pensionContributions: BigDecimal = BigDecimal.ZERO,
    val healthContributions: BigDecimal = BigDecimal.ZERO,
    val careContributions: BigDecimal = BigDecimal.ZERO,
    val unemploymentContributions: BigDecimal = BigDecimal.ZERO,
    val sickPayEntitlement: Boolean = true,
)

/**
 * What [IncomeTaxEstimate.fromWages] derived: the three incomes of [IncomeTaxInput] and how they came about.
 *
 * The Arbeitnehmer-Pauschbetrag in its three uses ([pauschbetragOnWages], [pauschbetragOnExtraordinary],
 * [pauschbetragOnReplacement]), the [sonderausgabenPauschbetrag], and the deductible Vorsorgeaufwendungen: [pensionDeduction]
 * (para 10 (1) Nr. 2), [basicDeduction] (Nr. 3: basic health and care), [otherDeduction] (Nr. 3a, what the cap of para 10 (4)
 * leaves of the 4 % for Krankengeld and the unemployment contribution) and their sum [vorsorgeDeduction].
 */
data class TaxableFromWages(
    val taxableIncome: BigDecimal,
    val extraordinaryIncome: BigDecimal,
    val progressionIncome: BigDecimal,
    val pauschbetragOnWages: BigDecimal,
    val pauschbetragOnExtraordinary: BigDecimal,
    val pauschbetragOnReplacement: BigDecimal,
    val sonderausgabenPauschbetrag: BigDecimal,
    val pensionDeduction: BigDecimal,
    val basicDeduction: BigDecimal,
    val otherDeduction: BigDecimal,
    val vorsorgeDeduction: BigDecimal,
)

/**
 * An estimate of the income tax assessment (Einkommensteuerveranlagung) of a year: the tariff, para 34 (1) EStG for
 * extraordinary income and the Progressionsvorbehalt of para 32b, with the Solidaritätszuschlag and church tax on the result.
 * A pure function on the bundled rulesets; nothing leaves the device.
 *
 * Rules, as the law and the courts have them:
 * - The tariff of para 32a (1) EStG on the zvE cut to whole euros, or with joint assessment twice the tax on half of it
 *   (para 32a (5)), in whole euros. It is the PAP's own tariff method of the year (PapProgram.incomeTaxTariff), the same code the
 *   wage tax runs on: no tariff constant is typed here. The year's program is that of its December ruleset (December 2024: the
 *   final 2024 tariff of the Gesetz zur steuerlichen Freistellung des Existenzminimums 2024).
 * - Para 34 (1) Satz 2: the tax on the extraordinary income A is five times the difference between the tax on the remaining
 *   income R plus a fifth of A and the tax on R. Satz 3: is R negative and R + A positive, the tax is five times the tax on a
 *   fifth of R + A. R + A of 0 or less: no tax.
 * - Para 32b (1) and (2): with income under the Progressionsvorbehalt P, the tax on an income x is x times the special rate, the
 *   average rate of the tariff on x + P. With para 34 (1) Satz 2 both terms get their own special rate: the tax on R uses the rate
 *   on R + P, the tax on R + A/5 the rate on R + A/5 + P (BFH of 22 September 2009, IX R 93/07, BStBl II 2010 S. 1032; EStH 2024
 *   H 34.2 Beispiel 3). With Satz 3, P counts only as far as it exceeds the negative R: the rate on a fifth of the zvE is that
 *   on zvE/5 + max(0, P + R) (BFH of 11 December 2012, IX R 23/11, BStBl II 2013 S. 370; H 34.2 Beispiel 4).
 * - The rounding of the official worked examples (H 32b, H 34.2): the special rate is cut to four decimals of a percent (six of
 *   the fraction), the tax on it to whole euros. No statutory text says this; the examples of the Finanzverwaltung do it.
 * - Solidaritätszuschlag: 5.5 % of the year's income tax above the Freigrenze, at most 11.9 % of the excess (SolZG paras 3 and
 *   4), by the PAP's own MSOLZ of the year; the Freigrenze doubles with joint assessment. Church tax: [IncomeTaxInput.churchTaxRate]
 *   times the income tax, cut to the cent.
 *
 * Not modelled (named, so the page can say so): children (the Kinderfreibeträge that lower the base of the Soli and the church
 * tax, para 51a (2) EStG, and the Günstigerprüfung with the Kindergeld); the Kappung and the Kirchgeld of the church tax; a
 * negative Progressionsvorbehalt (BFH of 15 November 2007, VI R 66/03, BStBl II 2008 S. 375: an integrated Günstigerprüfung);
 * para 34 (3) and para 34a; any other Tarifermäßigung or Steuerermäßigung (paras 35 to 35c). Whether income is extraordinary at
 * all (the Zusammenballung, BMF of 1 November 2013, Rz. 9 to 11) is the caller's statement.
 */
class IncomeTaxEstimate(private val registry: RulesetRegistry = RulesetRegistry.bundled) {

    /** The ruleset and the program of [year]'s assessment: the December ruleset, enacted or (in a preview registry) proposed. */
    private fun program(year: Int): Pair<Ruleset, PapProgram> {
        val ruleset = registry.forDate(year, 12)
        val program = bundledPapProgram(ruleset.papProgram) ?: error("No generated PAP program ${ruleset.papProgram} in this build")
        return ruleset to program
    }

    fun estimate(input: IncomeTaxInput): IncomeTaxResult {
        require(input.extraordinaryIncome.signum() >= 0) { "extraordinaryIncome must not be negative" }
        require(input.progressionIncome.signum() >= 0) {
            "progressionIncome must not be negative: a negative Progressionsvorbehalt with para 34 needs an integrated Günstigerprüfung (BFH VI R 66/03), which is not modelled"
        }
        input.churchTaxRate?.let { require(it.signum() >= 0 && it < ONE) { "churchTaxRate must be a fraction from 0 to below 1" } }
        val (ruleset, _) = program(input.year)
        val tariff = Tariff(input.year, input.joint)
        val r = input.taxableIncome
        val a = input.extraordinaryIncome
        val p = input.progressionIncome
        val zve = r + a

        // The year without the extraordinary income, and with it at the full tariff.
        val withoutRate = tariff.specialRate(r, p)
        val without = tariff.taxAt(r, withoutRate)
        val fullTariff = tariff.taxAt(zve, tariff.specialRate(zve, p))

        var rateRemaining: BigDecimal? = withoutRate
        var rateWithFifth: BigDecimal? = null
        val fifthRule: FifthRule
        val tax: BigDecimal
        when {
            a.signum() == 0 -> {
                fifthRule = FifthRule.NONE
                tax = without
            }
            r.signum() >= 0 -> {
                fifthRule = FifthRule.REMAINING_INCOME
                val withFifth = r + PapMath.divideExact(a, FIVE)
                rateWithFifth = tariff.specialRate(withFifth, p)
                val onRemaining = without
                tax = onRemaining + FIVE * (tariff.taxAt(withFifth, rateWithFifth) - onRemaining)
            }
            else -> {
                fifthRule = FifthRule.NEGATIVE_REMAINDER
                rateRemaining = null
                if (zve.signum() <= 0) {
                    tax = BigDecimal.ZERO
                } else {
                    val fifth = PapMath.divideExact(zve, FIVE)
                    val counted = (p + r).let { if (it.signum() > 0) it else BigDecimal.ZERO }
                    rateWithFifth = tariff.specialRate(fifth, counted)
                    tax = FIVE * tariff.taxAt(fifth, rateWithFifth)
                }
            }
        }
        val assessed = surcharges(tax, input, tariff)
        val withoutAssessed = surcharges(without, input, tariff)
        return IncomeTaxResult(
            year = input.year,
            rulesetId = ruleset.id,
            preview = ruleset.status != RulesetStatus.ENACTED,
            fifthRule = fifthRule,
            taxableIncome = zve,
            assessed = assessed,
            withoutExtraordinary = withoutAssessed,
            extraordinaryShare = assessed - withoutAssessed,
            withoutFifthRule = surcharges(fullTariff, input, tariff),
            specialRateRemaining = if (p.signum() > 0) rateRemaining else null,
            specialRateWithFifth = if (p.signum() > 0) rateWithFifth else null,
        )
    }

    /**
     * The three incomes of [IncomeTaxInput] from a year of wages, for one person (single assessment).
     *
     * - The Arbeitnehmer-Pauschbetrag (para 9a Satz 1 Nr. 1 a EStG, the PAP's ANP) comes off the wages first; what they leave of
     *   it comes off the extraordinary wages (EStH H 34.1, BFH of 29 October 1998, XI R 63/97, BStBl II 1999 S. 588: only as far as
     *   wages taxed at the full tariff do not absorb it); what is still left reduces the Lohnersatzleistungen (para 32b (2) Satz 1
     *   Nr. 1). The Sonderausgaben-Pauschbetrag (para 10c Satz 1, the PAP's SAP) comes off the remaining income.
     * - Vorsorgeaufwendungen: the pension contribution (para 10 (1) Nr. 2, (3)) in full: the employee's share is what para 10 (3)
     *   leaves after the employer's tax-free share as long as both together stay below its Höchstbetrag, which one employment
     *   capped at the Beitragsbemessungsgrenze never reaches. Basic health and care (Nr. 3): the health contribution, cut by 4 % with
     *   Krankengeld (Nr. 3 a Satz 4), and the care contribution, in full. Other (Nr. 3a): those 4 % and the unemployment
     *   contribution, only as far as Nr. 3 and 3a together stay within 1,900 euros (para 10 (4) Satz 2), and Nr. 3 at least in full
     *   (para 10 (4) Satz 4).
     *
     * Not modelled: Werbungskosten above the Pauschbetrag, other income, Sonderausgaben beyond the Vorsorgeaufwendungen and the
     * Pauschbetrag, außergewöhnliche Belastungen, a second employment's or a spouse's figures, contributions for the year paid in
     * another year, and refunds of contributions.
     */
    fun fromWages(input: WageYear): TaxableFromWages {
        for ((name, amount) in listOf(
            "wages" to input.wages, "extraordinaryWages" to input.extraordinaryWages, "wageReplacement" to input.wageReplacement,
            "pensionContributions" to input.pensionContributions, "healthContributions" to input.healthContributions,
            "careContributions" to input.careContributions, "unemploymentContributions" to input.unemploymentContributions,
        )) require(amount.signum() >= 0) { "$name must not be negative" }
        val (_, program) = program(input.year)
        val (anp, sap) = program.pauschbetraege()

        val onWages = minOf(anp, input.wages)
        val onExtraordinary = minOf(anp - onWages, input.extraordinaryWages)
        val onReplacement = minOf(anp - onWages - onExtraordinary, input.wageReplacement)

        val health = input.healthContributions
        val basicHealth = if (input.sickPayEntitlement) Money.truncate(health * BASIC_SHARE, 2) else health
        val basic = basicHealth + input.careContributions
        val other = (health - basicHealth) + input.unemploymentContributions
        val otherDeductible = minOf(other, maxOf(BigDecimal.ZERO, VORSORGE_CAP - basic))
        val vorsorge = input.pensionContributions + basic + otherDeductible

        return TaxableFromWages(
            taxableIncome = input.wages - onWages - sap - vorsorge,
            extraordinaryIncome = input.extraordinaryWages - onExtraordinary,
            progressionIncome = input.wageReplacement - onReplacement,
            pauschbetragOnWages = onWages,
            pauschbetragOnExtraordinary = onExtraordinary,
            pauschbetragOnReplacement = onReplacement,
            sonderausgabenPauschbetrag = sap,
            pensionDeduction = input.pensionContributions,
            basicDeduction = basic,
            otherDeduction = otherDeductible,
            vorsorgeDeduction = vorsorge,
        )
    }

    /** Soli and church tax on a year's income tax [tax], by the year's PAP. */
    private fun surcharges(tax: BigDecimal, input: IncomeTaxInput, tariff: Tariff): AssessedTax = AssessedTax(
        incomeTax = tax,
        solidaritaetszuschlag = tariff.soli(tax),
        kirchensteuer = input.churchTaxRate?.let { Money.truncate(tax * it, 2) } ?: Money.parse("0.00"),
    )

    /** The year's tariff and Soli, each call on a fresh program (the PAP's variables are the program's state). */
    private inner class Tariff(val year: Int, val joint: Boolean) {
        /** The tariff tax on [x], whole euros; 0 for x below 1. */
        fun tax(x: BigDecimal): BigDecimal = program(year).second.incomeTaxTariff(x, joint)

        /** The Soli on [tax] (whole euros), in euros and cents. */
        fun soli(tax: BigDecimal): BigDecimal = program(year).second.solidaritySurchargeCents(tax, joint) * CENT

        /** The special rate of para 32b on [x] with [p] under the Progressionsvorbehalt, cut to six decimals; null without p or for a base below 1. */
        fun specialRate(x: BigDecimal, p: BigDecimal): BigDecimal? {
            if (p.signum() == 0) return null
            val base = Money.floor(x + p)
            if (base < ONE) return null
            return PapMath.divide(tax(base), base, 6, PapRound.DOWN)
        }

        /** The tax on [x]: the tariff, or x (whole euros) times the special [rate], cut to whole euros. 0 for x below 1. */
        fun taxAt(x: BigDecimal, rate: BigDecimal?): BigDecimal {
            if (x < ONE) return BigDecimal.ZERO
            return if (rate == null) tax(x) else Money.floor(Money.floor(x) * rate)
        }
    }

    private companion object {
        val ONE: BigDecimal = BigDecimal.ONE
        val FIVE: BigDecimal = BigDecimal.fromInt(5)
        val CENT: BigDecimal = Money.parse("0.01")
        /** Para 10 (1) Nr. 3 a Satz 4 EStG: with a claim to Krankengeld, 4 % less of the health contribution counts as basic. */
        val BASIC_SHARE: BigDecimal = Money.parse("0.96")
        /** Para 10 (4) Satz 2 EStG: the cap on Nr. 3 and 3a together for one whose health insurance is partly paid by others (an employee). */
        val VORSORGE_CAP: BigDecimal = BigDecimal.fromInt(1900)
    }
}
