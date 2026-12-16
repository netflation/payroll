// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.pap

import com.netflation.payroll.PapMath
import com.netflation.payroll.PapProgram
import com.netflation.payroll.ruleset.RulesetRegistry
import com.ionspin.kotlin.bignum.decimal.BigDecimal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The tax on one-time payments (MSONST, MOSONST, MSOLZSTS) and, up to 2025, the private-insurance amounts (UPVKV) of every
 * program, against the official PAP XML run as Java. No BMF calculator takes a one-off for the earlier years, so the oracle is
 * the BMF's own program on Java's BigDecimal, independent of the generated Kotlin and PapMath. Before it writes a file, the generator
 * proves that run on every value of each program's Prüftabelle and every figure of the BMF interface vectors. Every output is
 * compared, including the DBA outputs the interface leaves out; the generated programs keep those as properties only, outside
 * [PapProgram.getOutput], so they are read by reflection.
 */
class PapJavaVectorsTest {
    private fun check(file: String, year: Int, month: Int, registry: RulesetRegistry = RulesetRegistry.bundled, program: () -> PapProgram) {
        val doc = Json.parseToJsonElement(File("contracts/vectors/$file").readText()).jsonObject
        val sha = doc.getValue("provenance").jsonObject.getValue("papSha256").jsonPrimitive.content
        assertEquals(registry.forDate(year, month).papSha256, sha, "$file is not the program the engine runs in $month/$year")
        val dba = doc.getValue("dbaOutputs").jsonArray.map { it.jsonPrimitive.content }.toSet()
        val vectors = doc.getValue("vectors").jsonArray.map { it.jsonObject }
        val failures = mutableListOf<String>()
        var oneOffTax = 0
        for (v in vectors) {
            val pap = program()
            val inputs = v.getValue("inputs").jsonObject
            for ((k, x) in inputs) pap.setInput(k, x.jsonPrimitive.content)
            pap.MAIN()
            for ((name, want) in v.getValue("outputs").jsonObject) {
                val got = if (name in dba) pap.javaClass.getMethod("get$name").invoke(pap) as BigDecimal else pap.getOutput(name)
                if (PapMath.cmp(got, PapMath.bd(want.jsonPrimitive.content)) != 0) {
                    failures += "${v.getValue("id").jsonPrimitive.content} $name expected=${want.jsonPrimitive.content} got=${got.toPlainString()} inputs=$inputs"
                }
            }
            if (v.getValue("outputs").jsonObject.getValue("STS").jsonPrimitive.content != "0") oneOffTax++
        }
        assertTrue(vectors.size >= 895, "$file has ${vectors.size} vectors")
        assertTrue(oneOffTax >= 600, "$file: a tax on the one-off in only $oneOffTax vectors")
        assertTrue(failures.isEmpty(), "$file: ${failures.size} mismatches of ${vectors.size} vectors:\n" + failures.take(15).joinToString("\n"))
    }

    @Test fun lohnsteuer2025() = check("lohnsteuer-2025-java.json", 2025, 1) { Lohnsteuer2025() }

    /** 2026 has a BMF interface; this file adds the DBA outputs (VFRB…, WVFRB…) the interface does not report. */
    @Test fun lohnsteuer2026() = check("lohnsteuer-2026-java.json", 2026, 1) { Lohnsteuer2026() }

    /**
     * 2027, the preview year: the BMF interface does not serve it yet, so the proposed program (the BMF's draft of 8 October
     * 2026), proven on its draft Prüftabelle, is the oracle of its one-off and Entschädigung cases, the payout month without
     * salary included.
     */
    @Test fun lohnsteuer2027Preview() = check("lohnsteuer-2027-java.json", 2027, 1, RulesetRegistry.bundled.withPreview()) { Lohnsteuer2027() }
}
