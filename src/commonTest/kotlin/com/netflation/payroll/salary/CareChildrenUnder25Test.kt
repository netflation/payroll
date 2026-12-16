// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.contract.ContractViolation
import com.netflation.payroll.contract.SalaryJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The engine review of 10 December 2026. Para 55 (3) SGB XI has two tests on children: any child, of any age, frees a member from the
 * surcharge for the childless (Satz 3); the discount of 0.25 points for the 2nd to 5th child counts only children under 25 ("bei
 * der Ermittlung des Abschlags nicht berücksichtigungsfähig sind Kinder, die das 25. Lebensjahr vollendet haben", Satz 4, read at
 * gesetze-im-internet.de on 10 December 2026). [SalaryInput.childrenUnder25] carries the second number; null keeps every child
 * counted, as saved records were calculated.
 *
 * 2026, 4,000 EUR, outside Saxony: the employee's care rate is 1.8 %, minus 0.25 points per discounted child.
 * - three children, all 25 or older: no surcharge, no discount, 4,000 x 1.8 % = 72.00 (the review's figure);
 * - three children, two under 25: one discounted child, 4,000 x 1.55 % = 62.00;
 * - three children counted as before: two discounted, 4,000 x 1.3 % = 52.00.
 */
class CareChildrenUnder25Test {
    private val calculator = SalaryCalculator()

    private fun same(expected: String, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(Money.parse(expected), actual) == 0, "$what: expected $expected, got ${actual.toPlainString()}")

    private fun input(children: Int, under25: Int?, special: SpecialEmployment = SpecialEmployment.None, gross: String = "4000.00") = SalaryInput(
        year = 2026,
        month = 3,
        monthlyGross = Money.parse(gross),
        taxClass = TaxClass.I,
        bundesland = Bundesland.NW,
        childrenCount = children,
        special = special,
        childrenUnder25 = under25,
    )

    @Test
    fun theDiscountCountsOnlyChildrenUnder25AndEveryChildFreesFromTheSurcharge() {
        same("72.00", calculator.calculate(input(3, 0)).social.care.amount, "three children over 25")
        same("62.00", calculator.calculate(input(3, 2)).social.care.amount, "two of three under 25")
        same("52.00", calculator.calculate(input(3, null)).social.care.amount, "every child counted, as before")
        same("52.00", calculator.calculate(input(3, 3)).social.care.amount, "all three under 25")
        // A parent whose only child is 25 or older pays no surcharge: 72.00, not 96.00.
        same("72.00", calculator.calculate(input(1, 0)).social.care.amount, "one child over 25")
    }

    @Test
    fun thePapsPvaFollowsTheChildrenUnder25() {
        // PVA enters the Vorsorgepauschale: with no child under 25 the Lohnsteuer is that of a parent of one child.
        val over25 = calculator.calculate(input(3, 0))
        val one = calculator.calculate(input(1, null))
        assertEquals(0, PapMath.cmp(one.taxes.lohnsteuer, over25.taxes.lohnsteuer), "Lohnsteuer as with one child")
        // With two discounted children the care contribution in the Vorsorgepauschale is lower, so the Lohnsteuer is higher.
        assertTrue(calculator.calculate(input(3, null)).taxes.lohnsteuer > over25.taxes.lohnsteuer, "the discount lowered the Vorsorgepauschale")
    }

    @Test
    fun theUebergangsbereichAndOneTimePaymentsUseTheSameCount() {
        // The zone's employee base at 1,000: 568.36; care round(568.36 x 1.8 %) = 10.23, the discount round(568.36 x 0.5 %) = 2.84 with
        // three children under 25 and nothing with none of them under 25.
        same("10.23", calculator.calculate(input(3, 0, SpecialEmployment.Uebergangsbereich, "1000.00")).social.care.amount, "zone, over 25")
        same("7.39", calculator.calculate(input(3, null, SpecialEmployment.Uebergangsbereich, "1000.00")).social.care.amount, "zone, as before")
        // A one-time payment of 1,000 in March: 18.00 without a discount, 13.00 with two.
        val bonus = listOf(OneOffPayment(Money.parse("1000.00"), 3))
        same("18.00", calculator.calculate(input(3, 0).copy(oneOffs = bonus)).oneOffs.single().social.care.amount, "payment, over 25")
        same("13.00", calculator.calculate(input(3, null).copy(oneOffs = bonus)).oneOffs.single().social.care.amount, "payment, as before")
    }

    @Test
    fun moreChildrenUnder25ThanChildrenAreRefused() {
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input(1, 2)) }
        assertFailsWith<IllegalArgumentException> { calculator.calculate(input(1, -1)) }
    }

    @Test
    fun theCountIsReadWrittenAndAbsentWhereItNeverWas() {
        val text = """{"schema":"netflation.payroll.salary-input/3","period":"2026-03","monthlyGross":"4000.00","taxClass":"I","bundesland":"NW","childrenCount":3,"childrenUnder25":0}"""
        val decoded = SalaryJson.decodeInput(text)
        assertEquals(0, decoded.childrenUnder25)
        assertTrue(SalaryJson.encodeInput(decoded).contains("\"childrenUnder25\":0"))
        assertEquals(decoded, SalaryJson.decodeInput(SalaryJson.encodeInput(decoded)))
        // A document written before it existed has none and is written as before.
        val before = SalaryJson.decodeInput(text.replace(",\"childrenUnder25\":0", ""))
        assertEquals(null, before.childrenUnder25)
        assertTrue(!SalaryJson.encodeInput(before).contains("childrenUnder25"))
        // A cross-field rule the schema cannot express; the codec enforces it.
        assertFailsWith<ContractViolation> { SalaryJson.decodeInput(text.replace("\"childrenUnder25\":0", "\"childrenUnder25\":4")) }
    }
}
