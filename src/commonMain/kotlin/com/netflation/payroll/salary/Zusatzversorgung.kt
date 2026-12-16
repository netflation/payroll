// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.PapRound

/**
 * The rates of a Zusatzversorgungskasse (supplementary public-sector pension) as fractions of the zusatzversorgungspflichtiges
 * Entgelt. The rules behind each field are in docs/design/zusatzversorgung.md.
 *
 * - [employerUmlage]: the employer's Umlage, tax-free under para 3 Nr. 56 EStG up to its yearly limit, then flat-taxed by the
 *   employer under para 40b EStG up to [flatTaxLimitMonthly], the rest taxable pay; added to the contribution base as para 1
 *   (1) Satz 3 and 4 SvEV say when [svevAddition] is true.
 * - [employeeUmlage]: the employee's Umlage-Beitrag, withheld from taxed pay (para 16 (1) ATV); it does not change tax or
 *   contributions.
 * - [employerCapital], [employeeCapital]: contributions to a capital-funded part; both tax-free under para 3 Nr. 63 EStG
 *   (the employee's financing share counts as the employer's, BFH VI R 57/08) and contribution-free up to 4 % of the pension
 *   ceiling (para 1 (1) Satz 1 Nr. 9 SvEV), shared with any bAV the employee converts.
 * - [employerLevy]: Sanierungsgeld or a similar employer payment that is not the employee's pay (para 19 (1) Satz 1 Nr. 3
 *   Satz 2 EStG, para 17 (1) ATV). Null when the Kasse sets it per employer, so there is no single rate.
 * - [flatTaxLimitMonthly]: the monthly amount of the Umlage the tariff has the employer flat-tax (para 16 (2) ATV: 89.48 EUR,
 *   para 37 (2) ATV for VBL West: 92.03 EUR).
 */
data class ZusatzversorgungRates(
    val employerUmlage: BigDecimal,
    val employeeUmlage: BigDecimal = BigDecimal.ZERO,
    val employerCapital: BigDecimal = BigDecimal.ZERO,
    val employeeCapital: BigDecimal = BigDecimal.ZERO,
    val employerLevy: BigDecimal? = BigDecimal.ZERO,
    val flatTaxLimitMonthly: BigDecimal = Money.parse("89.48"),
    val svevAddition: Boolean = true,
) {
    init {
        for ((name, rate) in listOf("employerUmlage" to employerUmlage, "employeeUmlage" to employeeUmlage, "employerCapital" to employerCapital, "employeeCapital" to employeeCapital, "employerLevy" to (employerLevy ?: BigDecimal.ZERO))) {
            require(rate.signum() >= 0 && rate < MAX_RATE) { "$name must be a fraction from 0 to below 0.25, got ${rate.toPlainString()}" }
        }
        require(flatTaxLimitMonthly.signum() >= 0) { "flatTaxLimitMonthly must not be negative" }
        require(PapMath.cmp(Money.roundHalfUp(flatTaxLimitMonthly, 2), flatTaxLimitMonthly) == 0) { "flatTaxLimitMonthly must be whole cents" }
    }

    private companion object {
        val MAX_RATE = Money.parse("0.25")
    }
}

/** A Kasse's rates from the month [from] to the month [to], both yyyymm. */
internal data class KassePeriod(val from: Int, val to: Int, val rates: ZusatzversorgungRates)

/** A statutory share valid from [from] to [to] (yyyymm). */
internal data class LimitPeriod(val from: Int, val to: Int, val share: BigDecimal)

/**
 * A Zusatzversorgungskasse with sourced rates (contracts/zusatzversorgung). [region] is where it insures: VBL Ost
 * is for the Tarifgebiet Ost; it informs a form, the calculation does not check it. [reviewStatus] is that of the data.
 */
class ZusatzversorgungKasse internal constructor(
    val id: String,
    val name: String,
    val shortName: String,
    val region: Rechtskreis,
    val reviewStatus: String,
    internal val periods: List<KassePeriod>,
) {
    /** The rates in [year]-[month], or null when the data does not cover that month. */
    fun ratesFor(year: Int, month: Int): ZusatzversorgungRates? {
        val index = year * 100 + month
        return periods.firstOrNull { index in it.from..it.to }?.rates
    }

    /** First and last month covered, as yyyymm. */
    val firstMonth: Int get() = periods.first().from
    val lastMonth: Int get() = periods.last().to
}

/** The Kassen the engine has sourced rates for. */
object ZusatzversorgungKassen {
    val all: List<ZusatzversorgungKasse> get() = GeneratedZusatzversorgung.KASSEN

    fun byId(id: String): ZusatzversorgungKasse? = all.firstOrNull { it.id == id }

    /** The rates of Kasse [id] in [year]-[month]; an unknown Kasse or a month outside its data is an error. */
    fun rates(id: String, year: Int, month: Int): ZusatzversorgungRates {
        val kasse = byId(id) ?: throw IllegalArgumentException("unknown Zusatzversorgungskasse '$id'")
        return kasse.ratesFor(year, month)
            ?: throw IllegalArgumentException("no rates of ${kasse.shortName} for $year-${month.toString().padStart(2, '0')} (covered: ${kasse.firstMonth} to ${kasse.lastMonth})")
    }
}

/**
 * The employee's Zusatzversorgung: a Kasse from [ZusatzversorgungKassen] by [kasseId], or the [rates] of another Kasse.
 * Exactly one of the two. The zusatzversorgungspflichtiges Entgelt is the monthly gross (with the twelfth of spread one-time
 * payments) and each one-time payment marked [OneOffPayment.zusatzversorgungspflichtig].
 */
data class Zusatzversorgung(val kasseId: String? = null, val rates: ZusatzversorgungRates? = null) {
    init {
        require((kasseId == null) != (rates == null)) { "a Zusatzversorgung names either a Kasse or its rates, not both or neither" }
    }

    internal fun ratesFor(year: Int, month: Int): ZusatzversorgungRates = rates ?: ZusatzversorgungKassen.rates(kasseId!!, year, month)
}

/**
 * The Zusatzversorgung of one month (or of the one-time payments of a month), in EUR. The employee pays [employee], which comes
 * off the net. [taxableChange] and [contributionBaseChange] say how it moved the taxable pay and the contribution base; the
 * parts behind them are listed so the app can explain them.
 */
data class ZusatzversorgungResult(
    /** The Kasse, or null for rates entered by hand. */
    val kasseId: String?,
    /** The zusatzversorgungspflichtiges Entgelt the rates apply to. */
    val base: BigDecimal,
    val employeeUmlage: BigDecimal,
    val employeeCapital: BigDecimal,
    val employerUmlage: BigDecimal,
    val employerCapital: BigDecimal,
    /** Sanierungsgeld and similar; null when the Kasse has no single rate for it. */
    val employerLevy: BigDecimal?,
    /** The employer's Umlage split three ways: tax-free (para 3 Nr. 56 EStG), flat-taxed by the employer (para 40b EStG), taxable pay. */
    val umlageTaxFree: BigDecimal,
    val umlageFlatTaxed: BigDecimal,
    val umlageTaxable: BigDecimal,
    /** Both capital shares together: the tax-free part (para 3 Nr. 63 EStG) and, of it, the contribution-free part (para 1 (1) Satz 1 Nr. 9 SvEV). */
    val capitalTaxFree: BigDecimal,
    val capitalContributionFree: BigDecimal,
    /** The flat tax the employer pays on [umlageFlatTaxed]: 20 % Lohnsteuer and the Soli on it (church tax at the Land's flat rate is not included). */
    val employerFlatTax: BigDecimal,
    /** The amount para 1 (1) Satz 3 and 4 SvEV adds to the contribution base. */
    val svevAddition: BigDecimal,
    /** Signed: what the Zusatzversorgung adds to the taxable pay (negative when tax-free employee capital shares take it down). */
    val taxableChange: BigDecimal,
    /** Signed: what it adds to the contribution base. */
    val contributionBaseChange: BigDecimal,
) {
    /** What comes off the net. */
    val employee: BigDecimal get() = employeeUmlage + employeeCapital

    /** What the employer pays for it on top of the gross: Umlage, capital share, levy and flat tax. */
    val employerTotal: BigDecimal get() = employerUmlage + employerCapital + (employerLevy ?: BigDecimal.ZERO) + employerFlatTax

    /** Capital shares beyond the tax-free limit, part of the taxable pay. */
    val capitalTaxable: BigDecimal get() = employerCapital + employeeCapital - capitalTaxFree
}

/**
 * The room left under each limit for one calculation: tax-free Umlage (para 3 Nr. 56 EStG, already less what para 3 Nr. 63
 * takes), tax-free capital shares (para 3 Nr. 63), contribution-free capital shares (para 1 (1) Satz 1 Nr. 9 SvEV) and
 * flat-taxed Umlage (para 40b EStG with the tariff's limit).
 */
internal data class ZvRooms(val umlage: BigDecimal, val capital: BigDecimal, val contributionFree: BigDecimal, val flat: BigDecimal)

/** How a regular month or a month's one-time payments used the rooms; with the bAV the capital rooms are shared with. */
internal data class ZvShare(val result: ZusatzversorgungResult, val bavTaxFree: BigDecimal, val bavContributionFree: BigDecimal) {
    /** Room under para 3 Nr. 63 used, ZV and bAV together. */
    val capitalUsed: BigDecimal get() = result.capitalTaxFree + bavTaxFree
    val contributionFreeUsed: BigDecimal get() = result.capitalContributionFree + bavContributionFree
}

internal object ZusatzversorgungMath {
    private val ZERO = BigDecimal.ZERO
    private val SOLI = Money.parse("0.055")

    /** The share of the pension ceiling (West) para 3 Nr. 56 EStG leaves tax-free in [year]-[month]. */
    fun taxFreeUmlageShare(year: Int, month: Int): BigDecimal {
        val index = year * 100 + month
        return GeneratedZusatzversorgung.TAX_FREE_UMLAGE_SHARE.firstOrNull { index in it.from..it.to }?.share
            ?: throw IllegalArgumentException("no para 3 Nr. 56 EStG limit for $year-${month.toString().padStart(2, '0')}")
    }

    /** The monthly flat-tax room: the tariff's monthly amount, at most a twelfth of the statutory yearly limit. */
    fun flatRoomMonthly(rates: ZusatzversorgungRates): BigDecimal =
        minOf(rates.flatTaxLimitMonthly, PapMath.divideExact(GeneratedZusatzversorgung.FLAT_TAX_STATUTORY_ANNUAL, BigDecimal.fromInt(12)))

    private fun part(base: BigDecimal, rate: BigDecimal): BigDecimal = Money.roundHalfUp(base * rate, 2)

    /**
     * Para 1 (1) Satz 3 and 4 SvEV: of the tax-free and flat-taxed Umlage [z] of the month, up to 100 EUR count up to 2.5 % of
     * the pay they were charged on (the pay behind those 100 EUR: [cappedZ] / [rate]), the part above 100 EUR counts in full,
     * and 13.30 EUR come off. Never below zero.
     */
    fun svevAddition(z: BigDecimal, rate: BigDecimal): BigDecimal {
        if (z.signum() <= 0 || rate.signum() <= 0) return ZERO
        val cap = GeneratedZusatzversorgung.SVEV_CAP
        val capped = minOf(z, cap)
        val shareOfPay = Money.roundHalfUp(PapMath.divide(capped, rate, 10, PapRound.DOWN) * GeneratedZusatzversorgung.SVEV_SHARE, 2)
        val total = minOf(capped, shareOfPay) - GeneratedZusatzversorgung.SVEV_ALLOWANCE + maxOf(z - cap, ZERO)
        return maxOf(total, ZERO)
    }

    /**
     * The Zusatzversorgung on [base] under [rooms]. The capital shares take the para 3 Nr. 63 room first, then [bav]
     * (Entgeltumwandlung, already in [rooms] when it was paid in an earlier step); the Umlage room is less all of that
     * (para 3 Nr. 56 Satz 3 EStG). [svevBefore] is the tax-free and flat-taxed Umlage already counted in the same month (a
     * month's one-time payments come on top of its regular pay): the SvEV addition is that of the month less that of [svevBefore].
     */
    fun share(
        kasseId: String?,
        rates: ZusatzversorgungRates,
        base: BigDecimal,
        rooms: ZvRooms,
        bav: BigDecimal = ZERO,
        svevBefore: BigDecimal = ZERO,
    ): ZvShare {
        val employerUmlage = part(base, rates.employerUmlage)
        val employeeUmlage = part(base, rates.employeeUmlage)
        val employerCapital = part(base, rates.employerCapital)
        val employeeCapital = part(base, rates.employeeCapital)
        val levy = rates.employerLevy?.let { part(base, it) }

        val capital = employerCapital + employeeCapital
        val capitalTaxFree = minOf(capital, rooms.capital)
        val bavTaxFree = minOf(bav, rooms.capital - capitalTaxFree)
        val capitalContributionFree = minOf(capitalTaxFree, rooms.contributionFree)
        val bavContributionFree = minOf(bavTaxFree, rooms.contributionFree - capitalContributionFree)

        val umlageRoom = maxOf(rooms.umlage - capitalTaxFree - bavTaxFree, ZERO)
        val umlageTaxFree = minOf(employerUmlage, umlageRoom)
        val umlageFlatTaxed = minOf(employerUmlage - umlageTaxFree, rooms.flat)
        val umlageTaxable = employerUmlage - umlageTaxFree - umlageFlatTaxed

        val flatLohnsteuer = part(umlageFlatTaxed, GeneratedZusatzversorgung.FLAT_TAX_RATE)
        val flatTax = flatLohnsteuer + part(flatLohnsteuer, SOLI)

        val z = umlageTaxFree + umlageFlatTaxed
        val svev = if (rates.svevAddition) svevAddition(svevBefore + z, rates.employerUmlage) - svevAddition(svevBefore, rates.employerUmlage) else ZERO

        val result = ZusatzversorgungResult(
            kasseId = kasseId,
            base = base,
            employeeUmlage = employeeUmlage,
            employeeCapital = employeeCapital,
            employerUmlage = employerUmlage,
            employerCapital = employerCapital,
            employerLevy = levy,
            umlageTaxFree = umlageTaxFree,
            umlageFlatTaxed = umlageFlatTaxed,
            umlageTaxable = umlageTaxable,
            capitalTaxFree = capitalTaxFree,
            capitalContributionFree = capitalContributionFree,
            employerFlatTax = flatTax,
            svevAddition = svev,
            // The employee's capital share is part of the gross; what is tax-free comes off, the employer's taxable part comes on.
            taxableChange = employerCapital - capitalTaxFree + umlageTaxable,
            contributionBaseChange = employerCapital - capitalContributionFree + umlageTaxable + svev,
        )
        return ZvShare(result, bavTaxFree, bavContributionFree)
    }
}
