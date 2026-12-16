// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.tariff

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.PapRound
import com.netflation.payroll.bundledTariffAreas
import com.netflation.payroll.bundledTariffDocuments

/** How much of the full-time week someone works (§ 24 Abs. 2 Buchst. a TVöD: part-time pay is pro rata). */
sealed class WorkingTime {
    data object FullTime : WorkingTime()

    /** A share of the full-time week in percent, more than 0 and at most 100 ("75" is three quarters). */
    data class Percent(val percent: BigDecimal) : WorkingTime()

    /**
     * Individually agreed weekly hours, more than 0 and at most the regular full-time hours of the month and Tarifgebiet
     * (39, or 40 and 39.5 in the VKA's east until 2022). The voluntary increase to up to 42 hours (§ 6 Abs. 1a TVöD, from
     * 2026) is not supported yet.
     */
    data class WeeklyHours(val hours: BigDecimal) : WorkingTime()
}

/** Where someone stands in a pay table: area, Entgeltgruppe ("E 9b", "S 8b", "P 8"), Stufe and working time. */
data class TariffPosition(
    val area: TariffArea,
    val group: String,
    val step: Int,
    val workingTime: WorkingTime = WorkingTime.FullTime,
    val tarifgebiet: Tarifgebiet = Tarifgebiet.WEST,
)

/** The monthly pay of a position in a month: the table it comes from, the full-time amount and the pro-rata amount. */
data class MonthlyTariffPay(
    val position: TariffPosition,
    val month: TariffMonth,
    val table: TariffTable,
    /** Regular weekly hours of a full-time employee in this month and Tarifgebiet. */
    val regularWeeklyHours: BigDecimal,
    /** The table's amount (full time). */
    val fullTimeAmount: BigDecimal,
    /** The amount for the working time, rounded half up to the cent (§ 24 Abs. 4 TVöD); equals [fullTimeAmount] at full time. */
    val amount: BigDecimal,
)

/**
 * The Jahressonderzahlung of a year (§ 20 TVöD), paid with the pay for November.
 *
 * Simplification: § 20 takes the average monthly pay of July, August and September (without overtime and performance
 * pay) and the Entgeltgruppe on 1 September. Here the base is the table pay of the position in September ([baseMonth]),
 * which is that average whenever group, Stufe and hours do not change from July to September; no table of 2024 to 2026
 * changes within those months. Allowances (Zulagen), the reduction by a twelfth per month without pay (§ 20 Abs. 4) and
 * the start after 30 September (§ 20 Abs. 3 Satz 3) are not modelled.
 */
data class JahressonderzahlungResult(
    val year: Int,
    val baseMonth: TariffMonth,
    val paidIn: TariffMonth,
    /** The monthly pay it is a share of: [MonthlyTariffPay.amount] in [baseMonth]. */
    val base: BigDecimal,
    /** The rate of the group band in that year and sector (0.85 is 85 %). */
    val bandRate: BigDecimal,
    /** Tarifgebiet Ost: the factor applied to [bandRate] in that year, or null. */
    val eastFactor: BigDecimal?,
    /** [bandRate] times [eastFactor]. */
    val rate: BigDecimal,
    /** [base] times [rate], rounded half up to the cent. */
    val amount: BigDecimal,
    val sources: List<TariffSource>,
)

/**
 * The next Stufe: reached on the day the Stufenlaufzeit ends and paid from the first day of that month (§ 17 Abs. 1
 * TVöD), so [from] is the month. [pay] and [increase] come from the table valid in [from]; both are null when no table
 * covers that month yet. [increase] is the step's own effect (next Stufe minus current Stufe in the same table), not a
 * general raise.
 */
data class NextStep(val step: Int, val from: TariffMonth, val pay: MonthlyTariffPay?, val increase: BigDecimal?)

/**
 * The TVöD pay tables: catalog, monthly pay, Jahressonderzahlung and the next Stufe. Data: contracts/tariffs.
 *
 * Every month must lie in a table and on or before the area's [TariffAreaData.coveredUntil], otherwise
 * [TariffNotCoveredException]; there is no fallback to the nearest table.
 */
object Tariffs {
    val areas: List<TariffAreaData> get() = bundledTariffAreas()

    /** The archived primary sources by id. */
    val documents: Map<String, TariffDocument> get() = bundledTariffDocuments()

    fun area(area: TariffArea): TariffAreaData = areas.first { it.area == area }

    /** The table valid in [month]. */
    fun table(area: TariffArea, month: TariffMonth): TariffTable {
        val data = area(area)
        if (month > data.coveredUntil) {
            throw TariffNotCoveredException(
                "${area.id}: $month is after ${data.coveredUntil}, the last month the tables are known for (a new tariff round may change them)",
            )
        }
        return data.tables.firstOrNull { it.covers(month) }
            ?: throw TariffNotCoveredException("${area.id}: no table covers $month (the first starts ${data.coveredFrom})")
    }

    /** Regular weekly hours of a full-time employee (§ 6 Abs. 1 TVöD). */
    fun weeklyHours(area: TariffArea, month: TariffMonth, tarifgebiet: Tarifgebiet = Tarifgebiet.WEST): BigDecimal {
        table(area, month)
        val rule = area(area).weeklyHours.single { it.applies(month, tarifgebiet) }
        return Money.parse(rule.hours)
    }

    fun monthly(position: TariffPosition, month: TariffMonth): MonthlyTariffPay {
        val data = area(position.area)
        if (position.group !in data.groups) throw UnknownTariffGroupException(position.area, position.group)
        if (position.step !in 1..6) throw TariffInputException("Stufe ${position.step} is not 1 to 6")
        val table = table(position.area, month)
        val full = table.amount(position.group, position.step)
            ?: throw EmptyTariffCellException(position.area, position.group, position.step)
        val regular = weeklyHours(position.area, month, position.tarifgebiet)
        val amount = when (val wt = position.workingTime) {
            WorkingTime.FullTime -> full
            is WorkingTime.Percent -> {
                if (wt.percent <= BigDecimal.ZERO || wt.percent > HUNDRED) throw TariffInputException("working time ${wt.percent.toPlainString()} % is not above 0 and at most 100")
                proRata(full, wt.percent, HUNDRED)
            }
            is WorkingTime.WeeklyHours -> {
                if (wt.hours <= BigDecimal.ZERO || wt.hours > regular) {
                    throw TariffInputException("${wt.hours.toPlainString()} weekly hours are not above 0 and at most the regular ${regular.toPlainString()}")
                }
                proRata(full, wt.hours, regular)
            }
        }
        return MonthlyTariffPay(position, month, table, regular, full, amount)
    }

    /** The Jahressonderzahlung for [year] (see [JahressonderzahlungResult] for what is simplified). */
    fun jahressonderzahlung(position: TariffPosition, year: Int, sector: JszSector = JszSector.GENERAL): JahressonderzahlungResult {
        val data = area(position.area)
        val baseMonth = TariffMonth(year, 9)
        val base = monthly(position, baseMonth).amount
        val rule = data.jszRules.firstOrNull { r ->
            year >= r.fromYear && (r.toYear == null || year <= r.toYear) && (r.sector == null || r.sector == sector)
        } ?: throw TariffNotCoveredException("${position.area.id}: no Jahressonderzahlung rule for $year")
        val band = rule.bands.single { position.group in it.groups }
        val bandRate = Money.parse(band.rate)
        val east = if (position.tarifgebiet == Tarifgebiet.EAST) {
            data.eastFactors.firstOrNull { it.year == year && (it.groups == null || position.group in it.groups) }
        } else {
            null
        }
        val eastFactor = east?.let { Money.parse(it.factor) }
        val rate = if (eastFactor == null) bandRate else bandRate.multiply(eastFactor)
        return JahressonderzahlungResult(
            year = year,
            baseMonth = baseMonth,
            paidIn = TariffMonth(year, 11),
            base = base,
            bandRate = bandRate,
            eastFactor = eastFactor,
            rate = rate,
            amount = Money.roundHalfUp(base.multiply(rate), 2),
            sources = rule.sources + (east?.sources ?: emptyList()),
        )
    }

    /**
     * The next Stufe for someone in [TariffPosition.step] since [inStepSince] (the month the current Stufe began), or null in
     * the last Stufe.
     *
     * The rule is the one valid when the Stufe began. Where a newer rule takes effect before that rule's date (the SuE moved
     * to the general Stufenlaufzeiten on 1 October 2024), the newer rule's date counts, but never earlier than the day it took
     * effect: § 28e TVÜ-VKA moved those who had already served the new time to the next Stufe on 1 October 2024.
     * Performance-based shortening or extension (§ 17 Abs. 2), breaks (§ 17 Abs. 3) and the SuE's Fallgruppe exceptions of
     * § 28e Abs. 2 TVÜ-VKA are not modelled.
     */
    fun nextStep(position: TariffPosition, inStepSince: TariffMonth): NextStep? {
        val data = area(position.area)
        if (position.group !in data.groups) throw UnknownTariffGroupException(position.area, position.group)
        if (position.step !in 1..6) throw TariffInputException("Stufe ${position.step} is not 1 to 6")
        if (position.step in (data.emptySteps[position.group] ?: emptySet())) {
            throw EmptyTariffCellException(position.area, position.group, position.step)
        }
        if (position.step == 6) return null
        val rules = data.stepRules.filter { position.group in it.groups }.sortedBy { it.validFrom }
        val first = rules.firstOrNull { it.applies(inStepSince, position.group) }
            ?: throw TariffNotCoveredException("${position.area.id}: no Stufenlaufzeit known for ${position.group} in $inStepSince (rules start ${rules.first().validFrom})")
        val next = position.step + 1
        var from = inStepSince.plusMonths(12 * first.yearsInPreviousStep.getValue(next))
        for (later in rules.filter { it.validFrom > inStepSince }) {
            if (from < later.validFrom) break
            val underLater = inStepSince.plusMonths(12 * later.yearsInPreviousStep.getValue(next))
            from = maxOf(underLater, later.validFrom)
        }
        val covered = from <= data.coveredUntil && from >= data.coveredFrom
        if (!covered) return NextStep(next, from, null, null)
        val pay = monthly(position.copy(step = next), from)
        val now = monthly(position, from)
        return NextStep(next, from, pay, pay.amount.subtract(now.amount))
    }

    private val HUNDRED = BigDecimal.fromInt(100)

    /** [full] times [numerator] / [denominator], rounded half up to the cent once at the end (§ 24 Abs. 4 TVöD). */
    private fun proRata(full: BigDecimal, numerator: BigDecimal, denominator: BigDecimal): BigDecimal =
        Money.roundHalfUp(PapMath.divide(full.multiply(numerator), denominator, 6, PapRound.DOWN), 2)
}
