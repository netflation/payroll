// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Special employment, benefits in kind, bAV, VwL, one-time payments, private health insurance
 * and a tax allowance. Values are worked out by hand or follow from equivalences with the
 * official-vector-checked standard case (for example: a non-cash benefit taxes like the same
 * amount of extra gross because the PAP only sees RE4).
 */
class EmploymentAndBenefitsTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun equal(a: BigDecimal, b: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(a, b) == 0, "$what: ${a.toPlainString()} != ${b.toPlainString()}")

    private fun input(
        gross: String,
        month: Int = 1,
        employment: Employment = Employment.STANDARD,
        special: SpecialEmployment = SpecialEmployment.None,
        privateHealth: PrivateHealth? = null,
        benefits: Benefits = Benefits(),
        oneOffs: List<OneOffPayment> = emptyList(),
        taxClass: TaxClass = TaxClass.I,
        children: Int = 0,
        zusatzbeitragTotal: String? = null,
        bundesland: Bundesland = Bundesland.BE,
    ) = SalaryInput(
        year = 2026,
        month = month,
        monthlyGross = d(gross),
        taxClass = taxClass,
        bundesland = bundesland,
        childrenCount = children,
        zusatzbeitragTotal = zusatzbeitragTotal?.let(::d),
        employment = employment,
        special = special,
        privateHealth = privateHealth,
        benefits = benefits,
        oneOffs = oneOffs,
    )

    private fun plain(gross: String) = calculator.calculate(input(gross))

    // ---- benefits in kind ----

    private fun car(price: String, drive: DriveType, km: Int, own: String? = null) =
        CompanyCar(d(price), drive, km, own?.let(::d))

    @Test
    fun companyCarUsesTheOnePercentMethodOnTheListPriceRoundedDown() {
        // 45,450 -> 45,400: 1 % = 454.00, commute 0.03 % x 45,400 x 30 km = 408.60.
        same("862.60", BenefitRules.companyCar(car("45450", DriveType.COMBUSTION, 30), 2026, 6), "combustion")
        same("762.60", BenefitRules.companyCar(car("45450", DriveType.COMBUSTION, 30, own = "100"), 2026, 6), "with contribution")
    }

    @Test
    fun electricAndHybridCarsCountAFractionOfTheListPriceForPrivateUseAndCommute() {
        // a quarter of 45,450 = 11,362.50, rounded down to 11,300 (the fraction first, as the BMF example 35,326 x 1/4 = 8,831.50 -> 8,800): 113.00 + 101.70
        same("214.70", BenefitRules.companyCar(car("45450", DriveType.ELECTRIC, 30), 2026, 6), "electric <= 100k: a quarter")
        same("431.30", BenefitRules.companyCar(car("45450", DriveType.PLUGIN_HYBRID, 30), 2026, 6), "plug-in hybrid: a half")
        same("780.00", BenefitRules.companyCar(car("120000", DriveType.ELECTRIC, 10), 2026, 6), "electric > 100k: a half")
    }

    @Test
    fun anEmployeeContributionNeverMakesTheBenefitNegative() {
        same("0.00", BenefitRules.companyCar(car("45450", DriveType.COMBUSTION, 30, own = "5000"), 2026, 6), "capped at zero")
    }

    @Test
    fun companyBikeIsAQuarterPercentOfTheListPriceRoundedDownOrTaxFreeAsASalaryExtra() {
        // a quarter of 2,950 = 737.50, rounded down to 700 (the fraction first): 1 % = 7.00
        same("7.00", BenefitRules.companyBike(CompanyBike(d("2950")), 2026, 6), "bike")
        same("0.00", BenefitRules.companyBike(CompanyBike(d("2950"), salaryExtra = true), 2026, 6), "salary extra")
    }

    @Test
    fun nonCashBenefitIsTaxedAndChargedLikeExtraGrossButNotPaidOut() {
        val r = calculator.calculate(input("4000", benefits = Benefits(nonCashBenefit = d("500"))))
        val like4500 = plain("4500")
        equal(like4500.taxes.lohnsteuer, r.taxes.lohnsteuer, "Lohnsteuer as on 4500")
        equal(like4500.social.total, r.social.total, "contributions as on 4500")
        same("4000.00", r.grossMonthly, "gross stays the cash gross")
        equal(d("4000") - r.taxes.total - r.social.total, r.netMonthly, "net")
        same("500.00", r.benefits.nonCashBenefit!!, "reported")
    }

    @Test
    fun companyCarIsReportedAndTaxed() {
        val r = calculator.calculate(input("4000", benefits = Benefits(companyCar = car("45450", DriveType.COMBUSTION, 30))))
        same("862.60", r.benefits.companyCar!!, "car value")
        equal(plain("4862.60").taxes.lohnsteuer, r.taxes.lohnsteuer, "Lohnsteuer as on 4862.60")
    }

    // ---- bAV, VwL, net deductions, allowance ----

    @Test
    fun pensionContributionBelowTheLimitsReducesTaxAndContributionBase() {
        val r = calculator.calculate(input("4000", benefits = Benefits(pensionContribution = d("200"))))
        val like3800 = plain("3800")
        equal(like3800.taxes.lohnsteuer, r.taxes.lohnsteuer, "Lohnsteuer as on 3800")
        equal(like3800.social.total, r.social.total, "contributions as on 3800")
        equal(d("4000") - d("200") - r.taxes.total - r.social.total, r.netMonthly, "net")
    }

    @Test
    fun pensionContributionAboveTheLimitsIsPartlyTaxableAndPartlyChargedWithContributions() {
        // 2026: tax-free up to 8 % of 101,400 / 12 = 676; contribution-free up to 4 % = 338. bAV 800.
        val r = calculator.calculate(input("4000", benefits = Benefits(pensionContribution = d("800"))))
        equal(plain("3324").taxes.lohnsteuer, r.taxes.lohnsteuer, "taxable 4000 - 676")
        equal(plain("3662").social.total, r.social.total, "contribution base 4000 - 338")
        equal(d("4000") - d("800") - r.taxes.total - r.social.total, r.netMonthly, "net")
    }

    /**
     * The engine review of 10 December 2026: para 3 Nr. 63 EStG frees converted pay in the first employment only, never in tax class VI
     * (BMF 12 August 2021, Rn. 24), and para 1 (1) Satz 1 Nr. 9 SvEV frees from contributions only what that rule frees from tax. A
     * second job's bAV is converted pay that is taxed and charged in full: tax and contributions as without it, the net 300 lower.
     */
    @Test
    fun pensionContributionInTaxClassSixIsTaxedAndChargedInFull() {
        val with = calculator.calculate(input("3000", taxClass = TaxClass.VI, benefits = Benefits(pensionContribution = d("300"))))
        val without = calculator.calculate(input("3000", taxClass = TaxClass.VI))
        equal(without.taxes.total, with.taxes.total, "taxes as without the bAV")
        equal(without.social.total, with.social.total, "contributions as without the bAV")
        equal(without.employer!!.total, with.employer!!.total, "employer's contributions as without the bAV")
        equal(without.netMonthly - d("300"), with.netMonthly, "net 300 lower")
        // In the first employment the same bAV still lowers tax and contributions.
        val first = calculator.calculate(input("3000", taxClass = TaxClass.I, benefits = Benefits(pensionContribution = d("300"))))
        assertTrue(first.taxes.lohnsteuer < calculator.calculate(input("3000")).taxes.lohnsteuer)
    }

    @Test
    fun vwlEmployerShareIsPayAndTheEmployeeShareIsPaidOutOfNet() {
        val r = calculator.calculate(input("4000", benefits = Benefits(vwl = Vwl(d("40"), d("20")))))
        equal(plain("4020").taxes.lohnsteuer, r.taxes.lohnsteuer, "Lohnsteuer as on 4020")
        equal(plain("4020").social.total, r.social.total, "contributions as on 4020")
        same("20.00", r.benefits.vwlEmployeeShare!!, "employee share")
        equal(d("4000") - r.taxes.total - r.social.total - d("20"), r.netMonthly, "net")
    }

    @Test
    fun netDeductionsComeOffTheNet() {
        val base = plain("4000")
        val r = calculator.calculate(input("4000", benefits = Benefits(netDeductions = d("50"))))
        equal(base.netMonthly - d("50"), r.netMonthly, "net")
        equal(base.taxes.total, r.taxes.total, "taxes unchanged")
    }

    @Test
    fun taxAllowanceLowersTheLohnsteuer() {
        val base = plain("4000")
        val r = calculator.calculate(input("4000", benefits = Benefits(taxAllowanceAnnual = d("1200"))))
        assertTrue(r.taxes.lohnsteuer < base.taxes.lohnsteuer, "${r.taxes.lohnsteuer} < ${base.taxes.lohnsteuer}")
        equal(base.social.total, r.social.total, "contributions unchanged")
    }

    // ---- employment ----

    @Test
    fun minijobPaysNoTaxAndOnlyTheEmployeePensionShareUnlessExempted() {
        // Geringfuegigkeits-Richtlinien (2021, 2026): the employer pays a flat 15 %, the employee tops up to 18.6 % = 3.6 % of the pay.
        val r = calculator.calculate(input("600", special = SpecialEmployment.MiniJob))
        same("0.00", r.taxes.total, "tax")
        same("21.60", r.social.pension.amount, "pension share: 18.6 % x 600 = 111.60, less the flat 90.00")
        same("0.00", r.social.health.amount + r.social.unemployment.amount + r.social.care.amount, "no other contribution")
        same("578.40", r.netMonthly, "net")
        val exempt = calculator.calculate(input("600", special = SpecialEmployment.MiniJob).copy(minijobPensionExempt = true))
        same("600.00", exempt.netMonthly, "net when exempted from the pension insurance")
        same("0.00", exempt.social.total, "contributions when exempted")
        // Below 175 EUR the contribution is calculated on 175 EUR: 18.6 % x 175 = 32.55, less the flat 15.00 of 100 EUR.
        same("17.55", calculator.calculate(input("100", special = SpecialEmployment.MiniJob)).social.pension.amount, "minimum base")
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("604", special = SpecialEmployment.MiniJob)) }
    }

    @Test
    fun civilServantsAndOtherPayTaxButNoContributions() {
        for (e in listOf(Employment.BEAMTE, Employment.SONSTIGE)) {
            val r = calculator.calculate(input("4000", employment = e))
            same("0.00", r.social.total, "$e contributions")
            assertTrue(r.taxes.lohnsteuer.signum() > 0, "$e pays tax")
            equal(d("4000") - r.taxes.total, r.netMonthly, "$e net")
        }
    }

    @Test
    fun apprenticeBelowTheLimitPaysNoContributionsAboveItPaysThem() {
        same("0.00", calculator.calculate(input("300", employment = Employment.AZUBI)).social.total, "300")
        equal(plain("900").social.total, calculator.calculate(input("900", employment = Employment.AZUBI)).social.total, "900")
    }

    @Test
    fun workingStudentInTheSemesterPaysOnlyPensionContributions() {
        // Above the Uebergangsbereich: 9.3 % of the whole pay (the zone and the Minijob range: WerkstudentTest).
        val r = calculator.calculate(input("2500", special = SpecialEmployment.Werkstudent(15)))
        same("232.50", r.social.pension.amount, "pension 9.3 %")
        same("0.00", r.social.health.amount + r.social.unemployment.amount + r.social.care.amount, "no other lines")
    }

    @Test
    fun workingStudentOverTheHoursLimitInTheSemesterIsRejected() {
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("2500", special = SpecialEmployment.Werkstudent(25))) }
    }

    /**
     * Worked example of the Spitzenverband method, 2026 (lohn-info.de "Uebergangsbereich 2026",
     * after para 20 (2a) SGB IV and para 2 (2) BVV): pay 1,000.00, Zusatzbeitrag 3.0 %, one child,
     * not Saxony. Total base 854.06, employee base 568.36. Per branch the total is twice the
     * rounded half-rate share of the total base; the employee pays the rate on the employee base;
     * the employer pays the difference.
     */
    private fun midi(children: Int = 1, bundesland: Bundesland = Bundesland.BE) =
        calculator.calculate(input("1000", special = SpecialEmployment.Uebergangsbereich, children = children, zusatzbeitragTotal = "0.03", bundesland = bundesland))

    @Test
    fun uebergangsbereichChargesTheEmployeeOnTheLowerEmployeeBase() {
        val r = midi()
        same("50.02", r.social.health.amount, "employee health")
        same("10.23", r.social.care.amount, "employee care")
        same("52.86", r.social.pension.amount, "employee pension")
        same("7.39", r.social.unemployment.amount, "employee unemployment")
        same("120.50", r.social.total, "employee total")
    }

    @Test
    fun uebergangsbereichEmployerPaysTheTotalOnTheFictitiousBaseMinusTheEmployeeShare() {
        val e = midi().employer!!
        same("100.30", e.health, "employer health")
        same("20.51", e.care, "employer care")
        same("106.00", e.pension, "employer pension")
        same("14.81", e.unemployment, "employer unemployment")
        same("241.62", e.total, "employer total")
    }

    @Test
    fun uebergangsbereichChildlessSurchargeIsOnTheTotalBaseAndFallsOnTheEmployeeAlone() {
        // 0.6 % x 854.06 = 5.12 on top of the normal employee care share 10.23; the employer stays at 20.51.
        val r = calculator.calculate(input("1000", special = SpecialEmployment.Uebergangsbereich, zusatzbeitragTotal = "0.03"))
        same("15.35", r.social.care.amount, "employee care")
        same("20.51", r.employer!!.care, "employer care")
    }

    @Test
    fun uebergangsbereichInSaxonyShiftsTheCareShareToTheEmployee() {
        val r = midi(bundesland = Bundesland.SN)
        same("13.07", r.social.care.amount, "employee care: 2.30 % x 568.36")
        same("17.67", r.employer!!.care, "employer care: 30.74 - 13.07")
    }

    @Test
    fun uebergangsbereichCareDiscountForSeveralChildrenLowersOnlyTheEmployeeShare() {
        val r = midi(children = 2)
        same("8.81", r.social.care.amount, "employee care: 1.55 % x 568.36")
        same("20.51", r.employer!!.care, "employer care stays")
    }

    @Test
    fun uebergangsbereichMeetsTheRegularContributionsAtTheUpperLimit() {
        val atTop = calculator.calculate(input("2000", special = SpecialEmployment.Uebergangsbereich))
        equal(plain("2000").social.total, atTop.social.total, "employee at 2000")
        equal(plain("2000").employer!!.total, atTop.employer!!.total, "employer at 2000")
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("603", special = SpecialEmployment.Uebergangsbereich)) }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("2001", special = SpecialEmployment.Uebergangsbereich)) }
    }

    @Test
    fun uebergangsbereichBasesMatchTheDrvTableFor2026() {
        // DRV Lexikon "Uebergangsbereich", Kalenderjahr 2026: F 0.6619, limits 603 and 2000.
        val g = d("603")
        val u = d("2000")
        val f = d("0.6619")
        listOf(
            Triple("603.01", "399.14", "0.01"),
            Triple("700", "510.28", "138.87"),
            Triple("800", "624.88", "282.03"),
            Triple("1000", "854.06", "568.36"),
            Triple("1200", "1083.25", "854.69"),
            Triple("1400", "1312.44", "1141.02"),
            Triple("1600", "1541.63", "1427.34"),
            Triple("1800", "1770.81", "1713.67"),
            Triple("2000", "2000", "2000"),
        ).forEach { (pay, total, employee) ->
            same(total, Uebergangsbereich.totalBase(d(pay), g, u, f), "total base at $pay")
            same(employee, Uebergangsbereich.employeeBase(d(pay), g, u), "employee base at $pay")
        }
    }

    // ---- unemployment-insurance marker of the PAP (ALV, 2026) ----

    @Test
    fun beamteLohnsteuerUsesTheNotUnemploymentInsuredMarker() {
        // BMF interface 2026: STKL 1, RE4 400000, KRV 1, PKV 1, KVZ 0.00, ALV 1 -> LSTLZZ 78491 (with ALV 0: 76733).
        same("784.91", calculator.calculate(input("4000", employment = Employment.BEAMTE)).taxes.lohnsteuer, "Lohnsteuer")
    }

    @Test
    fun workingStudentInTheSemesterLohnsteuerUsesTheNotUnemploymentInsuredMarker() {
        // BMF interface 2026: STKL 1, RE4 250000, KRV 0, PKV 1, KVZ 0.00, ALV 1 -> LSTLZZ 25850 (with ALV 0: 24975).
        same("258.50", calculator.calculate(input("2500", special = SpecialEmployment.Werkstudent(15))).taxes.lohnsteuer, "Lohnsteuer")
    }

    @Test
    fun privatelyInsuredPayTheNetPremiumAndStillPayPensionAndUnemployment() {
        val health = PrivateHealth(d("400"), d("100"), employerSubsidy = d("250"))
        val r = calculator.calculate(input("4000", privateHealth = health))
        same("250.00", r.social.health.amount, "net premium")
        same("0.00", r.social.care.amount, "care is part of the premium")
        same("372.00", r.social.pension.amount, "pension")
        same("52.00", r.social.unemployment.amount, "unemployment")
        same("250.00", r.benefits.privateHealthNet!!, "reported")
    }

    // ---- one-time payments ----

    @Test
    fun oneOffPaymentIsTaxedAndChargedOnItsOwn() {
        val r = calculator.calculate(input("4000", month = 12, oneOffs = listOf(OneOffPayment(d("1000"), month = 12))))
        val oneOff = r.oneOffs.single()
        assertEquals(12, oneOff.month)
        same("1000.00", oneOff.gross, "gross")
        // 48,000 a year: the marginal rate on the payment is between 20 and 45 %.
        assertTrue(oneOff.taxes.lohnsteuer > d("200") && oneOff.taxes.lohnsteuer < d("450"), "taxed: ${oneOff.taxes.lohnsteuer.toPlainString()}")
        // Under all ceilings: health 8.75 %, pension 9.3 %, unemployment 1.3 %, care 1.8 % + 0.6 %.
        same("87.50", oneOff.social.health.amount, "health")
        same("93.00", oneOff.social.pension.amount, "pension")
        same("13.00", oneOff.social.unemployment.amount, "unemployment")
        same("24.00", oneOff.social.care.amount, "care")
        equal(d("1000") - oneOff.taxes.total - oneOff.social.total, oneOff.net, "net of the payment")
        equal(plain("4000").netMonthly, r.netMonthly, "the regular month is unchanged")
    }

    @Test
    fun oneOffPaymentIsOnlyChargedUpToTheYearToDateCeilings() {
        // April (in January to March a payment above the room goes to the previous year, MaerzklauselTest): health ceiling
        // 5,812.50 a month, regular pay 5,500: 4 x 312.50 = 1,250 left.
        val r = calculator.calculate(input("5500", month = 4, oneOffs = listOf(OneOffPayment(d("2000"), month = 4))))
        same("109.38", r.oneOffs.single().social.health.amount, "health on 1,250: 91.25 + 18.13")
        same("186.00", r.oneOffs.single().social.pension.amount, "pension on all 2,000")
    }

    @Test
    fun distributedOneOffPaymentJoinsTheMonthlyGross() {
        val r = calculator.calculate(input("4000", oneOffs = listOf(OneOffPayment(d("1200"), month = 11, distributed = true))))
        same("100.00", r.benefits.distributedOneOff!!, "monthly share")
        same("4100.00", r.grossMonthly, "gross")
        assertEquals(emptyList(), r.oneOffs)
        equal(plain("4100").taxes.lohnsteuer, r.taxes.lohnsteuer, "Lohnsteuer as on 4100")
        equal(plain("4100").netMonthly, r.netMonthly, "net as on 4100")
    }

    @Test
    fun invalidAmountsAreRejected() {
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000", oneOffs = listOf(OneOffPayment(d("0"), month = 5)))) }
        assertFailsWith<IllegalArgumentException> { OneOffPayment(d("100"), month = 13) }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000", benefits = Benefits(vwl = Vwl(d("20"), d("30"))))) }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000", benefits = Benefits(netDeductions = d("-1")))) }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input("4000", benefits = Benefits(companyCar = car("40000", DriveType.COMBUSTION, 300)))) }
    }

    @Test
    fun resultTotalsReconcile() {
        val r = calculator.calculate(
            input("4000", benefits = Benefits(pensionContribution = d("100"), vwl = Vwl(d("40"), d("20")), netDeductions = d("30"))),
        )
        equal(r.grossMonthly - r.netMonthly, r.totalDeductions, "gross minus net")
        equal(
            r.taxes.total + r.social.total + d("100") + d("20") + d("30"),
            r.totalDeductions,
            "taxes, contributions, bAV, VwL share and net deductions",
        )
    }

    // ---- employer side ----

    @Test
    fun employerPaysTheMirrorSharesAndTheBaseCareRateOnly() {
        val r = plain("4000")
        val employer = r.employer!!
        same("350.00", employer.health, "health")
        same("372.00", employer.pension, "pension")
        same("52.00", employer.unemployment, "unemployment")
        // The employee carries the childless surcharge; the employer pays 1.8 % only.
        same("72.00", employer.care, "care")
        same("846.00", employer.total, "total")
        same("4846.00", r.employerCost!!, "cost of the job")
    }

    @Test
    fun saxonEmployerPaysOnePointThreeProzentCare() {
        val sn = calculator.calculate(input("4000").copy(bundesland = Bundesland.SN))
        same("52.00", sn.employer!!.care, "1.3 % of 4000")
    }

    @Test
    fun employerOfAnApprenticeBelowTheLimitPaysBothShares() {
        val r = calculator.calculate(input("300", employment = Employment.AZUBI))
        val full = plain("300")
        same("0.00", r.social.total, "employee")
        equal(full.employer!!.total + full.social.total, r.employer!!.total, "employer pays both shares")
    }

    @Test
    fun employerOfCivilServantsPaysNothingThroughPayroll() {
        same("0.00", calculator.calculate(input("4000", employment = Employment.BEAMTE)).employer!!.total, "Beamte")
    }

    @Test
    fun employerOfAWorkingStudentPaysPensionOnly() {
        val employer = calculator.calculate(input("2500", special = SpecialEmployment.Werkstudent(15))).employer!!
        same("232.50", employer.pension, "pension")
        same("232.50", employer.total, "total")
    }

    @Test
    fun minijobHasNoModelledEmployerContributions() {
        assertNull(calculator.calculate(input("600", special = SpecialEmployment.MiniJob)).employer)
    }
}
