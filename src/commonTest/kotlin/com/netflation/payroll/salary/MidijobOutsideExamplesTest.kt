// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.ruleset.GeneratedRulesets
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.RulesetStatus
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Worked examples from outside the BMF and outside this code: lohn-info.de applies the Spitzenverband method
 * (para 20 (2a) SGB IV, para 2 (2) BVV) to a salary in the Uebergangsbereich and prints every branch with the
 * employee and employer share. Every number below stands on those pages. The proposed rulesets are run as if enacted; production selection is unchanged.
 *
 * The official worked examples of the joint circulars of the Spitzenverband (21.3.2019 for the Gleitzone until 2022-09,
 * 16.8.2022 for October to December 2022, 20.12.2022 for 2023) are the independent check for the contribution split.
 */
class MidijobOutsideExamplesTest {
    private val calculator = SalaryCalculator(RulesetRegistry(GeneratedRulesets.all.map { it.copy(status = RulesetStatus.ENACTED) }))

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(Money.parse(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private class Amounts(val health: String, val care: String, val pension: String, val unemployment: String)

    private fun check(
        year: Int, month: Int, gross: String, zusatz: String, children: Int, employee: Amounts, employer: Amounts, land: Bundesland = Bundesland.BE,
        calculator: SalaryCalculator = this.calculator,
    ) {
        val result = calculator.calculate(
            SalaryInput(
                year = year,
                month = month,
                monthlyGross = Money.parse(gross),
                taxClass = TaxClass.I,
                bundesland = land,
                childrenCount = children,
                zusatzbeitragTotal = Money.parse(zusatz),
                special = SpecialEmployment.Uebergangsbereich,
            ),
        )
        same(employee.health, result.social.health.amount, "$year employee health")
        same(employee.care, result.social.care.amount, "$year employee care")
        same(employee.pension, result.social.pension.amount, "$year employee pension")
        same(employee.unemployment, result.social.unemployment.amount, "$year employee unemployment")
        val e = result.employer!!
        same(employer.health, e.health, "$year employer health")
        same(employer.care, e.care, "$year employer care")
        same(employer.pension, e.pension, "$year employer pension")
        same(employer.unemployment, e.unemployment, "$year employer unemployment")
    }

    @Test
    fun may2026At1000EuroMatchesTheLohnInfoExample() {
        // lohn-info.de "Uebergangsbereich 2026" (read 2026-11-12): pay 1,000.00, Zusatzbeitrag 3.0 %, one child, not Saxony, F 0.6619.
        // Bases 854.06 (total) and 568.36 (employee). Totals 150.32 / 30.74 / 158.86 / 22.20 = 362.12; employee 120.50; employer 241.62.
        check(2026, 5, "1000", "0.03", 1, Amounts("50.02", "10.23", "52.86", "7.39"), Amounts("100.30", "20.51", "106.00", "14.81"))
    }

    @Test
    fun may2026VariantsOfTheLohnInfoExample() {
        // Childless 15.35; Saxony 13.07 and 17.67; two to five children 8.81, 7.39, 5.97, 4.55; the employer stays at 20.51.
        checkCare(2026, 5, "1000", "0.03", 0, Bundesland.BE, employee = "15.35", employer = "20.51")
        checkCare(2026, 5, "1000", "0.03", 1, Bundesland.SN, employee = "13.07", employer = "17.67")
        checkCare(2026, 5, "1000", "0.03", 2, Bundesland.BE, employee = "8.81", employer = "20.51")
        checkCare(2026, 5, "1000", "0.03", 3, Bundesland.BE, employee = "7.39", employer = "20.51")
        checkCare(2026, 5, "1000", "0.03", 4, Bundesland.BE, employee = "5.97", employer = "20.51")
        checkCare(2026, 5, "1000", "0.03", 5, Bundesland.BE, employee = "4.55", employer = "20.51")
    }

    @Test
    fun may2025At800EuroMatchesTheLohnInfoExample() {
        // lohn-info.de "Uebergangsbereich 2025" (read 2026-11-12): pay 800.00, Zusatzbeitrag 2.4 %, one child, not Saxony, F 0.6683.
        // Bases 646.74 (total) and 337.95 (employee). Totals 109.94 / 23.28 / 120.30 / 16.82 = 270.34; employee 70.63; employer 199.71.
        check(2025, 5, "800", "0.024", 1, Amounts("28.73", "6.08", "31.43", "4.39"), Amounts("81.21", "17.20", "88.87", "12.43"))
    }

    @Test
    fun may2025VariantsOfTheLohnInfoExample() {
        // Childless 9.96; Saxony 7.77 and 15.51; two to five children 5.24, 4.39, 3.55, 2.70; the employer stays at 17.20.
        checkCare(2025, 5, "800", "0.024", 0, Bundesland.BE, employee = "9.96", employer = "17.20")
        checkCare(2025, 5, "800", "0.024", 1, Bundesland.SN, employee = "7.77", employer = "15.51")
        checkCare(2025, 5, "800", "0.024", 2, Bundesland.BE, employee = "5.24", employer = "17.20")
        checkCare(2025, 5, "800", "0.024", 3, Bundesland.BE, employee = "4.39", employer = "17.20")
        checkCare(2025, 5, "800", "0.024", 4, Bundesland.BE, employee = "3.55", employer = "17.20")
        checkCare(2025, 5, "800", "0.024", 5, Bundesland.BE, employee = "2.70", employer = "17.20")
    }

    /** Care insurance only: the employee and employer amounts of a variant (Saxony, childless) printed beside an example. */
    private fun checkCare(year: Int, month: Int, gross: String, zusatz: String, children: Int, land: Bundesland, employee: String, employer: String, calculator: SalaryCalculator = this.calculator) {
        val result = calculator.calculate(
            SalaryInput(
                year = year, month = month, monthlyGross = Money.parse(gross), taxClass = TaxClass.I, bundesland = land, childrenCount = children,
                zusatzbeitragTotal = Money.parse(zusatz), special = SpecialEmployment.Uebergangsbereich,
            ),
        )
        same(employee, result.social.care.amount, "$year employee care")
        same(employer, result.employer!!.care, "$year employer care")
    }

    // ---- 2022: the Gleitzone until September (one reduced base, employer on the full pay) and the two bases from October ----

    @Test
    fun theReducedBaseOfTheGleitzoneUntilJune2019IsTheOneOfTheOfficialCircularOf2014() {
        // Gemeinsames Rundschreiben Gleitzone (9.12.2014), Beispiele 8 and 9: factor F 0.7585 (2015), limits 450 and 850.
        val f = Money.parse("0.7585")
        same("468.49", Uebergangsbereich.totalBase(Money.parse("550"), Money.parse("450"), Money.parse("850"), f), "base of 550.00")
        same("532.08", Uebergangsbereich.totalBase(Money.parse("600"), Money.parse("450"), Money.parse("850"), f), "base of 600.00")
    }

    // ---- findings of the independent reviews of 2026-10-18 ----

    @Test
    fun theZoneIsDecidedOnTheContributionBaseNotOnTheCashPay() {
        // 2026: 1,990.00 cash plus 40.00 employer VWL is a contribution base of 2,030.00, above the 2,000 limit. The formulas would extrapolate past the limit.
        val input = SalaryInput(
            year = 2026, month = 6, monthlyGross = Money.parse("1990"), taxClass = TaxClass.I, bundesland = Bundesland.BE,
            benefits = Benefits(vwl = Vwl(total = Money.parse("40"), employer = Money.parse("40"))), special = SpecialEmployment.Uebergangsbereich,
        )
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input) }
        // The same cash pay without the VWL is inside the zone.
        calculator.calculate(input.copy(benefits = Benefits()))
    }

    @Test
    fun anApprenticeIsNotInTheUebergangsbereich() {
        val input = SalaryInput(
            year = 2026, month = 6, monthlyGross = Money.parse("1000"), taxClass = TaxClass.I, bundesland = Bundesland.BE,
            employment = Employment.AZUBI, special = SpecialEmployment.Uebergangsbereich,
        )
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input) }
    }

    // ---- one-time payments in a month of the Uebergangsbereich (joint circular of 20.12.2022, 4.3.3.3, Beispiele 26 and 27) ----

    private fun sumOf(r: SalaryResult) = r.social.total + r.oneOffs.fold(BigDecimal.ZERO) { sum, o -> sum + o.social.total }
}
