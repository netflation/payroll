// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.UnsupportedRulesetException

/**
 * Wunschnetto: the gross a desired monthly net pay needs, found by bisection on the real calculation, so every rule
 * the forward engine applies (tax class, children, contributions, benefits, ...) applies here too.
 *
 * The answer is the smallest gross, in whole cents, whose net pay reaches the wish. Net pay rises with gross, so
 * bisection finds the place; because tax rounding makes it wobble, a walk down from there then takes the smallest gross
 * below that still reaches the wish, until [LOCAL_WINDOW] cents in a row miss it. A wish that no gross in the valid
 * range reaches is reported, not approximated.
 *
 * Net pay does not rise over the whole range of grosses, though: where the way a month is charged changes with the pay, it can
 * fall. An apprentice's employer pays all contributions up to the Geringverdienergrenze and the apprentice pays their share
 * from one cent above it; the Uebergangsbereich holds only for a contribution base inside its limits, and gives way to the general
 * contributions where the regular pay with a twelfth of the one-time payments passes the upper one. The engine decides these on
 * the contribution base (the pay plus employer VWL, benefits in kind, a distributed payment, less the contribution-free bAV part),
 * not on the gross, so the limits lie at other grosses than the ruleset's figures. [stretches] cuts the range at those places, as
 * the engine itself answers ([SalaryCalculator.payTests]), and the search runs in each stretch on its own.
 */
class ReverseCalculator(
    private val calculator: SalaryCalculator = SalaryCalculator(),
    private val registry: RulesetRegistry = RulesetRegistry.bundled,
) {
    sealed interface Outcome {
        /** [input] is [template] with the gross found; [result] is its calculation. */
        data class Found(val input: SalaryInput, val result: SalaryResult, val desiredNet: BigDecimal) : Outcome {
            /** False when no gross gives exactly the wish: [result] then reaches it with the least to spare. */
            val exact: Boolean get() = result.netMonthly.compareTo(desiredNet) == 0
        }

        /** No gross the employment allows reaches the desired net. */
        data object NotReachable : Outcome
    }

    /** [desiredNetMonthly] must be positive and in whole cents; [template]'s own gross is ignored. */
    fun grossFor(desiredNetMonthly: BigDecimal, template: SalaryInput): Outcome {
        require(desiredNetMonthly.signum() > 0) { "the desired net must be positive" }
        require(Money.roundHalfUp(desiredNetMonthly, 2).compareTo(desiredNetMonthly) == 0) { "the desired net must be whole cents" }
        // The search reads the monthly net only, so it leaves the one-time payments' own months out of every step (most of the
        // work when there are some). Should the gross it finds then fail a check that only such a month makes, the search runs
        // again with every step calculated in full, where that gross does not reach the wish.
        if (template.oneOffs.any { !it.distributed }) {
            try {
                return search(desiredNetMonthly, template, full = false)
            } catch (e: UnsupportedRulesetException) {
                throw e
            } catch (_: IllegalArgumentException) {
            }
        }
        return search(desiredNetMonthly, template, full = true)
    }

    internal fun search(desiredNetMonthly: BigDecimal, template: SalaryInput, full: Boolean): Outcome {
        // A gross the engine rejects (for example one whose taxable pay is not positive after the benefits) does not reach the wish.
        fun reaches(cents: Long): Boolean = try {
            val input = template.copy(monthlyGross = fromCents(cents))
            (if (full) calculator.calculate(input) else calculator.calculateMonth(input)).netMonthly.compareTo(desiredNetMonthly) >= 0
        } catch (e: UnsupportedRulesetException) {
            // Not a property of this gross: the engine lacks a year the calculation needs (a Maerzklausel payment of its first year).
            throw e
        } catch (_: IllegalArgumentException) {
            false
        }

        // The stretches are tried from the lowest gross up, and the first with a gross that reaches the wish holds the smallest
        // one: every gross of a later stretch is larger.
        val stretches = stretches(template)
        for ((lowest, highest) in stretches) {
            // With several stretches some are refused whole (a gross outside the zone, above the Minijob limit): one look at the top
            // says so, and also that a stretch which does not reach the wish at its top reaches it nowhere.
            if (stretches.size > 1 && !reaches(highest)) continue
            val found = smallestIn(lowest, highest, toCents(desiredNetMonthly), template, ::reaches) ?: continue
            val input = template.copy(monthlyGross = fromCents(found))
            return Outcome.Found(input, calculator.calculate(input), desiredNetMonthly)
        }
        return Outcome.NotReachable
    }

    /** The smallest gross in [lowest], [highest] (cents) that reaches the wish, or null when none does; the net rises with the gross inside. */
    private fun smallestIn(lowest: Long, highest: Long, wishCents: Long, template: SalaryInput, reaches: (Long) -> Boolean): Long? {
        // Net pay is below gross, so the wish itself is where the search starts: that gross almost never reaches the
        // wish, and doubling it almost always does (net is more than half of gross). The bracket is then as wide as the
        // wish, not as the whole range. Every end of it is a gross that was calculated, so the invariant is checked, not assumed.
        val guess = wishCents.coerceIn(lowest, highest)
        var found: Long
        if (reaches(guess)) {
            // Rare: the wish is reached at a gross as small as itself (Minijob, a net larger than gross).
            if (reaches(lowest)) {
                found = lowest
            } else {
                found = bisect(lowest, guess, reaches)
            }
        } else {
            var lo = guess
            var hi = minOf(highest, guess * 2)
            while (!reaches(hi)) {
                if (hi == highest) return null
                lo = hi
                hi = minOf(highest, hi * 2)
            }
            found = bisect(lo, hi, reaches)
        }
        // Net pay is not strictly monotone at the cent level (tax rounding), so bisection can stop above a smaller gross that
        // also reaches the wish. Walk down from it and keep the smallest gross that reaches the wish, until [window] cents in
        // a row miss it.
        val window = if (registry.forDate(template.year, template.month).papProgram == DECEMBER_2024) DECEMBER_2024_WINDOW else LOCAL_WINDOW
        var misses = 0L
        var candidate = found - 1
        while (candidate >= lowest && misses < window) {
            if (reaches(candidate)) {
                found = candidate
                misses = 0
            } else {
                misses++
            }
            candidate--
        }
        return found
    }

    /** The smallest gross in (lo, hi] that reaches the wish, given that [lo] does not and [hi] does. */
    private fun bisect(lo: Long, hi: Long, reaches: (Long) -> Boolean): Long {
        var low = lo
        var high = hi
        while (high - low > 1) {
            val mid = low + (high - low) / 2
            if (reaches(mid)) high = mid else low = mid
        }
        return high
    }

    /**
     * The grosses, in cents, cut into stretches inside which the engine charges every month the same way: [first, last] each, from
     * 1 cent up to [MAX_CENTS]. A template with no limit that can matter is one stretch. Otherwise the places the engine's own
     * tests ([SalaryCalculator.PayTests]) flip are found by bisection, so the limits are those of the contribution base and not of
     * the gross: the Minijob limit (of the gross with the distributed payments' twelfth), the apprentice's Geringverdienergrenze,
     * the Uebergangsbereich's two limits and the pay at which it gives way to the general contributions.
     */
    private fun stretches(template: SalaryInput): List<Pair<Long, Long>> {
        val tests = buildList<(SalaryCalculator.PayTests) -> Boolean> {
            if (template.special is SpecialEmployment.MiniJob || template.special is SpecialEmployment.Werkstudent) add { it.grossOverMinijobLimit }
            if (template.employment == Employment.AZUBI) {
                add { it.grossOverApprenticeLimit }
                add { it.baseOverApprenticeLimit }
            }
            if (template.special is SpecialEmployment.Uebergangsbereich || template.special is SpecialEmployment.Werkstudent) {
                add { it.baseOverZoneFloor }
                add { it.baseOverZoneCeiling }
                add { it.regularPayOverZoneCeiling }
            }
        }
        val cuts = tests.mapNotNull { firstGrossWhere(template, it) }.filter { it > 1 }.distinct().sorted()
        val starts = listOf(1L) + cuts
        return starts.mapIndexed { index, start -> start to (if (index + 1 < starts.size) starts[index + 1] - 1 else MAX_CENTS) }
    }

    /** The smallest gross (cents) of the range for which [test] holds, or null when it holds for none; [test] flips once as the gross rises. */
    private fun firstGrossWhere(template: SalaryInput, test: (SalaryCalculator.PayTests) -> Boolean): Long? {
        // A gross whose pay the engine refuses before any limit is looked at (not positive after the benefits) is below every limit.
        fun holds(cents: Long): Boolean = try {
            test(calculator.payTests(template.copy(monthlyGross = fromCents(cents))))
        } catch (e: UnsupportedRulesetException) {
            throw e
        } catch (_: IllegalArgumentException) {
            false
        }
        if (!holds(MAX_CENTS)) return null
        var low = 0L
        var high = MAX_CENTS
        while (high - low > 1) {
            val mid = low + (high - low) / 2
            if (holds(mid)) high = mid else low = mid
        }
        return high
    }

    private fun toCents(amount: BigDecimal): Long = Money.format2(amount).replace(".", "").toLong()

    private fun fromCents(cents: Long): BigDecimal =
        Money.parse("${cents / 100}.${(cents % 100).toString().padStart(2, '0')}")

    companion object {
        /** The largest monthly gross searched: 1,000,000.00 EUR. */
        const val MAX_CENTS = 100_000_000L
        /** How many cents in a row below the bisection result must miss the wish before the walk down stops. */
        private const val LOCAL_WINDOW = 40L

        /**
         * December 2024 runs the BMF's December program, which takes the tax as new − 11 × (old − new) of two yearly tariffs
         * each rounded to whole euros ("Differenzrechnung Dezember 2024", PAP page 34): its steps come back elevenfold, and a
         * smaller gross reaching the wish lay up to 4.73 € below the bisection result, behind runs of up to 100 cents that miss
         * it (EnginePropertiesTest, measured over 40 random employees, 2026-11-01).
         */
        private const val DECEMBER_2024 = "Lohnsteuer2024Dezember"
        private const val DECEMBER_2024_WINDOW = 600L
    }
}
