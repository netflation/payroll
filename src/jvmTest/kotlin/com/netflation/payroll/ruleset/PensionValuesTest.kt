// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.ruleset

import com.netflation.payroll.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The pension values outside the PAP: the aktueller Rentenwert by date (Rentenwertbestimmungsverordnung 2023 to 2026).
 */
class PensionValuesTest {
    private val registry = RulesetRegistry.bundled

    @Test
    fun theRentenwertChangesOnTheFirstOfJuly() {
        assertEquals(Money.parse("40.79"), Rentenwert.at(2026, 6)!!.value)
        assertEquals(Money.parse("42.52"), Rentenwert.at(2026, 7)!!.value)
        assertEquals(Money.parse("42.52"), Rentenwert.at(2026, 11)!!.value)
        assertEquals("rwbestv-2026", Rentenwert.at(2027, 6)!!.source)
        assertEquals(Money.parse("37.60"), Rentenwert.at(2023, 7)!!.value)
        assertEquals(Money.parse("39.32"), Rentenwert.at(2025, 1)!!.value)
        assertNull(Rentenwert.at(2023, 6), "before July 2023 East and West had their own Rentenwert; the engine carries none")
    }
}
