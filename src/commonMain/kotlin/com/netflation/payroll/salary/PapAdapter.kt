// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.PapProgram
import com.netflation.payroll.PapRound
import com.netflation.payroll.bundledPapProgram
import com.netflation.payroll.pap.Lohnsteuer2025
import com.netflation.payroll.pap.Lohnsteuer2026
import com.netflation.payroll.ruleset.Ruleset
import com.netflation.payroll.social.SocialContributions

/** Raw PAP outputs, converted from cents to EUR. The "S" values are for a one-time payment. */
internal data class PapTax(
    val lohnsteuer: BigDecimal,
    val soli: BigDecimal,
    val kirchensteuerBasis: BigDecimal,
    val lohnsteuerOneOff: BigDecimal = BigDecimal.ZERO,
    val soliOneOff: BigDecimal = BigDecimal.ZERO,
    val kirchensteuerBasisOneOff: BigDecimal = BigDecimal.ZERO,
)

/** How health and pension insurance enter the PAP's Vorsorgepauschale. */
internal sealed interface HealthMode {
    /** Statutory insurance with the insurer's Zusatzbeitrag. */
    data object Statutory : HealthMode

    /** Private insurance: premiums and subsidy per month. */
    data class Private(val health: PrivateHealth) : HealthMode

    /** No health contribution through payroll (civil servants, other, working students). */
    data object None : HealthMode
}

/** What differs from the standard employee for one PAP run. */
internal data class PapPlan(
    /** RE4: taxable monthly pay. */
    val taxableMonthly: BigDecimal,
    val health: HealthMode = HealthMode.Statutory,
    /** False when the employee is not in the statutory pension scheme (KRV). */
    val pensionInsured: Boolean = true,
    /** Tax allowance per year (Freibetrag). */
    val allowanceAnnual: BigDecimal = BigDecimal.ZERO,
    /** SONSTB: the one-time payments taxed in this month. */
    val oneOff: BigDecimal = BigDecimal.ZERO,
    /** The one-time payments of the earlier months of the year, which join the projected annual pay (JRE4). */
    val earlierOneOffs: BigDecimal = BigDecimal.ZERO,
    /** SONSTENT: the Entschädigungen (para 24 Nr. 1 EStG) contained in [oneOff], kept out of the Vorsorgepauschale. */
    val oneOffEntschaedigung: BigDecimal = BigDecimal.ZERO,
    /** JRE4ENT: the Entschädigungen contained in [earlierOneOffs]. */
    val earlierEntschaedigung: BigDecimal = BigDecimal.ZERO,
    /** False when the employee owes no unemployment contribution (civil servants, working students in the semester): PAP marker ALV. */
    val unemploymentInsured: Boolean = true,
)

/**
 * Maps domain input to the BMF PAP interface and runs the generated program.
 * Input names and values match the BMF external interface, so the same
 * mapping is checked against the official request parameters in tests.
 * Optional parameters are only sent when they apply, as in an official request.
 */
internal object PapAdapter {
    private val HUNDRED = BigDecimal.fromInt(100)
    private val CENT = Money.parse("0.01")

    fun program(ruleset: Ruleset): PapProgram =
        bundledPapProgram(ruleset.papProgram) ?: error("No generated PAP program ${ruleset.papProgram} in this build")

    /**
     * KRV, the pension marker of the Vorsorgepauschale. Up to 2024 it also picks the ceiling:
     * 0 West, 1 Ost, 2 not insured. From 2025 there is one ceiling: 0 insured, 1 not insured.
     */
    private fun pensionMarker(input: SalaryInput, plan: PapPlan, ruleset: Ruleset): String = when {
        ruleset.papProgramYear >= 2025 -> if (plan.pensionInsured) "0" else "1"
        !plan.pensionInsured -> "2"
        input.rechtskreis == Rechtskreis.OST -> "1"
        else -> "0"
    }

    /** PAP inputs for a monthly payroll period. */
    fun inputs(input: SalaryInput, ruleset: Ruleset, plan: PapPlan = PapPlan(input.monthlyGross)): Map<String, String> {
        val social = ruleset.social
        val childless = input.over23 && input.childrenCount == 0
        val kvzFraction = input.zusatzbeitragTotal ?: (social.healthAdditionalRate * BigDecimal.fromInt(2))
        val kvzPercent = kvzFraction * HUNDRED
        require(PapMath.cmp(Money.roundHalfUp(kvzPercent, 2), kvzPercent) == 0) {
            "zusatzbeitragTotal must have at most two decimals of a percent"
        }
        val statutory = plan.health is HealthMode.Statutory
        val map = linkedMapOf(
            "LZZ" to "2",
            "RE4" to cents(plan.taxableMonthly, "taxable pay"),
            "STKL" to input.taxClass.pap.toString(),
            "KRV" to pensionMarker(input, plan, ruleset),
            "PVZ" to if (childless) "1" else "0",
            "PVS" to if (input.bundesland.sachsen) "1" else "0",
            "R" to if (input.churchMember) "1" else "0",
            "KVZ" to if (statutory) Money.format2(kvzPercent) else "0.00",
            // The Kinderfreibeträge of the tax card; without them the children, one allowance each (the engine's reading before they existed).
            "ZKF" to (input.childTaxAllowances?.let(ChildTaxAllowances::format) ?: input.childrenCount.toString()),
        )
        // The programs of 2023 and earlier have no PVA input (the child discount in care insurance reached the PAP in 2024).
        if (ruleset.papProgramYear >= 2024) map["PVA"] = SocialContributions.careDiscountedChildren(input.careChildrenUnder25, social).toString()
        when (val health = plan.health) {
            is HealthMode.Statutory -> {
                map["PKV"] = "0"
                map["PKPV"] = "0"
            }
            is HealthMode.None -> {
                map["PKV"] = "1"
                map["PKPV"] = "0"
            }
            is HealthMode.Private -> {
                val subsidy = health.health.employerSubsidy
                val subsidised = subsidy.signum() > 0
                // Up to 2025: PKV=2 marks an employer subsidy at the statutory rate; from 2026 the amount is passed (PKPVAGZ).
                map["PKV"] = if (ruleset.papProgramYear <= 2025 && subsidised) "2" else "1"
                map["PKPV"] = cents(health.health.healthPremium + health.health.carePremium, "private premium")
                if (ruleset.papProgramYear >= 2026 && subsidised) map["PKPVAGZ"] = cents(subsidy, "employer subsidy")
            }
        }
        // From 2026 the PAP leaves the unemployment part out of the Vorsorgepauschale for ALV=1.
        if (!plan.unemploymentInsured && ruleset.papProgramYear >= 2026) map["ALV"] = "1"
        // The PAP defaults to af=1 (factor chosen) with f=1.0, so af=0 is sent unless there is a factor.
        val factor = input.taxFactor
        map["af"] = if (factor != null) "1" else "0"
        if (factor != null) map["f"] = TaxFactor.format(factor)
        if (plan.allowanceAnnual.signum() > 0) {
            val monthly = Money.roundHalfUp(PapMath.divide(plan.allowanceAnnual, BigDecimal.fromInt(12), 6, PapRound.DOWN), 2)
            map["LZZFREIB"] = cents(monthly, "tax allowance")
        }
        if (plan.oneOff.signum() > 0) {
            map["SONSTB"] = cents(plan.oneOff, "one-time payment")
            // Other pay is taxed against the projected annual wage and allowance: the regular pay of the whole year plus the other pay
            // already paid this year, without later other pay (para 39b (3) EStG, R 39b.6 (2) LStR).
            map["JRE4"] = cents(plan.taxableMonthly * BigDecimal.fromInt(12) + plan.earlierOneOffs, "projected annual pay")
            // Entschädigungen (para 24 Nr. 1 EStG) in SONSTB and in JRE4: the PAP keeps them out of the Vorsorgepauschale.
            if (plan.oneOffEntschaedigung.signum() > 0) map["SONSTENT"] = cents(plan.oneOffEntschaedigung, "Entschädigung")
            if (plan.earlierEntschaedigung.signum() > 0) map["JRE4ENT"] = cents(plan.earlierEntschaedigung, "earlier Entschädigung")
            if (plan.allowanceAnnual.signum() > 0) map["JFREIB"] = cents(plan.allowanceAnnual, "tax allowance")
        }
        return map
    }

    fun run(inputs: Map<String, String>, ruleset: Ruleset): PapTax {
        val pap = program(ruleset)
        for ((k, v) in inputs) pap.setInput(k, v)
        pap.MAIN()
        return PapTax(
            lohnsteuer = euro(pap.getOutput("LSTLZZ")),
            soli = euro(pap.getOutput("SOLZLZZ")),
            kirchensteuerBasis = euro(pap.getOutput("BK")),
            lohnsteuerOneOff = euro(pap.getOutput("STS")),
            soliOneOff = euro(pap.getOutput("SOLZS")),
            kirchensteuerBasisOneOff = euro(pap.getOutput("BKS")),
        )
    }

    private fun cents(amount: BigDecimal, what: String): String {
        val cents = amount * HUNDRED
        require(PapMath.cmp(Money.roundHalfUp(cents, 0), cents) == 0) { "$what must be whole cents" }
        return Money.roundHalfUp(cents, 0).toPlainString()
    }

    private fun euro(cents: BigDecimal): BigDecimal = cents * CENT
}
