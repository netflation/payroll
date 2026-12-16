// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.ruleset

import com.ionspin.kotlin.bignum.decimal.BigDecimal

/** Legal status of a ruleset. Only [ENACTED] is ever selected by date. */
enum class RulesetStatus { ENACTED, PROPOSED, DRAFT }

/**
 * What is still provisional in a [RulesetStatus.PROPOSED] ruleset, with the date of the stage it is at: [PAP_DRAFT] the
 * BMF published the PAP as a draft; [CEILINGS_CABINET] the cabinet adopted the Sozialversicherungs-Rechengrößen-Verordnung
 * and the Bundesrat has not consented yet; [CEILINGS_CONSENTED] the Bundesrat consented to it and it is not yet promulgated
 * in the Bundesgesetzblatt; [CARE_BILL] the care insurance values (the surcharge for the childless, the care ceiling) come
 * from a bill the cabinet adopted and the Bundestag has not passed, as the BMF's draft PAP assumes them.
 */
enum class PendingKind { PAP_DRAFT, CEILINGS_CABINET, CEILINGS_CONSENTED, CARE_BILL }

/** One provisional part of a proposed ruleset; [date] is the ISO date (yyyy-mm-dd) of its stage. */
data class PendingItem(val kind: PendingKind, val date: String)

/** [SELF_REVIEWED]: checked against the sources by the author of the change; [REVIEWED] is reserved for a person other than the author. */
enum class ReviewStatus { UNREVIEWED, SELF_REVIEWED, REVIEWED }

/** Employee-side social insurance parameters for one effective interval. */
data class SocialRates(
    val healthRate: BigDecimal,
    /** Employee half of the average Zusatzbeitrag; used when no insurer rate is given. */
    val healthAdditionalRate: BigDecimal,
    val healthBbgAnnual: BigDecimal,
    /**
     * Allgemeine Jahresarbeitsentgeltgrenze (para 6 (6) SGB V, set by the Sozialversicherungsrechengroessen-Verordnung): with a
     * regular yearly pay above it the employee is not compulsorily insured in health, which decides the Maerzklausel's test
     * (para 23a (5) SGB IV). Not part of the PAP.
     */
    val healthJaegAnnual: BigDecimal,
    /**
     * Besondere Jahresarbeitsentgeltgrenze (para 6 (7) SGB V, set by the Sozialversicherungsrechengroessen-Verordnung): the lower limit
     * for employees who on 31 December 2002 were free of compulsory health insurance because of the limit then in force and
     * privately insured in a substitutive insurance, in that job and every later one. Until 2026 the same figure as
     * [healthBbgAnnual]; from 2027 the ceiling is 3,600 EUR above it (para 223 (4) SGB V). Read by [com.netflation.payroll.social.HealthInsuranceLimit].
     * Not part of the PAP.
     */
    val healthJaegSpecialAnnual: BigDecimal,
    val pensionRate: BigDecimal,
    val pensionBbgAnnual: BigDecimal,
    /** Ceiling for pension and unemployment insurance in the new Laender (Rechtskreis Ost) until 2024; null when one ceiling applies (from 2025). */
    val pensionBbgAnnualEast: BigDecimal? = null,
    val unemploymentRate: BigDecimal,
    val careRate: BigDecimal,
    val careChildlessRate: BigDecimal,
    val careSachsenSurcharge: BigDecimal,
    /** Employee care rate reduction per child from the 2nd to the 5th (SGB XI para 55(3)). */
    val careChildDiscountRate: BigDecimal,
    /** Most discounted children: the 2nd to the 5th child, so 4. */
    val careChildDiscountMaxChildren: Int,
    /**
     * Vorlaeufiges Durchschnittsentgelt of the pension insurance for the year (para 69 Abs. 2 Satz 1 Nr. 2 SGB VI, set
     * by the Sozialversicherungsrechengroessen-Verordnung): a year's pensionable pay divided by it gives the
     * Entgeltpunkte earned. Not part of the PAP.
     */
    val pensionAverageEarningsAnnual: BigDecimal,
    /**
     * The final Durchschnittsentgelt of the year (para 69 Abs. 2 Satz 1 Nr. 1 SGB VI, Anlage 1 SGB VI), set by the
     * Sozialversicherungsrechengroessen-Verordnung two years later; null while only [pensionAverageEarningsAnnual], the
     * provisional one, is known. The points of a closed year are its pay over this value. Not part of the PAP.
     */
    val pensionAverageEarningsFinalAnnual: BigDecimal? = null,
    /**
     * Umrechnungswert of Anlage 10 SGB VI for pay in the Beitrittsgebiet (Rechtskreis Ost): the pay is multiplied by it before
     * it is divided by the Durchschnittsentgelt (para 256a SGB VI). Set for the years with an Ost ceiling (until 2024); null
     * from 2025, when pay counts alike in the whole country. Not part of the PAP.
     */
    val pensionEastConversion: BigDecimal? = null,
    /**
     * Half of the ermaessigter Beitragssatz of the health insurance (para 243 SGB V: 14.0 %), for members without a claim to sick
     * pay: a civil servant who is a voluntary member pays it twice over, alone (para 250 (2) SGB V). Half, as [healthRate]. Not
     * part of the PAP.
     */
    val healthReducedRate: BigDecimal,
    /**
     * The monthly Bezugsgroesse (para 18 SGB IV, set by the Sozialversicherungsrechengroessen-Verordnung). A voluntary member of
     * the health insurance pays on at least a third of it a month (para 240 (4) Satz 1 SGB V: a ninetieth a day). Not part of
     * the PAP.
     */
    val bezugsgroesseMonthly: BigDecimal,
) {
    /** Monthly ceilings are exact: annual values are whole euros divisible to the cent. */
    // Worked out once: a calculation reads them dozens of times, and the division was a third of its time in the browser build.
    val healthBbgMonthly: BigDecimal by lazy { monthly(healthBbgAnnual) }
    val pensionBbgMonthly: BigDecimal by lazy { monthly(pensionBbgAnnual) }
    private val pensionBbgMonthlyEast: BigDecimal? by lazy { pensionBbgAnnualEast?.let(::monthly) }

    /** Pension and unemployment ceiling per month for the Rechtskreis: the Ost ceiling when the ruleset has one. */
    fun pensionBbgMonthly(east: Boolean): BigDecimal = (if (east) pensionBbgMonthlyEast else null) ?: pensionBbgMonthly

    private fun monthly(annual: BigDecimal): BigDecimal =
        com.netflation.payroll.PapMath.divideExact(annual, BigDecimal.fromInt(12))
}

/**
 * How the contributions in the Uebergangsbereich are split between employee and employer.
 * [REDUCED_BASE] (Gleitzone, until 2022-09): the total is charged on one reduced base, the employer pays
 * its half rate on the full pay and the employee pays the rest. [TWO_BASES] (since 2022-10): the total is
 * charged on the reduced base, the employee's rate on a lower second base, the employer pays the rest.
 */
enum class UebergangsbereichMethod { REDUCED_BASE, TWO_BASES }

/** Thresholds and shares for special employment and benefits. */
data class EmploymentRates(
    /** Geringfuegigkeitsgrenze: up to this monthly gross a Minijob is free of tax and employee contributions. */
    val minijobThresholdMonthly: BigDecimal,
    /** Minimum contribution base of a Minijob in the pension insurance (para 163 (8) SGB VI): 175 EUR a month. */
    val minijobPensionMinBaseMonthly: BigDecimal,
    /** Flat pension contribution of the employer for a Minijob (para 172 (3) SGB VI): 15 % of the pay. */
    val minijobEmployerPensionRate: BigDecimal,
    /** Upper limit of the Uebergangsbereich (Midijob). */
    val uebergangsbereichUpperMonthly: BigDecimal,
    /** Factor F (30 % until 2022-09, 28 % since, divided by the total contribution rate) for the reduced contribution base. */
    val uebergangsbereichFactor: BigDecimal,
    val uebergangsbereichMethod: UebergangsbereichMethod,
    /** Up to this monthly gross an apprentice pays no social contributions. */
    val azubiSvExemptionMonthly: BigDecimal,
    /** Tax-free part of a bAV contribution as a share of the pension ceiling (para 3 Nr. 63 EStG). */
    val bavTaxFreeShareOfPensionBbg: BigDecimal,
    /** Contribution-free part of a bAV contribution as a share of the pension ceiling (para 1 SvEV). */
    val bavSvFreeShareOfPensionBbg: BigDecimal,
    /** Weekly hours up to which a working student keeps the student privilege during the semester. */
    val werkstudentWeeklyHoursLimit: Int,
)

/**
 * One immutable, complete ruleset for an effective interval (year plus start month).
 * Its [id] is stored in every saved result so history is never silently recalculated.
 */
data class Ruleset(
    val id: String,
    val year: Int,
    val validFromMonth: Int,
    val status: RulesetStatus,
    val reviewStatus: ReviewStatus,
    val reviewer: String?,
    /** The generated BMF PAP program this ruleset runs, by source file name (Lohnsteuer2025, Lohnsteuer2024Dezember, ...). */
    val papProgram: String,
    /** Calendar year of that program; decides which input dialect the program speaks. */
    val papProgramYear: Int,
    val papSha256: String,
    val social: SocialRates,
    val employment: EmploymentRates,
    val sourceUrls: List<String>,
    /** What is still provisional; empty for an enacted ruleset, never empty for a proposed one. */
    val pending: List<PendingItem> = emptyList(),
)
