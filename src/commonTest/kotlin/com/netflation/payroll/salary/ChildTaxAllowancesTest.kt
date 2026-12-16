// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.contract.ContractFiles
import com.netflation.payroll.contract.ContractViolation
import com.netflation.payroll.contract.SalaryJson
import com.netflation.payroll.ruleset.RulesetRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Kinderfreibeträge of the tax card (PAP input ZKF, `SalaryInput.childTaxAllowances`) apart from the number of children
 * (`childrenCount`, which the care insurance reads). The amounts are held to the official BMF figures:
 *  - the BMF web calculator and the BMF interface, fractional allowances included (proof/cases holds the interface cases);
 *  - two cases written out (below).
 * This file adds the rules around the input.
 */
class ChildTaxAllowancesTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun assertAmount(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(d(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun input(taxClass: TaxClass, allowances: String?, children: Int = 1, gross: String = "9000", church: Boolean = false, bundesland: Bundesland = Bundesland.BE) = SalaryInput(
        year = 2026, month = 3, monthlyGross = d(gross), taxClass = taxClass, bundesland = bundesland, churchMember = church,
        childrenCount = children, over23 = children == 0, zusatzbeitragTotal = d("0.017"), childTaxAllowances = allowances?.let(::d),
    )

    // ---- the input ----

    @Test
    fun theAllowancesAreZeroToSixInStepsOfOneHalf() {
        for (ok in listOf("0", "0.0", "0.5", "1", "1.0", "1.5", "2.5", "5.5", "6", "6.0")) {
            assertNull(ChildTaxAllowances.problem(d(ok)), ok)
            calculator.calculate(input(TaxClass.I, ok)) // accepted
        }
        for (bad in listOf("-0.5", "-1", "0.25", "0.1", "0.75", "1.01", "6.5", "7", "6.01", "100")) {
            assertTrue(ChildTaxAllowances.problem(d(bad))!!.contains("0.0 to 6.0 in steps of 0.5"), bad)
            val failure = assertFailsWith<IllegalArgumentException>(bad) { calculator.calculate(input(TaxClass.I, bad)) }
            assertTrue(failure.message!!.contains("childTaxAllowances must be 0.0 to 6.0 in steps of 0.5"), "$bad: ${failure.message}")
            assertEquals(failure.message, input(TaxClass.I, bad).childTaxAllowancesProblem(), bad)
        }
    }

    @Test
    fun theAllowancesAreWrittenWithOneDecimalAsThePapAndTheTaxCardHaveThem() {
        assertEquals("0.0", ChildTaxAllowances.format(d("0")))
        assertEquals("0.5", ChildTaxAllowances.format(d("0.5")))
        assertEquals("1.0", ChildTaxAllowances.format(d("1")))
        assertEquals("2.5", ChildTaxAllowances.format(d("2.50")))
        assertEquals("6.0", ChildTaxAllowances.format(d("6")))
        assertFailsWith<IllegalArgumentException> { ChildTaxAllowances.format(d("0.25")) }
    }

    @Test
    fun withoutTheAllowancesZkfIsTheNumberOfChildrenAsBefore() {
        val ruleset = RulesetRegistry.bundled.forDate(2026, 3)
        for (children in 0..4) {
            assertEquals(children.toString(), PapAdapter.inputs(input(TaxClass.I, null, children = children), ruleset)["ZKF"], "$children children")
        }
        // Every result is the one of the whole allowance per child, which is what the engine did before the input existed.
        for (taxClass in TaxClass.entries) for (children in 0..3) for (church in listOf(false, true)) {
            val without = input(taxClass, null, children = children, church = church, bundesland = Bundesland.BY)
            val whole = without.copy(childTaxAllowances = BigDecimal.fromInt(children))
            assertEquals(calculator.calculate(without), calculator.calculate(whole), "$taxClass, $children children, church=$church")
        }
    }

    @Test
    fun theAllowancesReachThePapAsZkfAndTheChildrenStayOnTheCareInsurance() {
        val ruleset = RulesetRegistry.bundled.forDate(2026, 3)
        val papInputs = PapAdapter.inputs(input(TaxClass.II, "0.5", children = 3), ruleset)
        assertEquals("0.5", papInputs["ZKF"])
        assertEquals("2", papInputs["PVA"], "the care-insurance discount still follows the three children")
        // The care insurance does not read the allowances: no contribution moves with them.
        val few = calculator.calculate(input(TaxClass.II, "0.5", children = 3))
        val many = calculator.calculate(input(TaxClass.II, "4.0", children = 3))
        assertEquals(few.social, many.social)
        assertEquals(few.taxes.lohnsteuer, many.taxes.lohnsteuer)
    }

    @Test
    fun halfAnAllowancePerChildLiesBetweenNoneAndTheWholeOne() {
        // Single parent, class II, one child, 9,000 EUR a month, church member: the Soli and the church-tax base shrink with each half.
        val none = calculator.calculate(input(TaxClass.II, "0.0", church = true, bundesland = Bundesland.BY)).taxes
        val half = calculator.calculate(input(TaxClass.II, "0.5", church = true, bundesland = Bundesland.BY)).taxes
        val whole = calculator.calculate(input(TaxClass.II, "1.0", church = true, bundesland = Bundesland.BY)).taxes
        assertTrue(none.solidaritaetszuschlag > half.solidaritaetszuschlag && half.solidaritaetszuschlag > whole.solidaritaetszuschlag, "Soli")
        assertTrue(none.kirchensteuerBasis > half.kirchensteuerBasis && half.kirchensteuerBasis > whole.kirchensteuerBasis, "church-tax base")
        assertTrue(none.kirchensteuer > half.kirchensteuer && half.kirchensteuer > whole.kirchensteuer, "church tax")
        // The Lohnsteuer itself does not depend on the allowances (the PAP computes it before it adds them).
        assertEquals(none.lohnsteuer, half.lohnsteuer)
        assertEquals(half.lohnsteuer, whole.lohnsteuer)
    }

    @Test
    fun inTaxClassesVAndVIThePapGivesNoAllowance() {
        for (taxClass in listOf(TaxClass.V, TaxClass.VI)) for (church in listOf(false, true)) {
            val withNone = calculator.calculate(input(taxClass, "0.0", church = church))
            for (allowances in listOf("0.5", "1.0", "6.0")) {
                assertEquals(withNone, calculator.calculate(input(taxClass, allowances, church = church)), "$taxClass $allowances church=$church")
            }
        }
    }

    // ---- the official figures, written out ----

    /**
     * The BMF web calculator (2026, asked on 16 October 2026): a single parent in class II,
     * 9,000 EUR a month, statutory insurance with 1.70 % Zusatzbeitrag, no church tax. The Lohnsteuer is 2,092.91 EUR whatever the
     * allowances; the Soli is 26.93 EUR at 0.5, 6.61 EUR at 1.0 and none at 1.5. (Before childTaxAllowances the engine could say
     * only the whole one.)
     */
    @Test
    fun aSingleParentInClassIIMatchesTheBmfWebCalculatorAtHalfWholeAndOneAndAHalfAllowance() {
        fun taxes(allowances: String) = calculator.calculate(input(TaxClass.II, allowances)).taxes
        for (allowances in listOf("0.5", "1.0", "1.5")) assertAmount("2092.91", taxes(allowances).lohnsteuer, "Lohnsteuer at $allowances")
        assertAmount("26.93", taxes("0.5").solidaritaetszuschlag, "Soli at 0.5")
        assertAmount("6.61", taxes("1.0").solidaritaetszuschlag, "Soli at 1.0")
        assertAmount("0.00", taxes("1.5").solidaritaetszuschlag, "Soli at 1.5")
    }

    /**
     * The BMF web calculator (2026): tax class IV with factor 0.912, half an allowance, church tax in Bayern (8 %),
     * 9,000 EUR a month. Lohnsteuer 2,044.66, Soli 32.24, Kirchensteuer 157.34; with the whole allowance
     * (TaxFactorTest) Soli 22.97 and Kirchensteuer 151.11.
     */
    @Test
    fun classIVWithFactorAndHalfAnAllowanceMatchesTheBmfWebCalculator() {
        val iv = input(TaxClass.IV, "0.5", church = true, bundesland = Bundesland.BY).copy(taxFactor = d("0.912"))
        val taxes = calculator.calculate(iv).taxes
        assertAmount("2044.66", taxes.lohnsteuer, "Lohnsteuer")
        assertAmount("32.24", taxes.solidaritaetszuschlag, "Soli")
        assertAmount("157.34", taxes.kirchensteuer, "Kirchensteuer")
    }

    // ---- the contract ----

    @Test
    fun theJsonCarriesTheAllowancesAsADecimalStringAndLeavesOlderDocumentsAsTheyWere() {
        val text = ContractFiles.get("examples/salary-input-child-tax-allowances.json")
        val decoded = SalaryJson.decodeInput(text)
        assertEquals("0.5", decoded.childTaxAllowances?.toPlainString())
        assertEquals(1, decoded.childrenCount)
        assertTrue(SalaryJson.encodeInput(decoded).contains("\"childTaxAllowances\":\"0.5\""))
        // A whole number is written with its decimal.
        assertTrue(SalaryJson.encodeInput(decoded.copy(childTaxAllowances = d("2"))).contains("\"childTaxAllowances\":\"2.0\""))
        // A document without the field has none, and is written back without it (so saved records and sync vectors keep their bytes).
        val before = text.replace(",\n \"childTaxAllowances\": \"0.5\"", "")
        assertTrue(before != text && !before.contains("childTaxAllowances"))
        assertNull(SalaryJson.decodeInput(before).childTaxAllowances)
        assertTrue(!SalaryJson.encodeInput(SalaryJson.decodeInput(before)).contains("childTaxAllowances"))
        // An explicit null is the same as absent.
        assertNull(SalaryJson.decodeInput(text.replace("\"childTaxAllowances\": \"0.5\"", "\"childTaxAllowances\": null")).childTaxAllowances)
    }

    @Test
    fun theJsonRejectsAllowancesTheTaxCardCannotShow() {
        val text = ContractFiles.get("examples/salary-input-child-tax-allowances.json")
        for (bad in listOf("0.25", "6.5", "7.0", "-0.5", "1", "1.50", "half", "")) {
            val failure = assertFailsWith<ContractViolation>(bad) { SalaryJson.decodeInput(text.replace("\"childTaxAllowances\": \"0.5\"", "\"childTaxAllowances\": \"$bad\"")) }
            assertTrue(failure.message!!.contains("childTaxAllowances must be 0.0 to 6.0 in steps of 0.5"), "$bad: ${failure.message}")
        }
        for (ok in listOf("0.0", "0.5", "5.5", "6.0")) {
            assertEquals(ok, SalaryJson.decodeInput(text.replace("\"childTaxAllowances\": \"0.5\"", "\"childTaxAllowances\": \"$ok\"")).childTaxAllowances?.let(ChildTaxAllowances::format))
        }
    }
}
