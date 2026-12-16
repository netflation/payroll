// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.assessment

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.contract.ContractFiles
import com.netflation.payroll.contract.ContractViolation
import com.netflation.payroll.contract.IncomeTaxJson
import com.netflation.payroll.contract.MiniJsonSchema
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.ruleset.UnsupportedRulesetException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [IncomeTaxEstimate] on the years the engine carries (2025 on), and its JSON contract. */
class IncomeTaxEstimateTest {
    private val estimate = IncomeTaxEstimate()
    private fun d(s: String): BigDecimal = Money.parse(s)
    private fun eq(expected: String, actual: BigDecimal?, what: String = "") =
        assertTrue(actual != null && actual.compareTo(d(expected)) == 0, "$what: expected $expected, got ${actual?.toPlainString()}")

    @Test
    fun churchTaxIsTheRateOnTheIncomeTaxCutToTheCent() {
        val r = estimate.estimate(IncomeTaxInput(2026, d("52345.67"), churchTaxRate = d("0.09")))
        eq(Money.truncate(r.assessed.incomeTax * d("0.09"), 2).toPlainString(), r.assessed.kirchensteuer, "church tax")
        assertTrue(r.assessed.kirchensteuer.signum() > 0)
    }

    @Test
    fun theFifthRuleNeverCostsMoreThanTheFullTariffWithoutProgressionsvorbehalt() {
        for (joint in listOf(false, true)) for (r in listOf("-20000", "0", "15000", "40000", "90000", "300000")) {
            val x = estimate.estimate(IncomeTaxInput(2026, d(r), d("60000"), joint = joint))
            assertTrue(x.assessed.incomeTax <= x.withoutFifthRule.incomeTax, "R $r joint $joint")
            assertEquals(x.assessed.total - x.withoutExtraordinary.total, x.extraordinaryShare.total)
        }
    }

    @Test
    fun noTaxWhenTheZveIsNotPositive() {
        val r = estimate.estimate(IncomeTaxInput(2026, d("-60000"), d("50000"), d("10000")))
        assertEquals(FifthRule.NEGATIVE_REMAINDER, r.fifthRule)
        eq("0", r.assessed.total)
    }

    /**
     * The Pauschbeträge come from the year's PAP (1,230 and 36 euros in 2026) and fall first on the wages, then on the
     * extraordinary wages (H 34.1), then on the Lohnersatzleistungen (para 32b (2) Satz 1 Nr. 1).
     */
    @Test
    fun theArbeitnehmerPauschbetragFallsOnWagesThenTheAbfindungThenTheReplacement() {
        val a = estimate.fromWages(WageYear(2026, d("1000"), d("10000"), d("5000")))
        eq("1000", a.pauschbetragOnWages); eq("230", a.pauschbetragOnExtraordinary); eq("0", a.pauschbetragOnReplacement)
        eq("-36", a.taxableIncome); eq("9770", a.extraordinaryIncome); eq("5000", a.progressionIncome)
        eq("36", a.sonderausgabenPauschbetrag)
        val b = estimate.fromWages(WageYear(2026, BigDecimal.ZERO, BigDecimal.ZERO, d("5000")))
        eq("1230", b.pauschbetragOnReplacement); eq("3770", b.progressionIncome)
    }

    /**
     * Para 10 (4) EStG: basic health (96 % with Krankengeld) and care in full; the other 4 % and unemployment only within 1,900
     * euros together with them. 17,000 euros: basic 1,428 + 408 = 1,836, so 64 of the other 280.50 count.
     */
    @Test
    fun theCapOfPara10Abs4LimitsTheUnemploymentContribution() {
        val low = estimate.fromWages(WageYear(2026, d("17000"), pensionContributions = d("1581"), healthContributions = d("1487.50"), careContributions = d("408"), unemploymentContributions = d("221")))
        eq("1836", low.basicDeduction); eq("64", low.otherDeduction); eq("3481", low.vorsorgeDeduction)
        eq("12253", low.taxableIncome)
        val lower = estimate.fromWages(WageYear(2026, d("15000"), healthContributions = d("1312.50"), careContributions = d("360"), unemploymentContributions = d("195")))
        eq("1620", lower.basicDeduction); eq("247.50", lower.otherDeduction, "all of the other within the cap")
        val noSickPay = estimate.fromWages(WageYear(2026, d("17000"), healthContributions = d("1487.50"), careContributions = d("408"), unemploymentContributions = d("221"), sickPayEntitlement = false))
        eq("1895.50", noSickPay.basicDeduction); eq("4.50", noSickPay.otherDeduction)
        val high = estimate.fromWages(WageYear(2026, d("48000"), healthContributions = d("4200"), careContributions = d("1152"), unemploymentContributions = d("624")))
        eq("5184", high.basicDeduction); eq("0", high.otherDeduction, "Nr. 3 above the cap: no Nr. 3a")
    }

    @Test
    fun refusals() {
        assertFailsWith<IllegalArgumentException> { estimate.estimate(IncomeTaxInput(2026, d("40000"), progressionIncome = d("-3000"))) }
            .also { assertTrue("VI R 66/03" in it.message.orEmpty(), it.message) }
        assertFailsWith<IllegalArgumentException> { estimate.estimate(IncomeTaxInput(2026, d("40000"), extraordinaryIncome = d("-1"))) }
        assertFailsWith<UnsupportedRulesetException> { estimate.estimate(IncomeTaxInput(2027, d("40000"))) }
        assertFailsWith<UnsupportedRulesetException> { estimate.estimate(IncomeTaxInput(2031, d("40000"))) }
        assertFailsWith<IllegalArgumentException> { estimate.fromWages(WageYear(2026, d("-1"))) }
    }

    @Test
    fun thePreviewYearIsMarked() {
        val r = IncomeTaxEstimate(RulesetRegistry.bundled.withPreview()).estimate(IncomeTaxInput(2027, d("40000")))
        assertTrue(r.preview)
        assertEquals("de-2027-01", r.rulesetId)
        assertFalse(estimate.estimate(IncomeTaxInput(2026, d("40000"))).preview)
    }

    // ---- the JSON contract ----

    private val inputSchema = MiniJsonSchema(ContractFiles.get("schema/income-tax-input.schema.json"))
    private val resultSchema = MiniJsonSchema(ContractFiles.get("schema/income-tax-result.schema.json"))

    @Test
    fun examplesConformAndGiveTheGoldenResult() {
        val examples = ContractFiles.under("examples/income-tax-input-")
        assertEquals(setOf("examples/income-tax-input-incomes.json", "examples/income-tax-input-wages.json"), examples.keys)
        for ((path, text) in examples) {
            assertEquals(emptyList(), inputSchema.validate(text), path)
            assertEquals(emptyList(), resultSchema.validate(IncomeTaxJson.estimate(text)), path)
        }
        val golden = ContractFiles.get("examples/income-tax-result-wages.json")
        val got = IncomeTaxJson.estimate(ContractFiles.get("examples/income-tax-input-wages.json"))
        assertEquals(Json.parseToJsonElement(golden), Json.parseToJsonElement(got), got)
        assertEquals(emptyList(), resultSchema.validate(golden))
    }

    @Test
    fun theTwoFormsGiveTheSameYear() {
        fun result(name: String) = Json.parseToJsonElement(IncomeTaxJson.estimate(ContractFiles.get("examples/$name"))).jsonObject
        val incomes = result("income-tax-input-incomes.json")
        val wages = result("income-tax-input-wages.json")
        assertEquals(incomes["zve"], wages["zve"])
        assertEquals(incomes.getValue("assessed").jsonObject["incomeTax"], wages.getValue("assessed").jsonObject["incomeTax"])
        assertEquals(JsonNull, incomes["fromWages"])
        assertEquals("0.00", wages.getValue("assessed").jsonObject.getValue("kirchensteuer").jsonPrimitive.content)
        assertTrue(incomes.getValue("assessed").jsonObject.getValue("kirchensteuer").jsonPrimitive.content != "0.00")
    }

    @Test
    fun malformedInputsAreRefused() {
        val base = """"schema":"netflation.payroll.income-tax-input/1","year":2026"""
        for (text in listOf(
            """{$base}""",
            """{$base,"taxableIncome":"40000","wages":{"wages":"40000"}}""",
            """{$base,"joint":true,"wages":{"wages":"40000"}}""",
            """{$base,"taxableIncome":"40000","progressionIncome":"-3000"}""",
            """{$base,"taxableIncome":40000}""",
            """{$base,"taxableIncome":"40000","churchTaxRate":"9"}""",
            """{$base,"taxableIncome":"40000","other":1}""",
            """{"schema":"netflation.payroll.income-tax-input/2","year":2026,"taxableIncome":"40000"}""",
            """{$base,"taxableIncome":"40000.123"}""",
        )) {
            assertFailsWith<ContractViolation>(text) { IncomeTaxJson.estimate(text) }
        }
        assertFailsWith<ContractViolation> { IncomeTaxJson.estimate("""{"schema":"netflation.payroll.income-tax-input/1","year":2027,"taxableIncome":"40000"}""") }
        val preview = IncomeTaxJson.estimate(
            """{"schema":"netflation.payroll.income-tax-input/1","year":2027,"taxableIncome":"40000"}""",
            IncomeTaxEstimate(RulesetRegistry.bundled.withPreview()),
        )
        assertTrue("\"preview\":true" in preview, preview)
    }
}
