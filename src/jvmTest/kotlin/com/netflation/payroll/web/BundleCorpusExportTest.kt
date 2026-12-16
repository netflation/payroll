// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.web

import com.netflation.payroll.Engine
import com.netflation.payroll.Money
import com.netflation.payroll.contract.ContractFiles
import com.netflation.payroll.contract.SalaryJson
import com.netflation.payroll.salary.Bundesland
import com.netflation.payroll.salary.OneOffPayment
import com.netflation.payroll.salary.Rechtskreis
import com.netflation.payroll.salary.SalaryCalculator
import com.netflation.payroll.salary.SalaryInput
import com.netflation.payroll.salary.SocialReferenceVectors
import com.netflation.payroll.salary.SpecialEmployment
import com.netflation.payroll.salary.TaxClass
import com.netflation.payroll.tariff.TariffJson
import com.netflation.payroll.tariff.Tariffs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Writes the reference corpus as one file for `npm/test/bundle-corpus.test.mjs`, which runs it through the browser bundle (the
 * production build, as the package exports it). The cases are the contribution vectors of every ruleset period
 * (contracts/vectors/social-reference.json, tax class I), the contract's valid examples, and every cell of every shipped TVöD pay table as a pay request.
 *
 * Each case has the input document, the vector's contributions where it has them, and the JVM engine's result document. The JVM
 * engine is the reference build: its tax is held to the BMF's program in the JVM tests (PapJavaVectorsTest, PapVectorsTest), and
 * the bundle must return the same document, character for character. A regression that exists only in the JavaScript build, or
 * only in its minified and tree-shaken production form, fails there.
 *
 * Gradle's `exportBundleCorpus` passes the target path as the system property `bundleCorpus.out`; without it (jvmTest, an IDE
 * run) nothing is written.
 */
class BundleCorpusExportTest {
    private val calculator = SalaryCalculator()

    private fun input(v: SocialReferenceVectors.Vector): SalaryInput {
        val i = v.inputs
        val children = i.getValue("children").toInt()
        val month = i.getValue("month").toInt()
        return SalaryInput(
            year = i.getValue("year").toInt(),
            month = month,
            monthlyGross = Money.parse(i.getValue("gross")),
            taxClass = TaxClass.I,
            bundesland = Bundesland.valueOf(i.getValue("land")),
            churchMember = i.getValue("church") == "true",
            childrenCount = children,
            over23 = children > 0 || i.getValue("surcharge") == "true",
            zusatzbeitragTotal = i.getValue("zusatz").takeIf { it != "avg" }?.let(Money::parse),
            special = when (i.getValue("employment")) {
                "midijob" -> SpecialEmployment.Uebergangsbereich
                "minijob" -> SpecialEmployment.MiniJob
                else -> SpecialEmployment.None
            },
            minijobPensionExempt = i.getValue("exempt") == "true",
            rechtskreis = if (i.getValue("rechtskreis") == "ost") Rechtskreis.OST else Rechtskreis.WEST,
            oneOffs = i["oneOff"]?.let { listOf(OneOffPayment(Money.parse(it), month)) } ?: emptyList(),
        )
    }

    private fun case(id: String, inputJson: String, expected: Map<String, String>) = JsonObject(
        mapOf(
            "id" to JsonPrimitive(id),
            "input" to JsonPrimitive(inputJson),
            "expected" to JsonObject(expected.mapValues { JsonPrimitive(it.value) }),
            "jvmResult" to JsonPrimitive(SalaryJson.encodeResult(calculator.calculate(SalaryJson.decodeInput(inputJson)))),
        ),
    )

    @Test
    fun writeTheCorpusForTheBundleCheck() {
        val cases = mutableListOf<JsonObject>()

        // The employee's four contribution lines of each vector, as the bundle's result names them (a vector with a one-time
        // payment holds that payment's contributions, which the month's lines do not show: its document is compared only).
        for (v in SocialReferenceVectors.vectors) {
            val expected = if ("oneOff" in v.inputs) emptyMap() else
                listOf("health", "care", "pension", "unemployment").mapNotNull { k -> v.outputs[k]?.let { "social.$k" to Money.format2(Money.parse(it)) } }.toMap()
            cases += case(v.id, SalaryJson.encodeInput(input(v)), expected)
        }
        val vectorCases = cases.size

        // The contract's valid examples, passed as written (not re-encoded), so the bundle also reads the documents the contract defines.
        for ((path, text) in ContractFiles.under("examples/")) {
            if (path.startsWith("examples/salary-input-")) cases += case(path, text, emptyMap())
        }

        assertTrue(vectorCases > 500, "the contribution vectors are missing: only $vectorCases")
        assertTrue(cases.size > vectorCases + 10, "the contract examples are missing")

        val invalid = ContractFiles.under("examples/invalid/").filterKeys { it.contains("/input-") }
        assertTrue(invalid.size >= 4, "the invalid input examples are missing")

        // Every cell of every shipped table, as tariffPay answers it in the table's first month.
        val tariffCases = mutableListOf<JsonObject>()
        for (data in Tariffs.areas) {
            for (table in data.tables) {
                for (group in data.groups) {
                    for (step in 1..6) {
                        if (table.amount(group, step) == null) continue
                        val request = JsonObject(
                            mapOf(
                                "schema" to JsonPrimitive(TariffJson.PAY_INPUT_SCHEMA),
                                "area" to JsonPrimitive(data.area.id),
                                "group" to JsonPrimitive(group),
                                "step" to JsonPrimitive(step),
                                "period" to JsonPrimitive(table.validFrom.toString()),
                            ),
                        ).toString()
                        tariffCases += JsonObject(
                            mapOf(
                                "id" to JsonPrimitive("${table.id} $group $step"),
                                "input" to JsonPrimitive(request),
                                "jvmResult" to JsonPrimitive(TariffJson.pay(TariffJson.decodePayRequest(request))),
                            ),
                        )
                    }
                }
            }
        }
        // 3 Bund and 3 VKA tables of 101 cells, 4 SuE tables of 96, 3 P tables of 62.
        assertTrue(tariffCases.size == 2 * 3 * 101 + 4 * 96 + 3 * 62, "${tariffCases.size} tariff cells")

        val out = System.getProperty("bundleCorpus.out") ?: return
        val document = JsonObject(
            mapOf(
                "schema" to JsonPrimitive("netflation.payroll.bundle-corpus/1"),
                "engineVersion" to JsonPrimitive(Engine.VERSION),
                "cases" to JsonArray(cases),
                "tariffCases" to JsonArray(tariffCases),
                "invalid" to JsonArray(
                    invalid.map { (path, text) -> JsonObject(mapOf("id" to JsonPrimitive(path), "input" to JsonPrimitive(text))) },
                ),
            ),
        )
        File(out).also { it.parentFile.mkdirs() }.writeText(document.toString())
    }
}
