// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.ruleset

import com.netflation.payroll.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The legal limits of the extras by year, each read back from its source (EStG § 3, § 8,
 * § 40 in the year's Lohnsteuer-Handbuch, SvEV § 2 and its amending ordinances, SolZG § 4, R 8.1 Abs. 7 and R 40.2 Abs. 5 LStR,
 * the Deutschlandticket's price), and the split of what an employer gives into free, flat-rate and pay.
 */
class TaxFreeExtrasTest {
    private fun m(s: String) = Money.parse(s)
    private fun year(y: Int) = TaxFreeExtras.forYear(y)!!
    private fun split(y: Int, extra: ExtraId, amount: String, count: Int = 1, household: ExtraHousehold = ExtraHousehold()) =
        TaxFreeExtras.split(EmployerExtra(extra, m(amount), count), year(y).of(extra), household)

    @Test
    fun theLimitsOf2026() {
        val y = year(2026)
        assertEquals(m("50.00"), y.of(ExtraId.Voucher).cap())
        assertEquals(LimitKind.Freigrenze, y.of(ExtraId.Voucher).kind)
        assertEquals(m("4.57"), y.of(ExtraId.Meals).mealValue, "137 € / 30, to two places (SvEV § 2 Abs. 6)")
        assertEquals(m("7.67"), y.of(ExtraId.Meals).cap())
        assertEquals(15, y.of(ExtraId.Meals).countWithoutTracking)
        assertEquals(m("50.00"), y.of(ExtraId.Internet).cap())
        assertEquals(LimitKind.WithoutProof, y.of(ExtraId.Internet).kind)
        assertEquals(m("600.00"), y.of(ExtraId.Health).cap())
        assertEquals(ExtraPeriod.Year, y.of(ExtraId.Health).period)
        assertEquals(m("156.00"), y.of(ExtraId.Recreation).cap())
        assertEquals(m("1080.00"), y.of(ExtraId.Discount).cap())
        assertEquals(m("0.25"), y.flatTaxRate)
        assertEquals(m("0.055"), y.solidarityRate)
        assertEquals(m("63.00"), y.of(ExtraId.Jobticket).example)
        assertNull(y.of(ExtraId.Jobticket).cap(), "§ 3 Nr. 15 EStG has no euro limit: the ticket's price is an example")
        listOf(ExtraId.Kita, ExtraId.Charging, ExtraId.Devices).forEach { assertNull(y.of(it).cap()) }
    }

    @Test
    fun eachYearHasItsOwnMealValueAndTicketPrice() {
        // 132, 137 and 141 € a month (BGBl. 2024 I Nr. 394, SvEV § 2, BGBl. 2026 I Nr. 324), a thirtieth each.
        val meal = mapOf(2025 to "4.40", 2026 to "4.57", 2027 to "4.70")
        val ticket = mapOf(2025 to "58.00", 2026 to "63.00", 2027 to "66.80")
        meal.forEach { (y, v) ->
            assertEquals(m(v), year(y).of(ExtraId.Meals).mealValue, "$y")
            assertEquals(m(v) + m("3.10"), year(y).of(ExtraId.Meals).cap(), "$y")
            assertEquals(m(ticket.getValue(y)), year(y).of(ExtraId.Jobticket).example, "$y")
            assertEquals(m("50.00"), year(y).of(ExtraId.Voucher).cap(), "$y")
        }
    }

    @Test
    fun theRightYearIsPicked() {
        assertEquals(listOf(2025, 2026, 2027), TaxFreeExtras.years.map { it.year })
        assertEquals(2025, TaxFreeExtras.forYear(2025)!!.year)
        assertEquals(2027, TaxFreeExtras.forYear(2030)!!.year, "a later year keeps the latest limits")
        assertNull(TaxFreeExtras.forYear(2024), "the engine carries the limits from 2025")
        TaxFreeExtras.years.forEach { y -> assertEquals(ExtraId.entries.toList(), y.limits.map { it.extra }) }
    }

    @Test
    fun theErholungsbeihilfeAddsTheSpouseAndEachChild() {
        val r = year(2026).of(ExtraId.Recreation)
        assertEquals(m("156.00"), r.cap(ExtraHousehold()))
        assertEquals(m("260.00"), r.cap(ExtraHousehold(married = true)))
        assertEquals(m("364.00"), r.cap(ExtraHousehold(married = true, children = 2)))
        assertEquals(m("208.00"), r.cap(ExtraHousehold(children = 1)))
    }

    @Test
    fun aMealHasThreeParts() {
        // 15 meals at 7,67 € in 2026: 4,57 € each at the flat rate, 3,10 € each free, nothing pay (R 8.1 Abs. 7 Nr. 4 LStR).
        assertEquals(ExtraSplit(m("46.50"), m("68.55"), m("0")), split(2026, ExtraId.Meals, "7.67", 15))
        // Below the Sachbezugswert the voucher's own value is taxed at the flat rate, nothing is free.
        assertEquals(ExtraSplit(m("0"), m("60.00"), m("0")), split(2026, ExtraId.Meals, "4.00", 15))
        // One cent above 7,67 €: valued at its whole value, all of it pay (R 40.2 Abs. 1 Satz 2 bars the flat rate).
        assertEquals(ExtraSplit(m("0"), m("0"), m("115.20")), split(2026, ExtraId.Meals, "7.68", 15))
    }

    @Test
    fun anEarlierYearsMaximumIsWithinALaterYearsLimit() {
        // An employer still paying 2024's 7,23 € in 2026: within the limit; 4,57 € of each at the flat rate, 2,66 € free.
        assertEquals(ExtraSplit(m("39.90"), m("68.55"), m("0")), split(2026, ExtraId.Meals, "7.23", 15))
        // 2026's 7,67 € in 2025 is above 2025's 7,50 €: all of it pay.
        assertEquals(m("7.50"), year(2025).of(ExtraId.Meals).cap())
        assertEquals(ExtraSplit(m("0"), m("0"), m("115.05")), split(2025, ExtraId.Meals, "7.67", 15))
    }

    @Test
    fun eachLimitKindSplitsAsTheLawSays() {
        // Freigrenze: within, free; one cent more, all of it pay.
        assertEquals(ExtraSplit(m("50.00"), m("0"), m("0")), split(2026, ExtraId.Voucher, "50.00"))
        assertEquals(ExtraSplit(m("0"), m("0"), m("50.01")), split(2026, ExtraId.Voucher, "50.01"))
        // Freibetrag: only the part above is pay, a year's amount as a month's.
        assertEquals(ExtraSplit(m("50.00"), m("0"), m("0")), split(2026, ExtraId.Health, "600.00"))
        assertEquals(ExtraSplit(m("50.00"), m("0"), m("25.00")), split(2026, ExtraId.Health, "900.00"))
        // Without proof: at the flat rate within and above (the employee proves the cost).
        assertEquals(ExtraSplit(m("0"), m("50.00"), m("0")), split(2026, ExtraId.Internet, "50.00"))
        assertEquals(ExtraSplit(m("0"), m("80.00"), m("0")), split(2026, ExtraId.Internet, "80.00"))
        // A Freigrenze at the flat rate: the Erholungsbeihilfe, a year's.
        assertEquals(ExtraSplit(m("0"), m("13.00"), m("0")), split(2026, ExtraId.Recreation, "156.00"))
        assertEquals(ExtraSplit(m("0"), m("0"), m("13.08")), split(2026, ExtraId.Recreation, "157.00"))
        assertEquals(ExtraSplit(m("0"), m("21.67"), m("0")), split(2026, ExtraId.Recreation, "260.00", household = ExtraHousehold(married = true)))
        // No limit: free at any amount.
        assertEquals(ExtraSplit(m("300.00"), m("0"), m("0")), split(2026, ExtraId.Kita, "300.00"))
    }

    @Test
    fun theEmployerPaysTheFlatRateAndTheSoliOnIt() {
        // 68,55 € at 25 % = 17,14 €, Soli 0,94 €: 46,50 + 68,55 + 17,14 + 0,94.
        assertEquals(m("133.13"), TaxFreeExtras.employerCost(split(2026, ExtraId.Meals, "7.67", 15), year(2026)))
        assertEquals(m("50.00"), TaxFreeExtras.employerCost(split(2026, ExtraId.Voucher, "50.00"), year(2026)))
    }

    @Test
    fun whatTheEmployerGivesHasAStableTextForm() {
        val given = EmployerExtra(ExtraId.Meals, m("6.50"), 15)
        assertEquals("meals:6.5:15", given.text)
        assertEquals(given, EmployerExtra.parse(given.text))
        assertEquals(EmployerExtra(ExtraId.Health, m("300"), 1), EmployerExtra.parse("health:300:1"))
        listOf("", "meals", "lunch:6.50:15", "meals:-1:15", "meals:6,50:15", "meals:6.50:x", "meals:6.50:100", "meals:6.501:15", "meals:1e3:1")
            .forEach { assertNull(EmployerExtra.parse(it), it) }
    }
}
