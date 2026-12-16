// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.contract.SalaryJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The rules of the Zusatzversorgung at their boundaries (docs/design/zusatzversorgung.md). Amounts are worked
 * by hand from the law: 2026 pension ceiling 8,450 EUR a month, so para 3 Nr. 56 EStG leaves 338.00 EUR of Umlage tax-free
 * (4 %), para 3 Nr. 63 676.00 EUR of capital shares (8 %), of which para 1 (1) Satz 1 Nr. 9 SvEV 338.00 EUR contribution-free.
 */
class ZusatzversorgungTest {
    private val calc = SalaryCalculator()
    private fun m(s: String) = Money.parse(s)
    private fun eq(expected: String, actual: BigDecimal?, what: String = "") = assertEquals(0, m(expected).compareTo(assertNotNull(actual, what)), "$what: expected $expected, got ${actual.toPlainString()}")

    private fun input(gross: String, kasse: String = "vbl-west", year: Int = 2026, month: Int = 6, taxClass: TaxClass = TaxClass.I, oneOffs: List<OneOffPayment> = emptyList(), rates: ZusatzversorgungRates? = null) = SalaryInput(
        year, month, m(gross), taxClass, Bundesland.NW,
        zusatzbeitragTotal = m("0.029"),
        oneOffs = oneOffs,
        zusatzversorgung = if (rates != null) Zusatzversorgung(rates = rates) else Zusatzversorgung(kasseId = kasse),
    )

    private fun zv(gross: String, kasse: String = "vbl-west", taxClass: TaxClass = TaxClass.I) = calc.calculate(input(gross, kasse, taxClass = taxClass)).zusatzversorgung!!

    @Test
    fun theCatalogHasSourcedRatesAndRefusesWhatItDoesNotKnow() {
        assertEquals(setOf("vbl-west", "vbl-ost", "bvk-zvk", "zvk-wiesbaden", "zvk-wiesbaden-av2"), ZusatzversorgungKassen.all.map { it.id }.toSet())
        eq("0.0425", ZusatzversorgungKassen.rates("vbl-ost", 2026, 6).employeeCapital)
        eq("0.0024", ZusatzversorgungKassen.rates("bvk-zvk", 2025, 6).employerLevy)
        eq("0.0070", ZusatzversorgungKassen.rates("zvk-wiesbaden", 2026, 1).employeeUmlage)
        eq("0.0259", ZusatzversorgungKassen.rates("vbl-ost", 2027, 1).employerUmlage, "VBL Ost 2027 (35th Satzungsänderung)")
        for (kasse in ZusatzversorgungKassen.all) ZusatzversorgungKassen.rates(kasse.id, 2027, 12)
        assertFailsWith<IllegalArgumentException> { ZusatzversorgungKassen.rates("vbl-west", 2028, 1) }
        assertFailsWith<IllegalArgumentException> { ZusatzversorgungKassen.rates("vbl-west", 2024, 12) }
        assertFailsWith<IllegalArgumentException> { ZusatzversorgungKassen.rates("nowhere", 2026, 1) }
        assertFailsWith<IllegalArgumentException> { Zusatzversorgung() }
        assertFailsWith<IllegalArgumentException> { Zusatzversorgung("vbl-west", ZusatzversorgungRates(m("0.05"))) }
    }

    @Test
    fun theTaxFreeLimitIsAShareOfThePensionCeiling() {
        assertEquals(0, m("0.04").compareTo(ZusatzversorgungMath.taxFreeUmlageShare(2025, 1)))
        assertEquals(0, m("0.04").compareTo(ZusatzversorgungMath.taxFreeUmlageShare(2027, 12)))
    }

    /**
     * A TVöD salary for 2027 (refused before 3 December 2026: "no rates of VBL West for 2027-01"): the TVöD Bund pay of E 9b Stufe 3 in January 2027, class I, Hessen, VBL West, on the provisional 2027
     * ruleset. VBL Rechengrößen 2027 West: 1.81 % employee, 5.49 % employer, 354.00 EUR a month tax-free (4 % of 8,850).
     */
    @Test
    fun tvoedSalaryIn2027HasItsZusatzversorgung() {
        val pay = com.netflation.payroll.tariff.Tariffs.monthly(
            com.netflation.payroll.tariff.TariffPosition(com.netflation.payroll.tariff.TariffArea.BUND, "E 9b", 3),
            com.netflation.payroll.tariff.TariffMonth(2027, 1),
        ).amount
        val preview = SalaryCalculator(com.netflation.payroll.ruleset.RulesetRegistry.bundled.withPreview())
        val r = preview.calculate(SalaryInput(2027, 1, pay, TaxClass.I, Bundesland.HE, zusatzbeitragTotal = m("0.029"), zusatzversorgung = Zusatzversorgung("vbl-west")))
        assertEquals("de-2027-01", r.rulesetId)
        val zv = assertNotNull(r.zusatzversorgung)
        eq(Money.roundHalfUp(pay * m("0.0181")).toPlainString(), zv.employeeUmlage, "employee Umlage 1.81 %")
        eq(Money.roundHalfUp(pay * m("0.0549")).toPlainString(), zv.employerUmlage, "employer Umlage 5.49 %")
        eq(zv.employerUmlage.toPlainString(), zv.umlageTaxFree, "all of it under the 354.00 EUR room")
        assertTrue(r.netMonthly > BigDecimal.ZERO && r.netMonthly < pay - zv.employeeUmlage, "net ${r.netMonthly.toPlainString()} of ${pay.toPlainString()}")
    }

    @Test
    fun the2027TaxFreeRoomFollowsTheNewPensionCeiling() {
        // 6,300.00 EUR × 5.49 % = 345.87 EUR: above 2026's 338.00 EUR, below 2027's 354.00 EUR (VBL Rechengrößen 2026 and 2027).
        val preview = SalaryCalculator(com.netflation.payroll.ruleset.RulesetRegistry.bundled.withPreview())
        val y2026 = preview.calculate(input("6300.00", year = 2026, month = 1)).zusatzversorgung!!
        val y2027 = preview.calculate(input("6300.00", year = 2027, month = 1)).zusatzversorgung!!
        eq("338.00", y2026.umlageTaxFree, "2026 tax-free")
        eq("7.87", y2026.umlageFlatTaxed, "2026 flat-taxed")
        eq("345.87", y2027.umlageTaxFree, "2027 tax-free")
        eq("0", y2027.umlageFlatTaxed, "2027 flat-taxed")
    }

    @Test
    fun noZusatzversorgungAndZeroRatesLeaveTheResultAsItWas() {
        val plain = SalaryInput(2026, 6, m("4203.56"), TaxClass.I, Bundesland.NW, churchMember = true, zusatzbeitragTotal = m("0.029"), oneOffs = listOf(OneOffPayment(m("3573.03"), 11)))
        val without = calc.calculate(plain)
        assertNull(without.zusatzversorgung)
        assertNull(without.oneOffs.single().zusatzversorgung)
        val zeroRates = calc.calculate(plain.copy(zusatzversorgung = Zusatzversorgung(rates = ZusatzversorgungRates(BigDecimal.ZERO))))
        assertEquals(without.copy(zusatzversorgung = null, oneOffs = without.oneOffs), zeroRates.copy(zusatzversorgung = null, oneOffs = zeroRates.oneOffs.map { it.copy(zusatzversorgung = null) }))
        eq("0", zeroRates.zusatzversorgung!!.contributionBaseChange, "zero rates add nothing, not even minus 13.30")
    }

    @Test
    fun theOracleReferenceCaseLineByLine() {
        // oeffentlicher-dienst.info, TVöD VKA 2026 E 9b Stufe 3, VBL, class I, NRW, 17.5 %.
        val r = calc.calculate(SalaryInput(2026, 6, m("4203.56"), TaxClass.I, Bundesland.NW, churchMember = true, zusatzbeitragTotal = m("0.029"), zusatzversorgung = Zusatzversorgung("vbl-west")))
        val zv = r.zusatzversorgung!!
        eq("76.08", zv.employee, "1.81 % employee Umlage")
        eq("230.78", zv.employerUmlage, "5.49 % employer Umlage")
        eq("230.78", zv.umlageTaxFree)
        // SvEV: 130.78 above 100 EUR, plus 2.5 % of the 1,821.49 EUR the first 100 EUR were charged on (45.54), less 13.30.
        eq("163.02", zv.svevAddition)
        eq("574.83", r.taxes.lohnsteuer)
        eq("382.08", r.social.health.amount)
        eq("2551.18", r.netMonthly)
        eq("4203.56", r.grossMonthly)
        eq(Money.format2(m("4203.56") + r.employer!!.total + m("230.78")), r.employerCost, "employer cost includes the Umlage")
    }

    @Test
    fun aboveTheTaxFreeRoomTheEmployerFlatTaxesThenThePayIsTaxable() {
        // 5.49 % of 6,156.65 = 338.00: exactly the room.
        zv("6156.65").let { eq("338.00", it.umlageTaxFree); eq("0.00", it.umlageFlatTaxed); eq("0", it.taxableChange) }
        // 7,832.00: 429.98 Umlage, 338.00 free, 91.98 flat-taxed (below 92.03), nothing taxable.
        zv("7832.00").let { eq("429.98", it.employerUmlage); eq("91.98", it.umlageFlatTaxed); eq("0.00", it.umlageTaxable); eq("18.40", it.employerFlatTax - m("1.01"), "20 % of 91.98 = 18.40 plus Soli 1.01") }
        // 8,204.11 (E 15 Stufe 6): 450.41 Umlage, 92.03 flat-taxed, 20.38 taxable pay.
        zv("8204.11").let { eq("92.03", it.umlageFlatTaxed); eq("20.38", it.umlageTaxable); eq("20.38", it.taxableChange) }
        // The tariff limit of the municipal Kassen (89.48) instead of VBL West's 92.03.
        val r = calc.calculate(input("8204.11", rates = ZusatzversorgungRates(m("0.0549")))).zusatzversorgung!!
        eq("89.48", r.umlageFlatTaxed); eq("22.93", r.umlageTaxable)
        // Taxable Umlage is ordinary pay, also for contributions.
        val west = zv("8204.11")
        eq(Money.format2(west.svevAddition + m("20.38")), west.contributionBaseChange)
    }

    @Test
    fun theCapitalSharesOfTheEastAreTaxFreeAndContributionFreeUpToTheirLimits() {
        // VBL Ost, 4,203.56: employee 178.65 and employer 84.07 capital (262.72 < 338), Umlage 1.06 % = 44.56.
        zv("4203.56", "vbl-ost").let {
            eq("178.65", it.employeeCapital); eq("84.07", it.employerCapital); eq("262.72", it.capitalTaxFree); eq("262.72", it.capitalContributionFree)
            eq("-178.65", it.taxableChange, "the employee's tax-free share comes off the taxable pay")
            eq("31.26", it.svevAddition, "44.56 is below 100 EUR and below 2.5 % of the pay: all of it, less 13.30")
            eq("-147.39", it.contributionBaseChange)
            eq("44.56", it.umlageTaxFree, "338 less the 262.72 capital leaves 75.28 of room")
        }
        // 8,204.11: capital 164.08 + 348.67 = 512.75 > 338: 174.75 bear contributions; it also takes all of the 338 Umlage room.
        zv("8204.11", "vbl-ost").let {
            eq("512.75", it.capitalTaxFree); eq("338.00", it.capitalContributionFree)
            eq("0.00", it.umlageTaxFree, "para 3 Nr. 56 Satz 3: the room is used by the capital shares")
            eq("86.96", it.umlageFlatTaxed, "so the Umlage is flat-taxed (89.48 EUR limit)")
            eq("73.66", it.svevAddition, "86.96 below 100 EUR, less 13.30")
            eq("-100.26", it.contributionBaseChange, "employer 164.08 less the 338.00 contribution-free plus 73.66")
        }
    }

    @Test
    fun theSvevAdditionAtLowPartTimePayAndWithoutUmlage() {
        // 1,500.00 at 5.49 %: 82.35 Umlage, below 100; 2.5 % of the pay is 37.50; less 13.30 = 24.20.
        eq("24.20", zv("1500.00").svevAddition)
        // 400.00: 21.96 Umlage, 2.5 % = 10.00 < 13.30: nothing is added, never a negative amount.
        eq("0", zv("400.00").svevAddition)
        // A capital-funded Kasse has no Umlage and nothing to add.
        zv("3000.00", "zvk-wiesbaden-av2").let { eq("0", it.svevAddition); eq("-12.00", it.contributionBaseChange, "the employee's 0.4 % is contribution-free") }
    }

    @Test
    fun theJahressonderzahlungUsesWhatTheYearLeftOfTheLimits() {
        // 7,832.00 a month uses 338.00 + 91.98 of the rooms in every month; the year leaves 0.60 of flat-tax room for November.
        val r = calc.calculate(input("7832.00", oneOffs = listOf(OneOffPayment(m("6657.20"), 11))))
        val o = r.oneOffs.single().zusatzversorgung!!
        eq("365.48", o.employerUmlage)
        eq("0.00", o.umlageTaxFree)
        eq("0.60", o.umlageFlatTaxed)
        eq("364.88", o.umlageTaxable)
        // The month already counts more than 100 EUR, so the payment's Umlage that is free or flat-taxed counts in full.
        eq("0.60", o.svevAddition)
        // At 4,203.56 the room is far from used: the payment's Umlage is tax-free and adds itself to the contribution base.
        val low = calc.calculate(input("4203.56", oneOffs = listOf(OneOffPayment(m("3573.03"), 11)))).oneOffs.single()
        eq("196.16", low.zusatzversorgung!!.umlageTaxFree)
        eq("196.16", low.zusatzversorgung!!.svevAddition)
        eq("64.67", low.zusatzversorgung!!.employee)
        eq(Money.format2(m("3573.03") - low.taxes.total - low.social.total - m("64.67")), low.net, "the one-off's net is after its Zusatzversorgung")
        // A payment that is not zusatzversorgungspflichtig carries none.
        val bonus = calc.calculate(input("4203.56", oneOffs = listOf(OneOffPayment(m("1000.00"), 3, zusatzversorgungspflichtig = false)))).oneOffs.single()
        assertNull(bonus.zusatzversorgung)
        // A spread payment joins the monthly base with its twelfth.
        val spread = calc.calculate(input("4203.56", oneOffs = listOf(OneOffPayment(m("1200.00"), 11, distributed = true))))
        eq("4303.56", spread.zusatzversorgung!!.base)
    }

    @Test
    fun taxClassSixHasNoRoom() {
        zv("4203.56", taxClass = TaxClass.VI).let {
            eq("0", it.umlageTaxFree); eq("0", it.umlageFlatTaxed); eq("230.78", it.umlageTaxable)
            eq("230.78", it.contributionBaseChange, "not tax-free or flat-taxed: ordinary pay, no SvEV formula")
        }
    }

    /** In class VI a bAV next to a Zusatzversorgung is no more tax- or contribution-free than the Kasse's shares. */
    @Test
    fun taxClassSixHasNoRoomForConvertedPayEither() {
        val with = calc.calculate(input("4203.56", "vbl-west").copy(taxClass = TaxClass.VI, benefits = Benefits(pensionContribution = m("200.00"))))
        val without = calc.calculate(input("4203.56", "vbl-west").copy(taxClass = TaxClass.VI))
        eq(Money.format2(without.taxes.total), with.taxes.total, "taxes")
        eq(Money.format2(without.social.total), with.social.total, "contributions")
        eq(Money.format2(without.netMonthly - m("200.00")), with.netMonthly, "net")
    }

    @Test
    fun capitalSharesAndConvertedPayShareTheLimits() {
        // VBL Ost at 8,204.11 uses 512.75 of the 676.00 (8 %) and all 338.00 (4 %): a 200 EUR bAV gets 163.25 tax-free and nothing contribution-free.
        val rates = ZusatzversorgungKassen.rates("vbl-ost", 2026, 6)
        val share = ZusatzversorgungMath.share("vbl-ost", rates, m("8204.11"), ZvRooms(m("338.00"), m("676.00"), m("338.00"), m("89.48")), bav = m("200.00"))
        eq("163.25", share.bavTaxFree)
        eq("0", share.bavContributionFree)
        val r = calc.calculate(input("8204.11", "vbl-ost").copy(benefits = Benefits(pensionContribution = m("200.00"))))
        val plain = calc.calculate(input("8204.11", "vbl-ost"))
        eq(Money.format2(plain.social.pension.amount), r.social.pension.amount, "no contribution-free room is left for the bAV")
        assertTrue(r.taxes.lohnsteuer < plain.taxes.lohnsteuer, "but most of it is tax-free")
    }

    @Test
    fun theReverseCalculationFindsTheGrossWithAZusatzversorgung() {
        val template = input("4203.56", "vbl-ost")
        val net = calc.calculate(template).netMonthly
        val found = ReverseCalculator().grossFor(net, template) as ReverseCalculator.Outcome.Found
        assertTrue(found.result.netMonthly >= net)
        assertTrue(found.input.monthlyGross <= m("4203.56"))
        assertNotNull(found.result.zusatzversorgung)
    }

    @Test
    fun employmentsWithoutAZusatzversorgungAreRefused() {
        assertFailsWith<IllegalArgumentException> { calc.calculate(input("3000.00").copy(employment = Employment.BEAMTE)) }
        assertFailsWith<IllegalArgumentException> { calc.calculate(input("500.00").copy(special = SpecialEmployment.MiniJob)) }
    }

    @Test
    fun theJsonContractCarriesInputAndResult() {
        val inputs = listOf(
            input("4203.56", "vbl-ost", oneOffs = listOf(OneOffPayment(m("3573.03"), 11), OneOffPayment(m("500.00"), 3, zusatzversorgungspflichtig = false))),
            input("8204.11", rates = ZusatzversorgungRates(m("0.0549"), m("0.0181"), employerLevy = null, flatTaxLimitMonthly = m("92.03"))),
        )
        for (i in inputs) {
            val text = SalaryJson.encodeInput(i)
            assertEquals(i, SalaryJson.decodeInput(text))
            val result = calc.calculate(i)
            assertEquals(result, SalaryJson.decodeResult(SalaryJson.encodeResult(result)))
        }
        // The examples' results conform to the result schema, the one-off and the monthly group included.
        val resultSchema = com.netflation.payroll.contract.MiniJsonSchema(com.netflation.payroll.contract.ContractFiles.get("schema/salary-result.schema.json"))
        for (name in listOf("examples/salary-input-zusatzversorgung.json", "examples/salary-input-zusatzversorgung-rates.json")) {
            val result = calc.calculate(SalaryJson.decodeInput(com.netflation.payroll.contract.ContractFiles.get(name)))
            assertNotNull(result.oneOffs.first { it.month == 11 }.zusatzversorgung, name)
            assertEquals(emptyList(), resultSchema.validate(SalaryJson.encodeResult(result)), name)
        }
        // Without a Zusatzversorgung nothing new is written, so older readers and stored documents stay as they were.
        val plain = SalaryInput(2026, 6, m("3000.00"), TaxClass.I, Bundesland.NW)
        assertTrue("zusatzversorgung" !in SalaryJson.encodeInput(plain) && "zusatzversorgung" !in SalaryJson.encodeResult(calc.calculate(plain)))
    }
}
