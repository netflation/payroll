// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.ruleset.RulesetRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The tax on an Entschädigung ([OneOffPayment.entschaedigung]) in 2025, the first year without the Fünftelregelung in payroll.
 * The BMF interface no longer answers for 2025 ("Der angegebene Zugriffscode existiert nicht!", 12 December 2026) and the web form
 * takes no one-time payment, so the oracle is the 2025 program run as Java (`lohnsteuer-2025-java.json`, ids j2025s-, written only
 * after that run reproduced every Prüftabelle value and every BMF interface figure, the 20
 * Entschädigung vectors of 2026 among them). As against the BMF interface for 2026: the engine's PAP request must be the vector's inputs,
 * and its tax, Soli and church-tax base on the one-off the program's STS, SOLZS and BKS.
 */
class Entschaedigung2025JavaTest {
    private val calculator = SalaryCalculator()
    private val doc = Json.parseToJsonElement(File("contracts/vectors/lohnsteuer-2025-java.json").readText()).jsonObject
    private val vectors = doc.getValue("vectors").jsonArray.map { it.jsonObject }.associateBy { it.getValue("id").jsonPrimitive.content }

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun same(expected: BigDecimal, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(expected, actual) == 0, "$what: expected ${expected.toPlainString()}, got ${actual.toPlainString()}")

    private fun check(id: String, input: SalaryInput, church: String = "0.00") {
        assertEquals(RulesetRegistry.bundled.forDate(2025, input.month).papSha256, doc.getValue("provenance").jsonObject.getValue("papSha256").jsonPrimitive.content)
        val v = vectors.getValue(id)
        val request = v.getValue("inputs").jsonObject.mapValues { it.value.jsonPrimitive.content }
        val answer = v.getValue("outputs").jsonObject.mapValues { it.value.jsonPrimitive.content }
        val payments = input.oneOffs.filter { it.month == input.month }
        val plan = PapPlan(
            taxableMonthly = input.monthlyGross,
            oneOff = payments.fold(BigDecimal.ZERO) { s, p -> s + p.amount },
            oneOffEntschaedigung = payments.filter { it.entschaedigung }.fold(BigDecimal.ZERO) { s, p -> s + p.amount },
        )
        assertEquals(request, PapAdapter.inputs(input, RulesetRegistry.bundled.forDate(2025, input.month), plan), "$id: the engine's PAP request")
        val oneOff = calculator.calculate(input).oneOffs.single { it.month == input.month }
        val cent = Money.parse("0.01")
        same(PapMath.bd(answer.getValue("STS")) * cent, oneOff.taxes.lohnsteuer, "$id Lohnsteuer")
        same(PapMath.bd(answer.getValue("SOLZS")) * cent, oneOff.taxes.solidaritaetszuschlag, "$id Soli")
        same(PapMath.bd(answer.getValue("BKS")) * cent, oneOff.taxes.kirchensteuerBasis, "$id church-tax base")
        same(d(church), oneOff.taxes.kirchensteuer, "$id church tax")
    }

    /** 4,000 EUR a month, class I, 50,000 EUR in December 2025: LSt 19,267.00, Soli 1,059.68. */
    @Test
    fun class1With50000InDecember() = check(
        "j2025s-0000",
        SalaryInput(2025, 12, d("4000"), TaxClass.I, Bundesland.NW, oneOffs = listOf(OneOffPayment(d("50000"), 12, entschaedigung = true))),
    )

    /** 5,000 EUR, class III, church tax in Bayern, two children under 25, 60,000 EUR in June 2025: church tax 8 % of 18,874.00. */
    @Test
    fun class3WithChurchTaxAndChildren() = check(
        "j2025s-0002",
        SalaryInput(2025, 6, d("5000"), TaxClass.III, Bundesland.BY, churchMember = true, childrenCount = 2, oneOffs = listOf(OneOffPayment(d("60000"), 6, entschaedigung = true))),
        church = "1509.92",
    )

    /** 4,500 EUR, class I, church tax in NRW: a 3,000 EUR bonus and a 30,000 EUR Abfindung in December 2025. */
    @Test
    fun bonusAndAbfindungInOneMonth() = check(
        "j2025s-0003",
        SalaryInput(2025, 12, d("4500"), TaxClass.I, Bundesland.NW, churchMember = true, oneOffs = listOf(OneOffPayment(d("3000"), 12), OneOffPayment(d("30000"), 12, entschaedigung = true))),
        church = "1113.03",
    )
}
