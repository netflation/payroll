// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.social

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.ruleset.SocialRates

/** One contribution line. [cappedSalary] is set only when the ceiling (BBG) applied. */
data class ContributionItem(
    val amount: BigDecimal,
    val nominalRate: BigDecimal,
    val ceilingReached: Boolean,
    val cappedSalary: BigDecimal? = null,
) {
    companion object {
        val ZERO = ContributionItem(BigDecimal.ZERO, BigDecimal.ZERO, ceilingReached = false)
    }
}

data class SocialContributionsResult(
    val health: ContributionItem,
    val pension: ContributionItem,
    val unemployment: ContributionItem,
    val care: ContributionItem,
) {
    val total: BigDecimal get() = health.amount + pension.amount + unemployment.amount + care.amount

    /** Branch by branch difference of the amounts (the rates, ceiling flags and capped salary are those of this result). */
    operator fun minus(other: SocialContributionsResult) = SocialContributionsResult(
        health.copy(amount = health.amount - other.health.amount),
        pension.copy(amount = pension.amount - other.pension.amount),
        unemployment.copy(amount = unemployment.amount - other.unemployment.amount),
        care.copy(amount = care.amount - other.care.amount),
    )

    /** Branch by branch sum of the amounts (the rates, ceiling flags and capped salary are those of this result). */
    operator fun plus(other: SocialContributionsResult) = SocialContributionsResult(
        health.copy(amount = health.amount + other.health.amount),
        pension.copy(amount = pension.amount + other.pension.amount),
        unemployment.copy(amount = unemployment.amount + other.unemployment.amount),
        care.copy(amount = care.amount + other.care.amount),
    )
}

/**
 * The part of one-time payments that bears contributions: [health] under the health and care ceiling, [pension] under the
 * pension and unemployment ceiling. Summed over the months of a year, it is what the one-time payments have used of the
 * year-to-date ceilings.
 */
data class OneOffBases(val health: BigDecimal, val pension: BigDecimal) {
    operator fun plus(other: OneOffBases) = OneOffBases(health + other.health, pension + other.pension)

    companion object {
        val ZERO = OneOffBases(BigDecimal.ZERO, BigDecimal.ZERO)
    }
}

/** Employee and employer shares of one month in the Uebergangsbereich. */
data class TransitionContributions(
    val employee: SocialContributionsResult,
    val employer: SocialContributionsResult,
)

/** Who the contributions are for. Employment-type rules (Minijob, Werkstudent, ...) sit above this. */
data class ContributionInput(
    /** Monthly social-insurance base in EUR. */
    val gross: BigDecimal,
    val childless23Plus: Boolean,
    val sachsen: Boolean,
    /** Total Zusatzbeitrag of the chosen insurer as a fraction (0.029 = 2.9 %); null uses the ruleset average. */
    val zusatzbeitragTotal: BigDecimal? = null,
    /** Monthly private premium; when set, GKV and care are not calculated. */
    val privateHealthPremium: BigDecimal? = null,
    /** Children of any age: with any, no surcharge for the childless. */
    val childrenCount: Int = 0,
    /** Of them, those under 25, for the care discount on the 2nd to 5th child (SGB XI para 55 (3) Satz 4); null: all of them. */
    val childrenUnder25: Int? = null,
    /** Rechtskreis Ost: pension and unemployment contributions use the Ost ceiling when the ruleset has one (until 2024). */
    val east: Boolean = false,
)

/**
 * Employee social contributions for one month. Each line is capped at its ceiling and rounded
 * half-up to cents; the care surcharge for childless members is rounded
 * separately and then added (the 2-Schritt-Methode, see [care]).
 *
 * Legacy `effectiveRate` is not carried: it is derived (amount / gross) and
 * belongs to presentation.
 */
object SocialContributions {
    fun calculate(input: ContributionInput, rates: SocialRates): SocialContributionsResult {
        require(input.gross.signum() > 0) { "gross must be positive" }
        require(input.childrenCount >= 0) { "childrenCount must not be negative" }
        require(!(input.childless23Plus && input.childrenCount > 0)) { "childless surcharge cannot apply with children" }
        input.privateHealthPremium?.let { require(it.signum() >= 0) { "private premium must not be negative" } }

        val pkv = input.privateHealthPremium != null
        val health = if (pkv) {
            ContributionItem(input.privateHealthPremium, BigDecimal.ZERO, ceilingReached = false)
        } else {
            val additional = input.zusatzbeitragTotal
                ?.let { employeeHalf(it) }
                ?: rates.healthAdditionalRate
            contribution(input.gross, rates.healthRate, rates.healthBbgMonthly, additional)
        }
        val pension = contribution(input.gross, rates.pensionRate, rates.pensionBbgMonthly(input.east))
        val unemployment = contribution(input.gross, rates.unemploymentRate, rates.pensionBbgMonthly(input.east))
        val care = if (pkv) ContributionItem.ZERO else care(input, rates)
        return SocialContributionsResult(health, pension, unemployment, care)
    }

    /**
     * Contributions in the Uebergangsbereich (para 20 (2a) SGB IV, para 2 (2) BVV). The total of
     * each branch is twice the rounded half-rate share of [totalBase]; the employee pays the
     * rate on the lower [employeeBase]; the employer pays the difference. Two exceptions
     * follow the Spitzenverband method: the surcharge for the childless is charged on
     * [totalBase] and falls on the employee alone, and the care discount for the 2nd to 5th
     * child lowers only the employee share (the employer keeps the undiscounted share).
     *
     * Both bases lie below every ceiling (the zone ends at 2,000), so no ceiling applies.
     * [ContributionInput.gross] is not used. With private insurance the employee pays the
     * premium, the employer the subsidy, and there is no care contribution.
     */
    fun calculateTransition(
        input: ContributionInput,
        totalBase: BigDecimal,
        employeeBase: BigDecimal,
        rates: SocialRates,
        privateSubsidy: BigDecimal? = null,
    ): TransitionContributions {
        require(totalBase.signum() >= 0 && employeeBase.signum() >= 0) { "bases must not be negative" }
        require(!(input.childless23Plus && input.childrenCount > 0)) { "childless surcharge cannot apply with children" }
        input.privateHealthPremium?.let { require(it.signum() >= 0) { "private premium must not be negative" } }

        fun share(rate: BigDecimal, extraRate: BigDecimal = BigDecimal.ZERO): Pair<ContributionItem, BigDecimal> {
            fun part(base: BigDecimal, r: BigDecimal) = if (r.signum() > 0) Money.roundHalfUp(base * r, 2) else BigDecimal.ZERO
            val total = (part(totalBase, rate) + part(totalBase, extraRate)) * BigDecimal.fromInt(2)
            val employee = part(employeeBase, rate) + part(employeeBase, extraRate)
            return ContributionItem(employee, rate + extraRate, ceilingReached = false) to (total - employee)
        }
        fun employerItem(amount: BigDecimal, rate: BigDecimal) = ContributionItem(amount, rate, ceilingReached = false)

        val pkv = input.privateHealthPremium != null
        val healthEmployee: ContributionItem
        val healthEmployer: ContributionItem
        if (pkv) {
            healthEmployee = ContributionItem(input.privateHealthPremium, BigDecimal.ZERO, ceilingReached = false)
            healthEmployer = ContributionItem(privateSubsidy ?: BigDecimal.ZERO, BigDecimal.ZERO, ceilingReached = false)
        } else {
            val additional = input.zusatzbeitragTotal?.let { employeeHalf(it) } ?: rates.healthAdditionalRate
            val (employee, employerAmount) = share(rates.healthRate, additional)
            healthEmployee = employee
            healthEmployer = employerItem(employerAmount, rates.healthRate + additional)
        }
        val (pensionEmployee, pensionEmployerAmount) = share(rates.pensionRate)
        val (unemploymentEmployee, unemploymentEmployerAmount) = share(rates.unemploymentRate)

        val careEmployee: ContributionItem
        val careEmployer: ContributionItem
        if (pkv) {
            careEmployee = ContributionItem.ZERO
            careEmployer = ContributionItem.ZERO
        } else {
            val regional = if (input.sachsen) rates.careRate + rates.careSachsenSurcharge else rates.careRate
            val total = Money.roundHalfUp(totalBase * rates.careRate, 2) * BigDecimal.fromInt(2)
            val employeeUndiscounted = Money.roundHalfUp(employeeBase * regional, 2)
            // The child discount is its own amount: the Beitragsabschlag applied to the employee base and rounded on its own, then subtracted
            // from the undiscounted share (para 2 (2) BVV as amended by the PUEG, Article 5, BGBl. 2023 I Nr. 155), not a lower rate rounded once.
            val discountRate = rates.careChildDiscountRate * BigDecimal.fromInt(careDiscountedChildren(input.discountChildren, rates))
            val discount = if (discountRate.signum() > 0) Money.roundHalfUp(employeeBase * discountRate, 2) else BigDecimal.ZERO
            var employeeAmount = employeeUndiscounted - discount
            var employeeRate = regional - discountRate
            if (input.childless23Plus) {
                employeeAmount += Money.roundHalfUp(totalBase * rates.careChildlessRate, 2)
                employeeRate += rates.careChildlessRate
            }
            careEmployee = ContributionItem(employeeAmount, employeeRate, ceilingReached = false)
            careEmployer = employerItem(total - employeeUndiscounted, rates.careRate)
        }
        return TransitionContributions(
            employee = SocialContributionsResult(healthEmployee, pensionEmployee, unemploymentEmployee, careEmployee),
            employer = SocialContributionsResult(
                healthEmployer,
                employerItem(pensionEmployerAmount, rates.pensionRate),
                employerItem(unemploymentEmployerAmount, rates.unemploymentRate),
                careEmployer,
            ),
        )
    }

    /**
     * Contributions in the Gleitzone as it was until 2022-09 (para 20 (2) SGB IV old, para 2 (2) BVV old; joint
     * circular of 21.3.2019, section 5.3.3.1). The total of each branch is twice the rounded half-rate share of the
     * [reducedBase]; the employer pays the half rate on the full [pay], rounded for each branch on its own (the
     * general health rate and the Zusatzbeitrag separately); the employee pays the difference. The surcharge for
     * the childless is charged on the [reducedBase] and falls on the employee alone. In Saxony the employer's care
     * rate is one percentage point lower in total (half of it: the Saxon employee surcharge), which is the
     * employer rate used here. There is no child discount in this era.
     */
    fun calculateReducedBase(
        input: ContributionInput,
        pay: BigDecimal,
        reducedBase: BigDecimal,
        rates: SocialRates,
        privateSubsidy: BigDecimal? = null,
    ): TransitionContributions {
        require(pay.signum() > 0 && reducedBase.signum() >= 0) { "pay must be positive and the base not negative" }
        require(!(input.childless23Plus && input.childrenCount > 0)) { "childless surcharge cannot apply with children" }
        input.privateHealthPremium?.let { require(it.signum() >= 0) { "private premium must not be negative" } }

        fun part(base: BigDecimal, r: BigDecimal) = if (r.signum() > 0) Money.roundHalfUp(base * r, 2) else BigDecimal.ZERO
        val two = BigDecimal.fromInt(2)
        fun total(rate: BigDecimal) = part(reducedBase, rate) * two
        fun employer(rate: BigDecimal) = part(pay, rate)
        fun item(amount: BigDecimal, rate: BigDecimal) = ContributionItem(amount, rate, ceilingReached = false)

        val pkv = input.privateHealthPremium != null
        val healthEmployee: ContributionItem
        val healthEmployer: ContributionItem
        if (pkv) {
            healthEmployee = item(input.privateHealthPremium, BigDecimal.ZERO)
            healthEmployer = item(privateSubsidy ?: BigDecimal.ZERO, BigDecimal.ZERO)
        } else {
            val additional = input.zusatzbeitragTotal?.let { employeeHalf(it) } ?: rates.healthAdditionalRate
            healthEmployee = item(total(rates.healthRate) - employer(rates.healthRate) + total(additional) - employer(additional), rates.healthRate + additional)
            healthEmployer = item(employer(rates.healthRate) + employer(additional), rates.healthRate + additional)
        }
        val pensionEmployer = employer(rates.pensionRate)
        val unemploymentEmployer = employer(rates.unemploymentRate)

        val careEmployee: ContributionItem
        val careEmployer: ContributionItem
        if (pkv) {
            careEmployee = ContributionItem.ZERO
            careEmployer = ContributionItem.ZERO
        } else {
            val employerRate = if (input.sachsen) rates.careRate - rates.careSachsenSurcharge else rates.careRate
            var amount = total(rates.careRate) - employer(employerRate)
            var rate = rates.careRate + if (input.sachsen) rates.careSachsenSurcharge else BigDecimal.ZERO
            if (input.childless23Plus) {
                amount += part(reducedBase, rates.careChildlessRate)
                rate += rates.careChildlessRate
            }
            careEmployee = item(amount, rate)
            careEmployer = item(employer(employerRate), employerRate)
        }
        return TransitionContributions(
            employee = SocialContributionsResult(
                healthEmployee,
                item(total(rates.pensionRate) - pensionEmployer, rates.pensionRate),
                item(total(rates.unemploymentRate) - unemploymentEmployer, rates.unemploymentRate),
                careEmployee,
            ),
            employer = SocialContributionsResult(healthEmployer, item(pensionEmployer, rates.pensionRate), item(unemploymentEmployer, rates.unemploymentRate), careEmployer),
        )
    }

    /**
     * The part of a one-time payment made in month [month] of the year that bears contributions (para 23a (3) SGB IV): at most
     * what is left under each year-to-date ceiling after the regular pay of the months so far ([regularBase] per month) and
     * the one-time payments of the earlier months ([earlier]).
     */
    fun oneOffBases(amount: BigDecimal, regularBase: BigDecimal, month: Int, rates: SocialRates, east: Boolean, earlier: OneOffBases = OneOffBases.ZERO): OneOffBases {
        require(amount.signum() > 0) { "one-time payment must be positive" }
        require(month in 1..12) { "month must be 1..12" }
        val months = BigDecimal.fromInt(month)
        fun base(bbgMonthly: BigDecimal, used: BigDecimal): BigDecimal {
            val regular = if (regularBase > bbgMonthly) bbgMonthly else regularBase
            val room = (months * (bbgMonthly - regular) - used).let { if (it.signum() < 0) BigDecimal.ZERO else it }
            return if (amount < room) amount else room
        }
        return OneOffBases(base(rates.healthBbgMonthly, earlier.health), base(rates.pensionBbgMonthly(east), earlier.pension))
    }

    /**
     * Contributions on a one-time payment made in month [month] of the year, on the bases of [oneOffBases]: only up to what
     * is left under the year-to-date ceilings after the regular pay of the months so far ([regularBase] per month) and the
     * one-time payments of the earlier months ([earlier]). Private health insurance owes nothing on it; the other lines
     * follow [calculate].
     */
    fun onOneOff(
        amount: BigDecimal,
        regularBase: BigDecimal,
        month: Int,
        input: ContributionInput,
        rates: SocialRates,
        earlier: OneOffBases = OneOffBases.ZERO,
    ): SocialContributionsResult = onOneOffBases(oneOffBases(amount, regularBase, month, rates, input.east, earlier), input, rates)

    /** Contributions on the contribution-liable part of one-time payments, [bases] (see [oneOffBases]). */
    fun onOneOffBases(bases: OneOffBases, input: ContributionInput, rates: SocialRates): SocialContributionsResult {
        val healthBase = bases.health
        val pensionBase = bases.pension
        val pkv = input.privateHealthPremium != null
        val health = if (pkv) {
            ContributionItem.ZERO
        } else {
            val additional = input.zusatzbeitragTotal?.let { employeeHalf(it) } ?: rates.healthAdditionalRate
            line(healthBase, rates.healthRate, additional)
        }
        val pension = line(pensionBase, rates.pensionRate)
        val unemployment = line(pensionBase, rates.unemploymentRate)
        val care = if (pkv) ContributionItem.ZERO else care(input.copy(gross = healthBase), rates, capped = false)
        return SocialContributionsResult(health, pension, unemployment, care)
    }

    /**
     * The employer's shares on the contribution-liable part of one-time payments, [bases] (see [oneOffBases]), as
     * [employerShares] has them for the month: health, pension and unemployment mirror the employee's lines, care is the base
     * rate only (without the surcharge for the childless and the child discount; in Saxony less the Saxon surcharge). With
     * private insurance nothing: the employer's subsidy is paid on the monthly premiums, not on a one-time payment.
     */
    fun employerOnOneOffBases(bases: OneOffBases, input: ContributionInput, rates: SocialRates): SocialContributionsResult {
        val pkv = input.privateHealthPremium != null
        val health = if (pkv) {
            ContributionItem.ZERO
        } else {
            val additional = input.zusatzbeitragTotal?.let { employeeHalf(it) } ?: rates.healthAdditionalRate
            line(bases.health, rates.healthRate, additional)
        }
        val pension = line(bases.pension, rates.pensionRate)
        val unemployment = line(bases.pension, rates.unemploymentRate)
        val care = if (pkv) ContributionItem.ZERO else line(bases.health, if (input.sachsen) rates.careRate - rates.careSachsenSurcharge else rates.careRate)
        return SocialContributionsResult(health, pension, unemployment, care)
    }

    private fun line(base: BigDecimal, rate: BigDecimal, extraRate: BigDecimal = BigDecimal.ZERO) =
        ContributionItem(Money.roundHalfUp(base * rate, 2) + if (extraRate.signum() > 0) Money.roundHalfUp(base * extraRate, 2) else BigDecimal.ZERO, rate + extraRate, ceilingReached = false)

    /**
     * The employer's shares for the same base. Health, pension and unemployment mirror the
     * employee shares; in care insurance the employer pays the base rate only, without the
     * surcharge for the childless and without the child discount, and in Saxony 1.3 % because
     * the employee carries the Saxon surcharge. With private insurance the employer pays its
     * subsidy instead of health and care.
     */
    fun employerShares(input: ContributionInput, rates: SocialRates, privateSubsidy: BigDecimal? = null): SocialContributionsResult {
        val pkv = input.privateHealthPremium != null
        val health = if (pkv) {
            ContributionItem(privateSubsidy ?: BigDecimal.ZERO, BigDecimal.ZERO, ceilingReached = false)
        } else {
            val additional = input.zusatzbeitragTotal?.let { employeeHalf(it) } ?: rates.healthAdditionalRate
            contribution(input.gross, rates.healthRate, rates.healthBbgMonthly, additional)
        }
        val pension = contribution(input.gross, rates.pensionRate, rates.pensionBbgMonthly(input.east))
        val unemployment = contribution(input.gross, rates.unemploymentRate, rates.pensionBbgMonthly(input.east))
        val care = if (pkv) {
            ContributionItem.ZERO
        } else {
            val rate = if (input.sachsen) rates.careRate - rates.careSachsenSurcharge else rates.careRate
            contribution(input.gross, rate, rates.healthBbgMonthly)
        }
        return SocialContributionsResult(health, pension, unemployment, care)
    }

    /** Employee share of a total Zusatzbeitrag. Exact: halving a decimal always terminates. */
    internal fun employeeHalf(total: BigDecimal): BigDecimal = total * BigDecimal.parseString("0.5")

    /**
     * Children under 25 from the 2nd to the 5th earn a discount; the 1st and any beyond the 5th earn none, and a child of 25 or
     * older is not counted at all (para 55 (3) Satz 4 SGB XI), so [childrenUnder25] is the count to pass.
     */
    internal fun careDiscountedChildren(childrenUnder25: Int, rates: SocialRates): Int =
        (childrenUnder25 - 1).coerceIn(0, rates.careChildDiscountMaxChildren)

    private val ContributionInput.discountChildren: Int get() = childrenUnder25 ?: childrenCount

    /**
     * The employee's care share outside the Übergangsbereich. The share is not borne half and half, so it is "durch Anwendung
     * des für diese Beiträge geltenden Beitragssatzes gegebenenfalls unter Berücksichtigung eines Beitragszuschlags oder von
     * Beitragsabschlägen auf das Arbeitsentgelt berechnet" (para 2 (1) Satz 4 BVV, gesetze-im-internet.de/beitrvv/__2.html).
     * The GKV-Spitzenverband reads that as one step (surcharge added to the half rate, rounded once) and has "keine Bedenken"
     * against rounding the half rate and the surcharge each on its own and adding them, the 2-Schritt-Methode (Grundsätzliche
     * Hinweise Differenzierung der Beitragssätze in der Pflegeversicherung, Stand 31.03.2025, section 3.3). The engine uses the
     * 2-Schritt-Methode for the surcharge and one step for the child discount; the two methods differ by a cent where both
     * parts round up (2,409.33: 43.37 + 14.46 = 57.83 against 57.82 at once; the 2026 ceiling: 139.51 against 139.50). The
     * guide /pflegeversicherung-beitrag/ names that cent. Settled 2026-12-15.
     */
    private fun care(input: ContributionInput, rates: SocialRates, capped: Boolean = true): ContributionItem {
        val regional = if (input.sachsen) rates.careRate + rates.careSachsenSurcharge else rates.careRate
        val discounted = careDiscountedChildren(input.discountChildren, rates)
        val base = regional - rates.careChildDiscountRate * BigDecimal.fromInt(discounted)
        // On a one-time payment the base is already limited to the room under the ceiling.
        val bbg = if (capped) rates.healthBbgMonthly else input.gross
        val basePart = contribution(input.gross, base, bbg)
        if (!input.childless23Plus) return basePart
        val surcharge = contribution(input.gross, rates.careChildlessRate, bbg)
        return ContributionItem(
            amount = basePart.amount + surcharge.amount,
            nominalRate = basePart.nominalRate + surcharge.nominalRate,
            ceilingReached = basePart.ceilingReached || surcharge.ceilingReached,
            cappedSalary = basePart.cappedSalary,
        )
    }

    /**
     * One contribution line. [extraRate] is the Zusatzbeitrag of the health insurance: the Spitzenverband method
     * computes and rounds it on its own, apart from the general rate (the circular on the Uebergangsbereich prints
     * both lines, and the Beitragsnachweis reports them separately), so the two roundings are added.
     */
    private fun contribution(gross: BigDecimal, rate: BigDecimal, bbgMonthly: BigDecimal, extraRate: BigDecimal = BigDecimal.ZERO): ContributionItem {
        val reached = gross > bbgMonthly
        val base = if (reached) bbgMonthly else gross
        return ContributionItem(
            amount = Money.roundHalfUp(base * rate, 2) + if (extraRate.signum() > 0) Money.roundHalfUp(base * extraRate, 2) else BigDecimal.ZERO,
            nominalRate = rate + extraRate,
            ceilingReached = reached,
            cappedSalary = if (reached) bbgMonthly else null,
        )
    }
}
