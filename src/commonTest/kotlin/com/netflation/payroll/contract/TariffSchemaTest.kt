// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.contract

import kotlin.test.Test
import kotlin.test.assertEquals

/** Every tariff file conforms to its schema (the generator checks the rest: dates, coverage, sources). */
class TariffSchemaTest {
    private val schema = MiniJsonSchema(ContractFiles.get("schema/tariff.schema.json"))

    @Test
    fun everyTariffFileConformsToTheSchema() {
        val files = ContractFiles.under("tariffs/")
        assertEquals(setOf("tariffs/tvoed-bund.json", "tariffs/tvoed-vka.json", "tariffs/tvoed-sue.json", "tariffs/tvoed-p.json"), files.keys)
        for ((path, text) in files) assertEquals(emptyList(), schema.validate(text), path)
    }

    @Test
    fun theSchemaRefusesAnAmountAsANumberAndAnUnknownField() {
        val text = ContractFiles.get("tariffs/tvoed-p.json")
        assertEquals(1, schema.validate(text.replaceFirst("\"reviewStatus\": \"unreviewed\"", "\"reviewStatus\": \"maybe\"")).size)
        assertEquals(1, schema.validate(text.replaceFirst("\"steps\":", "\"extra\": 1, \"steps\":")).size)
        assertEquals(1, schema.validate(text.replaceFirst("\"hours\": \"39\"", "\"hours\": 39")).size)
    }
}
