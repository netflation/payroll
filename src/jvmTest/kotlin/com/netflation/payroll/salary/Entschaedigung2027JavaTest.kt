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
import kotlin.test.assertTrue

/**
 * The payout month without salary ([SalaryInput.monthlyGross] 0) in 2027, the preview year. The BMF interface does not serve 2027
 * yet (its 2027 address answered with a redirect, 13 December 2026), so the oracle is the proposed program (the BMF's draft of
 * 8 October 2026) run as Java (`lohnsteuer-2027-java.json`, ids j2027s-, written only after that run
 * reproduced every value of the draft Prüftabelle and every BMF interface figure). As against the BMF interface for 2026: the engine's
 * PAP request must be the vector's inputs, and its tax, Soli and church-tax base on the payment the program's STS, SOLZS and BKS.
 */
class Entschaedigung2027JavaTest {
    private val registry = RulesetRegistry.bundled.withPreview()
    private val calculator = SalaryCalculator(registry)
    private val doc = Json.parseToJsonElement(File("contracts/vectors/lohnsteuer-2027-java.json").readText()).jsonObject
    private val vectors = doc.getValue("vectors").jsonArray.map { it.jsonObject }.associateBy { it.getValue("id").jsonPrimitive.content }

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun same(expected: BigDecimal, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(expected, actual) == 0, "$what: expected ${expected.toPlainString()}, got ${actual.toPlainString()}")

    private fun check(id: String, input: SalaryInput, month: Int, earlier: String = "0", church: String = "0.00") {
        val rules = registry.forDate(2027, month)
        assertEquals(rules.papSha256, doc.getValue("provenance").jsonObject.getValue("papSha256").jsonPrimitive.content)
        val v = vectors.getValue(id)
        val request = v.getValue("inputs").jsonObject.mapValues { it.value.jsonPrimitive.content }
        val answer = v.getValue("outputs").jsonObject.mapValues { it.value.jsonPrimitive.content }
        val amount = input.oneOffs.filter { it.month == month }.fold(BigDecimal.ZERO) { s, p -> s + p.amount }
        val plan = PapPlan(taxableMonthly = BigDecimal.ZERO, oneOff = amount, oneOffEntschaedigung = amount, earlierOneOffs = d(earlier), earlierEntschaedigung = d(earlier))
        assertEquals(request, PapAdapter.inputs(input.copy(month = month), rules, plan), "$id: the engine's PAP request")
        val oneOff = calculator.calculate(input).oneOffs.single { it.month == month }
        val cent = Money.parse("0.01")
        same(PapMath.bd(answer.getValue("STS")) * cent, oneOff.taxes.lohnsteuer, "$id Lohnsteuer")
        same(PapMath.bd(answer.getValue("SOLZS")) * cent, oneOff.taxes.solidaritaetszuschlag, "$id Soli")
        same(PapMath.bd(answer.getValue("BKS")) * cent, oneOff.taxes.kirchensteuerBasis, "$id church-tax base")
        same(d(church), oneOff.taxes.kirchensteuer, "$id church tax")
    }

    private fun payout(taxClass: TaxClass, vararg payments: OneOffPayment, month: Int = 1, church: Boolean = false) =
        SalaryInput(2027, month, d("0"), taxClass, Bundesland.NW, churchMember = church, oneOffs = payments.toList())

    private fun abfindung(amount: String, month: Int) = OneOffPayment(d(amount), month, entschaedigung = true)

    /** 50,000 EUR in January 2027, class I (Arbeitslosengeld afterwards): LSt 9,973.00, the worked example's figure. */
    @Test
    fun class1() = check("j2027s-0020", payout(TaxClass.I, abfindung("50000", 1)), 1)

    /** The same in class VI (a new job elsewhere): LSt 16,744.00, the worked example's figure. */
    @Test
    fun class6() = check("j2027s-0021", payout(TaxClass.VI, abfindung("50000", 1)), 1)

    /** A second instalment of 15,000 EUR in June after 20,000 EUR in March. */
    @Test
    fun secondInstalment() = check("j2027s-0024", payout(TaxClass.I, abfindung("20000", 3), abfindung("15000", 6), month = 6), 6, earlier = "20000")

    /** Class VI, church tax in NRW, 120,000 EUR: the Soli is due. */
    @Test
    fun class6HighWithChurchTax() = check("j2027s-0025", payout(TaxClass.VI, abfindung("120000", 1), church = true), 1, church = "4152.96")
}
