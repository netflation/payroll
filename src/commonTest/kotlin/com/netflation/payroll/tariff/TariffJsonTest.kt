// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.tariff

import com.netflation.payroll.Engine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TariffJsonTest {
    private fun request(extra: String = "") =
        """{"schema":"netflation.payroll.tariff-pay-input/1","area":"tvoed-vka","group":"E 9b","step":3,"period":"2026-05"$extra}"""

    private fun pay(text: String): JsonObject = Json.parseToJsonElement(TariffJson.pay(TariffJson.decodePayRequest(text))).jsonObject

    private fun JsonObject.s(key: String) = getValue(key).jsonPrimitive.content

    @Test
    fun theCatalogListsAreasGroupsTablesAndSources() {
        val c = Json.parseToJsonElement(TariffJson.catalog()).jsonObject
        assertEquals(TariffJson.CATALOG_SCHEMA, c.s("schema"))
        assertEquals(Engine.VERSION, c.s("engineVersion"))
        val areas = c.getValue("areas").jsonArray.map { it.jsonObject }
        assertEquals(listOf("tvoed-bund", "tvoed-vka", "tvoed-sue", "tvoed-p"), areas.map { it.s("id") })
        val vka = areas[1]
        assertEquals("2027-03", vka.s("coveredUntil"))
        val e1 = vka.getValue("groups").jsonArray.first().jsonObject
        assertEquals("E 1", e1.s("id"))
        assertEquals("[1]", e1.getValue("emptySteps").toString())
        assertEquals("""["general","hospital-care"]""", vka.getValue("jahressonderzahlungSectors").toString())
        val last = vka.getValue("tables").jsonArray.last().jsonObject
        assertEquals("2026-05", last.s("validFrom"))
        assertEquals(JsonNull, last.getValue("validTo"))
        val docIds = c.getValue("documents").jsonArray.map { it.jsonObject.s("id") }
        assertTrue(last.getValue("source").jsonObject.s("document") in docIds)
    }

    @Test
    fun aPayRequestReturnsMonthlyPayJahressonderzahlungAndNextStufe() {
        val r = pay(request(""","inStepSince":"2024-03""""))
        assertEquals(TariffJson.PAY_RESULT_SCHEMA, r.s("schema"))
        assertEquals("tvoed-vka-2026-05", r.getValue("table").jsonObject.s("id"))
        assertEquals("39", r.s("regularWeeklyHours"))
        assertEquals("4203.56", r.s("fullTimeMonthly"))
        assertEquals("4203.56", r.s("monthly"))
        val j = r.getValue("jahressonderzahlung").jsonObject
        assertEquals("3573.03", j.s("amount"))
        assertEquals("0.85", j.s("rate"))
        assertEquals("2026-11", j.s("paidIn"))
        val n = r.getValue("nextStep").jsonObject
        assertEquals("2027-03", n.s("from"))
        assertEquals("4690.55", n.s("monthly"))
        assertEquals("486.99", n.s("increase"))
    }

    @Test
    fun workingTimeTarifgebietAndSectorAreRead() {
        val r = pay(request(""","workingTime":{"weeklyHours":"30"},"jahressonderzahlungSector":"hospital-care""""))
        assertEquals("3233.51", r.s("monthly"))
        val j = r.getValue("jahressonderzahlung").jsonObject
        assertEquals("0.85", j.s("bandRate")) // E 9b in a hospital: the 9a-to-15 band
        assertEquals("3233.51", j.s("base"))
        assertEquals("2748.48", j.s("amount")) // 3,233.51 x 85 % = 2,748.4835
    }

    @Test
    fun aJahressonderzahlungYearNotYetCoveredIsLeftOutUnlessAskedFor() {
        val r = pay(request("").replace("2026-05", "2027-02"))
        assertEquals(JsonNull, r.getValue("jahressonderzahlung"))
        assertEquals(JsonNull, r.getValue("nextStep"))
        assertFailsWith<TariffNotCoveredException> { pay(request(""","jahressonderzahlungYear":2027""").replace("2026-05", "2027-02")) }
        assertEquals("2025", pay(request(""","jahressonderzahlungYear":2025""")).getValue("jahressonderzahlung").jsonObject.s("year"))
    }

    @Test
    fun malformedRequestsAreRefused() {
        assertFailsWith<TariffInputException> { TariffJson.decodePayRequest(request(""","extra":1""")) }
        assertFailsWith<TariffInputException> { TariffJson.decodePayRequest(request().replace("tariff-pay-input/1", "tariff-pay-input/2")) }
        assertFailsWith<TariffInputException> { TariffJson.decodePayRequest(request().replace("\"step\":3", "\"step\":\"3\"")) }
        assertFailsWith<TariffInputException> { TariffJson.decodePayRequest(request(""","workingTime":{"percent":"50","weeklyHours":"20"}""")) }
        assertFailsWith<TariffInputException> { TariffJson.decodePayRequest(request(""","workingTime":{"percent":50}""")) }
        assertFailsWith<TariffInputException> { TariffJson.decodePayRequest(request(""","tarifgebiet":"north"""")) }
        assertFailsWith<TariffInputException> { TariffJson.decodePayRequest("[]") }
        assertFailsWith<TariffInputException> { TariffJson.decodePayRequest("not json") }
        assertFailsWith<EmptyTariffCellException> { pay(request().replace("\"E 9b\",\"step\":3", "\"E 1\",\"step\":1")) }
        assertFailsWith<TariffNotCoveredException> { pay(request().replace("2026-05", "2018-02")) }
    }
}
