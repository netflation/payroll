// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.tariff

import com.netflation.payroll.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TariffsTest {
    private fun m(s: String) = TariffMonth.parse(s)
    private fun d(s: String) = Money.parse(s)
    private fun eur(v: com.ionspin.kotlin.bignum.decimal.BigDecimal) = Money.format2(v)
    private fun pos(area: TariffArea, group: String, step: Int, wt: WorkingTime = WorkingTime.FullTime, gebiet: Tarifgebiet = Tarifgebiet.WEST) =
        TariffPosition(area, group, step, wt, gebiet)

    // ---- catalog and lookup -------------------------------------------------------------------------------------------

    @Test
    fun theCatalogHasFourAreasWithTheirGroupsInOrder() {
        assertEquals(listOf(TariffArea.BUND, TariffArea.VKA, TariffArea.SUE, TariffArea.P), Tariffs.areas.map { it.area })
        assertEquals("E 1", Tariffs.area(TariffArea.VKA).groups.first())
        assertEquals(listOf("E 9a", "E 9b", "E 9c", "E 10"), Tariffs.area(TariffArea.VKA).groups.subList(8, 12))
        assertEquals(listOf("S 2", "S 3", "S 4", "S 7", "S 8a", "S 8b", "S 9", "S 11a"), Tariffs.area(TariffArea.SUE).groups.take(8))
        assertEquals((5..16).map { "P $it" }, Tariffs.area(TariffArea.P).groups)
        for (a in Tariffs.areas) {
            assertEquals(m("2024-03"), a.coveredFrom)
            assertEquals(m("2027-03"), a.coveredUntil)
            assertTrue(a.tables.all { it.source.documentId in Tariffs.documents }, a.area.id)
        }
        assertEquals(setOf(JszSector.GENERAL, JszSector.HOSPITAL_CARE), Tariffs.area(TariffArea.VKA).sectors)
        assertEquals(emptySet(), Tariffs.area(TariffArea.BUND).sectors)
    }

    @Test
    fun theTableIsTheOneValidInTheMonthOnEitherSideOfEveryBoundary() {
        fun id(area: TariffArea, month: String) = Tariffs.table(area, m(month)).id
        assertEquals("tvoed-vka-2024-03", id(TariffArea.VKA, "2025-03"))
        assertEquals("tvoed-vka-2025-04", id(TariffArea.VKA, "2025-04"))
        assertEquals("tvoed-vka-2025-04", id(TariffArea.VKA, "2026-04"))
        assertEquals("tvoed-vka-2026-05", id(TariffArea.VKA, "2026-05"))
        assertEquals("tvoed-vka-2024-03", id(TariffArea.VKA, "2024-03"))
        assertEquals("tvoed-sue-2024-03", id(TariffArea.SUE, "2024-09"))
        assertEquals("tvoed-sue-2024-10", id(TariffArea.SUE, "2024-10"))
        assertEquals("tvoed-bund-2026-05", id(TariffArea.BUND, "2027-03"))
    }

    @Test
    fun aMonthOutsideTheTablesIsAnErrorNeverTheNearestTable() {
        assertFailsWith<TariffNotCoveredException> { Tariffs.table(TariffArea.VKA, m("2018-02")) }
        assertFailsWith<TariffNotCoveredException> { Tariffs.table(TariffArea.VKA, m("2027-04")) }
        assertFailsWith<TariffNotCoveredException> { Tariffs.monthly(pos(TariffArea.P, "P 8", 3), m("2030-01")) }
    }

    // ---- monthly pay --------------------------------------------------------------------------------------------------

    @Test
    fun fullTimePayIsTheTableCell() {
        // The worked example of the plan (oeffentlicher-dienst.info, VKA 2026, E 9b Stufe 3).
        val p = Tariffs.monthly(pos(TariffArea.VKA, "E 9b", 3), m("2026-05"))
        assertEquals("4203.56", eur(p.amount))
        assertEquals("4203.56", eur(p.fullTimeAmount))
        assertEquals("tvoed-vka-2026-05", p.table.id)
        assertEquals("39", Money.formatRate(p.regularWeeklyHours))
        assertEquals("4089.07", eur(Tariffs.monthly(pos(TariffArea.VKA, "E 9b", 3), m("2026-04")).amount))
        assertEquals("3969.97", eur(Tariffs.monthly(pos(TariffArea.VKA, "E 9b", 3), m("2025-03")).amount))
    }

    @Test
    fun bundAndVkaDifferWhereTheirTablesDiffer() {
        // E 9c has its own amounts in each; E 1 Stufe 2 in May 2026 is printed 2,543.55 for the Bund (2,534.55 for the VKA,
        // which is the agreed 2.8 % on 2,465.52).
        assertEquals("3978.29", eur(Tariffs.monthly(pos(TariffArea.BUND, "E 9c", 1), m("2026-05")).amount))
        assertEquals("4010.72", eur(Tariffs.monthly(pos(TariffArea.VKA, "E 9c", 1), m("2026-05")).amount))
        assertEquals("2543.55", eur(Tariffs.monthly(pos(TariffArea.BUND, "E 1", 2), m("2026-05")).amount))
        assertEquals("2534.55", eur(Tariffs.monthly(pos(TariffArea.VKA, "E 1", 2), m("2026-05")).amount))
    }

    @Test
    fun anEmptyCellIsATypedError() {
        val e = assertFailsWith<EmptyTariffCellException> { Tariffs.monthly(pos(TariffArea.VKA, "E 1", 1), m("2026-05")) }
        assertEquals("E 1", e.group)
        assertEquals(1, e.step)
        assertFailsWith<EmptyTariffCellException> { Tariffs.monthly(pos(TariffArea.P, "P 7", 1), m("2025-01")) }
        assertEquals(mapOf("E 1" to setOf(1)), Tariffs.area(TariffArea.VKA).emptySteps)
        assertEquals((7..16).associate { "P $it" to setOf(1) }, Tariffs.area(TariffArea.P).emptySteps)
        assertEquals("2907.18", eur(Tariffs.monthly(pos(TariffArea.P, "P 5", 1), m("2026-05")).amount))
    }

    @Test
    fun unknownGroupsAndStepsAreErrors() {
        assertFailsWith<UnknownTariffGroupException> { Tariffs.monthly(pos(TariffArea.VKA, "S 8b", 1), m("2026-05")) }
        assertFailsWith<UnknownTariffGroupException> { Tariffs.monthly(pos(TariffArea.SUE, "S 10", 1), m("2026-05")) }
        assertFailsWith<UnknownTariffGroupException> { Tariffs.monthly(pos(TariffArea.VKA, "E 15Ü", 2), m("2026-05")) }
        assertFailsWith<TariffInputException> { Tariffs.monthly(pos(TariffArea.VKA, "E 9b", 7), m("2026-05")) }
        assertFailsWith<TariffInputException> { Tariffs.monthly(pos(TariffArea.VKA, "E 9b", 0), m("2026-05")) }
        assertFailsWith<TariffInputException> { TariffArea.fromId("tvoed-x") }
        assertFailsWith<TariffInputException> { TariffMonth.parse("2026-13") }
    }

    @Test
    fun partTimeIsProRataRoundedHalfUpOnce() {
        val p = pos(TariffArea.VKA, "E 9b", 3)
        fun pay(wt: WorkingTime) = eur(Tariffs.monthly(p.copy(workingTime = wt), m("2026-05")).amount)
        assertEquals("2101.78", pay(WorkingTime.Percent(d("50"))))
        assertEquals("3152.67", pay(WorkingTime.Percent(d("75"))))
        assertEquals("2101.78", pay(WorkingTime.WeeklyHours(d("19.5"))))
        // 4,203.56 x 30 / 39 = 3,233.5076...: one rounding at the end, never a rounded share first.
        assertEquals("3233.51", pay(WorkingTime.WeeklyHours(d("30"))))
        assertEquals("4203.56", pay(WorkingTime.WeeklyHours(d("39"))))
        assertEquals("4203.56", pay(WorkingTime.Percent(d("100"))))
        assertFailsWith<TariffInputException> { pay(WorkingTime.Percent(d("0"))) }
        assertFailsWith<TariffInputException> { pay(WorkingTime.Percent(d("100.01"))) }
        assertFailsWith<TariffInputException> { pay(WorkingTime.WeeklyHours(d("39.5"))) }
    }

    @Test
    fun weeklyHoursFollowTheTarifgebiet() {
        assertFailsWith<TariffNotCoveredException> { Tariffs.weeklyHours(TariffArea.VKA, m("2027-04")) }
    }

    // ---- Jahressonderzahlung ------------------------------------------------------------------------------------------

    private fun jsz(area: TariffArea, group: String, step: Int, year: Int, sector: JszSector = JszSector.GENERAL, gebiet: Tarifgebiet = Tarifgebiet.WEST) =
        Tariffs.jahressonderzahlung(pos(area, group, step, gebiet = gebiet), year, sector)

    @Test
    fun theWorkedExampleOfThePlan() {
        // oeffentlicher-dienst.info, VKA 2026, E 9b Stufe 3: 85 % of 4,203.56 = 3,573.03, paid in November.
        val j = jsz(TariffArea.VKA, "E 9b", 3, 2026)
        assertEquals("3573.03", eur(j.amount))
        assertEquals("4203.56", eur(j.base))
        assertEquals("0.85", Money.formatRate(j.rate))
        assertEquals(m("2026-09"), j.baseMonth)
        assertEquals(m("2026-11"), j.paidIn)
        assertNull(j.eastFactor)
    }

    @Test
    fun bundRatesByBandAndYear() {
        assertEquals("3312.08", eur(jsz(TariffArea.BUND, "E 8", 1, 2026).amount)) // 95 %
        assertEquals("3322.37", eur(jsz(TariffArea.BUND, "E 9a", 1, 2026).amount)) // 90 %
        assertEquals("3675.83", eur(jsz(TariffArea.BUND, "E 13", 1, 2026).amount)) // 75 %
        assertEquals("3052.30", eur(jsz(TariffArea.BUND, "E 8", 1, 2025).amount)) // 90 % until 2025
        assertEquals("0.6", Money.formatRate(jsz(TariffArea.BUND, "E 15", 1, 2025).rate))
    }

    @Test
    fun vkaRatesByBandYearAndSector() {
        assertEquals("2501.24", eur(jsz(TariffArea.VKA, "E 9a", 1, 2025).amount)) // 70.28 %
        assertEquals("0.85", Money.formatRate(jsz(TariffArea.VKA, "E 1", 2, 2026).rate))
        assertEquals("0.85", Money.formatRate(jsz(TariffArea.VKA, "E 15", 1, 2026).rate))
        // Hospitals and care homes (BT-K, BT-B) from 2026: 90 % up to E 8, 85 % above.
        assertEquals("2811.67", eur(jsz(TariffArea.VKA, "E 5", 1, 2026, JszSector.HOSPITAL_CARE).amount))
        assertEquals("3505.85", eur(jsz(TariffArea.VKA, "E 10", 1, 2026, JszSector.HOSPITAL_CARE).amount))
        // Before 2026 the sector makes no difference.
        assertEquals(jsz(TariffArea.VKA, "E 5", 1, 2025).amount, jsz(TariffArea.VKA, "E 5", 1, 2025, JszSector.HOSPITAL_CARE).amount)
    }

    @Test
    fun sueAndPRates() {
        assertEquals("3195.78", eur(jsz(TariffArea.SUE, "S 9", 2, 2025).amount)) // S 9 takes the E 1 to 8 rate, 84.51 %
        assertEquals("2807.18", eur(jsz(TariffArea.SUE, "S 11a", 2, 2025).amount)) // 70.28 %
        assertEquals("3498.68", eur(jsz(TariffArea.SUE, "S 9", 2, 2026, JszSector.HOSPITAL_CARE).amount)) // 90 %
        assertEquals("0.85", Money.formatRate(jsz(TariffArea.SUE, "S 9", 2, 2026).rate))
        assertEquals("0.7048", Money.formatRate(jsz(TariffArea.P, "P 16", 2, 2025).rate))
        assertEquals("3556.74", eur(jsz(TariffArea.P, "P 9", 3, 2026).amount)) // 85 %
        assertEquals("3476.52", eur(jsz(TariffArea.P, "P 8", 3, 2026).amount)) // 90 %
    }

    @Test
    fun partTimeJahressonderzahlungIsAShareOfThePartTimePay() {
        val j = Tariffs.jahressonderzahlung(pos(TariffArea.VKA, "E 9b", 3, WorkingTime.Percent(d("50"))), 2026)
        assertEquals("2101.78", eur(j.base))
        assertEquals("1786.51", eur(j.amount))
    }

    @Test
    fun aYearWithoutRulesOrTableIsAnError() {
        assertFailsWith<TariffNotCoveredException> { jsz(TariffArea.VKA, "E 9b", 3, 2018) }
        assertFailsWith<TariffNotCoveredException> { jsz(TariffArea.VKA, "E 9b", 3, 2027) }
    }

    // ---- next Stufe ---------------------------------------------------------------------------------------------------

    private fun next(area: TariffArea, group: String, step: Int, since: String) = Tariffs.nextStep(pos(area, group, step), m(since))

    @Test
    fun theGeneralStufenlaufzeiten() {
        // Stufe 3 to 4 after three years; paid from the month it is reached, from that month's table.
        val n = next(TariffArea.VKA, "E 9b", 3, "2024-03")!!
        assertEquals(4, n.step)
        assertEquals(m("2027-03"), n.from)
        assertEquals("4690.55", eur(n.pay!!.amount))
        assertEquals("486.99", eur(n.increase!!)) // 4,690.55 - 4,203.56
        assertEquals(m("2025-06"), next(TariffArea.BUND, "E 13", 1, "2024-06")!!.from)
        assertEquals(m("2026-06"), next(TariffArea.BUND, "E 13", 2, "2024-06")!!.from)
        assertEquals(m("2028-06"), next(TariffArea.BUND, "E 13", 4, "2024-06")!!.from)
        assertEquals(m("2029-06"), next(TariffArea.BUND, "E 13", 5, "2024-06")!!.from)
    }

    @Test
    fun aDateBeyondTheTablesHasNoAmountYet() {
        val n = next(TariffArea.VKA, "E 9b", 3, "2025-01")!!
        assertEquals(m("2028-01"), n.from)
        assertNull(n.pay)
        assertNull(n.increase)
    }

    @Test
    fun entgeltgruppe1StartsInStufe2AndMovesEveryFourYears() {
        assertEquals(m("2027-05"), next(TariffArea.VKA, "E 1", 2, "2023-05")!!.from)
        assertEquals(m("2026-01"), next(TariffArea.BUND, "E 1", 5, "2022-01")!!.from)
        assertFailsWith<EmptyTariffCellException> { next(TariffArea.VKA, "E 1", 1, "2023-05") }
    }

    @Test
    fun theLastStufeHasNoNext() {
        assertNull(next(TariffArea.VKA, "E 9b", 6, "2020-01"))
        assertNull(next(TariffArea.P, "P 8", 6, "2020-01"))
    }

    @Test
    fun pflegeP7AndP8NeedThreeYearsInStufe2() {
        val p7 = next(TariffArea.P, "P 7", 2, "2023-02")!!
        assertEquals(m("2026-02"), p7.from)
        assertEquals("185.71", eur(p7.increase!!)) // 3,600.40 - 3,414.69
        val p9 = next(TariffArea.P, "P 9", 2, "2023-02")!!
        assertEquals(m("2025-02"), p9.from)
        assertEquals("181.34", eur(p9.increase!!)) // 3,951.87 - 3,770.53
        assertEquals(m("2021-02"), next(TariffArea.P, "P 5", 1, "2020-02")!!.from)
        assertFailsWith<EmptyTariffCellException> { next(TariffArea.P, "P 7", 1, "2023-02") }
    }

    @Test
    fun sueMovedToTheGeneralStufenlaufzeitenInOctober2024() {
        // Before: Stufe 3 after three years in Stufe 2, Stufe 4 after four years in Stufe 3.
        assertEquals(m("2023-01"), next(TariffArea.SUE, "S 8a", 2, "2020-01")!!.from)
        assertEquals(m("2022-03"), next(TariffArea.SUE, "S 4", 3, "2018-03")!!.from)
        // In Stufe 3 since January 2023: four years would be January 2027; under the new three years it is January 2026.
        val n = next(TariffArea.SUE, "S 8a", 3, "2023-01")!!
        assertEquals(m("2026-01"), n.from)
        assertEquals("223.99", eur(n.increase!!)) // 4,092.49 - 3,868.50
        // In Stufe 3 since March 2021: three years were already served by 1 October 2024 (§ 28e TVÜ-VKA moves to Stufe 4 then).
        assertEquals(m("2024-10"), next(TariffArea.SUE, "S 8a", 3, "2021-03")!!.from)
        // From October 2024 on, the general times.
        assertEquals(m("2027-11"), next(TariffArea.SUE, "S 11b", 3, "2024-11")!!.from)
        assertEquals(m("2026-10"), next(TariffArea.SUE, "S 11b", 2, "2024-10")!!.from)
    }

    @Test
    fun aStufeThatBeganBeforeTheSourcedRulesIsAnError() {
        assertFailsWith<TariffNotCoveredException> { next(TariffArea.VKA, "E 9b", 5, "2017-06") }
    }
}
