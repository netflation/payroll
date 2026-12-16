// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ReverseCalculatorTest {
    private val calculator = SalaryCalculator()
    private val reverse = ReverseCalculator(calculator)

    private fun template(taxClass: TaxClass = TaxClass.I, children: Int = 0, church: Boolean = false, special: SpecialEmployment = SpecialEmployment.None) =
        SalaryInput(2026, 10, Money.parse("1"), taxClass, Bundesland.BY, churchMember = church, childrenCount = children, zusatzbeitragTotal = Money.parse("0.029"), special = special)

    private fun found(net: String, template: SalaryInput) = assertIs<ReverseCalculator.Outcome.Found>(reverse.grossFor(Money.parse(net), template))

    /** The defining property: the wish is reached, and one cent less gross does not reach it. */
    private fun assertSmallestGross(outcome: ReverseCalculator.Outcome.Found) {
        assertTrue(outcome.result.netMonthly >= outcome.desiredNet, "net ${outcome.result.netMonthly.toPlainString()} below the wish")
        val cents = Money.format2(outcome.input.monthlyGross).replace(".", "").toLong()
        if (cents > 1) {
            val below = Money.parse("${(cents - 1) / 100}.${((cents - 1) % 100).toString().padStart(2, '0')}")
            val netBelow = calculator.calculate(outcome.input.copy(monthlyGross = below)).netMonthly
            assertTrue(netBelow < outcome.desiredNet, "one cent less gross still reaches the wish")
        }
    }

    @Test
    fun theGrossOfAForwardCalculationComesBackFromItsNet() {
        val problems = mutableListOf<String>()
        for (gross in listOf("1500", "2800.55", "4000", "6500", "9999.99", "12000")) {
            val input = template().copy(monthlyGross = Money.parse(gross))
            val net = calculator.calculate(input).netMonthly
            val outcome = found(Money.format2(net), template())
            assertSmallestGross(outcome)
            // Above the contribution ceilings several neighbouring grosses give the same net, so the answer is the
            // smallest of them: never larger than the gross we started from, and only a few cents smaller.
            if (!outcome.exact) problems += "$gross: net ${net.toPlainString()} not exact, got ${outcome.result.netMonthly.toPlainString()}"
            if (outcome.input.monthlyGross > input.monthlyGross) problems += "$gross: answer ${outcome.input.monthlyGross.toPlainString()} is larger"
            if (input.monthlyGross - outcome.input.monthlyGross >= Money.parse("0.40")) problems += "$gross: answer ${outcome.input.monthlyGross.toPlainString()} is much smaller"
        }
        assertEquals(emptyList(), problems)
    }

    @Test
    fun otherTaxClassesAndFamilyAreHonoured() {
        val classIII = found("3000.00", template(TaxClass.III, children = 2, church = true))
        val classV = found("3000.00", template(TaxClass.V))
        assertSmallestGross(classIII)
        assertSmallestGross(classV)
        // The same net needs a much higher gross in class V than in class III with children.
        assertTrue(classV.input.monthlyGross > classIII.input.monthlyGross)
    }

    @Test
    fun aWishNobodyCanReachIsReported() {
        assertEquals(ReverseCalculator.Outcome.NotReachable, reverse.grossFor(Money.parse("5000000.00"), template()))
    }

    @Test
    fun aMinijobCannotReachAboveItsLimit() {
        val mini = template(special = SpecialEmployment.MiniJob)
        val ok = found("500.00", mini)
        assertSmallestGross(ok)
        assertEquals(ReverseCalculator.Outcome.NotReachable, reverse.grossFor(Money.parse("1000.00"), mini))
    }

    @Test
    fun theUebergangsbereichStaysInsideItsLimits() {
        val midi = template(special = SpecialEmployment.Uebergangsbereich)
        val outcome = found("1300.00", midi)
        assertTrue(outcome.input.monthlyGross > Money.parse("603"))
        assertTrue(outcome.input.monthlyGross <= Money.parse("2000"))
        assertSmallestGross(outcome)
    }

    // ---- where the net does not rise with the gross (12 November 2026): the limits lie at the contribution base, not at the gross ----

    private val cent = Money.parse("0.01")

    private fun netOrNull(input: SalaryInput, gross: String): BigDecimal? =
        try { calculator.calculate(input.copy(monthlyGross = Money.parse(gross))).netMonthly } catch (_: IllegalArgumentException) { null }

    /**
     * The wish is reached, none of the 40 cents below the answer reaches it, and neither does any of the grosses below it in steps
     * of 2.50 (a gross the engine refuses does not).
     */
    private fun assertSmallestOfAll(outcome: ReverseCalculator.Outcome.Found) {
        assertTrue(outcome.result.netMonthly >= outcome.desiredNet, "net ${outcome.result.netMonthly.toPlainString()} below the wish")
        val step = Money.parse("2.50")
        var coarse = outcome.input.monthlyGross - step
        while (coarse.signum() > 0) {
            val net = netOrNull(outcome.input, coarse.toPlainString())
            assertTrue(net == null || net < outcome.desiredNet, "${coarse.toPlainString()} (answer ${outcome.input.monthlyGross.toPlainString()}) reaches the wish too")
            coarse -= step
        }
        var below = outcome.input.monthlyGross - cent
        repeat(40) {
            if (below.signum() > 0) {
                val net = netOrNull(outcome.input, below.toPlainString())
                assertTrue(net == null || net < outcome.desiredNet, "${below.toPlainString()} (answer ${outcome.input.monthlyGross.toPlainString()}) reaches the wish too")
            }
            below -= cent
        }
    }

    /** Tax class III, a child, church tax; Übergangsbereich with 308.53 of benefits in kind, VWL and an allowance: the zone is tested on the base. */
    private val midijobWithBenefits = SalaryInput(
        2026, 1, Money.parse("1"), TaxClass.III, Bundesland.BE, churchMember = true, childrenCount = 1, over23 = true,
        zusatzbeitragTotal = Money.parse("0.041"), special = SpecialEmployment.Uebergangsbereich, childTaxAllowances = Money.parse("5.0"),
        benefits = Benefits(vwl = Vwl(Money.parse("40"), Money.parse("30.05")), nonCashBenefit = Money.parse("308.53"), taxAllowanceAnnual = Money.parse("8822.53")),
    )

    @Test
    fun aBenefitInKindMovesTheUebergangsbereichAwayFromTheGross() {
        // 1,319.41 gross is 1,658 of contribution base (+ 308.53 benefit in kind + 30.05 VWL): inside the zone. The top of the range
        // the search used to take, 2,000 gross, is 2,338 of base and is refused, which read as "too little net": not reachable.
        val net = calculator.calculate(midijobWithBenefits.copy(monthlyGross = Money.parse("1319.41"))).netMonthly
        assertEquals(Money.parse("980.96"), net)
        val outcome = found("980.96", midijobWithBenefits)
        assertTrue(outcome.input.monthlyGross <= Money.parse("1319.41"))
        assertSmallestOfAll(outcome)
        // A gross at the top of the zone, 2,000 of base, is 1,661.42 of gross: the wish of its net is found there or below.
        val top = calculator.calculate(midijobWithBenefits.copy(monthlyGross = Money.parse("1661.42"))).netMonthly
        assertSmallestOfAll(found(top.toPlainString(), midijobWithBenefits))
    }

    @Test
    fun aGrossBelowTheUebergangsbereichCanHaveABaseInsideIt() {
        // 400 gross and 300 of benefits in kind make 700 of base, inside the zone above 603: the engine accepts the 400, and a net
        // of it is reached there, not only at the 604 the cash limit would start at.
        val midi = template(special = SpecialEmployment.Uebergangsbereich).copy(benefits = Benefits(nonCashBenefit = Money.parse("300")))
        val net = calculator.calculate(midi.copy(monthlyGross = Money.parse("400"))).netMonthly
        assertEquals(null, netOrNull(midi, "302.99"), "a base of 602.99 is below the zone")
        val outcome = found(net.toPlainString(), midi)
        assertTrue(outcome.input.monthlyGross <= Money.parse("400"), "answer ${outcome.input.monthlyGross.toPlainString()}")
        assertTrue(outcome.input.monthlyGross < Money.parse("603"))
        assertSmallestOfAll(outcome)
    }

    @Test
    fun aOneOffPaymentCutsTheUebergangsbereichWhereItGivesWayToTheGeneralContributions() {
        // With a payment of 1,200 the regular pay is the monthly gross plus a twelfth, 100: from a gross of 1,900.01 it is above the
        // zone's 2,000 and every month pays the general contributions, which is more than the zone's: the net falls by a few euros.
        for (distributed in listOf(false, true)) {
            val midi = template(special = SpecialEmployment.Uebergangsbereich).copy(oneOffs = listOf(OneOffPayment(Money.parse("1200"), 5, distributed)))
            val last = calculator.calculate(midi.copy(monthlyGross = Money.parse("1900.00"))).netMonthly
            val next = calculator.calculate(midi.copy(monthlyGross = Money.parse("1900.01"))).netMonthly
            // Spread over the year the payment is part of the pay the zone's formulas run on, and they meet the general contributions
            // at its upper limit without a step; paid in a month it is not, and they do not.
            if (!distributed) assertTrue(next < last, "no fall at the limit, $last then $next")
            val outcome = found(last.toPlainString(), midi)
            assertTrue(outcome.input.monthlyGross <= Money.parse("1900.00"), "distributed $distributed: answer ${outcome.input.monthlyGross.toPlainString()}")
            assertSmallestOfAll(outcome)
        }
    }

    /** An apprentice in Lower Saxony, tax class V, one child, Ost, 1.5 % Zusatzbeitrag, January 2026. */
    private val apprentice = SalaryInput(
        2026, 1, Money.parse("1"), TaxClass.V, Bundesland.NI, childrenCount = 1, over23 = true, zusatzbeitragTotal = Money.parse("0.015"),
        employment = Employment.AZUBI, rechtskreis = Rechtskreis.OST,
    )

    @Test
    fun anApprenticesNetFallsWhereTheirOwnContributionsStart() {
        // Up to 325 the employer pays all the contributions; one cent above, the apprentice pays their share.
        val atLimit = calculator.calculate(apprentice.copy(monthlyGross = Money.parse("325.00"))).netMonthly
        val above = calculator.calculate(apprentice.copy(monthlyGross = Money.parse("325.01"))).netMonthly
        assertTrue(above < atLimit, "the net does not fall at the limit: $atLimit then $above")
        // 293.24 reaches 275.33; the search answered 380.99 for it, the first gross above the limit that does.
        assertEquals(Money.parse("275.33"), calculator.calculate(apprentice.copy(monthlyGross = Money.parse("293.24"))).netMonthly)
        val outcome = found("275.33", apprentice)
        assertTrue(outcome.input.monthlyGross <= Money.parse("293.24"), "answer ${outcome.input.monthlyGross.toPlainString()}")
        assertSmallestOfAll(outcome)
    }

    @Test
    fun aWishOnlyReachableAboveTheApprenticesLimitIsFoundThere() {
        // The best net up to the limit is that of 325.00; a wish above it needs a gross where the apprentice pays their share.
        val best = calculator.calculate(apprentice.copy(monthlyGross = Money.parse("325.00"))).netMonthly
        val wish = best + Money.parse("0.01")
        val outcome = found(wish.toPlainString(), apprentice)
        assertTrue(outcome.input.monthlyGross > Money.parse("325.00"))
        assertSmallestOfAll(outcome)
        // And the wish of the best net itself is reached at 325.00 or below, not only above.
        val atBest = found(best.toPlainString(), apprentice)
        assertTrue(atBest.input.monthlyGross <= Money.parse("325.00"))
        assertSmallestOfAll(atBest)
    }

    @Test
    fun anApprenticeWithBenefitsInKindHasTheirLimitAtTheBase() {
        // The limit is tested on the base: with 100 of benefits in kind it lies at a gross of 225.00, and from 225.01 the apprentice pays their share.
        val withBenefit = apprentice.copy(benefits = Benefits(nonCashBenefit = Money.parse("100")))
        val below = calculator.calculate(withBenefit.copy(monthlyGross = Money.parse("225.00"))).netMonthly
        val above = calculator.calculate(withBenefit.copy(monthlyGross = Money.parse("225.01"))).netMonthly
        assertTrue(above < below, "$below then $above")
        assertSmallestOfAll(found(below.toPlainString(), withBenefit))
    }

    @Test
    fun theWishMustBePositiveAndInWholeCents() {
        assertFailsWith<IllegalArgumentException> { reverse.grossFor(Money.parse("0"), template()) }
        assertFailsWith<IllegalArgumentException> { reverse.grossFor(Money.parse("2500.005"), template()) }
    }

    @Test
    fun theTemplatesOwnGrossIsIgnored() {
        val a = found("2500.00", template().copy(monthlyGross = Money.parse("100")))
        val b = found("2500.00", template().copy(monthlyGross = Money.parse("90000")))
        assertEquals(a.input.monthlyGross, b.input.monthlyGross)
    }

    // ---- one-time payments: the search leaves their months out of every step ----

    private fun oneOff(amount: String, month: Int, distributed: Boolean = false) = OneOffPayment(Money.parse(amount), month, distributed)

    private val withOneOffs = listOf(
        "bonus in three months" to template().copy(oneOffs = listOf(oneOff("1000", 3), oneOff("2000", 6), oneOff("3000", 11))),
        "Maerzklausel" to template().copy(oneOffs = listOf(oneOff("30000", 2))),
        "distributed and paid" to template(TaxClass.III, children = 2, church = true).copy(oneOffs = listOf(oneOff("2400", 6, distributed = true), oneOff("1500", 11))),
        "Uebergangsbereich" to template(special = SpecialEmployment.Uebergangsbereich).copy(oneOffs = listOf(oneOff("300", 11))),
        "Zusatzversorgung" to template().copy(zusatzversorgung = Zusatzversorgung(kasseId = "vbl-west"), oneOffs = listOf(oneOff("3000", 11))),
    )

    @Test
    fun theRegularMonthAloneIsTheMonthOfTheFullCalculation() {
        for ((name, t) in withOneOffs) for (gross in listOf("1200", "1900", "4000", "9000")) {
            val input = t.copy(monthlyGross = Money.parse(gross))
            val full = runCatching { calculator.calculate(input) }.getOrNull() ?: continue
            val month = calculator.calculateMonth(input)
            assertEquals(full.copy(oneOffs = emptyList()), month, "$name at $gross")
        }
    }

    @Test
    fun withOneOffPaymentsTheSearchFindsWhatTheFullSearchFinds() {
        for ((name, t) in withOneOffs) for (net in listOf("1100.00", "1500.00", "2600.00", "5200.00")) {
            val wish = Money.parse(net)
            val fast = reverse.grossFor(wish, t)
            assertEquals(reverse.search(wish, t, full = true), fast, "$name, wish $net")
            if (fast is ReverseCalculator.Outcome.Found) {
                assertSmallestGross(fast)
                assertEquals(t.oneOffs.count { !it.distributed }.coerceAtMost(1), fast.result.oneOffs.size.coerceAtMost(1), "$name: the answer carries the payments' months")
            }
        }
    }
}
