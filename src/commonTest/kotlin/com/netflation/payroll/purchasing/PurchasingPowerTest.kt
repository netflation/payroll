// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.purchasing

import com.netflation.payroll.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PurchasingPowerTest {
    private fun assertMoney(expected: String, actual: com.ionspin.kotlin.bignum.decimal.BigDecimal) =
        assertEquals(0, Money.parse(expected).compareTo(actual), "expected $expected but was ${actual.toPlainString()}")

    @Test
    fun `one year compounds that year's rate`() = assertMoney("2062.00", PurchasingPower.adjust(Money.parse("2000"), 2020, 2021))

    @Test
    fun `several years compound and round once at the end`() {
        // 1.069 * 1.059 * 1.022 = 1.156976562; 3000 * that = 3470.929686
        assertMoney("3470.93", PurchasingPower.adjust(Money.parse("3000"), 2021, 2024))
    }

    @Test
    fun `the base year itself is not adjusted`() = assertMoney("2500.00", PurchasingPower.adjust(Money.parse("2500"), 2022, 2022))

    @Test
    fun `a target before the base year returns the amount`() = assertMoney("1000.00", PurchasingPower.adjust(Money.parse("1000"), 2024, 2020))

    @Test
    fun `years without a published rate add nothing and are reported as not covered`() {
        assertMoney("1000.00", PurchasingPower.adjust(Money.parse("1000"), PurchasingPower.lastYear, PurchasingPower.lastYear + 2))
        assertFalse(PurchasingPower.isCovered(PurchasingPower.lastYear, PurchasingPower.lastYear + 1))
        assertFalse(PurchasingPower.isCovered(PurchasingPower.firstYear - 2, PurchasingPower.firstYear))
        assertTrue(PurchasingPower.isCovered(PurchasingPower.firstYear - 1, PurchasingPower.firstYear))
        assertTrue(PurchasingPower.isCovered(PurchasingPower.firstYear, PurchasingPower.lastYear))
        assertTrue(PurchasingPower.isCovered(2025, 2025))
    }

    @Test
    fun `rates are exact decimals and unknown years have none`() {
        assertEquals(0, Money.parse("0.069").compareTo(PurchasingPower.rate(2022)!!))
        assertNull(PurchasingPower.rate(1991))
    }

    @Test
    fun `final annual rates since 1992 are the published Destatis rates`() {
        // Destatis table 61111-0001, Veränderung zum Vorjahr, fetched 2026-10-13 and 2026-10-17. Final, so they never move.
        // 1992 is the first year with a rate for Germany as a whole; the index starts in 1991.
        val published = mapOf(
            1992 to "0.050", 2000 to "0.013", 2014 to "0.010", 2015 to "0.005", 2016 to "0.005", 2017 to "0.015",
            2018 to "0.018", 2019 to "0.014", 2020 to "0.005", 2021 to "0.031", 2022 to "0.069", 2023 to "0.059",
            2024 to "0.022", 2025 to "0.022",
        )
        assertEquals(1992, PurchasingPower.firstYear)
        for ((year, rate) in published) assertEquals(0, Money.parse(rate).compareTo(PurchasingPower.rate(year)!!), "rate $year")
    }

    @Test
    fun `a salary from before 2020 is carried through every year since`() {
        // 1.005 * 1.005 * 1.015 * 1.018 * 1.014 * 1.005 * 1.031 * 1.069 * 1.059 * 1.022 * 1.022 = 1.296535 from 2014 to
        // 2025; Destatis' own annual index levels say 94.0 to 121.9 (2020 = 100), 1.296809. 2000 * 1.296535 = 2593.07.
        assertMoney("2593.07", PurchasingPower.adjust(Money.parse("2000"), 2014, 2025))
        assertTrue(PurchasingPower.isCovered(2014, 2025))
    }

    @Test
    fun `the open year is provisional and is the last year with a rate`() {
        val open = PurchasingPower.yearToDate
        // Every year before the open one is final; the open year, if there is one, is the last.
        for (year in PurchasingPower.firstYear..PurchasingPower.lastYear) {
            assertEquals(open?.year == year, PurchasingPower.isProvisional(year), "year $year")
        }
        if (open != null) {
            assertEquals(PurchasingPower.lastYear, open.year)
            assertTrue(open.monthsPublished in 1..12)
            assertTrue(PurchasingPower.rate(open.year) != null)
        }
    }

    @Test
    fun `a salary carried into the open year uses its year to date rate`() {
        val open = PurchasingPower.yearToDate ?: return
        val rate = PurchasingPower.rate(open.year)!!
        assertMoney(
            Money.roundHalfUp(Money.parse("1000").multiply(com.ionspin.kotlin.bignum.decimal.BigDecimal.ONE.add(rate)), 2).toPlainString(),
            PurchasingPower.adjust(Money.parse("1000"), open.year - 1, open.year),
        )
        assertTrue(PurchasingPower.isCovered(open.year - 1, open.year))
    }

    @Test
    fun `the data covers a consecutive span and says where it comes from`() {
        assertTrue(PurchasingPower.source.contains("Destatis"))
        assertTrue((PurchasingPower.firstYear..PurchasingPower.lastYear).all { PurchasingPower.rate(it) != null })
    }
}
