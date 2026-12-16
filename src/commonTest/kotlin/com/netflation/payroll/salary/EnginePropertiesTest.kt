// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.UnsupportedRulesetException
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Properties that hold in every enacted ruleset: cheap and wide, where the vectors are exact and narrow.
 * Inputs are drawn from fixed seeds, so a failure names its seed and reproduces; each property runs in the first and the last
 * month of every ruleset.
 */
class EnginePropertiesTest {
    private val calculator = SalaryCalculator()
    private val reverse = ReverseCalculator(calculator)
    private val registry = RulesetRegistry.bundled
    private val cent = Money.parse("0.01")

    /** The first and the last month of every enacted ruleset, as (year, month). */
    private val edges: List<Pair<Int, Int>> by lazy {
        registry.supportedYears.flatMap { year -> (1..12).map { year to it } }
            .groupBy { (year, month) -> registry.forDate(year, month).id }
            .values.flatMap { months -> listOf(months.first(), months.last()).distinct() }
    }

    private fun money(cents: Long) = Money.parse("${cents / 100}.${(cents % 100).toString().padStart(2, '0')}")

    /** A random employee in [year]-[month] with a regular job; [grossCents] from the caller. */
    private fun employee(random: Random, year: Int, month: Int, grossCents: Long): SalaryInput {
        val children = random.nextInt(0, 4)
        return SalaryInput(
            year = year,
            month = month,
            monthlyGross = money(grossCents),
            taxClass = TaxClass.entries[random.nextInt(TaxClass.entries.size)],
            bundesland = Bundesland.entries[random.nextInt(Bundesland.entries.size)],
            churchMember = random.nextBoolean(),
            childrenCount = children,
            over23 = children > 0 || random.nextBoolean(),
            zusatzbeitragTotal = if (random.nextBoolean()) null else Money.parse("0.0${random.nextInt(5, 40).toString().padStart(2, '0')}"),
            rechtskreis = if (random.nextInt(4) == 0) Rechtskreis.OST else Rechtskreis.WEST,
        )
    }

    /** Draws a regular job above the Minijob and Midijob range (where its own formulas apply) up to 20,000 € a month. */
    private fun regularGross(random: Random, year: Int, month: Int): Long {
        val above = registry.forDate(year, month).employment.uebergangsbereichUpperMonthly
        val from = Money.format2(above).replace(".", "").toLong() + 1
        return random.nextLong(from, 2_000_000)
    }

    @Test
    fun netIsPositiveAndNeverAboveGross() {
        val failures = mutableListOf<String>()
        for ((year, month) in edges) {
            val seed = year * 100 + month
            val random = Random(seed)
            repeat(150) {
                val input = employee(random, year, month, random.nextLong(100, 2_000_000))
                val r = calculator.calculate(input)
                if (r.netMonthly > r.grossMonthly || r.netMonthly.signum() <= 0) failures += "seed $seed: $input -> net ${r.netMonthly.toPlainString()}"
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} failures:\n" + failures.take(10).joinToString("\n"))
    }

    @Test
    fun contributionsStopGrowingAboveTheCeilings() {
        val failures = mutableListOf<String>()
        for ((year, month) in edges) {
            val seed = 7_000_000 + year * 100 + month
            val random = Random(seed)
            val social = registry.forDate(year, month).social
            repeat(40) {
                val base = employee(random, year, month, 0)
                // Above the higher (pension, West) ceiling every branch is capped; a raise changes no contribution.
                val above = Money.format2(social.pensionBbgMonthly).replace(".", "").toLong() + random.nextLong(1, 500_000)
                val a = calculator.calculate(base.copy(monthlyGross = money(above))).social
                val b = calculator.calculate(base.copy(monthlyGross = money(above + random.nextLong(1, 500_000)))).social
                if (a != b) failures += "seed $seed: ${base.copy(monthlyGross = money(above))} -> $a vs $b"
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} failures:\n" + failures.take(10).joinToString("\n"))
    }

    /**
     * A raise of one euro never lowers the net. Not one cent: the PAP rounds the yearly income down to whole euros before the
     * tariff, so one cent more can cost a few cents of tax; one euro more costs at most about 0.80 € in tax and contributions.
     *
     * Except December 2024: the BMF's December program (Lohnsteuer2024Dezember.xml, "Differenzrechnung Dezember 2024", PAP
     * page 34) takes the tax as new − 11 × (old − new) of two yearly tariffs each rounded to whole euros, so a one-euro step
     * between them comes back elevenfold and one euro of pay can cost more than one euro of tax. That is the official
     * program, which the engine reproduces as the BMF web calculator does, not a defect.
     */
    @Test
    fun aRaiseOfOneEuroNeverLowersTheNet() {
        val failures = mutableListOf<String>()
        val euro = Money.parse("1")
        for ((year, month) in edges.filter { it != (2024 to 12) }) {
            val seed = 3_000_000 + year * 100 + month
            val random = Random(seed)
            repeat(100) {
                val input = employee(random, year, month, regularGross(random, year, month))
                val net = calculator.calculate(input).netMonthly
                val raised = calculator.calculate(input.copy(monthlyGross = input.monthlyGross + euro)).netMonthly
                if (raised < net) failures += "seed $seed: $input net ${net.toPlainString()} -> ${raised.toPlainString()}"
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} failures:\n" + failures.take(10).joinToString("\n"))
    }

    /**
     * "23 Jahre oder älter" matters only without children: it adds the surcharge for the childless in care insurance, from
     * the month after the 23rd birthday (§ 55 Abs. 3 SGB XI). With a child the whole result is the same either way, which is
     * why a form can rest the switch then. Without children the switch does raise the contributions, so
     * the property does not hold by accident.
     */
    @Test
    fun withAChildTheAgeSwitchChangesNothing() {
        val failures = mutableListOf<String>()
        var surcharges = 0
        for ((year, month) in edges) {
            val seed = 8_000_000 + year * 100 + month
            val random = Random(seed)
            repeat(60) {
                val parent = employee(random, year, month, random.nextLong(100, 2_000_000)).copy(childrenCount = random.nextInt(1, 6))
                if (calculator.calculate(parent.copy(over23 = true)) != calculator.calculate(parent.copy(over23 = false))) failures += "seed $seed: $parent"
                val childless = employee(random, year, month, regularGross(random, year, month)).copy(childrenCount = 0)
                if (calculator.calculate(childless.copy(over23 = true)).social.total > calculator.calculate(childless.copy(over23 = false)).social.total) surcharges++
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} failures:\n" + failures.take(10).joinToString("\n"))
        assertTrue(surcharges == edges.size * 60, "without children the switch adds the surcharge every time, got $surcharges of ${edges.size * 60}")
    }

    /**
     * The reverse calculation finds the smallest gross that reaches the wished net: the wish is reached, and one cent less
     * gross misses it. (The net it lands on can lie a few cents above the wish where the tax steps; ReverseCalculatorTest.)
     */
    @Test
    fun theReverseGrossIsTheSmallestThatReachesTheWish() {
        val failures = mutableListOf<String>()
        for ((year, month) in edges) {
            val seed = 5_000_000 + year * 100 + month
            val random = Random(seed)
            repeat(8) {
                val input = employee(random, year, month, regularGross(random, year, month))
                val wish = calculator.calculate(input).netMonthly
                val outcome = assertIs<ReverseCalculator.Outcome.Found>(reverse.grossFor(wish, input), "seed $seed: $input")
                val found = outcome.input.monthlyGross
                val below = calculator.calculate(outcome.input.copy(monthlyGross = found - cent)).netMonthly
                if (outcome.result.netMonthly < wish || below >= wish || found > input.monthlyGross) {
                    failures += "seed $seed: wish ${wish.toPlainString()} gross ${found.toPlainString()} net ${outcome.result.netMonthly.toPlainString()} for $input"
                }
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} failures:\n" + failures.take(10).joinToString("\n"))
    }

    // ---- the Wunschnetto search against the forward calculation, over every kind of employee ----

    private fun netOrNull(input: SalaryInput, cents: Long): BigDecimal? = try {
        calculator.calculate(input.copy(monthlyGross = money(cents))).netMonthly
    } catch (_: IllegalArgumentException) {
        // A gross the engine refuses, or one whose one-time payment needs a year before the engine's first (UnsupportedRulesetException).
        null
    }

    /**
     * A random employee of any kind: [employment] and [special] from the caller (the test walks through every pair), the rest drawn:
     * private health insurance (for a civil servant also a statutory one and the pauschale Beihilfe), benefits (a car, a bike, bAV, VWL, a benefit in kind, net deductions, an allowance), one-time payments
     * (paid in a month or spread over the year) and a Zusatzversorgung.
     */
    private fun anyEmployee(random: Random, year: Int, month: Int, employment: Employment, special: SpecialEmployment): SalaryInput {
        val plain = employee(random, year, month, 100_000)
        val miniJob = special is SpecialEmployment.MiniJob
        val taxClass = plain.taxClass
        val benefits = if (miniJob || random.nextInt(2) == 0) Benefits() else Benefits(
            companyCar = if (random.nextInt(3) == 0) CompanyCar(money(random.nextLong(2_000_000, 9_000_000)), DriveType.entries[random.nextInt(3)], random.nextInt(0, 60), if (random.nextBoolean()) money(random.nextLong(0, 40_000)) else null) else null,
            companyBike = if (random.nextInt(5) == 0) CompanyBike(money(random.nextLong(100_000, 600_000)), random.nextBoolean()) else null,
            pensionContribution = if (random.nextInt(3) == 0) money(random.nextLong(1_000, 40_000)) else null,
            vwl = if (random.nextInt(4) == 0) Vwl(money(4_000), money(random.nextLong(0, 4_001))) else null,
            nonCashBenefit = if (random.nextInt(2) == 0) money(random.nextLong(1_000, 50_000)) else null,
            netDeductions = if (random.nextInt(5) == 0) money(random.nextLong(1_000, 30_000)) else null,
            taxAllowanceAnnual = if (random.nextInt(5) == 0) money(random.nextLong(10_000, 1_200_000)) else null,
        )
        val oneOffs = when {
            random.nextInt(3) != 0 -> emptyList()
            // A Minijob takes a one-time payment only spread over the year.
            else -> List(random.nextInt(1, 4)) { OneOffPayment(money(random.nextLong(10_000, 1_500_000)), random.nextInt(1, 13), miniJob || random.nextInt(3) == 0) }
        }
        // A civil servant: unset, or statutory or private, each with or without a pauschale Beihilfe (the private one's amount is the subsidy).
        val civilServant = if (employment == Employment.BEAMTE && random.nextInt(4) != 0) CivilServantHealth(random.nextBoolean(), random.nextBoolean()) else null
        val private = !miniJob && if (civilServant != null) !civilServant.statutory else random.nextInt(5) == 0
        return plain.copy(
            employment = employment,
            special = special,
            privateHealth = if (private) PrivateHealth(money(random.nextLong(15_000, 90_000)), money(random.nextLong(2_000, 12_000)), if (random.nextBoolean()) money(random.nextLong(0, 45_000)) else BigDecimal.ZERO) else null,
            civilServantHealth = if (miniJob && civilServant?.statutory == false) null else civilServant,
            benefits = benefits,
            oneOffs = oneOffs,
            zusatzversorgung = if (!miniJob && employment == Employment.STANDARD && random.nextInt(10) == 0) Zusatzversorgung(kasseId = "vbl-west") else null,
            minijobPensionExempt = random.nextBoolean(),
            taxFactor = if (taxClass == TaxClass.IV && benefits.taxAllowanceAnnual == null && random.nextInt(3) == 0) Money.parse("0.${random.nextInt(500, 1000)}") else null,
            childTaxAllowances = if (random.nextInt(3) == 0) random.nextInt(0, 13).let { halves -> Money.parse("${halves / 2}.${if (halves % 2 == 0) 0 else 5}") } else null,
        )
    }

    /**
     * Net pay does not rise with the gross over the whole range: an apprentice's employer pays all contributions up to the
     * Geringverdienergrenze (the apprentice's own share starts one cent above it), and the Uebergangsbereich holds only for a
     * contribution base inside its limits, which the benefits move away from the gross's. The search must still answer the
     * smallest gross that reaches the wish. Over every pair of employment and special kind, with random private insurance,
     * benefits and one-time payments, for the answer of each search: the net reaches the wish, no gross of the 40 cents below
     * does, and none of a sample of all the smaller valid grosses does; for "not reachable": none of a sample of valid grosses
     * does; a wish taken from a valid gross is found at that gross or a smaller one. (The brute-force check this was modelled on,
     * 600 employees and 1.2 million calculations on 12 November 2026, found both of those defects.)
     */
    @Test
    fun theReverseGrossIsTheSmallestOfAllValidGrossesForEveryKindOfEmployee() {
        val failures = mutableListOf<String>()
        val random = Random(20_261_112)
        val employments = Employment.entries
        val specials = listOf(
            SpecialEmployment.None,
            SpecialEmployment.Uebergangsbereich,
            SpecialEmployment.MiniJob,
            SpecialEmployment.Werkstudent(random.nextInt(5, 21), random.nextBoolean()),
        )
        var found = 0
        var notReachable = 0
        val foundKinds = mutableSetOf<String>()
        val cases = 80
        var attempts = 0
        var tested = 0
        while (tested < cases && attempts < cases * 20) {
            // Every pair of employment and special kind in turn, whatever is rejected on the way.
            val pair = tested % (employments.size * specials.size)
            val employment = employments[pair % employments.size]
            val special = specials[pair / employments.size]
            val (year, month) = edges[random.nextInt(edges.size)]
            val template = anyEmployee(random, year, month, employment, special)
            attempts++
            // A wish taken from the net of a gross this employee can have (so it can be found), or any amount.
            val knownGross = when {
                special is SpecialEmployment.MiniJob -> random.nextLong(5_000, 60_000)
                special is SpecialEmployment.Uebergangsbereich -> random.nextLong(30_000, 200_000)
                employment == Employment.AZUBI -> random.nextLong(10_000, 150_000)
                else -> random.nextLong(60_000, 1_000_000)
            }
            val fromGross = random.nextInt(4) != 0
            val wish = if (fromGross) {
                netOrNull(template, knownGross)
            } else {
                money(random.nextLong(20_000, 900_000))
            }
            if (wish == null || wish.signum() <= 0) continue
            val outcome = try {
                reverse.grossFor(wish, template)
            } catch (_: UnsupportedRulesetException) {
                // The Maerzklausel of the first year of the engine's rulesets needs the year before, which it does not have.
                continue
            }
            tested++
            val label = "wish ${wish.toPlainString()} for $template"
            when (outcome) {
                is ReverseCalculator.Outcome.NotReachable -> {
                    notReachable++
                    if (fromGross) failures += "not reachable although gross $knownGross gives it: $label"
                    repeat(12) {
                        // Log-uniform over the grosses, so the small ones count as much as the large.
                        val cents = 10.0.pow(random.nextDouble() * 8).toLong().coerceAtLeast(1)
                        val net = netOrNull(template, cents)
                        if (net != null && net >= wish) failures += "not reachable but gross $cents reaches it: $label"
                    }
                }
                is ReverseCalculator.Outcome.Found -> {
                    found++
                    foundKinds += "$employment/${special::class.simpleName}"
                    val cents = Money.format2(outcome.input.monthlyGross).replace(".", "").toLong()
                    if (outcome.result.netMonthly < wish) failures += "answer $cents misses the wish: $label"
                    if (fromGross && cents > knownGross) failures += "answer $cents is above the gross $knownGross that gives the wish: $label"
                    for (below in (cents - 40).coerceAtLeast(1) until cents) {
                        val net = netOrNull(template, below)
                        if (net != null && net >= wish) { failures += "gross $below, ${cents - below} cents below the answer $cents, reaches the wish: $label"; break }
                    }
                    if (cents > 41) repeat(12) {
                        val smaller = random.nextLong(1, cents - 40)
                        val net = netOrNull(template, smaller)
                        if (net != null && net >= wish) failures += "gross $smaller, below the answer $cents, reaches the wish: $label"
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} failures:\n" + failures.take(10).joinToString("\n"))
        // The test must have looked at something: most draws are found, some are not reachable, and every kind of job is among them.
        assertTrue(found >= cases / 2 && notReachable > 0, "found $found, not reachable $notReachable of $cases")
        assertTrue(foundKinds.size >= employments.size * specials.size - 4, "kinds found: $foundKinds")
    }

    @Test
    fun aDateOutsideTheSupportedYearsFails() {
        val years = registry.supportedYears
        for (year in listOf(years.first() - 1, years.last() + 1)) {
            assertFailsWith<UnsupportedRulesetException> {
                calculator.calculate(SalaryInput(year, 6, Money.parse("3000"), TaxClass.I, Bundesland.BE))
            }
        }
    }
}
