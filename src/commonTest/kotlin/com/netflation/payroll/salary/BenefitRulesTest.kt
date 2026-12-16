// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Company cars and bicycles by acquisition period. Expected values come from the BMF handbooks and the statute (EStH 2023
 * H 6.12, LStH 2023 Anhang 24 IV 4, para 6 and 52 EStG and the two amending laws of 2024 and 2025), not from the
 * implementation: the generator refuses to run when a source no longer says what the rule table says.
 */
class BenefitRulesTest {
    private fun d(s: String) = Money.parse(s)

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun car(price: String, drive: DriveType, acquired: String? = null, km: Int = 0) =
        CompanyCar(d(price), drive, km, null, acquired?.let(AcquisitionMonth::parse))

    @Test
    fun theBmfWorkedExampleOfTheHandbook() {
        // EStH 2023 H 6.12: list price 35,326 EUR. 2019 (halved): 17,663 -> 17,600, 1 % = 176 EUR. From 2020 (a quarter): 8,831.50 -> 8,800, 88 EUR.
        same("176.00", BenefitRules.companyCar(car("35326", DriveType.ELECTRIC, "2019-03"), 2019, 6), "payroll year 2019")
        same("88.00", BenefitRules.companyCar(car("35326", DriveType.ELECTRIC, "2019-03"), 2020, 6), "payroll year 2020")
    }

    @Test
    fun theListPriceLimitDependsOnTheAcquisitionMonthNotOnTheCalculationYear() {
        // 80,000 EUR: above every limit before 2025-07 -> half (40,000 -> 400); a quarter (20,000 -> 200) only if acquired after 2025-06-30 (limit 100,000).
        same("400.00", BenefitRules.companyCar(car("80000", DriveType.ELECTRIC, "2023-09"), 2023, 9), "acquired 2023-09")
        same("400.00", BenefitRules.companyCar(car("80000", DriveType.ELECTRIC, "2025-06"), 2026, 3), "acquired 2025-06, calculated in 2026")
        same("200.00", BenefitRules.companyCar(car("80000", DriveType.ELECTRIC, "2025-07"), 2026, 3), "acquired 2025-07")
        // 65,000 EUR: over the limit of 60,000 (until 2023), under 70,000 (2024-01 to 2025-06).
        same("325.00", BenefitRules.companyCar(car("65000", DriveType.ELECTRIC, "2023-12"), 2024, 6), "acquired 2023-12: half of 65,000 = 32,500")
        same("162.00", BenefitRules.companyCar(car("65000", DriveType.ELECTRIC, "2024-01"), 2024, 6), "acquired 2024-01: a quarter = 16,250 -> 16,200")
        // 60,000 and 70,000 and 100,000 EUR themselves are within their limits.
        same("150.00", BenefitRules.companyCar(car("60000", DriveType.ELECTRIC, "2022-05"), 2023, 6), "60,000 acquired 2022")
        same("175.00", BenefitRules.companyCar(car("70000", DriveType.ELECTRIC, "2025-06"), 2025, 6), "70,000 acquired 2025-06")
        same("250.00", BenefitRules.companyCar(car("100000", DriveType.ELECTRIC, "2025-07"), 2025, 7), "100,000 acquired 2025-07")
    }

    @Test
    fun withoutAnAcquisitionMonthTheCarCountsAsAcquiredInTheCalculationMonth() {
        same("225.00", BenefitRules.companyCar(car("90000", DriveType.ELECTRIC), 2026, 6), "2026: limit 100,000")
        same("450.00", BenefitRules.companyCar(car("90000", DriveType.ELECTRIC), 2025, 3), "2025-03: limit 70,000")
    }

    @Test
    fun theFractionIsAppliedBeforeTheListPriceIsRoundedDownToWholeHundreds() {
        // 45,450 x 1/4 = 11,362.50 -> 11,300 (not 45,400 x 1/4 = 11,350). Commute 0.03 % x 11,300 x 30 km = 101.70.
        same("214.70", BenefitRules.companyCar(car("45450", DriveType.ELECTRIC, "2026-01", km = 30), 2026, 6), "electric")
        same("862.60", BenefitRules.companyCar(car("45450", DriveType.COMBUSTION, km = 30), 2026, 6), "combustion keeps the whole price")
    }

    @Test
    fun theHybridCarCountsHalfFrom2019() {
        same("227.00", BenefitRules.companyCar(car("45450", DriveType.PLUGIN_HYBRID, "2022-02"), 2023, 6), "22,725 -> 22,700")
    }

    @Test
    fun carsTheEngineHasNoRuleForAreRefusedInsteadOfValuedWrongly() {
        // Electric and hybrid cars acquired before 2019 are valued with a deduction for the battery (needs its capacity).
        assertFailsWith<IllegalArgumentException> { BenefitRules.companyCar(car("40000", DriveType.ELECTRIC, "2018-12"), 2020, 6) }
        assertFailsWith<IllegalArgumentException> { BenefitRules.companyCar(car("40000", DriveType.PLUGIN_HYBRID, "2017-01"), 2020, 6) }
        // A car cannot be acquired after the month it is valued in.
        assertFailsWith<IllegalArgumentException> { BenefitRules.companyCar(car("40000", DriveType.ELECTRIC, "2026-07"), 2026, 6) }
        // A combustion car has no such limits.
        same("400.00", BenefitRules.companyCar(car("40000", DriveType.COMBUSTION, "2010-01"), 2026, 6), "combustion acquired 2010")
    }

    @Test
    fun theBicycleIsAQuarterOfThePriceRoundedDownAfterTheFractionAndHalfInTheYear2019() {
        // LStH 2023 Anhang 24 IV 4: for 2019 1 % of the halved, from 2020 1 % of a quartered list price, rounded down to 100 EUR.
        same("20.00", BenefitRules.companyBike(CompanyBike(d("4000"), providedFrom = AcquisitionMonth(2019, 5)), 2019, 6), "2019: 2,000")
        same("10.00", BenefitRules.companyBike(CompanyBike(d("4000"), providedFrom = AcquisitionMonth(2019, 5)), 2020, 6), "2020: 1,000")
        same("10.00", BenefitRules.companyBike(CompanyBike(d("4150"), providedFrom = AcquisitionMonth(2021, 1)), 2024, 6), "4,150 / 4 = 1,037.50 -> 1,000, not 4,100 x 1/4")
        // First provided before 2019: the old rule, 1 % of the whole price.
        same("41.00", BenefitRules.companyBike(CompanyBike(d("4150"), providedFrom = AcquisitionMonth(2018, 12)), 2020, 6), "before 2019")
        // A salary extra is tax-free; a bicycle cannot be provided after the calculation month.
        same("0.00", BenefitRules.companyBike(CompanyBike(d("4000"), salaryExtra = true), 2024, 6), "salary extra")
        assertFailsWith<IllegalArgumentException> { BenefitRules.companyBike(CompanyBike(d("4000"), providedFrom = AcquisitionMonth(2024, 7)), 2024, 6) }
    }
}
