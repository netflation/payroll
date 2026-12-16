// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.social

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.ruleset.RulesetRegistry

/**
 * Which Jahresarbeitsentgeltgrenze decides (para 6 (1) Nr. 1 SGB V). [GENERAL]: para 6 (6), everyone else. [SPECIAL_2002]: the lower
 * limit of para 6 (7) for an employee who on 31 December 2002 was free of compulsory health insurance because the pay exceeded
 * the limit then in force, and was privately insured in a substitutive (full) insurance; it holds in that job and every later
 * one, also after a spell of compulsory insurance in between. Privately insured on that day for another reason (as a civil
 * servant, self-employed) does not count (GKV-Spitzenverband, Grundsätzliche Hinweise of 20 March 2019, no. 3).
 */
enum class HealthLimitKind { GENERAL, SPECIAL_2002 }

/**
 * A one-time payment of the year, for the regular yearly pay. [regular]: expected with near certainty at least once a year, by
 * contract, collective agreement, oral agreement or company custom (a contractual Weihnachtsgeld or Urlaubsgeld), or the
 * guaranteed minimum of a variable payment. Not regular: a variable or performance-related payment whose granting or amount is
 * uncertain (a bonus on the year's result), overtime pay, and a payment waived in advance. The caller decides; the engine cannot
 * see a payment's legal basis. Source: GKV-Spitzenverband, Grundsätzliche Hinweise of 20 March 2019, no. 2.2 and 2.3.
 */
data class AnnualOneOff(val amount: BigDecimal, val regular: Boolean) {
    init {
        require(amount >= BigDecimal.ZERO) { "a one-time payment is not negative" }
    }
}

/**
 * The regular yearly pay against the applicable limit. [exceedsLimit] is true only above the limit: pay exactly at it is not
 * above ("übersteigt", para 6 (1) Nr. 1 SGB V; the circular's footnote 1 to no. 5 counts it as below). [margin] is
 * [regularAnnualPay] minus [limitAnnual]: positive above, zero or negative at or below.
 */
data class HealthLimitCheck(
    /** The ruleset the limit came from. */
    val rulesetId: String,
    val limitKind: HealthLimitKind,
    val limitAnnual: BigDecimal,
    /** Twelve times the monthly pay plus [regularOneOffs]. */
    val regularAnnualPay: BigDecimal,
    /** The one-time payments counted. */
    val regularOneOffs: BigDecimal,
    /** The one-time payments left out as not regular. */
    val ignoredOneOffs: BigDecimal,
    val exceedsLimit: Boolean,
    val margin: BigDecimal,
)

/**
 * Whether an employee's pay is above the Jahresarbeitsentgeltgrenze, which decides compulsory health insurance (para 6 (1) Nr. 1
 * SGB V) and with it the care insurance. A pure test of figures: it changes nothing in [com.netflation.payroll.salary.SalaryCalculator].
 * Sources: para 6 and 8 SGB V and the GKV-Spitzenverband's Grundsätzliche Hinweise of 20 March 2019; the limits of each year
 * in the rulesets, checked against the Sozialversicherungs-Rechengrößen-Verordnung.
 *
 * What the sources settle and the caller has to apply:
 * - The regular yearly pay is the current monthly pay times twelve, whatever the calendar, plus the regular one-time payments
 *   ([AnnualOneOff]); a known future raise or cut counts only from the day it applies (circular no. 2.5). Family supplements are
 *   left out by law (para 6 (1) Nr. 1, second half); the engine's input has none.
 * - Falling to or below the limit ends the freedom at once, from the day the lower pay applies, not at the end of the year
 *   (circular no. 5.1). A cut of up to about three months, Kurzarbeit and a stufenweise Wiedereingliederung leave the status as
 *   it is. Rising above ends compulsory insurance only at the end of the calendar year, and only if the pay also exceeds the next
 *   year's limit (para 6 (4) SGB V).
 * - Two ways to stay private although the pay is at or below the limit, which depend on the person's history and are not
 *   decided here: liable from age 55 without statutory insurance in the five years before (para 6 (3a) SGB V), and the
 *   exemption on application within three months when hours are cut to half or less of comparable full-time staff after five
 *   years above the limit (para 8 (1) Nr. 3 and (2) SGB V; never revocable). It applies to employees, not to civil servants
 *   (para 6 (1) Nr. 2) or students in a job (Nr. 3).
 */
object HealthInsuranceLimit {
    /**
     * [monthlyGross] is the regular monthly pay of [year]-[month]; the limit is that of the ruleset in force then (the limits are
     * yearly). [freeAndPrivateOn31Dec2002] chooses [HealthLimitKind.SPECIAL_2002]. Unsupported dates throw, as everywhere.
     */
    fun check(
        year: Int,
        month: Int,
        monthlyGross: BigDecimal,
        oneOffs: List<AnnualOneOff> = emptyList(),
        freeAndPrivateOn31Dec2002: Boolean = false,
        registry: RulesetRegistry = RulesetRegistry.bundled,
    ): HealthLimitCheck {
        require(monthlyGross >= BigDecimal.ZERO) { "the monthly pay is not negative" }
        val ruleset = registry.forDate(year, month)
        val kind = if (freeAndPrivateOn31Dec2002) HealthLimitKind.SPECIAL_2002 else HealthLimitKind.GENERAL
        val limit = if (kind == HealthLimitKind.SPECIAL_2002) ruleset.social.healthJaegSpecialAnnual else ruleset.social.healthJaegAnnual
        val regular = oneOffs.filter { it.regular }.fold(BigDecimal.ZERO) { sum, p -> sum + p.amount }
        val ignored = oneOffs.filter { !it.regular }.fold(BigDecimal.ZERO) { sum, p -> sum + p.amount }
        val pay = monthlyGross * BigDecimal.fromInt(12) + regular
        return HealthLimitCheck(
            rulesetId = ruleset.id,
            limitKind = kind,
            limitAnnual = limit,
            regularAnnualPay = pay,
            regularOneOffs = regular,
            ignoredOneOffs = ignored,
            exceedsLimit = pay > limit,
            margin = pay - limit,
        )
    }
}
