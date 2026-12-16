// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.purchasing

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.salary.Bundesland
import com.netflation.payroll.salary.SalaryCalculator
import com.netflation.payroll.salary.SalaryInput
import com.netflation.payroll.salary.TaxClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RealSalaryTest {
    private val calculator = SalaryCalculator()

    /** Fixed price levels, so the tests do not move when the Destatis data is replaced. */
    private val prices = object : PriceLevels {
        val levels = mapOf(2021 to "100", 2022 to "106.9", 2023 to "113.2", 2024 to "115.7", 2025 to "118.25")
        override val lastYear = 2025
        override fun factor(from: Int, to: Int): BigDecimal =
            if (to <= from) BigDecimal.ONE else com.netflation.payroll.PapMath.divide(Money.parse(levels.getValue(to)), Money.parse(levels.getValue(from)), 10, com.netflation.payroll.PapRound.DOWN)
        override fun isCovered(from: Int, to: Int) = true
    }
    private val real = RealSalary(calculator, prices = prices)

    /** The design scenario: 2026 rules, NRW, class I, no church tax, Techniker Krankenkasse. */
    private fun today(gross: String) = SalaryInput(2026, 1, Money.parse(gross), TaxClass.I, Bundesland.NW, zusatzbeitragTotal = Money.parse("0.0269"))

    private fun pct(x: BigDecimal) = Money.roundHalfUp(x.multiply(BigDecimal.fromInt(100)), 1).toPlainString()

    @Test
    fun theRealChangeDividesTheFactorsInsteadOfSubtractingThem() {
        val check = real.check(today("4400"), Money.parse("4000"), 2021)
        // Nominal net +8.x %, prices +18.25 %: the real change is (1 + net) / 1.1825 − 1, not net − 18.25 %.
        val expected = com.netflation.payroll.PapMath.divide(BigDecimal.ONE + check.netChange, check.priceFactor, 8, com.netflation.payroll.PapRound.DOWN) - BigDecimal.ONE
        assertEquals(pct(expected), pct(check.realNetChange))
        assertTrue(check.realNetChange > check.netChange - check.priceChange, "compounding loses less than plain subtraction")
        assertTrue(check.realNetChange.signum() < 0)
        assertTrue(check.hadRaise)
        assertEquals(2025, check.priceYear)
        assertEquals(2026, check.rulesYear)
    }

    @Test
    fun theGrossToKeepPurchasingPowerIsTheSmallestThatReachesIt() {
        val check = real.check(today("4400"), Money.parse("4000"), 2021)
        val needed = assertNotNull(check.grossToKeepPurchasingPower)
        assertEquals(Money.roundHalfUp(check.netEarlier.multiply(check.priceFactor), 2), check.netToKeepPurchasingPower)
        assertTrue(calculator.calculate(today("4400").copy(monthlyGross = needed)).netMonthly >= check.netToKeepPurchasingPower)
        val oneEuroLess = calculator.calculate(today("4400").copy(monthlyGross = needed - BigDecimal.ONE)).netMonthly
        assertTrue(oneEuroLess < check.netToKeepPurchasingPower)
        // Deductions make it more than the price change on the gross alone (+19 %, not +18 %).
        assertTrue(needed > Money.parse("4000").multiply(check.priceFactor))
        assertTrue(assertNotNull(check.grossShortfall).signum() > 0)
        assertTrue(check.realNetDifference.signum() < 0)
    }

    @Test
    fun withoutARaiseTheLossIsThePriceChangeAlone() {
        val check = real.check(today("4400"), Money.parse("4400"), 2021)
        assertFalse(check.hadRaise)
        assertEquals(BigDecimal.ZERO, check.netOfRaise)
        assertEquals(BigDecimal.ZERO, check.grossRaise)
        // Same gross, so the change is the price change and what the rules of 2021 and 2026 make of the same salary.
        assertTrue(check.realNetChange < Money.parse("-0.10"), pct(check.realNetChange))
        assertEquals(check.grossEarlier, check.grossToday)
    }

    @Test
    fun aLargeRaiseShowsAGain() {
        val check = real.check(today("5400"), Money.parse("4400"), 2023)
        assertTrue(check.realNetChange.signum() > 0)
        assertTrue(check.realNetDifference.signum() > 0)
        assertTrue(assertNotNull(check.grossShortfall).signum() < 0)
    }

    @Test
    fun aRaiseInTheLatestPriceYearHasNoPriceChange() {
        val check = real.check(today("4400"), Money.parse("4000"), 2025)
        assertEquals(BigDecimal.ONE, check.priceFactor)
        assertEquals(pct(check.netChange), pct(check.realNetChange))
    }

    @Test
    fun aYearWithoutEnactedRulesUsesTodaysRules() {
        val levels = object : PriceLevels {
            override val lastYear = 2025
            override fun factor(from: Int, to: Int): BigDecimal = Money.parse("1.2")
            override fun isCovered(from: Int, to: Int) = true
        }
        val check = RealSalary(calculator, prices = levels).check(today("4400"), Money.parse("4000"), 2018)
        assertEquals(2026, check.earlierRulesYear)
        assertEquals(calculator.calculate(today("4000")).netMonthly, check.netEarlier)
    }

    @Test
    fun todaysYearIsCalculatedAsToday() {
        val input = RealSalary(calculator).earlierInput(today("4400"), Money.parse("4000"), 2026)
        assertEquals(today("4000"), input)
    }

    @Test
    fun theDestatisLevelsCompoundTheAnnualRates() {
        val factor = PriceLevels.Destatis.factor(2021, 2023)
        val expected = (BigDecimal.ONE + PurchasingPower.rate(2022)!!).multiply(BigDecimal.ONE + PurchasingPower.rate(2023)!!)
        assertEquals(expected, factor)
        assertEquals(BigDecimal.ONE, PriceLevels.Destatis.factor(2025, 2025))
    }
}
