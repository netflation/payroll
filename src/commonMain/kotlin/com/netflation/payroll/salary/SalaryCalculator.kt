// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Engine
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.PapRound
import com.netflation.payroll.ruleset.EmploymentRates
import com.netflation.payroll.ruleset.Ruleset
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.SocialRates
import com.netflation.payroll.ruleset.UebergangsbereichMethod
import com.netflation.payroll.social.AnnualOneOff
import com.netflation.payroll.social.ContributionInput
import com.netflation.payroll.social.ContributionItem
import com.netflation.payroll.social.HealthInsuranceLimit
import com.netflation.payroll.social.OneOffBases
import com.netflation.payroll.social.SocialContributions
import com.netflation.payroll.social.SocialContributionsResult
import com.netflation.payroll.social.TransitionContributions

/**
 * Gross-to-net. Lohnsteuer, Solidaritaetszuschlag and the church-tax base come from the
 * PAP program generated from the official BMF XML; social contributions from
 * [SocialContributions]; church tax is the Bundesland rate on the PAP base (BK), rounded
 * half-up to cents.
 *
 * Which contributions are due depends on the employment: see [Contributions].
 *
 * Unlike an earlier calculator, church tax is taken from the base after child allowances (BK),
 * not from Lohnsteuer; benefits in kind count towards the contribution base; bAV and a
 * tax allowance enter the PAP as official inputs.
 *
 * One-time payments are calculated month by month across the year, in the program and rates of the month they are paid
 * in: the payments of a month together are taxed with the PAP's method for other pay (STS), against the projected annual
 * pay plus the one-time payments of the earlier months (para 39b (3) EStG, R 39b.6 (2) LStR), and charged up to what the
 * regular pay and the earlier one-time payments have left of the year-to-date ceilings (para 23a (3) SGB IV). The regular
 * pay is that of the calculation month in every month of the year. Not modelled: an employment that starts or ends during the
 * year, and contribution-free or tax-free one-time payments.
 *
 * The Maerzklausel (para 23a (4) and (5) SGB IV): the payments of a month of January to March that do not fit into the room
 * left this year are charged, as a whole and in every branch, to December of the previous year, with its ceilings and rates
 * (the average Zusatzbeitrag of that year: the insurer's rate is known for this year only). The room that decides is the health
 * room for those compulsorily insured in health (a regular yearly pay, the year's one-time payments included, up to the
 * Jahresarbeitsentgeltgrenze), otherwise the pension room. The previous year is assumed to be one with the same employer, the
 * same regular pay and no one-time payments of its own; tax stays in the month of payment (para 38a (1) Satz 3 EStG). In the
 * Uebergangsbereich the month is charged as one pay and the clause is not applied.
 *
 * A [SalaryInput.zusatzversorgung] adds the supplementary public-sector pension ([ZusatzversorgungMath]): the employee's share
 * comes off the net; the employer's Umlage and capital shares move the taxable pay and the contribution base as para 3 Nr. 56
 * and Nr. 63, para 40b EStG and para 1 (1) SvEV say. The yearly limits are spread evenly over the twelve months (the
 * "Verteilmodell"); a month's one-time payments use what the twelve regular months and the earlier one-time payments leave of
 * the year's limits. Not modelled: the cap on the zusatzversorgungspflichtiges Entgelt for top pay (para 39 ATV, para 82 VBLS)
 * and the Kassen's own exceptions to that Entgelt (Anlage 3 ATV).
 */
class SalaryCalculator(private val registry: RulesetRegistry = RulesetRegistry.bundled) {
    /**
     * NONE: nothing through payroll. EMPLOYER_PAYS_ALL: an apprentice below the limit, both shares are the employer's.
     * CIVIL_SERVANT_STATUTORY: a civil servant who is a voluntary member of the statutory health insurance ([CivilServantHealth]):
     * health and care only, both the member's alone, less a pauschale Beihilfe.
     * PENSION_ONLY: a working student with the privilege ([studentPrivilege]), pension alone on the whole pay; PENSION_ONLY_REDUCED:
     * the same in the Uebergangsbereich, the pension share by the zone's formulas. Para 20 (2) SGB IV names no exception for students
     * (only those employed for their vocational training, para 20 (2a) Satz 9), and where a branch is insurance-free the zone's rules
     * apply to the branches that remain (joint circular of GKV-Spitzenverband, DRV Bund and BA on the Uebergangsbereich,
     * 20 December 2022, 4.3.3.6; its 4.3.6.1 excepts students only in an internship their study prescribes).
     */
    private enum class Contributions { FULL, NONE, EMPLOYER_PAYS_ALL, PENSION_ONLY, PENSION_ONLY_REDUCED, REDUCED, CIVIL_SERVANT_STATUTORY }

    fun calculate(input: SalaryInput): SalaryResult = calculate(input, withOneOffMonths = true)

    /**
     * The regular month alone: [calculate] without the one-time payments' own months ([SalaryResult.oneOffs] stays empty), which
     * are most of the work of a year with such payments. Everything of the month itself is the same, the one-time payments'
     * effect on it included (the distributed share, the Uebergangsbereich test). For the Wunschnetto search, which reads the
     * monthly net of many grosses; the checks that only a one-time payment's month makes are not run.
     */
    internal fun calculateMonth(input: SalaryInput): SalaryResult = calculate(input, withOneOffMonths = false)

    /**
     * Can this input be privately insured (para 5 to 8 SGB V)? It changes nothing in [calculate]; the form refuses a [PrivateHealthCheck.Refused]
     * entry. [basis] is what the person says lets them stay private below the limit.
     *
     * The regular yearly pay is the month's contribution base (the Arbeitsentgelt with benefits in kind and the distributed share,
     * without what the SvEV frees) times twelve plus every one-time payment of the input: the input cannot tell a contractual
     * payment from a variable one (circular no. 2.2 and 2.3), so all count, and only an entry that is below the limit even then is
     * refused. The limit is that of [SalaryInput.year] (para 6 (6), or (7) with [PrivateHealthBasis.PRIVATE_SINCE_2002]).
     *
     * An apprentice ([Employment.AZUBI]) is never free by pay: para 5 (1) Nr. 1 SGB V names "zu ihrer Berufsausbildung Beschäftigte"
     * beside "Arbeiter, Angestellte", and para 6 (1) Nr. 1 frees only the latter above the limit. So an apprentice above the limit is
     * not [PrivateHealthCheck.AboveLimit], and only a basis of [PrivateHealthBasis.offeredFor] AZUBI allows private insurance.
     * [basis] defaults to the one stated in [SalaryInput.privateHealth].
     */
    fun privateHealthCheck(input: SalaryInput, basis: PrivateHealthBasis? = input.privateHealth?.basis): PrivateHealthCheck {
        if (input.privateHealth == null) return PrivateHealthCheck.NotPrivate
        val ruleset = checked(input)
        val special = input.special
        val notCompulsory = when {
            input.employment == Employment.BEAMTE -> NotCompulsoryReason.CIVIL_SERVANT
            input.employment == Employment.SONSTIGE -> NotCompulsoryReason.NO_STATUTORY_CONTRIBUTIONS
            special is SpecialEmployment.MiniJob -> NotCompulsoryReason.MINIJOB
            studentPrivilege(special, ruleset.employment) -> NotCompulsoryReason.WERKSTUDENT
            else -> null
        }
        if (notCompulsory != null) return PrivateHealthCheck.NotCompulsory(notCompulsory)
        val distributed = distributedShare(input)
        val oneOffMonths = oneOffMonths(input)
        val base = pay(input, ruleset, input.monthlyGross + (distributed ?: BigDecimal.ZERO), distributed, oneOffMonths, enforce = false).contributionBase
        val limit = HealthInsuranceLimit.check(
            input.year, input.month, base, oneOffMonths.map { (_, amount) -> AnnualOneOff(amount, regular = true) },
            freeAndPrivateOn31Dec2002 = basis == PrivateHealthBasis.PRIVATE_SINCE_2002, registry = registry,
        )
        val apprentice = input.employment == Employment.AZUBI
        return when {
            limit.exceedsLimit && !apprentice -> PrivateHealthCheck.AboveLimit(limit)
            basis != null && basis != PrivateHealthBasis.PRIVATE_SINCE_2002 && basis in PrivateHealthBasis.offeredFor(input.employment) ->
                PrivateHealthCheck.Exception(basis, limit)
            else -> PrivateHealthCheck.Refused(limit)
        }
    }

    private fun calculate(input: SalaryInput, withOneOffMonths: Boolean): SalaryResult {
        val ruleset = checked(input)
        if (input.monthlyGross.signum() == 0) return payoutOnly(input, ruleset, withOneOffMonths)
        val distributed = distributedShare(input)
        val oneOffMonths = oneOffMonths(input)
        val gross = input.monthlyGross + (distributed ?: BigDecimal.ZERO)

        // The Minijob limit is one of the regular pay: the month's with a twelfth of the year's one-time payments (para 8 (1) Nr. 1
        // SGB IV; Geringfuegigkeits-Richtlinien of 5 January 2026, B 2.2.1.1), as the zone's limits are.
        val regularGross = gross + oneOffTwelfth(oneOffMonths)
        if (input.special is SpecialEmployment.MiniJob) return miniJob(input, ruleset, gross, regularGross)
        if (studentMiniJob(input, ruleset, regularGross)) return miniJob(input, ruleset, gross, regularGross)
        val pay = pay(input, ruleset, gross, distributed, oneOffMonths, enforce = true)
        val zero = BigDecimal.ZERO
        val mode = pay.mode
        val firstEmployment = pay.firstEmployment
        val zv = pay.zv
        val zvShare = pay.zvShare
        val zvMonth = zvShare?.result
        val carValue = pay.carValue
        val carContribution = pay.carContribution
        val bikeValue = pay.bikeValue
        val nonCash = pay.nonCash
        val vwlEmployee = pay.vwlEmployee
        val vwlEmployer = pay.vwlEmployer
        val bav = pay.bav
        val netDeductions = pay.netDeductions
        val allowanceYear = pay.allowanceYear
        val taxable = pay.taxable
        val contributionBase = pay.contributionBase

        // The employer's subsidy is a statutory claim of those who would otherwise be compulsorily insured (para 257 (2) SGB V). A civil
        // servant (Beihilfe instead), a working student with the privilege (insured-free under para 6 (1) Nr. 3 SGB V, not for exceeding
        // the Jahresarbeitsentgeltgrenze) and the "other" employment without statutory contributions have none: what they enter is
        // dropped, and the whole premium is theirs, in the net and in the PAP's Vorsorgepauschale alike.
        // A civil servant with a pauschale Beihilfe and private insurance keeps it: [PrivateHealth.employerSubsidy] is the Dienstherr's
        // payment, tax-free under para 3 Nr. 62 Satz 1 EStG like an employer's subsidy (BMF 14 August 2025, Rn. 14 and 21).
        val pensionOnly = mode == Contributions.PENSION_ONLY || mode == Contributions.PENSION_ONLY_REDUCED
        val pauschalePrivate = input.employment == Employment.BEAMTE && input.civilServantHealth?.pauschaleBeihilfe == true
        val health = input.privateHealth?.let {
            if ((mode == Contributions.NONE || pensionOnly) && !pauschalePrivate) it.copy(employerSubsidy = zero) else it
        }
        val civilServant = mode == Contributions.CIVIL_SERVANT_STATUTORY
        val plan = PapPlan(
            taxableMonthly = taxable,
            health = when {
                health != null -> HealthMode.Private(health)
                mode == Contributions.NONE || pensionOnly -> HealthMode.None
                // A voluntary member: the typed employee share, the pay office knowing of the insurance (BMF 14 August 2025, Rn. 14;
                // until 2025 BMF 26 November 2013, Tz. 4).
                else -> HealthMode.Statutory
            },
            pensionInsured = mode != Contributions.NONE && !civilServant,
            unemploymentInsured = mode != Contributions.NONE && !pensionOnly && !civilServant,
            allowanceAnnual = allowanceYear ?: zero,
        )
        val pap = PapAdapter.run(PapAdapter.inputs(input, ruleset, plan), ruleset)
        val taxes = TaxBreakdown(pap.lohnsteuer, pap.soli, church(input, pap.kirchensteuerBasis), pap.kirchensteuerBasis)

        val contributionInput = ContributionInput(
            gross = contributionBase,
            childless23Plus = input.over23 && input.childrenCount == 0,
            sachsen = input.bundesland.sachsen,
            zusatzbeitragTotal = input.zusatzbeitragTotal,
            privateHealthPremium = health?.netPremium,
            childrenCount = input.childrenCount,
            childrenUnder25 = input.careChildrenUnder25,
            east = input.rechtskreis == Rechtskreis.OST,
        )
        fun zone(pay: BigDecimal, rules: Ruleset = ruleset): TransitionContributions {
            val zoneLimits = rules.employment
            // A month at or below the zone's floor in an employment that is in the zone by its regular pay: F times the pay, the
            // employer bearing the contributions on it ([Uebergangsbereich.belowFloorBase]).
            val belowFloor = pay <= zoneLimits.minijobThresholdMonthly
            val totalBase = if (belowFloor) {
                Uebergangsbereich.belowFloorBase(pay, zoneLimits.uebergangsbereichFactor)
            } else {
                Uebergangsbereich.totalBase(pay, zoneLimits.minijobThresholdMonthly, zoneLimits.uebergangsbereichUpperMonthly, zoneLimits.uebergangsbereichFactor)
            }
            return when (zoneLimits.uebergangsbereichMethod) {
                UebergangsbereichMethod.REDUCED_BASE -> SocialContributions.calculateReducedBase(
                    contributionInput, pay, reducedBase = totalBase, rates = rules.social, privateSubsidy = health?.employerSubsidy,
                )
                UebergangsbereichMethod.TWO_BASES -> SocialContributions.calculateTransition(
                    contributionInput,
                    totalBase = totalBase,
                    employeeBase = if (belowFloor) zero else Uebergangsbereich.employeeBase(pay, zoneLimits.minijobThresholdMonthly, zoneLimits.uebergangsbereichUpperMonthly),
                    rates = rules.social,
                    privateSubsidy = health?.employerSubsidy,
                )
            }
        }
        val transition = if (mode == Contributions.REDUCED || mode == Contributions.PENSION_ONLY_REDUCED) zone(contributionBase) else null
        val pauschal = input.civilServantHealth?.pauschaleBeihilfe == true
        val civilServantMonth = if (civilServant) {
            civilServantStatutory(maxOf(contributionBase, voluntaryMinimumBase(ruleset)), contributionInput, ruleset.social, pauschal, month = true)
        } else {
            null
        }
        val social = when (mode) {
            Contributions.FULL -> SocialContributions.calculate(contributionInput, ruleset.social)
            // Para 20 (3) SGB IV makes the employer bear the Gesamtsozialversicherungsbeitrag (the statutory contributions paid to the
            // Einzugsstelle, para 28d SGB IV) alone. A private premium is paid to the insurer, so it stays the apprentice's: the health line.
            Contributions.EMPLOYER_PAYS_ALL -> if (health == null) NO_CONTRIBUTIONS else SocialContributionsResult(
                ContributionItem(health.netPremium, BigDecimal.ZERO, ceilingReached = false), ContributionItem.ZERO, ContributionItem.ZERO, ContributionItem.ZERO,
            )
            // No statutory contribution, but a private premium the person entered is theirs to pay: the same health line as for an employee (the
            // premium and no care line), so it comes off the net.
            Contributions.NONE -> if (health == null) NO_CONTRIBUTIONS else SocialContributions.calculate(contributionInput, ruleset.social).let {
                SocialContributionsResult(it.health, ContributionItem.ZERO, ContributionItem.ZERO, ContributionItem.ZERO)
            }
            Contributions.PENSION_ONLY -> SocialContributions.calculate(contributionInput, ruleset.social).let {
                SocialContributionsResult(if (health == null) ContributionItem.ZERO else it.health, it.pension, ContributionItem.ZERO, ContributionItem.ZERO)
            }
            Contributions.PENSION_ONLY_REDUCED -> transition!!.employee.let {
                SocialContributionsResult(if (health == null) ContributionItem.ZERO else SocialContributions.calculate(contributionInput, ruleset.social).health, it.pension, ContributionItem.ZERO, ContributionItem.ZERO)
            }
            Contributions.REDUCED -> transition!!.employee
            Contributions.CIVIL_SERVANT_STATUTORY -> civilServantMonth!!.first
        }

        // The Maerzklausel's test (para 23a (4) and (5) SGB IV): the health room for those compulsorily insured in health, else the pension room.
        val yearPay = contributionBase * BigDecimal.fromInt(12) + oneOffMonths.fold(zero) { sum, (_, amount) -> sum + amount }
        val maerzTestsHealth: Boolean? = when (mode) {
            Contributions.NONE, Contributions.REDUCED, Contributions.PENSION_ONLY_REDUCED -> null
            Contributions.PENSION_ONLY -> false
            // A voluntary member has only the health room (para 240 (2) Satz 5 SGB V applies para 23a SGB IV).
            Contributions.CIVIL_SERVANT_STATUTORY -> true
            else -> health == null && yearPay <= ruleset.social.healthJaegAnnual
        }

        // Month by month: each month's payments in the program and rates of that month, after the payments of the earlier months.
        var earlierPay = zero
        // Of earlierPay, the Entschädigungen (JRE4ENT).
        var earlierEntschaedigung = zero
        var earlierBases = OneOffBases.ZERO
        // What the payments charged to December of the previous year used of that year's room, which the regular pay left.
        var previousYearBases = OneOffBases.ZERO
        // What the twelve regular months and the earlier one-time payments used of the year's Zusatzversorgung limits.
        var zvUsed = zvShare?.let { yearOf(it) }
        val zvOneOffBases = input.oneOffs.filter { !it.distributed && !it.entschaedigung && it.zusatzversorgungspflichtig }.groupBy { it.month }
            .mapValues { (_, payments) -> payments.fold(zero) { sum, p -> sum + p.amount } }
        val chargedByMonth = oneOffMonths.toMap()
        val oneOffs = (if (withOneOffMonths) taxedOneOffMonths(input) else emptyList()).map { (month, amount, entschaedigung) ->
            val rules = if (month == input.month) ruleset else registry.forDate(input.year, month)
            // The payments of the month that are Arbeitsentgelt; an Entschädigung is taxed but not charged (OneOffPayment.entschaedigung).
            val entgelt = chargedByMonth[month] ?: zero
            val zvOneOff = if (zv != null && zvShare != null && month in zvOneOffBases) {
                val rates = zv.ratesFor(input.year, month)
                val rooms = if (firstEmployment) zvRooms(input.year, month, rules, rates).yearLeft(zvUsed!!) else NO_ROOM
                val regular = zvShare.result
                ZusatzversorgungMath.share(zv.kasseId, rates, zvOneOffBases.getValue(month), rooms, svevBefore = regular.umlageTaxFree + regular.umlageFlatTaxed).also { zvUsed = zvUsed!! + it }.result
            } else {
                null
            }
            // The Zusatzversorgung on the payments is part of the same sonstiger Bezug and the same Einmalzahlung.
            val taxedAmount = amount + (zvOneOff?.taxableChange ?: zero)
            val chargedAmount = entgelt + (zvOneOff?.contributionBaseChange ?: zero)
            require(taxedAmount.signum() > 0 && (entgelt.signum() == 0 || chargedAmount.signum() > 0)) { "the one-time payments of month $month must stay positive after the Zusatzversorgung" }
            val tax = PapAdapter.run(
                PapAdapter.inputs(
                    input.copy(month = month),
                    rules,
                    plan.copy(oneOff = taxedAmount, earlierOneOffs = earlierPay, oneOffEntschaedigung = entschaedigung, earlierEntschaedigung = earlierEntschaedigung),
                ),
                rules,
            )
            earlierPay += taxedAmount
            earlierEntschaedigung += entschaedigung
            // A month whose payments are all Entschädigung charges nothing and uses none of the year's room.
            if (entgelt.signum() == 0) {
                return@map OneOffResult(
                    month = month,
                    gross = amount,
                    taxes = TaxBreakdown(tax.lohnsteuerOneOff, tax.soliOneOff, church(input, tax.kirchensteuerBasisOneOff), tax.kirchensteuerBasisOneOff),
                    social = NO_CONTRIBUTIONS,
                    zusatzversorgung = zvOneOff,
                    employer = EmployerContributions(zero, zero, zero, zero),
                    previousYear = false,
                )
            }
            val thisYear = SocialContributions.oneOffBases(chargedAmount, contributionBase, month, rules.social, contributionInput.east, earlierBases)
            // "Uebersteigt die anteilige Beitragsbemessungsgrenze": the payment is larger than the room it may use this year.
            val previousYear = month <= 3 && maerzTestsHealth != null && (if (maerzTestsHealth) thisYear.health else thisYear.pension) < chargedAmount
            val charged = if (previousYear) registry.forDecember(input.year - 1) else rules
            val chargedInput = if (previousYear) contributionInput.copy(zusatzbeitragTotal = null) else contributionInput
            val bases = if (previousYear) {
                SocialContributions.oneOffBases(chargedAmount, contributionBase, 12, charged.social, contributionInput.east, previousYearBases)
            } else {
                thisYear
            }
            val oneOffSocial = when (mode) {
                Contributions.NONE -> NO_CONTRIBUTIONS
                Contributions.EMPLOYER_PAYS_ALL -> {
                    // Para 20 (3) Satz 2 SGB IV: where the one-time payment lifts the month above the limit, the part above it is shared
                    // as for any employee (the surcharge for the childless is the employee's own); the part up to it stays the employer's.
                    val above = contributionBase + chargedAmount - rules.employment.azubiSvExemptionMonthly
                    if (above.signum() > 0) {
                        SocialContributions.onOneOffBases(OneOffBases(minOf(bases.health, above), minOf(bases.pension, above)), chargedInput, charged.social)
                    } else {
                        NO_CONTRIBUTIONS
                    }
                }
                Contributions.PENSION_ONLY -> SocialContributions.onOneOffBases(bases, chargedInput, charged.social).let {
                    SocialContributionsResult(ContributionItem.ZERO, it.pension, ContributionItem.ZERO, ContributionItem.ZERO)
                }
                Contributions.CIVIL_SERVANT_STATUTORY -> civilServantStatutory(bases.health, chargedInput, charged.social, pauschal, month = false).first
                Contributions.REDUCED, Contributions.PENSION_ONLY_REDUCED -> {
                    // Joint circular 4.3.3.3, Beispiele 26 and 27: the month is charged as one pay of regular pay plus one-time payment. Within the
                    // zone the formulas run on that sum; above its upper limit the general rules apply, so the regular pay is charged at the
                    // general rates and the payment as any one-time payment, up to the year's room under each ceiling (para 23a (3) SGB IV),
                    // not the month's ceiling. The one-time payment bears the difference to the regular contributions of the month. A working
                    // student's: the pension line alone.
                    fun whole(pay: BigDecimal) = if (pay <= rules.employment.uebergangsbereichUpperMonthly) zone(pay, rules).employee
                    else SocialContributions.calculate(contributionInput.copy(gross = contributionBase), rules.social) + SocialContributions.onOneOffBases(bases, chargedInput, charged.social)
                    val all = whole(contributionBase + chargedAmount)
                    if (mode == Contributions.REDUCED) {
                        all - (if (rules.id == ruleset.id) social else whole(contributionBase))
                    } else {
                        val regular = if (rules.id == ruleset.id) social.pension.amount else whole(contributionBase).pension.amount
                        SocialContributionsResult(ContributionItem.ZERO, all.pension.copy(amount = all.pension.amount - regular), ContributionItem.ZERO, ContributionItem.ZERO)
                    }
                }
                else -> SocialContributions.onOneOffBases(bases, chargedInput, charged.social)
            }
            // The employer's shares on the same payment, as the month's (employerShares): the same bases, the employer's rates.
            fun asEmployer(r: SocialContributionsResult) = EmployerContributions(r.health.amount, r.pension.amount, r.unemployment.amount, r.care.amount)
            val oneOffEmployer = when (mode) {
                Contributions.NONE -> EmployerContributions(zero, zero, zero, zero)
                Contributions.FULL -> asEmployer(SocialContributions.employerOnOneOffBases(bases, chargedInput, charged.social))
                Contributions.EMPLOYER_PAYS_ALL -> {
                    val shares = SocialContributions.employerOnOneOffBases(bases, chargedInput, charged.social)
                    // Both shares on the whole payment, less what the apprentice bears of the part above the limit.
                    val employee = SocialContributions.onOneOffBases(bases, chargedInput, charged.social) - oneOffSocial
                    EmployerContributions(
                        shares.health.amount + employee.health.amount,
                        shares.pension.amount + employee.pension.amount,
                        shares.unemployment.amount + employee.unemployment.amount,
                        shares.care.amount + employee.care.amount,
                    )
                }
                Contributions.PENSION_ONLY -> EmployerContributions(zero, SocialContributions.employerOnOneOffBases(bases, chargedInput, charged.social).pension.amount, zero, zero)
                Contributions.CIVIL_SERVANT_STATUTORY ->
                    EmployerContributions(civilServantStatutory(bases.health, chargedInput, charged.social, pauschal, month = false).second, zero, zero, zero)
                Contributions.REDUCED, Contributions.PENSION_ONLY_REDUCED -> {
                    // As the employee's side above: the month charged as one pay; the payment bears the difference to the month's.
                    fun whole(pay: BigDecimal) = if (pay <= rules.employment.uebergangsbereichUpperMonthly) asEmployer(zone(pay, rules).employer)
                    else asEmployer(
                        SocialContributions.employerShares(contributionInput.copy(gross = contributionBase), rules.social, health?.employerSubsidy) +
                            SocialContributions.employerOnOneOffBases(bases, chargedInput, charged.social),
                    )
                    val all = whole(contributionBase + chargedAmount)
                    val regular = whole(contributionBase)
                    if (mode == Contributions.REDUCED) {
                        EmployerContributions(all.health - regular.health, all.pension - regular.pension, all.unemployment - regular.unemployment, all.care - regular.care)
                    } else {
                        EmployerContributions(zero, all.pension - regular.pension, zero, zero)
                    }
                }
            }
            if (previousYear) previousYearBases += bases else earlierBases += bases
            OneOffResult(
                month = month,
                gross = amount,
                taxes = TaxBreakdown(tax.lohnsteuerOneOff, tax.soliOneOff, church(input, tax.kirchensteuerBasisOneOff), tax.kirchensteuerBasisOneOff),
                social = oneOffSocial,
                zusatzversorgung = zvOneOff,
                employer = oneOffEmployer,
                previousYear = previousYear,
            )
        }

        val employer = civilServantMonth?.let { EmployerContributions(it.second, zero, zero, zero) }
            ?: employerShares(mode, contributionInput, transition, ruleset, health)

        val net = gross - (bav ?: zero) - taxes.total - social.total - (netDeductions ?: zero) - (vwlEmployee ?: zero) - (zvMonth?.employee ?: zero)
        return SalaryResult(
            engineVersion = Engine.VERSION,
            rulesetId = ruleset.id,
            grossMonthly = gross,
            netMonthly = net - (carContribution ?: zero),
            taxes = taxes,
            social = social,
            benefits = BenefitsBreakdown(
                companyCar = carValue,
                companyBike = bikeValue,
                nonCashBenefit = nonCash,
                pensionContribution = bav,
                vwlEmployerShare = vwlEmployer,
                vwlEmployeeShare = vwlEmployee,
                netDeductions = netDeductions,
                distributedOneOff = distributed,
                privateHealthNet = health?.netPremium,
                companyCarContribution = carContribution,
            ),
            oneOffs = oneOffs,
            employer = employer,
            zusatzversorgung = zvMonth,
        )
    }

    /**
     * The yes/no questions about one month's pay that decide how it is charged, answered by the same comparisons [pay] decides
     * with. Each flips once as the gross rises: below a limit the answer is false, above it true. They tell the Wunschnetto
     * search where the net can break (a mode of contributions that changes, or a gross the engine refuses), without a second copy
     * of the rules: the comparisons are made here, once.
     */
    internal class PayTests(
        /** The gross with a twelfth of the year's one-time payments (distributed or not) is above the Minijob limit. */
        val grossOverMinijobLimit: Boolean,
        /** The gross is above the apprentice's Geringverdienergrenze: the form of the rule that decides the mode before the benefits are known. */
        val grossOverApprenticeLimit: Boolean,
        /** The contribution base is above the Geringverdienergrenze: from here the apprentice pays their share. */
        val baseOverApprenticeLimit: Boolean,
        /** The regular pay (the contribution base with a twelfth of the year's one-time payments) is above the Uebergangsbereich's lower limit. */
        val baseOverZoneFloor: Boolean,
        /** ... above its upper limit, where the zone no longer applies. */
        val baseOverZoneCeiling: Boolean,
        /** The regular monthly pay with a twelfth of the year's one-time payments is above the upper limit: the zone gives way to the general contributions. */
        val regularPayOverZoneCeiling: Boolean,
    )

    /**
     * [PayTests] of [input], or throws as [calculate] does for a month it refuses before the tax (an input whose pay is not positive
     * after the benefits). The contribution mode itself is not decided, so a gross the zone refuses still answers.
     */
    internal fun payTests(input: SalaryInput): PayTests {
        val ruleset = checked(input)
        val distributed = distributedShare(input)
        val gross = input.monthlyGross + (distributed ?: BigDecimal.ZERO)
        if (input.special is SpecialEmployment.MiniJob) {
            return PayTests(overMinijobLimit(gross + oneOffTwelfth(oneOffMonths(input)), ruleset.employment), false, false, false, false, false)
        }
        return pay(input, ruleset, gross, distributed, oneOffMonths(input), enforce = false).tests
    }

    /** The checks of the input itself, before any pay is looked at; returns the ruleset of the month. */
    private fun checked(input: SalaryInput): Ruleset {
        if (input.monthlyGross.signum() == 0) {
            payoutOnlyProblem(input)?.let { throw IllegalArgumentException(it) }
        } else {
            require(input.monthlyGross.signum() > 0) { "monthlyGross must be positive" }
        }
        require(input.childrenCount >= 0) { "childrenCount must not be negative" }
        input.childrenUnder25?.let { require(it in 0..input.childrenCount) { "childrenUnder25 must be 0 to childrenCount (${input.childrenCount}), got $it" } }
        input.taxFactorProblem()?.let { throw IllegalArgumentException(it) }
        input.childTaxAllowancesProblem()?.let { throw IllegalArgumentException(it) }
        // As the input contract has it (0.0 to below 0.1): a rate outside it is a typing mistake, not an insurer.
        input.zusatzbeitragTotal?.let { require(it.signum() >= 0 && it < MAX_ZUSATZBEITRAG) { "zusatzbeitragTotal must be a fraction from 0 to below 0.1" } }
        input.civilServantHealth?.let { cs ->
            require(input.employment == Employment.BEAMTE) { "civilServantHealth applies to civil servants only" }
            if (cs.statutory) require(input.privateHealth == null) { "a statutorily insured civil servant has no private premium" }
            if (!cs.statutory && cs.pauschaleBeihilfe) require(input.privateHealth != null) { "a pauschale Beihilfe to a private insurance needs its premium" }
        }
        val ruleset = registry.forDate(input.year, input.month)
        for (payment in input.oneOffs) require(payment.amount.signum() > 0) { "one-time payment must be positive" }
        // Up to 2024 the PAP taxed an Entschädigung either with the Fünftelregelung (VMT, ENTSCH) or without it (SONSTENT), by
        // facts the input does not hold (OneOffPayment.entschaedigung); from 2025 there is only the second.
        if (input.oneOffs.any { it.entschaedigung }) {
            require(ruleset.papProgramYear >= 2025) {
                "an Entschädigung (Abfindung) is calculated from 2025 only: until 2024 the employer could apply the Fünftelregelung, which depends on facts the input does not hold"
            }
        }
        return ruleset
    }

    /**
     * Why [input], with a monthly gross of 0, is not a month whose only pay is an Entschädigung ([SalaryInput.monthlyGross]); null
     * when it is. Everything that would need a pay of the month is refused, so that no other path of the calculator sees a gross of 0.
     */
    private fun payoutOnlyProblem(input: SalaryInput): String? = when {
        input.oneOffs.isEmpty() || input.oneOffs.any { !it.entschaedigung } ->
            "monthlyGross must be positive; 0 is allowed only when every one-time payment is an Entschädigung (a payout after the job has ended)"
        input.employment != Employment.STANDARD || input.special != SpecialEmployment.None ->
            "a payout without salary (monthlyGross 0) is calculated for an ordinary employment only"
        input.benefits != Benefits() -> "a payout without salary (monthlyGross 0) carries no benefits"
        input.privateHealth != null -> "a payout without salary (monthlyGross 0) is calculated for the statutorily insured only"
        input.zusatzversorgung != null -> "a payout without salary (monthlyGross 0) carries no Zusatzversorgung"
        else -> null
    }

    /**
     * A month whose only pay is an Entschädigung: the former employer pays an Abfindung after the job has ended, with no pay of its
     * own in the year ([SalaryInput.monthlyGross] 0). The month itself is all zero; each one-time payment is a sonstiger Bezug of its
     * month, in the tax class of the ELStAM, with a projected annual pay (JRE4) of the earlier payments of the year alone: the
     * employer has paid no wage in the year, and R 39b.6 (3) LStR projects the year from what this employer pays (see
     * [SalaryInput.monthlyGross]). No contributions, as for every Entschädigung ([OneOffPayment.entschaedigung]).
     */
    private fun payoutOnly(input: SalaryInput, ruleset: Ruleset, withOneOffMonths: Boolean): SalaryResult {
        val zero = BigDecimal.ZERO
        val noEmployer = EmployerContributions(zero, zero, zero, zero)
        val plan = PapPlan(
            taxableMonthly = zero,
            health = HealthMode.Statutory,
            pensionInsured = true,
            unemploymentInsured = true,
            allowanceAnnual = zero,
        )
        var earlierPay = zero
        val oneOffs = (if (withOneOffMonths) taxedOneOffMonths(input) else emptyList()).map { (month, amount, entschaedigung) ->
            val rules = if (month == input.month) ruleset else registry.forDate(input.year, month)
            val tax = PapAdapter.run(
                PapAdapter.inputs(
                    input.copy(month = month),
                    rules,
                    plan.copy(oneOff = amount, earlierOneOffs = earlierPay, oneOffEntschaedigung = entschaedigung, earlierEntschaedigung = earlierPay),
                ),
                rules,
            )
            earlierPay += amount
            OneOffResult(
                month = month,
                gross = amount,
                taxes = TaxBreakdown(tax.lohnsteuerOneOff, tax.soliOneOff, church(input, tax.kirchensteuerBasisOneOff), tax.kirchensteuerBasisOneOff),
                social = NO_CONTRIBUTIONS,
                zusatzversorgung = null,
                employer = noEmployer,
                previousYear = false,
            )
        }
        return SalaryResult(
            engineVersion = Engine.VERSION,
            rulesetId = ruleset.id,
            grossMonthly = zero,
            netMonthly = zero,
            taxes = TaxBreakdown(zero, zero, zero, zero),
            social = NO_CONTRIBUTIONS,
            oneOffs = oneOffs,
            employer = noEmployer,
        )
    }

    /** A twelfth of the year's one-time payments that are not distributed: their share of the regular monthly pay. */
    private fun oneOffTwelfth(oneOffMonths: List<Pair<Int, BigDecimal>>): BigDecimal =
        PapMath.divide(oneOffMonths.fold(BigDecimal.ZERO) { sum, (_, amount) -> sum + amount }, BigDecimal.fromInt(12), 6, PapRound.DOWN)

    /**
     * The one-time payments that are Arbeitsentgelt, by month: the payments of one month are charged together, as one
     * Einmalzahlung of that month. An Entschädigung ([OneOffPayment.entschaedigung]) is not Arbeitsentgelt and is left out, so it
     * counts neither here nor in the regular pay (a twelfth of these), the Maerzklausel's test or the Jahresarbeitsentgeltgrenze.
     */
    private fun oneOffMonths(input: SalaryInput): List<Pair<Int, BigDecimal>> =
        input.oneOffs.filter { !it.distributed && !it.entschaedigung }.groupBy { it.month }.toList().sortedBy { it.first }
            .map { (month, payments) -> month to payments.fold(BigDecimal.ZERO) { sum, p -> sum + p.amount } }

    /**
     * Every one-time payment that is not distributed, by month, as one sonstiger Bezug of that month: the month, the sum of its
     * payments (SONSTB) and the Entschädigungen in it (SONSTENT).
     */
    private fun taxedOneOffMonths(input: SalaryInput): List<Triple<Int, BigDecimal, BigDecimal>> =
        input.oneOffs.filter { !it.distributed }.groupBy { it.month }.toList().sortedBy { it.first }.map { (month, payments) ->
            Triple(
                month,
                payments.fold(BigDecimal.ZERO) { sum, p -> sum + p.amount },
                payments.filter { it.entschaedigung }.fold(BigDecimal.ZERO) { sum, p -> sum + p.amount },
            )
        }

    private fun belowApprenticeLimit(pay: BigDecimal, limits: EmploymentRates) = pay <= limits.azubiSvExemptionMonthly

    private fun overMinijobLimit(gross: BigDecimal, limits: EmploymentRates) = gross > limits.minijobThresholdMonthly

    /** What the month's pay comes to before the tax is looked at: the benefits, the contribution base and the contribution mode. */
    private class Pay(
        val mode: Contributions,
        val carValue: BigDecimal?,
        val carContribution: BigDecimal?,
        val bikeValue: BigDecimal?,
        val nonCash: BigDecimal?,
        val vwlEmployee: BigDecimal?,
        val vwlEmployer: BigDecimal?,
        val bav: BigDecimal?,
        val netDeductions: BigDecimal?,
        val allowanceYear: BigDecimal?,
        val zv: Zusatzversorgung?,
        val zvShare: ZvShare?,
        val firstEmployment: Boolean,
        val taxable: BigDecimal,
        val contributionBase: BigDecimal,
        val tests: PayTests,
    )

    /**
     * The pay of the month and the contribution mode it brings. With [enforce] false the mode is not decided and the rules that
     * refuse a gross by it (the apprentice's and the Uebergangsbereich's) are not applied, only the tests for them are answered.
     */
    private fun pay(input: SalaryInput, ruleset: Ruleset, gross: BigDecimal, distributed: BigDecimal?, oneOffMonths: List<Pair<Int, BigDecimal>>, enforce: Boolean): Pay {
        val limits = ruleset.employment
        val zv = input.zusatzversorgung
        val zvRates = zv?.ratesFor(input.year, input.month)
        if (zv != null) require(input.employment != Employment.BEAMTE) { "civil servants are not insured in a Zusatzversorgungskasse" }
        var mode = if (enforce) contributions(input, gross, ruleset) else Contributions.FULL
        val b = input.benefits

        val carValue = b.companyCar?.let { BenefitRules.companyCar(it, input.year, input.month) }
        // The employee's payment for the car: it lowered carValue, and the employer withholds it from the net pay.
        val carContribution = b.companyCar?.let(BenefitRules::companyCarContribution)
        val bikeValue = b.companyBike?.let { BenefitRules.companyBike(it, input.year, input.month) }
        val nonCash = b.nonCashBenefit?.also { require(it.signum() >= 0) { "non-cash benefit must not be negative" } }
        val nonCashTotal = (carValue ?: BigDecimal.ZERO) + (bikeValue ?: BigDecimal.ZERO) + (nonCash ?: BigDecimal.ZERO)
        val vwlEmployee = b.vwl?.let(BenefitRules::vwlEmployeeShare)
        val vwlEmployer = b.vwl?.employer
        val bav = b.pensionContribution?.also {
            require(it.signum() >= 0) { "bAV contribution must not be negative" }
            // It is converted pay (Entgeltumwandlung): more than the pay cannot be converted.
            require(it <= gross) { "bAV contribution must not exceed the monthly pay" }
        }
        val netDeductions = b.netDeductions?.also { require(it.signum() >= 0) { "net deductions must not be negative" } }
        val allowanceYear = b.taxAllowanceAnnual?.also { require(it.signum() >= 0) { "tax allowance must not be negative" } }

        val pensionBbgMonthly = ruleset.social.pensionBbgMonthly
        val zero = BigDecimal.ZERO
        // Para 3 Nr. 56 and Nr. 63 and para 40b EStG need the first employment; in class VI the Zusatzversorgung has no room.
        val firstEmployment = input.taxClass != TaxClass.VI
        val zvShare = zvRates?.let { rates ->
            val base = input.monthlyGross + (distributedShare(input) { it.zusatzversorgungspflichtig } ?: zero)
            ZusatzversorgungMath.share(zv.kasseId, rates, base, if (firstEmployment) zvRooms(input.year, input.month, ruleset, rates) else NO_ROOM, bav = if (firstEmployment) bav ?: zero else zero)
        }
        val zvMonth = zvShare?.result
        // The bAV a person converts is tax-free under para 3 Nr. 63 EStG in the first employment only (BMF 12 August 2021, Rn. 24:
        // not in tax class VI), and contribution-free only as far as it is tax-free under that rule (para 1 (1) Satz 1 Nr. 9 SvEV).
        // In class VI it is converted pay that stays taxable and contribution-liable.
        val bavTaxFree = when {
            !firstEmployment -> bav?.let { zero }
            zvShare != null -> zvShare.bavTaxFree
            else -> bav?.let { minOf(it, pensionBbgMonthly * limits.bavTaxFreeShareOfPensionBbg) }
        }
        val bavSvFree = when {
            !firstEmployment -> bav?.let { zero }
            zvShare != null -> zvShare.bavContributionFree
            else -> bav?.let { minOf(it, pensionBbgMonthly * limits.bavSvFreeShareOfPensionBbg) }
        }
        val taxable = gross + (vwlEmployer ?: zero) + nonCashTotal - (bavTaxFree ?: zero) + (zvMonth?.taxableChange ?: zero)
        require(taxable.signum() > 0) { "taxable pay must be positive" }
        val contributionBase = gross + (vwlEmployer ?: zero) + nonCashTotal - (bavSvFree ?: zero) + (zvMonth?.contributionBaseChange ?: zero)
        require(contributionBase.signum() > 0) { "contribution base must be positive" }

        // The Uebergangsbereich formulas run on this base (pay plus employer VWL and benefits in kind, less the contribution-free bAV part),
        // so it, not the cash gross, decides whether the zone applies. The zone applies only while the regular monthly pay, one-time
        // payments included (a twelfth of those of the year), stays within it (joint circular, 4.3.3.3 and Beispiel 28); above it every
        // month pays the general contributions.
        // Whether the employment is in the zone at all is a question of the regular pay, as for the Minijob limit below it: the
        // month's with a twelfth of the year's one-time payments (joint circular, 4.2 and Beispiel 18: 480 EUR a month and 480 EUR
        // Weihnachtsgeld is in the zone). A month at or below the floor is then charged on F times its pay ([zone]).
        val monthlyBase = contributionBase - (distributed ?: zero)
        val regularPay = contributionBase + oneOffTwelfth(oneOffMonths)
        val tests = PayTests(
            grossOverMinijobLimit = overMinijobLimit(gross + oneOffTwelfth(oneOffMonths), limits),
            grossOverApprenticeLimit = !belowApprenticeLimit(gross, limits),
            baseOverApprenticeLimit = !belowApprenticeLimit(contributionBase, limits),
            baseOverZoneFloor = regularPay > limits.minijobThresholdMonthly,
            baseOverZoneCeiling = monthlyBase > limits.uebergangsbereichUpperMonthly,
            regularPayOverZoneCeiling = regularPay > limits.uebergangsbereichUpperMonthly,
        )
        if (enforce) {
            // The Geringverdienergrenze is one of the Arbeitsentgelt (para 20 (3) Satz 1 Nr. 1 SGB IV): benefits in kind count, converted pay does not.
            if (input.employment == Employment.AZUBI && (mode == Contributions.FULL || mode == Contributions.EMPLOYER_PAYS_ALL)) {
                mode = if (tests.baseOverApprenticeLimit) Contributions.FULL else Contributions.EMPLOYER_PAYS_ALL
            }
            if (mode == Contributions.REDUCED) {
                require(tests.baseOverZoneFloor && !tests.baseOverZoneCeiling) {
                    "Uebergangsbereich applies above ${limits.minijobThresholdMonthly.toPlainString()} up to ${limits.uebergangsbereichUpperMonthly.toPlainString()} per month (contribution base ${monthlyBase.toPlainString()}, regular pay with the one-time payments ${Money.roundHalfUp(regularPay, 2).toPlainString()})"
                }
                if (tests.regularPayOverZoneCeiling) mode = Contributions.FULL
            }
            // A working student's pension share in the zone: no form of its own, the pay decides (see [Contributions]). Below its floor
            // the job is a Minijob, which [calculate] has taken already; above its ceiling the pension is on the whole pay.
            if (mode == Contributions.PENSION_ONLY && input.employment != Employment.AZUBI &&
                tests.baseOverZoneFloor && !tests.baseOverZoneCeiling && !tests.regularPayOverZoneCeiling
            ) {
                mode = Contributions.PENSION_ONLY_REDUCED
            }
        }
        return Pay(mode, carValue, carContribution, bikeValue, nonCash, vwlEmployee, vwlEmployer, bav, netDeductions, allowanceYear, zv, zvShare, firstEmployment, taxable, contributionBase, tests)
    }

    /**
     * The monthly room of each Zusatzversorgung limit in [year]-[month]: a twelfth of the year's (the Verteilmodell). The
     * limits are shares of the pension ceiling (West, para 3 Nr. 56 and Nr. 63 EStG, para 1 (1) Satz 1 Nr. 9 SvEV) and the
     * tariff's flat-tax amount.
     */
    private fun zvRooms(year: Int, month: Int, rules: Ruleset, rates: ZusatzversorgungRates): ZvRooms {
        val bbg = rules.social.pensionBbgMonthly
        return ZvRooms(
            umlage = bbg * ZusatzversorgungMath.taxFreeUmlageShare(year, month),
            capital = bbg * rules.employment.bavTaxFreeShareOfPensionBbg,
            contributionFree = bbg * rules.employment.bavSvFreeShareOfPensionBbg,
            flat = ZusatzversorgungMath.flatRoomMonthly(rates),
        )
    }

    /** Twelve times what a regular month used of each room: the regular pay of the calculation month runs all year. */
    private fun yearOf(share: ZvShare): ZvRooms {
        val twelve = BigDecimal.fromInt(12)
        val r = share.result
        return ZvRooms(
            umlage = (r.umlageTaxFree + share.capitalUsed) * twelve,
            capital = share.capitalUsed * twelve,
            contributionFree = share.contributionFreeUsed * twelve,
            flat = r.umlageFlatTaxed * twelve,
        )
    }

    /** What one-time payments used of the rooms, added to [this]. */
    private operator fun ZvRooms.plus(share: ZvShare): ZvRooms {
        val r = share.result
        return ZvRooms(umlage + r.umlageTaxFree + r.capitalTaxFree, capital + r.capitalTaxFree, contributionFree + r.capitalContributionFree, flat + r.umlageFlatTaxed)
    }

    /** The year's room (twelve months of [this]) less what [used] took, never below zero. */
    private fun ZvRooms.yearLeft(used: ZvRooms): ZvRooms {
        val twelve = BigDecimal.fromInt(12)
        fun left(monthly: BigDecimal, taken: BigDecimal) = maxOf(monthly * twelve - taken, BigDecimal.ZERO)
        return ZvRooms(left(umlage, used.umlage), left(capital, used.capital), left(contributionFree, used.contributionFree), left(flat, used.flat))
    }

    /**
     * What the employer pays in contributions. Apprentices below the limit cost the employer both
     * shares; for a working student in the semester only the pension share is due; in the Uebergangsbereich
     * the employer pays the total on the fictitious base minus the employee share on the lower employee base.
     */
    private fun employerShares(
        mode: Contributions,
        input: ContributionInput,
        transition: TransitionContributions?,
        ruleset: Ruleset,
        health: PrivateHealth?,
    ): EmployerContributions {
        val rates = ruleset.social
        val subsidy = health?.employerSubsidy
        val zero = BigDecimal.ZERO
        fun SocialContributionsResult.asEmployer() =
            EmployerContributions(this.health.amount, pension.amount, unemployment.amount, care.amount)
        return when (mode) {
            Contributions.FULL -> SocialContributions.employerShares(input, rates, subsidy).asEmployer()
            // The Dienstherr's pauschale Beihilfe to a private insurance, which [calculate] kept; otherwise nothing.
            Contributions.NONE -> EmployerContributions(subsidy ?: zero, zero, zero, zero)
            Contributions.CIVIL_SERVANT_STATUTORY -> error("calculated in civilServantStatutory")
            Contributions.EMPLOYER_PAYS_ALL -> {
                val shares = SocialContributions.employerShares(input, rates, subsidy).asEmployer()
                val employeeShares = SocialContributions.calculate(input, rates)
                EmployerContributions(
                    // With a private premium the employer's health line is the subsidy alone: the premium is not a contribution it bears.
                    if (health != null) shares.health else shares.health + employeeShares.health.amount,
                    shares.pension + employeeShares.pension.amount,
                    shares.unemployment + employeeShares.unemployment.amount,
                    shares.care + employeeShares.care.amount,
                )
            }
            Contributions.PENSION_ONLY -> {
                val full = SocialContributions.employerShares(input, rates, subsidy)
                EmployerContributions(zero, full.pension.amount, zero, zero)
            }
            Contributions.PENSION_ONLY_REDUCED -> EmployerContributions(zero, transition!!.employer.pension.amount, zero, zero)
            Contributions.REDUCED -> transition!!.employer.asEmployer()
        }
    }

    /**
     * A Minijob (geringfuegig entlohnte Beschaeftigung): no tax, no health, care or unemployment contribution. The employee is
     * pension-insured by law unless exempted on request (Geringfuegigkeits-Richtlinien, B and C): the employer pays a flat
     * 15 % of the pay and the employee the rest of the pension rate, calculated on at least 175 EUR a month
     * (para 163 (8) SGB VI; total and flat share each rounded to the cent).
     *
     * Also a working student's job at or below the limit ([studentMiniJob]). A student may be privately insured: the premium is theirs,
     * the health line, with no employer subsidy (para 257 (2) SGB V gives none to one who is insurance-free).
     */
    private fun miniJob(input: SalaryInput, ruleset: Ruleset, gross: BigDecimal, regularGross: BigDecimal): SalaryResult {
        val limits = ruleset.employment
        val student = input.special is SpecialEmployment.Werkstudent
        require(!overMinijobLimit(regularGross, limits)) {
            "Minijob pay must not exceed ${limits.minijobThresholdMonthly.toPlainString()} per month, with a twelfth of the year's one-time payments"
        }
        require(input.benefits == Benefits()) { "benefits do not apply to a Minijob" }
        require(input.privateHealth == null || student) { "private health insurance does not apply to a Minijob" }
        require(input.zusatzversorgung == null) { "the Zusatzversorgung of a Minijob is not modelled" }
        require(input.oneOffs.none { it.entschaedigung }) { "an Entschädigung (Abfindung) from a Minijob is not modelled" }
        // Whether a one-time payment keeps the job a Minijob is a forecast over the year (Geringfuegigkeits-Richtlinien, B 2.2.1.1): only spread over the year is it modelled.
        require(input.oneOffs.all { it.distributed }) { "a one-time payment of a Minijob is calculated only when distributed over the year" }
        val zero = Money.parse("0.00")
        val pension = if (input.minijobPensionExempt) {
            ContributionItem.ZERO
        } else {
            val total = Money.roundHalfUp(maxOf(gross, limits.minijobPensionMinBaseMonthly) * (ruleset.social.pensionRate * BigDecimal.fromInt(2)), 2)
            val employer = Money.roundHalfUp(gross * limits.minijobEmployerPensionRate, 2)
            val employee = maxOf(total - employer, zero)
            ContributionItem(employee, ruleset.social.pensionRate * BigDecimal.fromInt(2) - limits.minijobEmployerPensionRate, ceilingReached = false)
        }
        val premium = input.privateHealth?.let { it.healthPremium + it.carePremium }
        val health = premium?.let { ContributionItem(it, BigDecimal.ZERO, ceilingReached = false) } ?: ContributionItem.ZERO
        val social = SocialContributionsResult(health, pension, ContributionItem.ZERO, ContributionItem.ZERO)
        return SalaryResult(
            engineVersion = Engine.VERSION,
            rulesetId = ruleset.id,
            grossMonthly = gross,
            netMonthly = gross - social.total,
            taxes = TaxBreakdown(zero, zero, zero, zero),
            social = social,
            benefits = BenefitsBreakdown(distributedOneOff = distributedShare(input), privateHealthNet = premium),
        )
    }

    /**
     * Does the working student keep the Werkstudentenprivileg, free of health, care and unemployment insurance (para 6 (1) Nr. 3
     * SGB V, para 1 (2) SGB XI, para 27 (4) Satz 1 Nr. 2 SGB III; never in the pension insurance)? In the lecture period with no more
     * than [EmploymentRates.werkstudentWeeklyHoursLimit] hours a week, and in the lecture-free time at any hours: a job that is
     * widened beyond them only in the semester break keeps the student's status (joint circular of GKV-Spitzenverband, DRV Bund and
     * BA on students, 23 November 2016, 1.2.1 a and b; TK employer FAQ, 15 June 2026). It ends when such weeks add up to more than
     * 26 (182 calendar days) in a year (the circular, 1.2.1 d): the person is then an employee, calculated as one without this
     * employment kind. More hours in the lecture period are refused by [checkStudentHours].
     */
    private fun studentPrivilege(special: SpecialEmployment?, limits: EmploymentRates): Boolean =
        special is SpecialEmployment.Werkstudent && (!special.duringSemester || special.hoursPerWeek <= limits.werkstudentWeeklyHoursLimit)

    private fun checkStudentHours(special: SpecialEmployment.Werkstudent, limits: EmploymentRates) {
        require(special.hoursPerWeek in 1..MAX_WEEKLY_HOURS) { "weekly hours must be 1..$MAX_WEEKLY_HOURS" }
        require(!special.duringSemester || special.hoursPerWeek <= limits.werkstudentWeeklyHoursLimit) {
            "more than ${limits.werkstudentWeeklyHoursLimit} hours a week in the lecture period: the student privilege can lapse"
        }
    }

    /**
     * A working student's job at or below the Minijob limit is a Minijob like any other (the circular on students, 1.2.1: the
     * privilege and the Minijob's freedom stand side by side, with their own consequences for contributions): the employer's flat
     * contributions and the employee's own pension share, not the full pension rate. The pay is tested as an explicit Minijob's
     * (the gross with the distributed payments' twelfth); an apprentice is never in a Minijob, a civil servant or the other
     * employment pays none.
     */
    private fun studentMiniJob(input: SalaryInput, ruleset: Ruleset, gross: BigDecimal): Boolean {
        val special = input.special as? SpecialEmployment.Werkstudent ?: return false
        if (input.employment != Employment.STANDARD) return false
        checkStudentHours(special, ruleset.employment)
        return !overMinijobLimit(gross, ruleset.employment)
    }

    private fun contributions(input: SalaryInput, gross: BigDecimal, ruleset: Ruleset): Contributions {
        val limits = ruleset.employment
        val special = input.special
        return when {
            input.employment == Employment.BEAMTE && input.civilServantHealth?.statutory == true -> Contributions.CIVIL_SERVANT_STATUTORY
            input.employment == Employment.BEAMTE || input.employment == Employment.SONSTIGE -> Contributions.NONE
            special is SpecialEmployment.Werkstudent -> {
                checkStudentHours(special, limits)
                Contributions.PENSION_ONLY
            }
            input.employment == Employment.AZUBI && belowApprenticeLimit(gross, limits) -> Contributions.EMPLOYER_PAYS_ALL
            special is SpecialEmployment.Uebergangsbereich -> {
                // Apprentices are excluded (para 20 (2a) SGB IV); the zone itself is checked on the contribution base, see below.
                require(input.employment != Employment.AZUBI) { "Uebergangsbereich does not apply to apprentices (para 20 (2a) SGB IV)" }
                Contributions.REDUCED
            }
            else -> Contributions.FULL
        }
    }

    /**
     * The least a voluntary member pays on: a ninetieth of the monthly Bezugsgroesse per calendar day, thirty days a month
     * (para 240 (4) Satz 1 SGB V), rounded half up to the cent (2026: 1,318.33 EUR).
     */
    private fun voluntaryMinimumBase(ruleset: Ruleset): BigDecimal =
        Money.roundHalfUp(PapMath.divide(ruleset.social.bezugsgroesseMonthly, BigDecimal.fromInt(3), 6, PapRound.DOWN), 2)

    /**
     * A civil servant's own health and care contributions on [base] ([month]: the month's pay, capped at the ceiling; otherwise the
     * contribution-liable part of one-time payments, already within the room), and the Dienstherr's pauschale Beihilfe.
     *
     * Health: the reduced rate (para 243 SGB V, twice [SocialRates.healthReducedRate]) plus the insurer's whole Zusatzbeitrag, the
     * year's average when none is given, all the member's (para 250 (2) SGB V); one rounding half up to the cent, as the Kasse
     * charges a self-payer. Care: half the rate (para 55 (1) Satz 3 SGB XI, the Beihilfe for care stays), with the full surcharge
     * for the childless and the full discount per child (para 55 (3)); Saxony's split of employer and employee does not apply to
     * one who pays alone. With [pauschal] the Dienstherr pays half of the health contribution, rounded half up (para 80a (3)
     * SaechsBG and the other Laender); it is the second value and lowers the health line, as an employer's share does.
     */
    private fun civilServantStatutory(base: BigDecimal, input: ContributionInput, rates: SocialRates, pauschal: Boolean, month: Boolean): Pair<SocialContributionsResult, BigDecimal> {
        val reached = month && base > rates.healthBbgMonthly
        val charged = if (reached) rates.healthBbgMonthly else base
        val rate = rates.healthReducedRate * TWO + (input.zusatzbeitragTotal ?: rates.healthAdditionalRate * TWO)
        val total = Money.roundHalfUp(charged * rate, 2)
        val beihilfe = if (pauschal) Money.roundHalfUp(PapMath.divideExact(total, TWO), 2) else BigDecimal.ZERO
        val health = ContributionItem(total - beihilfe, if (pauschal) PapMath.divideExact(rate, TWO) else rate, reached, if (reached) charged else null)
        val alone = input.copy(gross = base, sachsen = false, privateHealthPremium = null)
        val care = if (month) {
            SocialContributions.calculate(alone, rates).care
        } else if (base.signum() > 0) {
            SocialContributions.onOneOffBases(OneOffBases(base, BigDecimal.ZERO), alone, rates).care
        } else {
            ContributionItem.ZERO
        }
        return SocialContributionsResult(health, ContributionItem.ZERO, ContributionItem.ZERO, care) to beihilfe
    }

    /**
     * Church tax: the Bundesland rate on the PAP base (BK), fractions of a cent dropped. The BMF web calculator
     * does exactly this for every church-tax case we asked it, and the Bavarian
     * regulation on church tax (AVKirchStG para 9 (2)) says fractions of a cent are disregarded. Rounding half up
     * would be one cent too high in about half of the cases.
     */
    private fun church(input: SalaryInput, basis: BigDecimal): BigDecimal =
        if (input.churchMember) Money.truncate(basis * input.bundesland.churchTaxRate, 2) else Money.parse("0.00")

    /** One twelfth of the distributed one-time payments together ([which] of them), rounded half-up to cents; null when there is none. */
    private fun distributedShare(input: SalaryInput, which: (OneOffPayment) -> Boolean = { true }): BigDecimal? =
        input.oneOffs.filter { it.distributed && which(it) }.takeIf { it.isNotEmpty() }
            ?.fold(BigDecimal.ZERO) { sum, p -> sum + p.amount }
            ?.let { Money.roundHalfUp(PapMath.divide(it, BigDecimal.fromInt(12), 6, PapRound.DOWN), 2) }

    private companion object {
        const val MAX_WEEKLY_HOURS = 60
        val MAX_ZUSATZBEITRAG: BigDecimal = BigDecimal.parseString("0.1")
        val TWO: BigDecimal = BigDecimal.fromInt(2)
        val NO_CONTRIBUTIONS = SocialContributionsResult(ContributionItem.ZERO, ContributionItem.ZERO, ContributionItem.ZERO, ContributionItem.ZERO)
        val NO_ROOM = ZvRooms(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    }
}
