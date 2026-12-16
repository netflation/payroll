// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.ruleset

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.PapRound

/*
 * The extras an employer can give on top of the pay, as two things that are
 * never mixed up:
 *
 * - [ExtraLimit]: the legal limit of one extra in one calendar year, generated from contracts/extras/tax-free-extras.json
 *   (schema /2), each value read back from its archived source (EStG, SvEV and its amending ordinances, SolZG, the
 *   Lohnsteuer-Richtlinien in the BMF's Lohnsteuer-Handbuch, the Deutschlandticket's price as an example);
 * - [EmployerExtra]: what the employer really gives, an amount (and a count of meals), with a stable text form.
 *
 * [TaxFreeExtras.split] puts the two together: the part that is free, the part the employer taxes at the flat rate, and the part
 * that is pay. The engine does not add an extra to [com.netflation.payroll.salary.SalaryInput]; the caller adds the pay part.
 */

/** The extras the data describes, by a stable [code] (the data's `id`, the text form's first field). */
enum class ExtraId(val code: String) {
    Voucher("voucher"),
    Meals("meals"),
    Jobticket("jobticket"),
    Internet("internet"),
    Health("health"),
    Kita("kita"),
    Recreation("recreation"),
    Charging("charging"),
    Devices("devices"),
    Discount("discount"),
    ;

    companion object {
        fun of(code: String): ExtraId? = entries.firstOrNull { it.code == code }
    }
}

/** What happens to an amount above the limit. */
enum class LimitKind {
    /** One cent more makes the whole amount pay (the voucher, § 8 Abs. 2 Satz 11 EStG; the Erholungsbeihilfe's flat rate). */
    Freigrenze,

    /** Only the part above is pay (Gesundheitsförderung, § 3 Nr. 34 EStG; the Rabattfreibetrag, § 8 Abs. 3 EStG). */
    Freibetrag,

    /** The flat rate without proof of the cost; above it the employee proves the cost and it stays at the flat rate (Internet, R 40.2 Abs. 5 LStR). */
    WithoutProof,

    /**
     * A meal subsidy is valued at the meal's Sachbezugswert while it exceeds it by no more than the top-up (R 8.1 Abs. 7 Nr. 4
     * LStR); above, at its whole value, which R 40.2 Abs. 1 Satz 2 bars from the flat rate: all of it is pay.
     */
    MealValuation,

    /** No euro limit (Jobticket, Kita: up to the cost; charging and devices at work). */
    None,
}

/** The period of an extra's amounts: a month's, a year's or one meal's. */
enum class ExtraPeriod { Month, Year, Meal }

/** What the employer's flat-rate Lohnsteuer (§ 40 Abs. 2 EStG) applies to: nothing (free outright), the whole amount, a meal's Sachbezugswert. */
enum class FlatRateOn { None, Amount, MealValue }

/** The parts of the salary's data a limit depends on: a spouse (the tax classes of a married person) and the children. */
data class ExtraHousehold(val married: Boolean = false, val children: Int = 0)

/**
 * The legal limit of [extra] in [year]: the official [term] and its legal [basis]; the limit's [kind] and the [period] of its
 * amounts; the [amount] (null for a meal's valuation limit and for none), with the Erholungsbeihilfe's [spouse] and [perChild]
 * parts; for the meals the Sachbezugswert [mealValue], the [topUp] above it and the meals a month without tracking absence days
 * ([countWithoutTracking]); what the flat rate applies to ([flatRate]); and where there is no limit an [example] amount (the
 * Deutschlandticket's price), never a limit.
 */
data class ExtraLimit(
    val extra: ExtraId,
    val year: Int,
    val term: String,
    val basis: String,
    val kind: LimitKind,
    val period: ExtraPeriod,
    val flatRate: FlatRateOn,
    val amount: BigDecimal?,
    val spouse: BigDecimal? = null,
    val perChild: BigDecimal? = null,
    val mealValue: BigDecimal? = null,
    val topUp: BigDecimal? = null,
    val countWithoutTracking: Int? = null,
    val example: BigDecimal? = null,
) {
    /**
     * The limit for [household], in the [period]'s amount: the amount, plus the spouse's part for a married person and a child's
     * part for each child; a meal's Sachbezugswert plus the top-up; null without a limit.
     */
    fun cap(household: ExtraHousehold = ExtraHousehold()): BigDecimal? = when (kind) {
        LimitKind.None -> null
        LimitKind.MealValuation -> mealValue!! + topUp!!
        else -> amount!! +
            (if (household.married) spouse ?: BigDecimal.ZERO else BigDecimal.ZERO) +
            (perChild ?: BigDecimal.ZERO) * BigDecimal.fromInt(household.children)
    }
}

/** The limits of one calendar [year], with the flat rate of § 40 Abs. 2 EStG and the Soli on it (§ 4 SolZG). */
data class ExtrasYear(
    val year: Int,
    val flatTaxRate: BigDecimal,
    val solidarityRate: BigDecimal,
    val limits: List<ExtraLimit>,
) {
    fun of(extra: ExtraId): ExtraLimit = limits.first { it.extra == extra }
}

/**
 * What the employer gives with [extra]: the [amount] in the period of its limit (a month's, a year's, or the value of one meal)
 * and, for the meals, the [count] a month (1 for the others). Storable as [text] („meals:6.50:15“), read back by [parse].
 */
data class EmployerExtra(val extra: ExtraId, val amount: BigDecimal, val count: Int = 1) {
    val text: String get() = "${extra.code}:${amount.toStringExpanded()}:$count"

    companion object {
        private val DECIMAL = Regex("""\d{1,7}(\.\d{1,2})?""")

        /** The extra [text] names, or null when the text is not one (an unknown extra, a broken amount or count). */
        fun parse(text: String): EmployerExtra? {
            val parts = text.split(':')
            if (parts.size != 3) return null
            val extra = ExtraId.of(parts[0]) ?: return null
            if (!DECIMAL.matches(parts[1])) return null
            val count = parts[2].toIntOrNull()?.takeIf { it in 0..99 } ?: return null
            return EmployerExtra(extra, Money.parse(parts[1]), count)
        }
    }
}

/**
 * What the employer gives, a month, split in three: [free] (no tax, no contributions), [flatRate] (taxed by the employer at the
 * flat rate, free of contributions; the employee pays nothing on it) and [pay] (part of the gross, with tax and contributions).
 */
data class ExtraSplit(val free: BigDecimal, val flatRate: BigDecimal, val pay: BigDecimal) {
    val total: BigDecimal get() = free + flatRate + pay
}

object TaxFreeExtras {
    private val TWELVE = BigDecimal.fromInt(12)

    val years: List<ExtrasYear> get() = GeneratedTaxFreeExtras.years

    /** The limits of [year], or of the latest year before it the engine carries; null before the first. */
    fun forYear(year: Int): ExtrasYear? = GeneratedTaxFreeExtras.years.lastOrNull { it.year <= year }

    /** [amount] of [period] as a month's, to the cent: a year's a twelfth, a meal's times [count]. */
    fun monthly(amount: BigDecimal, period: ExtraPeriod, count: Int = 1): BigDecimal = when (period) {
        ExtraPeriod.Month -> amount
        ExtraPeriod.Year -> Money.roundHalfUp(PapMath.divide(amount, TWELVE, 6, PapRound.DOWN), 2)
        ExtraPeriod.Meal -> Money.roundHalfUp(amount * BigDecimal.fromInt(count), 2)
    }

    /** What [given] is worth a month by its [limit]'s period. */
    fun monthly(given: EmployerExtra, limit: ExtraLimit): BigDecimal = monthly(given.amount, limit.period, given.count)

    /**
     * Splits [given] (a month's worth) by its [limit] for [household]. Within the limit, or without one: free, or at the flat
     * rate as [ExtraLimit.flatRate] says (a meal: its Sachbezugswert, or the voucher's value when lower, at the flat rate, the
     * rest up to the top-up free). Above it: a Freigrenze and a meal above its valuation limit are pay as a whole; a Freibetrag
     * only the part above; the Internet subsidy stays at the flat rate (with proof of the cost).
     */
    fun split(given: EmployerExtra, limit: ExtraLimit, household: ExtraHousehold = ExtraHousehold()): ExtraSplit {
        require(given.extra == limit.extra) { "${given.extra} is not ${limit.extra}" }
        val value = monthly(given, limit)
        val cap = limit.cap(household)
        val above = cap != null && given.amount > cap
        val pay = when {
            !above -> BigDecimal.ZERO
            limit.kind == LimitKind.Freigrenze || limit.kind == LimitKind.MealValuation -> value
            limit.kind == LimitKind.Freibetrag -> monthly(given.amount - cap!!, limit.period, given.count)
            else -> BigDecimal.ZERO
        }
        val rest = value - pay
        if (rest.signum() <= 0) return ExtraSplit(BigDecimal.ZERO, BigDecimal.ZERO, value)
        val flat = when (limit.flatRate) {
            FlatRateOn.None -> BigDecimal.ZERO
            FlatRateOn.Amount -> rest
            FlatRateOn.MealValue -> {
                val each = if (given.amount < limit.mealValue!!) given.amount else limit.mealValue
                Money.roundHalfUp(each * BigDecimal.fromInt(given.count), 2)
            }
        }
        return ExtraSplit(rest - flat, flat, pay)
    }

    /**
     * What the free and the flat-rate parts of [split] cost the employer a month: their value, and on the flat-rate part the
     * flat-rate Lohnsteuer and the Soli on it ([year]'s rates). Leaves out the church tax on the flat rate (it differs by Land and
     * falls away when the employee shows no membership) and the Umlagen. The pay part costs what the engine says for the gross.
     */
    fun employerCost(split: ExtraSplit, year: ExtrasYear): BigDecimal {
        val tax = Money.roundHalfUp(split.flatRate * year.flatTaxRate, 2)
        val soli = Money.roundHalfUp(tax * year.solidarityRate, 2)
        return split.free + split.flatRate + tax + soli
    }
}
