// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.ruleset

import com.netflation.payroll.bundledPreviousYearRulesets
import com.netflation.payroll.bundledRulesets

/** The requested date or id has no ruleset. Callers must surface this; there is no fallback. */
class UnsupportedRulesetException(message: String) : IllegalArgumentException(message)

/**
 * Selects rulesets. A date after the newest
 * enacted ruleset's year or before the oldest one is rejected instead of
 * falling back to the latest ruleset.
 *
 * A registry made with [withPreview] also selects the proposed rulesets of the [previewYears] by date: the next year is offered as a preview, labelled, before its rules are law. Every other registry, the
 * [bundled] one included, selects enacted rulesets only.
 */
class RulesetRegistry internal constructor(
    rulesets: List<Ruleset>,
    private val preview: Boolean = false,
    /** Enacted rulesets only for [forDecember], never selected by date (see bundledPreviousYearRulesets). */
    private val decemberOnly: List<Ruleset> = emptyList(),
) {
    private val all: List<Ruleset> = rulesets.sortedWith(compareBy({ it.year }, { it.validFromMonth }))

    init {
        require(all.map { it.id }.toSet().size == all.size) { "duplicate ruleset ids" }
        val keys = all.map { it.year to it.validFromMonth }
        require(keys.toSet().size == keys.size) { "two rulesets share a year and start month" }
    }

    /** Years that have at least one enacted ruleset, ascending. */
    val supportedYears: List<Int>
        get() = all.filter { it.status == RulesetStatus.ENACTED }.map { it.year }.distinct()

    /**
     * The year after the newest enacted one, when it has a proposed ruleset (so at most one year). A proposed ruleset for a
     * year that has enacted rules (a revision not yet law), or further ahead, is never a preview.
     */
    val previewYears: List<Int>
        get() {
            val newest = supportedYears.lastOrNull() ?: return emptyList()
            return all.filter { it.status == RulesetStatus.PROPOSED && it.year == newest + 1 }.map { it.year }.distinct()
        }

    /**
     * The ruleset in force in [year]-[month]: the enacted one, or in a [withPreview] registry the proposed one of a
     * preview year. Draft rulesets are never returned.
     */
    fun forDate(year: Int, month: Int): Ruleset {
        require(month in 1..12) { "month must be 1..12, got $month" }
        val candidates = if (preview && year in previewYears) {
            all.filter { it.status == RulesetStatus.PROPOSED }
        } else {
            all.filter { it.status == RulesetStatus.ENACTED }
        }
        val inYear = candidates.filter { it.year == year }
        val match = inYear.lastOrNull { it.validFromMonth <= month }
        return match ?: throw UnsupportedRulesetException(
            "No enacted ruleset for $year-${month.toString().padStart(2, '0')}. Supported years: $supportedYears",
        )
    }

    /**
     * The enacted ruleset of December [year], the last pay period of a year: where the Maerzklausel (para 23a (4) SGB IV) charges
     * a one-time payment of January to March of the next year. Also found among the rulesets a build carries for this alone.
     */
    fun forDecember(year: Int): Ruleset =
        all.lastOrNull { it.status == RulesetStatus.ENACTED && it.year == year }
            ?: decemberOnly.lastOrNull { it.status == RulesetStatus.ENACTED && it.year == year }
            ?: throw UnsupportedRulesetException(
                "No enacted ruleset for $year-12, where the Maerzklausel charges a one-time payment of January to March ${year + 1}. Supported years: $supportedYears",
            )

    /** The same rulesets, also selecting the proposed rulesets of the [previewYears] by date. */
    fun withPreview(): RulesetRegistry = if (preview) this else previewView

    private val previewView: RulesetRegistry by lazy { RulesetRegistry(all, preview = true, decemberOnly = decemberOnly) }

    /** Looks up any ruleset, including proposed ones, by exact id (explicit selection only). */
    fun byId(id: String): Ruleset =
        all.firstOrNull { it.id == id } ?: throw UnsupportedRulesetException("Unknown ruleset id: $id")

    companion object {
        /** The rulesets bundled with this build. */
        val bundled: RulesetRegistry by lazy { RulesetRegistry(bundledRulesets(), decemberOnly = bundledPreviousYearRulesets()) }

        /** A registry of other rulesets, for tests of the modules that use the engine (a proposed next year, a revision). */
        fun of(rulesets: List<Ruleset>): RulesetRegistry = RulesetRegistry(rulesets)
    }
}
