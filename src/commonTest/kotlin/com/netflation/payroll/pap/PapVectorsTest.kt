// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.pap

import com.netflation.payroll.PapMath
import com.netflation.payroll.PapProgram
import com.netflation.payroll.ruleset.RulesetRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

typealias VectorList = List<Triple<String, Map<String, String>, Map<String, String>>>

/** Differential tests: generated PAP code vs official BMF vectors. */
class PapVectorsTest {
    private fun mismatches(vectors: VectorList, program: () -> PapProgram): List<String> {
        val failures = mutableListOf<String>()
        for ((id, inputs, expected) in vectors) {
            val pap = program()
            for ((k, v) in inputs) pap.setInput(k, v)
            pap.MAIN()
            for ((name, want) in expected) {
                val got = pap.getOutput(name)
                if (PapMath.cmp(got, PapMath.bd(want)) != 0) {
                    failures += "$id $name expected=$want got=${got.toPlainString()} inputs=$inputs"
                }
            }
        }
        return failures
    }

    private fun check(vectors: VectorList, program: () -> PapProgram) {
        val f = mismatches(vectors, program)
        assertTrue(f.isEmpty(), "${f.size} mismatches of ${vectors.size} vectors:\n" + f.take(15).joinToString("\n"))
    }

    /**
     * 2027 is provisional: the program is built by hand from the BMF draft of 8 October 2026, and the
     * only figures of the BMF for that year are the two Prüftabellen of the draft itself. The generated program reproduces
     * all 516 of them; the 2026 program misses most (Grundfreibetrag, Pauschbetrag, tariff, ceilings, care surcharge).
     */
    @Test
    fun lohnsteuer2027MatchesThePrueftabelleOfTheDraft() {
        val vectors = LohnsteuerVectors2027Prueftabelle.vectors
        assertEquals(516, vectors.size)
        assertEquals(RulesetRegistry.bundled.withPreview().forDate(2027, 1).papSha256, LohnsteuerVectors2027Prueftabelle.PAP_SHA256, "the program the preview runs")
        check(vectors) { Lohnsteuer2027() }
        assertTrue(mismatches(vectors) { Lohnsteuer2026() }.size > 400)
    }
}
