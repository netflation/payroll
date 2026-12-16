// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// GENERATED from contracts/rulesets/*.json (--from-year 2025). DO NOT EDIT.
package com.netflation.payroll.salary

import com.netflation.payroll.PapProgram
import com.netflation.payroll.pap.Lohnsteuer2025
import com.netflation.payroll.pap.Lohnsteuer2026
import com.netflation.payroll.pap.Lohnsteuer2027

/** The PAP programs of the rulesets (GeneratedRulesets), by the name a ruleset's `papProgram` gives. */
internal object GeneratedPapPrograms {
    fun create(name: String): PapProgram? = when (name) {
        "Lohnsteuer2025" -> Lohnsteuer2025()
        "Lohnsteuer2026" -> Lohnsteuer2026()
        "Lohnsteuer2027" -> Lohnsteuer2027()
        else -> null
    }
}
