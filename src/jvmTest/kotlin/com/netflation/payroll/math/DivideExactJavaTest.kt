// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.math

import com.netflation.payroll.PapMath
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * [PapMath.divideExact] against the Java call it stands for, `BigDecimal.divide(divisor)`: the same value where the quotient
 * terminates, an error where it does not. Random operands of the shapes the PAP divides (amounts and rates by small numbers
 * and powers of ten), with a fixed seed.
 */
class DivideExactJavaTest {
    @Test
    fun agreesWithJavaOnRandomOperands() {
        val random = Random(20261111)
        val divisors = listOf("1", "2", "4", "5", "8", "12", "16", "25", "100", "200", "360", "1000", "0.5", "0.25", "1.25", "3", "7", "12.5", "0.03", "-4", "-12")
        var terminating = 0
        repeat(40_000) {
            val scale = random.nextInt(0, 7)
            val a = java.math.BigDecimal.valueOf(random.nextLong(-5_000_000_000_000L, 5_000_000_000_000L), scale)
            val b = if (random.nextInt(4) == 0) java.math.BigDecimal.valueOf(random.nextLong(1, 100_000), random.nextInt(0, 5)) else java.math.BigDecimal(divisors.random(random))
            val expected = runCatching { a.divide(b) }.getOrNull()
            val ours = { PapMath.divideExact(PapMath.bd(a.toPlainString()), PapMath.bd(b.toPlainString())) }
            if (expected == null) {
                assertFailsWith<IllegalStateException>("$a / $b") { ours() }
            } else {
                terminating++
                assertEquals(0, expected.compareTo(java.math.BigDecimal(ours().toPlainString())), "$a / $b")
            }
        }
        assert(terminating > 10_000) { "too few terminating cases: $terminating" }
    }
}
