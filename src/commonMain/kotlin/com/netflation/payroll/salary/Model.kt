// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.social.SocialContributionsResult

/** Lohnsteuerklasse. [pap] is the STKL value of the BMF PAP. */
enum class TaxClass(val pap: Int) { I(1), II(2), III(3), IV(4), V(5), VI(6) }

/**
 * Faktorverfahren (para 39f EStG). Instead of III/V, married partners who are both in tax class IV can have the
 * Finanzamt add a factor Y / X to their ELStAM: Y is the expected joint income tax by splitting, X the sum of both
 * partners' Lohnsteuer in class IV. The Finanzamt works it out to three decimals without rounding and enters it only
 * when it is below 1; the BMF calculator accepts 0,000 to 0,999. The PAP multiplies the annual Lohnsteuer by it
 * (inputs af and f), and with it the bases of the Soli and the church tax.
 */
object TaxFactor {
    /** The largest factor there can be. */
    val MAX: BigDecimal = Money.parse("0.999")

    /** Why [factor] is not a factor the Finanzamt can enter, or null when it is. */
    fun problem(factor: BigDecimal): String? = when {
        factor.signum() < 0 || factor > MAX -> "the factor must be 0.000 to 0.999 (para 39f EStG: entered only below 1), got ${factor.toPlainString()}"
        PapMath.cmp(Money.truncate(factor, 3), factor) != 0 -> "the factor has at most three decimals, got ${factor.toPlainString()}"
        else -> null
    }

    /** Three decimals, as on the ELStAM and in the PAP input f: "0.912", "0.500". */
    fun format(factor: BigDecimal): String {
        require(problem(factor) == null) { problem(factor)!! }
        val s = factor.toPlainString()
        val dot = s.indexOf('.')
        return if (dot < 0) "$s.000" else s.padEnd(dot + 4, '0')
    }
}

/**
 * The Kinderfreibeträge on the tax card (ELStAM): the PAP input ZKF, "Zahl der Freibeträge für Kinder (eine Dezimalstelle, nur
 * bei Steuerklassen I, II, III und IV)". A single parent in class I or II usually has 0.5 per child, married partners in class
 * III or IV usually 1.0 per child (the tax office enters other numbers, for example 1.0 for a single parent whose child is
 * assigned to them alone). The PAP turns it into the child allowance KFB: per 1.0 the full amount in classes I to III (2026:
 * 9,756 EUR), half of it in class IV, none in V and VI. That allowance only enters the base of the Solidaritätszuschlag and
 * of the church tax, never the Lohnsteuer itself. Not the number of children: that is [SalaryInput.childrenCount], which the
 * care insurance reads.
 */
object ChildTaxAllowances {
    /** The most the form offers: six full Kinderfreibeträge. */
    val MAX: BigDecimal = Money.parse("6.0")
    private val TWO = BigDecimal.fromInt(2)

    /** Why [count] is not a number of Kinderfreibeträge the tax card can show, or null when it is. */
    fun problem(count: BigDecimal): String? {
        val twice = count * TWO
        val inSteps = PapMath.cmp(Money.truncate(twice, 0), twice) == 0
        return if (count.signum() < 0 || count > MAX || !inSteps) "childTaxAllowances must be 0.0 to 6.0 in steps of 0.5, got ${count.toPlainString()}" else null
    }

    /** One decimal, as the PAP and the ELStAM have it: "0.0", "0.5", "3.0". */
    fun format(count: BigDecimal): String {
        require(problem(count) == null) { problem(count)!! }
        val halves = (count * TWO).intValue(exactRequired = true)
        return "${halves / 2}.${if (halves % 2 == 0) 0 else 5}"
    }
}

/**
 * German federal states. Church tax is 8 % in Baden-Württemberg and Bayern and
 * 9 % elsewhere; [sachsen] drives the care-insurance split.
 */
/**
 * Where the employment is located for pension and unemployment insurance: the old Laender (West) or the
 * new Laender and former East Berlin (Ost). Until 2024 the two had different contribution ceilings; from
 * 2025 there is one. It follows the place of employment, so it is not derived from [Bundesland] (Berlin).
 */
enum class Rechtskreis { WEST, OST }

enum class Bundesland(val churchTaxRate: BigDecimal) {
    BW(Money.parse("0.08")),
    BY(Money.parse("0.08")),
    BE(Money.parse("0.09")),
    BB(Money.parse("0.09")),
    HB(Money.parse("0.09")),
    HH(Money.parse("0.09")),
    HE(Money.parse("0.09")),
    MV(Money.parse("0.09")),
    NI(Money.parse("0.09")),
    NW(Money.parse("0.09")),
    RP(Money.parse("0.09")),
    SL(Money.parse("0.09")),
    SN(Money.parse("0.09")),
    ST(Money.parse("0.09")),
    SH(Money.parse("0.09")),
    TH(Money.parse("0.09"));

    val sachsen: Boolean get() = this == SN
}

/** Beschaeftigungsart. Decides whether contributions are due at all. */
enum class Employment { STANDARD, AZUBI, BEAMTE, SONSTIGE }

/** Special employment relationships; at most one applies. */
sealed interface SpecialEmployment {
    data object None : SpecialEmployment

    /** Geringfuegige Beschaeftigung: no tax and no employee contributions up to the ruleset limit. */
    data object MiniJob : SpecialEmployment

    /** Uebergangsbereich (Midijob): reduced employee contribution base above the Minijob limit. */
    data object Uebergangsbereich : SpecialEmployment

    /**
     * Working student with the Werkstudentenprivileg: only the pension insurance. In the lecture period ([duringSemester]) at most
     * the ruleset's weekly hours limit; in the semester break any hours. At or below the Minijob limit the job is a Minijob, in the
     * Uebergangsbereich the pension share follows its formulas ([SalaryCalculator]).
     */
    data class Werkstudent(val hoursPerWeek: Int, val duringSemester: Boolean = true) : SpecialEmployment
}

/** Privately insured: monthly premiums for basic health and care insurance and the employer subsidy. */
data class PrivateHealth(
    val healthPremium: BigDecimal,
    val carePremium: BigDecimal,
    val employerSubsidy: BigDecimal = BigDecimal.ZERO,
    /**
     * Why private insurance is lawful at or below the Jahresarbeitsentgeltgrenze, as the person stated it
     * ([SalaryCalculator.privateHealthCheck]); null: none stated. It changes no figure; it is kept with the input so a saved
     * record answers the check as it was entered.
     */
    val basis: PrivateHealthBasis? = null,
) {
    /** What the employee pays out of pocket per month. */
    val netPremium: BigDecimal get() = healthPremium + carePremium - employerSubsidy
}

/**
 * How a civil servant ([Employment.BEAMTE]) is insured for health. [statutory]: a voluntary member of the statutory health
 * insurance, who pays the whole contribution at the reduced rate (para 243 SGB V) plus the insurer's Zusatzbeitrag and half the
 * care rate (para 55 (1) Satz 3 SGB XI) alone; otherwise privately insured, with the premiums in [SalaryInput.privateHealth].
 * [pauschaleBeihilfe]: the Dienstherr pays the pauschale Beihilfe instead of the individual Beihilfe (Hamburg since August
 * 2018, other Laender since; para 80a SaechsBG): half of the statutory health contribution, which the engine works out; with
 * private insurance the amount is [PrivateHealth.employerSubsidy] (the caller fills it: half the health premium up to half the
 * Basistarif, more with privately insured dependants). It is tax-free (para 3 Nr. 62 Satz 1 EStG) and lowers the premiums of
 * the Vorsorgepauschale.
 */
data class CivilServantHealth(val statutory: Boolean, val pauschaleBeihilfe: Boolean)

enum class DriveType { COMBUSTION, PLUGIN_HYBRID, ELECTRIC }

/** A calendar month, compared by date. Used for the acquisition of a company car and the first provision of a company bicycle. */
data class AcquisitionMonth(val year: Int, val month: Int) : Comparable<AcquisitionMonth> {
    init {
        require(month in 1..12) { "month must be 1..12" }
        require(year in 1990..2100) { "year out of range" }
    }

    /** yyyymm, the form used by the generated benefit rules. */
    val index: Int get() = year * 100 + month

    override fun compareTo(other: AcquisitionMonth): Int = index.compareTo(other.index)

    override fun toString(): String = "$year-${month.toString().padStart(2, '0')}"

    companion object {
        /** Parses "yyyy-mm". */
        fun parse(text: String): AcquisitionMonth {
            val m = Regex("""^(\d{4})-(\d{2})$""").matchEntire(text) ?: throw IllegalArgumentException("expected yyyy-mm, got '$text'")
            return AcquisitionMonth(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
    }
}

/**
 * Company car for private use (1 % method). [employeeContribution] is what the employee pays per month for its use (the
 * Nutzungsentgelt): it lowers the taxable value and comes off the net pay ([BenefitsBreakdown.companyCarContribution]). The fraction of the list
 * price for electric and hybrid cars depends on when the car was acquired ([acquired]: purchase or start of the lease); without
 * it the car counts as acquired in the month of the calculation.
 */
data class CompanyCar(
    val listPrice: BigDecimal,
    val driveType: DriveType,
    val distanceToWorkKm: Int,
    val employeeContribution: BigDecimal? = null,
    val acquired: AcquisitionMonth? = null,
)

/**
 * Company bike; a [salaryExtra] (paid on top of the usual wage) is tax-free. [providedFrom] is the month the employer first
 * handed it to an employee for private use; without it the calculation month counts.
 */
data class CompanyBike(val listPrice: BigDecimal, val salaryExtra: Boolean = false, val providedFrom: AcquisitionMonth? = null)

/** Vermoegenswirksame Leistungen: [total] per month, of which the employer pays [employer]. */
data class Vwl(val total: BigDecimal, val employer: BigDecimal)

/** Payments on top of the monthly pay; all amounts are per month unless stated. */
data class Benefits(
    val companyCar: CompanyCar? = null,
    val companyBike: CompanyBike? = null,
    /** bAV (Entgeltumwandlung): deducted from the gross pay. */
    val pensionContribution: BigDecimal? = null,
    val vwl: Vwl? = null,
    /** Non-cash benefit entered directly instead of car or bike. */
    val nonCashBenefit: BigDecimal? = null,
    /** Deductions from net pay (for example gym membership). */
    val netDeductions: BigDecimal? = null,
    /** Tax allowance per year (Freibetrag from the tax office). */
    val taxAllowanceAnnual: BigDecimal? = null,
)

/**
 * A one-time payment (bonus, Christmas pay) paid in [month] of the calculation year. It is taxed and charged in that month,
 * after the one-time payments of the earlier months (see [SalaryResult.oneOffs]). [distributed] spreads it evenly over
 * twelve months instead: a twelfth joins every month's gross, and its month does not enter the calculation.
 * [zusatzversorgungspflichtig]: with a [SalaryInput.zusatzversorgung], the payment is part of the zusatzversorgungspflichtiges
 * Entgelt (the Jahressonderzahlung is; para 15 (2) ATV and its Anlage 3 list what is not).
 *
 * [entschaedigung]: the payment is an Entschädigung within the meaning of para 24 Nr. 1 EStG paid for the loss of the job
 * (an Entlassungsentschädigung, the usual Abfindung). Then:
 * - Wage tax, Soli and church tax take it as a sonstiger Bezug of its month, in SONSTB and also in SONSTENT ("In SONSTB
 *   enthaltene Entschädigungen nach § 24 Nummer 1 EStG"), so the PAP keeps it out of the Vorsorgepauschale (MRE4SONST:
 *   `ZRE4VP … .subtract(SONSTENT/100)`); in a later month's run it is part of JRE4 and of JRE4ENT, which MOSONST and
 *   MRE4SONST take out of the Vorsorgepauschale in the same way. Since 2025 the employer applies no Fünftelregelung (para 39b
 *   (3) EStG as amended by the Wachstumschancengesetz; the 2025 and 2026 PAP have no VMT or ENTSCH input any more); the
 *   Fünftelregelung is claimed in the tax return, which the engine does not model.
 * - Before 2025 the PAP still offered the Fünftelregelung in payroll (VMT with ENTSCH, beside SONSTENT for an Entschädigung
 *   taxed without it), and which of the two applied depended on facts the input does not hold (whether the income is
 *   bunched in the year, para 34 (1) EStG). The calculator rejects an Entschädigung in those years rather than choose one.
 * - No social contributions (employee or employer), no Zusatzversorgung, and it uses none of the year's ceilings for later
 *   one-time payments: an Entlassungsentschädigung for the loss of the job is not Arbeitsentgelt (BSG, 21 February 1990,
 *   12 RK 20/88; the Spitzenverbände of the social insurance follow it), and ATV Anlage 3 Satz 1 Nr. 13 takes "Abfindungen, die
 *   aus Anlass der Beendigung … des Arbeitsverhältnisses gezahlt werden" out of the zusatzversorgungspflichtige Entgelt, so
 *   [zusatzversorgungspflichtig] is ignored. Nor does it count as regular pay for the Minijob limit, the Uebergangsbereich or the
 *   Jahresarbeitsentgeltgrenze. A voluntarily insured member of a statutory health insurance pays health and care contributions
 *   on it by the insurer's Beitragsverfahrensgrundsätze (para 240 SGB V); the engine does not model that.
 * - It cannot be [distributed], and a Minijob's Entschädigung is not calculated. Payments of one month may mix: SONSTB holds
 *   them all, SONSTENT only the Entschädigung, and the contributions are charged on the other payments alone.
 *
 * [name]: what the user called the payment („13. Gehalt“, a name of their own), for the app's words only. The calculation
 * never reads it, and the calculation contract (salary-input) does not carry it: a saved record keeps it beside the input
 * (saved-record version 3, `oneOffNames`). Null: no name (every payment saved before names were kept).
 */
data class OneOffPayment(
    val amount: BigDecimal,
    val month: Int,
    val distributed: Boolean = false,
    val zusatzversorgungspflichtig: Boolean = true,
    val entschaedigung: Boolean = false,
    val name: OneOffName? = null,
) {
    init {
        require(month in 1..12) { "one-time payment month must be 1..12, got $month" }
        require(!(entschaedigung && distributed)) { "an Entschädigung (Abfindung) is paid and taxed in its month; it cannot be distributed over the year" }
    }
}

/**
 * Input for an employee. Monthly pay in EUR; a yearly entry is converted by the caller.
 * Every field beyond the core ones has a default that means "does not apply".
 */
data class SalaryInput(
    /** With [month], selects the ruleset. Unsupported dates are rejected. */
    val year: Int,
    val month: Int,
    /**
     * Monthly gross in EUR, whole cents, greater than 0, or 0 for a month whose only pay is an Entschädigung: the former employer
     * pays an Abfindung after the job has ended, with no wage of its own in the year (the payout-only month).
     *
     * With 0, every one-time payment must be an Entschädigung ([OneOffPayment.entschaedigung], so from 2025), in an ordinary
     * employment ([Employment.STANDARD], no [special]) without benefits, private health insurance or Zusatzversorgung; anything
     * else is refused. The month's own pay, taxes and contributions are all 0; each payment is taxed in its month as a sonstiger
     * Bezug (SONSTB = SONSTENT) with a projected annual pay (JRE4) of the earlier payments of the year alone, so 0 for the first.
     * Any [taxClass] is allowed, VI included: after the employment has ended, a sonstiger Bezug is taxed with the ELStAM at the
     * end of the month in which it is paid (R 39b.6 (3) Satz 1 LStR; BMF of 13 December 2024, IV C 5 - S 2363/19/10007 :004,
     * Rz. 61). The former employer re-registers the person as their main (classes I to V) or a secondary (class VI) employment;
     * whoever has started a new job keeps class I to V there, so the former employer withholds in VI, and without a registration
     * the class is VI as well. The projected annual pay is the employer's own: R 39b.6 (3) LStR has it taken from what the
     * employer pays in the year, and the former employer pays no wage in it.
     */
    val monthlyGross: BigDecimal,
    val taxClass: TaxClass,
    val bundesland: Bundesland,
    val churchMember: Boolean = false,
    /**
     * The number of children, of any age, for the care insurance only: with none, the surcharge for the childless. The discount for
     * the 2nd to 5th child counts only those under 25 ([childrenUnder25]). The tax child allowances are [childTaxAllowances], not this.
     */
    val childrenCount: Int = 0,
    /** Age 23 or older; with no children this adds the care surcharge for the childless. */
    val over23: Boolean = true,
    /** Total Zusatzbeitrag of the insurer as a fraction (0.029 = 2.9 %), at most two decimals of a percent. */
    val zusatzbeitragTotal: BigDecimal? = null,
    val employment: Employment = Employment.STANDARD,
    val special: SpecialEmployment = SpecialEmployment.None,
    /** Null means statutorily insured. */
    val privateHealth: PrivateHealth? = null,
    val benefits: Benefits = Benefits(),
    /** The one-time payments of the calculation year, in any order. */
    val oneOffs: List<OneOffPayment> = emptyList(),
    /** Ceiling region for pension and unemployment insurance; only matters for 2024 and earlier. */
    val rechtskreis: Rechtskreis = Rechtskreis.WEST,
    /** A Minijob is pension-insured unless the employee asked to be exempted (para 6 (1b) SGB VI); then the employee pays nothing. */
    val minijobPensionExempt: Boolean = false,
    /**
     * The factor of tax class IV with factor ([TaxFactor], para 39f EStG) as the ELStAM shows it. Null means none.
     * Only with [TaxClass.IV] and without a tax allowance; see [taxFactorProblem].
     */
    val taxFactor: BigDecimal? = null,
    /** The supplementary public-sector pension (VBL or a municipal Kasse); null means none. See [Zusatzversorgung]. */
    val zusatzversorgung: Zusatzversorgung? = null,
    /**
     * The Kinderfreibeträge of the tax card ([ChildTaxAllowances]): 0.0 to 6.0 in steps of 0.5, the PAP input ZKF. They only
     * change the Solidaritätszuschlag and the church tax, and count in classes I to IV (in V and VI the PAP gives them no
     * allowance). Null means the tax card is not known and ZKF is the whole [childrenCount] as before, one allowance per child.
     */
    val childTaxAllowances: BigDecimal? = null,
    /**
     * How a civil servant is insured for health ([CivilServantHealth]); only with [Employment.BEAMTE]. Null keeps the reading
     * before it existed: the [privateHealth] premium comes off the net in full, a statutory insurance is not calculated.
     */
    val civilServantHealth: CivilServantHealth? = null,
    /**
     * Of the [childrenCount] children, those under 25: the care discount for the 2nd to 5th child counts them alone (para 55 (3)
     * Satz 4 SGB XI: "bei der Ermittlung des Abschlags nicht berücksichtigungsfähig sind Kinder, die das 25. Lebensjahr vollendet
     * haben"), and the PAP's PVA with it. Every child, of any age, still frees from the surcharge for the childless (Satz 3). Null
     * means all of them are under 25, the reading before this input existed: a record saved without it keeps its figures.
     * 0 to [childrenCount]; see [careChildrenUnder25].
     */
    val childrenUnder25: Int? = null,
) {
    /** The children the care discount counts: [childrenUnder25], or all [childrenCount] when it is not given. */
    val careChildrenUnder25: Int get() = childrenUnder25 ?: childrenCount

    /** Why [childTaxAllowances] is not a number the tax card can show, or null when it is or there is none. The calculator rejects it. */
    fun childTaxAllowancesProblem(): String? = childTaxAllowances?.let(ChildTaxAllowances::problem)

    /**
     * Why [taxFactor] cannot apply to this input, or null when it can or there is none. The calculator rejects such an
     * input; a form can ask first.
     */
    fun taxFactorProblem(): String? {
        val factor = taxFactor ?: return null
        if (taxClass != TaxClass.IV) return "a factor only applies with tax class IV, got $taxClass"
        TaxFactor.problem(factor)?.let { return it }
        // Para 39f (1) sentence 6 EStG: the Finanzamt takes allowances into the factor and enters none beside it.
        if ((benefits.taxAllowanceAnnual?.signum() ?: 0) > 0) return "a tax allowance cannot stand beside a factor: the Finanzamt includes it in the factor (para 39f (1) EStG)"
        return null
    }
}

data class TaxBreakdown(
    val lohnsteuer: BigDecimal,
    val solidaritaetszuschlag: BigDecimal,
    val kirchensteuer: BigDecimal,
    /** Church-tax assessment base from the PAP (BK), after child allowances. */
    val kirchensteuerBasis: BigDecimal,
) {
    val total: BigDecimal get() = lohnsteuer + solidaritaetszuschlag + kirchensteuer

    /** Line by line sum, for instance of the one-time payments of several months. */
    operator fun plus(other: TaxBreakdown) = TaxBreakdown(
        lohnsteuer + other.lohnsteuer,
        solidaritaetszuschlag + other.solidaritaetszuschlag,
        kirchensteuer + other.kirchensteuer,
        kirchensteuerBasis + other.kirchensteuerBasis,
    )
}

/** The amounts behind benefits; absent entries did not apply. All monthly. */
data class BenefitsBreakdown(
    /** Taxable value of the private use of a company car. */
    val companyCar: BigDecimal? = null,
    val companyBike: BigDecimal? = null,
    val nonCashBenefit: BigDecimal? = null,
    /** bAV deducted from the gross pay. */
    val pensionContribution: BigDecimal? = null,
    val vwlEmployerShare: BigDecimal? = null,
    val vwlEmployeeShare: BigDecimal? = null,
    val netDeductions: BigDecimal? = null,
    /** Monthly share of a one-time payment that was spread over twelve months and is part of the gross. */
    val distributedOneOff: BigDecimal? = null,
    /** What the employee pays per month for private health insurance after the subsidy. */
    val privateHealthNet: BigDecimal? = null,
    /**
     * What the employee pays per month for the company car ([CompanyCar.employeeContribution], the Nutzungsentgelt), the
     * whole amount, also where it exceeds the car's value: withheld from the net pay. It has already lowered [companyCar].
     * Null without one, and in results written before the engine took it off the net (their net still contains it).
     */
    val companyCarContribution: BigDecimal? = null,
) {
    /** Taxable value of all non-cash benefits. */
    val nonCashTotal: BigDecimal
        get() = (companyCar ?: BigDecimal.ZERO) + (companyBike ?: BigDecimal.ZERO) + (nonCashBenefit ?: BigDecimal.ZERO)

    /**
     * Everything the employer withholds from the net pay: the [netDeductions] entered and the [companyCarContribution]. On a
     * payslip both are Nettoabzüge.
     */
    val netWithheld: BigDecimal
        get() = (netDeductions ?: BigDecimal.ZERO) + (companyCarContribution ?: BigDecimal.ZERO)
}

/**
 * The one-time payments paid in [month] of the calculation year, all of them together as payroll charges them: tax and
 * contributions on the payments alone.
 */
data class OneOffResult(
    val month: Int,
    val gross: BigDecimal,
    val taxes: TaxBreakdown,
    val social: SocialContributionsResult,
    /** The Zusatzversorgung on the payments, when the input has one and they are zusatzversorgungspflichtig. */
    val zusatzversorgung: ZusatzversorgungResult? = null,
    /**
     * The employer's shares of the contributions on the payments (the month's rules on the same bases); null in results written
     * before engine 0.4.0 knew them. Hand-derived from the statutory rates: no outside calculator shows them (31 October 2026).
     */
    val employer: EmployerContributions? = null,
    /**
     * The contributions are those of December of the previous year: the Maerzklausel (para 23a (4) SGB IV) charged the payments
     * of this month of January to March there, with that year's ceilings and rates. Tax is still this month's.
     */
    val previousYear: Boolean = false,
) {
    init {
        require(month in 1..12) { "month must be 1..12, got $month" }
        require(!previousYear || month <= 3) { "only payments of January to March go to the previous year, got month $month" }
    }

    val net: BigDecimal get() = gross - taxes.total - social.total - (zusatzversorgung?.employee ?: BigDecimal.ZERO)
}

/** What the employer pays on top of the gross pay (employer shares of the contributions), monthly. */
data class EmployerContributions(
    val health: BigDecimal,
    val pension: BigDecimal,
    val unemployment: BigDecimal,
    val care: BigDecimal,
) {
    val total: BigDecimal get() = health + pension + unemployment + care
}

data class SalaryResult(
    val engineVersion: String,
    val rulesetId: String,
    val grossMonthly: BigDecimal,
    val netMonthly: BigDecimal,
    val taxes: TaxBreakdown,
    val social: SocialContributionsResult,
    val benefits: BenefitsBreakdown = BenefitsBreakdown(),
    /**
     * The non-distributed one-time payments of the year: one entry for each month in which one is paid, in month order.
     * Each month is calculated on its own, after the earlier months (para 39b (3) EStG, para 23a SGB IV).
     */
    val oneOffs: List<OneOffResult> = emptyList(),
    /** Null for a Minijob, where the employer pays flat rates that are not modelled. */
    val employer: EmployerContributions? = null,
    /** The month's Zusatzversorgung; null without one. Its employee share is part of the deductions. */
    val zusatzversorgung: ZusatzversorgungResult? = null,
) {
    /** Gross plus the employer's VwL share, contributions and Zusatzversorgung: what the job costs the employer. */
    val employerCost: BigDecimal?
        get() = employer?.let { grossMonthly + (benefits.vwlEmployerShare ?: BigDecimal.ZERO) + it.total + (zusatzversorgung?.employerTotal ?: BigDecimal.ZERO) }

    /**
     * What the job costs the employer over the year, at least (without the Umlagen U1, U2 and U3, as [employerCost]): twelve times
     * the month's [employerCost], and each one-time payment with the employer's shares and Zusatzversorgung on it. Null without an employer side, or when a payment's shares are not known.
     */
    val employerCostYear: BigDecimal?
        get() {
            val month = employerCost ?: return null
            if (oneOffs.any { it.employer == null }) return null
            return oneOffs.fold(month * BigDecimal.fromInt(12)) { sum, o -> sum + o.gross + o.employer!!.total + (o.zusatzversorgung?.employerTotal ?: BigDecimal.ZERO) }
        }

    /** Everything between gross and net: taxes, contributions, the Zusatzversorgung, bAV, VwL share, net deductions and the company car's contribution. */
    val totalDeductions: BigDecimal get() = grossMonthly - netMonthly

    /** The gross of all non-distributed one-time payments of the year. */
    val oneOffGross: BigDecimal get() = oneOffs.fold(BigDecimal.ZERO) { sum, o -> sum + o.gross }

    /** What all non-distributed one-time payments of the year leave after their own tax and contributions. */
    val oneOffNet: BigDecimal get() = oneOffs.fold(BigDecimal.ZERO) { sum, o -> sum + o.net }
}
