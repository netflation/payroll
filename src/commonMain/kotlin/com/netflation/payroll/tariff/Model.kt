// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.tariff

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money

// The data model of the TVöD pay tables. The data itself is GeneratedTariffs.kt (from
// contracts/tariffs); the calculations are in Tariffs.kt. Nothing here depends on salary/: the app core
// maps a TariffPosition to the gross of a SalaryInput and the Jahressonderzahlung to a one-off in November.

/** A pay-scale area: one Anlage of the TVöD. [id] is the contract's area id. */
enum class TariffArea(val id: String) {
    /** Anlage A (Bund): employees of the federal government. */
    BUND("tvoed-bund"),

    /** Anlage A (VKA): the general table of the municipalities. */
    VKA("tvoed-vka"),

    /** Anlage C (VKA): Sozial- und Erziehungsdienst, groups S 2 to S 18. */
    SUE("tvoed-sue"),

    /** Anlage E (VKA): Pflegedienst in hospitals and care homes, groups P 5 to P 16. */
    P("tvoed-p");

    companion object {
        fun fromId(id: String): TariffArea = entries.firstOrNull { it.id == id } ?: throw TariffInputException("unknown tariff area '$id'")
    }
}

/** The Tarifgebiet: until 2022 the east had longer hours (VKA) and a lower Jahressonderzahlung. The tables are the same. */
enum class Tarifgebiet { WEST, EAST }

/**
 * Where a VKA employee works, as far as the Jahressonderzahlung differs from 2026 on: [HOSPITAL_CARE] is the TVöD-K and
 * TVöD-B (hospitals, care homes), [GENERAL] every other special part (Verwaltung, Sparkassen, Entsorgung, Flughäfen, ...).
 */
enum class JszSector { GENERAL, HOSPITAL_CARE }

/** A calendar month. Tables, Stufen and the Jahressonderzahlung all change on the first of a month. */
data class TariffMonth(val year: Int, val month: Int) : Comparable<TariffMonth> {
    init {
        require(month in 1..12) { "month $month is not 1 to 12" }
    }

    override fun compareTo(other: TariffMonth): Int = compareValuesBy(this, other, { it.year }, { it.month })

    fun plusMonths(n: Int): TariffMonth {
        val index = year * 12 + (month - 1) + n
        return TariffMonth(index / 12, index % 12 + 1)
    }

    /** yyyy-MM, the form of the salary contract's `period`. */
    override fun toString(): String = "$year-${month.toString().padStart(2, '0')}"

    companion object {
        private val FORMAT = Regex("^([0-9]{4})-(0[1-9]|1[0-2])$")

        fun parse(text: String): TariffMonth {
            val m = FORMAT.matchEntire(text) ?: throw TariffInputException("'$text' is not a month (yyyy-MM)")
            return TariffMonth(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
    }
}

/** A page of an archived primary source and the provision it holds. */
data class TariffSource(val documentId: String, val page: Int, val clause: String?)

/** An archived primary source: who published it, its title and date, where it was read and the hash of the archived copy. */
data class TariffDocument(
    val id: String,
    val party: String,
    val title: String,
    val date: String,
    val url: String,
    /** The Wayback Machine capture (timestamp) the copy was taken from, or null when the party still publishes it. */
    val wayback: String?,
    val sha256: String,
)

/** One pay table: valid from the first day of [validFrom] to the last day of [validTo] (null: until replaced). */
class TariffTable internal constructor(
    val id: String,
    val area: TariffArea,
    val validFrom: TariffMonth,
    val validTo: TariffMonth?,
    val source: TariffSource,
    /** Other prints of the same table by a party, found identical cell for cell. */
    val agreeingSources: List<TariffSource>,
    private val cells: Map<String, List<String?>>,
) {
    fun covers(month: TariffMonth): Boolean = month >= validFrom && (validTo == null || month <= validTo)

    /** The monthly full-time amount of [group] and [step], or null for a cell the table leaves empty. */
    fun amount(group: String, step: Int): BigDecimal? {
        val row = cells[group] ?: throw UnknownTariffGroupException(area, group)
        if (step !in 1..6) throw TariffInputException("Stufe $step is not 1 to 6")
        return row[step - 1]?.let(Money::parse)
    }
}

/** Regular weekly hours of a full-time employee in a period; [tarifgebiet] null means both. */
internal class HoursRule(
    val validFrom: TariffMonth,
    val validTo: TariffMonth?,
    val tarifgebiet: Tarifgebiet?,
    val hours: String,
    val sources: List<TariffSource>,
) {
    fun applies(month: TariffMonth, gebiet: Tarifgebiet): Boolean =
        month >= validFrom && (validTo == null || month <= validTo) && (tarifgebiet == null || tarifgebiet == gebiet)
}

/** Stufenlaufzeiten of [groups] in a period: the entry step and the years in the previous step for each later step. */
internal class StepRule(
    val validFrom: TariffMonth,
    val validTo: TariffMonth?,
    val groups: Set<String>,
    val entryStep: Int,
    val yearsInPreviousStep: Map<Int, Int>,
    val sources: List<TariffSource>,
) {
    fun applies(month: TariffMonth, group: String): Boolean =
        group in groups && month >= validFrom && (validTo == null || month <= validTo)
}

/** Jahressonderzahlung rates for the years [fromYear] to [toYear] (null: open); [sector] null means every sector. */
internal class JszRule(
    val fromYear: Int,
    val toYear: Int?,
    val sector: JszSector?,
    val bands: List<JszBand>,
    val sources: List<TariffSource>,
)

internal class JszBand(val groups: Set<String>, val rate: String)

/** Tarifgebiet Ost: the rate times [factor] in [year], for [groups] (null: all). */
internal class EastFactor(val year: Int, val factor: String, val groups: Set<String>?, val sources: List<TariffSource>)

/** Everything about one area, as generated from its contract file. */
class TariffAreaData internal constructor(
    val area: TariffArea,
    val name: String,
    val title: String,
    /** True once a person other than the author has checked the file against the sources. */
    val reviewed: Boolean,
    /** The last month the data is known to hold (§ 39 Abs. 3 TVöD: the tables can be terminated from then on). */
    val coveredUntil: TariffMonth,
    val coveredUntilSource: TariffSource,
    /** The Entgeltgruppen in the order of the Entgeltordnung, lowest first. */
    val groups: List<String>,
    /** Group -> the Stufen its tables leave empty (the same in every table): E 1 Stufe 1, P 7 to P 16 Stufe 1. */
    val emptySteps: Map<String, Set<Int>>,
    /** The sectors whose Jahressonderzahlung differs; empty when it is the same everywhere. */
    val sectors: Set<JszSector>,
    internal val weeklyHours: List<HoursRule>,
    val stepRulesMonth: TariffSource,
    val rounding: TariffSource,
    internal val stepRules: List<StepRule>,
    internal val jszRules: List<JszRule>,
    internal val eastFactors: List<EastFactor>,
    /** The tables in date order, without gaps. */
    val tables: List<TariffTable>,
) {
    /** The first month any table covers. */
    val coveredFrom: TariffMonth get() = tables.first().validFrom
}

/** Something is wrong with a request: an unknown area, group or step, a working time out of range. */
open class TariffInputException(message: String) : IllegalArgumentException(message)

/** [group] is not a group of [area]. */
class UnknownTariffGroupException(val area: TariffArea, val group: String) :
    TariffInputException("'$group' is not an Entgeltgruppe of ${area.id}")

/** The table leaves this cell empty (E 1 Stufe 1, P 7 to P 16 Stufe 1): nobody is paid in it. */
class EmptyTariffCellException(val area: TariffArea, val group: String, val step: Int) :
    TariffInputException("${area.id} $group has no Stufe $step")

/**
 * No table covers the month (before the first one, or after the data's coveredUntil). Never answered with the nearest
 * table: a new round usually changes the pay retroactively, so a guess would be a wrong number that looks right.
 */
class TariffNotCoveredException(message: String) : IllegalArgumentException(message)
