// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.tariff

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Engine
import com.netflation.payroll.Money
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * JSON form of the tariff API for the browser entry points (tariffCatalog, tariffPay). Amounts, rates and hours are decimal
 * strings, months are yyyy-MM. Unknown fields and malformed values are rejected with a [TariffInputException]. The
 * TypeScript types of these documents are in npm/tariff.d.ts.
 */
object TariffJson {
    const val CATALOG_SCHEMA = "netflation.payroll.tariff-catalog/1"
    const val PAY_INPUT_SCHEMA = "netflation.payroll.tariff-pay-input/1"
    const val PAY_RESULT_SCHEMA = "netflation.payroll.tariff-pay-result/1"

    private val INPUT_KEYS = setOf(
        "schema", "area", "group", "step", "period", "workingTime", "tarifgebiet",
        "jahressonderzahlungYear", "jahressonderzahlungSector", "inStepSince",
    )
    private val DECIMAL = Regex("^(0|[1-9][0-9]{0,2})(\\.[0-9]{1,4})?$")

    /** A pay request, decoded. [jszYear] null: the year of [period], left out of the result if that year is not covered. */
    data class PayRequest(
        val position: TariffPosition,
        val period: TariffMonth,
        val jszYear: Int?,
        val jszSector: JszSector,
        val inStepSince: TariffMonth?,
    )

    fun catalog(): String = buildJsonObject {
        put("schema", CATALOG_SCHEMA)
        put("engineVersion", Engine.VERSION)
        put(
            "areas",
            buildJsonArray {
                for (a in Tariffs.areas) {
                    add(
                        buildJsonObject {
                            put("id", a.area.id)
                            put("name", a.name)
                            put("title", a.title)
                            put("reviewed", a.reviewed)
                            put("coveredFrom", a.coveredFrom.toString())
                            put("coveredUntil", a.coveredUntil.toString())
                            put("steps", buildJsonArray { (1..6).forEach { add(JsonPrimitive(it)) } })
                            put(
                                "groups",
                                buildJsonArray {
                                    for (g in a.groups) {
                                        add(
                                            buildJsonObject {
                                                put("id", g)
                                                put("emptySteps", buildJsonArray { (a.emptySteps[g] ?: emptySet()).sorted().forEach { add(JsonPrimitive(it)) } })
                                            },
                                        )
                                    }
                                },
                            )
                            put("jahressonderzahlungSectors", buildJsonArray { a.sectors.sorted().forEach { add(JsonPrimitive(sectorId(it))) } })
                            put("tables", buildJsonArray { a.tables.forEach { add(tableJson(it)) } })
                        },
                    )
                }
            },
        )
        put(
            "documents",
            buildJsonArray {
                for (d in Tariffs.documents.values) {
                    add(
                        buildJsonObject {
                            put("id", d.id)
                            put("party", d.party)
                            put("title", d.title)
                            put("date", d.date)
                            put("url", d.url)
                            put("wayback", d.wayback?.let(::JsonPrimitive) ?: JsonNull)
                            put("sha256", d.sha256)
                        },
                    )
                }
            },
        )
    }.toString()

    fun decodePayRequest(text: String): PayRequest {
        val o = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (e: IllegalArgumentException) {
            throw TariffInputException("not JSON: ${e.message}")
        } ?: throw TariffInputException("the request must be a JSON object")
        (o.keys - INPUT_KEYS).firstOrNull()?.let { throw TariffInputException("unknown field '$it'") }
        if (string(o, "schema") != PAY_INPUT_SCHEMA) throw TariffInputException("schema must be $PAY_INPUT_SCHEMA")
        val area = TariffArea.fromId(string(o, "area"))
        val step = (o["step"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            ?: throw TariffInputException("step must be a whole number")
        val workingTime = when (val wt = o["workingTime"]) {
            null, JsonNull -> WorkingTime.FullTime
            is JsonObject -> {
                if (wt.size != 1) throw TariffInputException("workingTime has exactly one of percent or weeklyHours")
                when (val key = wt.keys.single()) {
                    "percent" -> WorkingTime.Percent(decimal(wt, key))
                    "weeklyHours" -> WorkingTime.WeeklyHours(decimal(wt, key))
                    else -> throw TariffInputException("unknown field 'workingTime.$key'")
                }
            }
            else -> throw TariffInputException("workingTime must be an object or null")
        }
        val gebiet = when (optString(o, "tarifgebiet")) {
            null, "west" -> Tarifgebiet.WEST
            "east" -> Tarifgebiet.EAST
            else -> throw TariffInputException("tarifgebiet must be west or east")
        }
        val sector = when (optString(o, "jahressonderzahlungSector")) {
            null, "general" -> JszSector.GENERAL
            "hospital-care" -> JszSector.HOSPITAL_CARE
            else -> throw TariffInputException("jahressonderzahlungSector must be general or hospital-care")
        }
        val jszYear = when (val y = o["jahressonderzahlungYear"]) {
            null, JsonNull -> null
            else -> (y as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: throw TariffInputException("jahressonderzahlungYear must be a whole number")
        }
        return PayRequest(
            position = TariffPosition(area, string(o, "group"), step, workingTime, gebiet),
            period = TariffMonth.parse(string(o, "period")),
            jszYear = jszYear,
            jszSector = sector,
            inStepSince = optString(o, "inStepSince")?.let(TariffMonth::parse),
        )
    }

    /** Calculates [request] and returns the result document as text. */
    fun pay(request: PayRequest): String {
        val monthly = Tariffs.monthly(request.position, request.period)
        val jsz = when (val y = request.jszYear) {
            null -> try {
                Tariffs.jahressonderzahlung(request.position, request.period.year, request.jszSector)
            } catch (e: TariffNotCoveredException) {
                null
            }
            else -> Tariffs.jahressonderzahlung(request.position, y, request.jszSector)
        }
        val next = request.inStepSince?.let { Tariffs.nextStep(request.position, it) }
        val p = request.position
        return buildJsonObject {
            put("schema", PAY_RESULT_SCHEMA)
            put("engineVersion", Engine.VERSION)
            put("area", p.area.id)
            put("group", p.group)
            put("step", p.step)
            put("period", request.period.toString())
            put("tarifgebiet", if (p.tarifgebiet == Tarifgebiet.EAST) "east" else "west")
            put("table", tableJson(monthly.table))
            put("regularWeeklyHours", Money.formatRate(monthly.regularWeeklyHours))
            put("fullTimeMonthly", Money.format2(monthly.fullTimeAmount))
            put("monthly", Money.format2(monthly.amount))
            put(
                "jahressonderzahlung",
                jsz?.let {
                    buildJsonObject {
                        put("year", it.year)
                        put("paidIn", it.paidIn.toString())
                        put("base", Money.format2(it.base))
                        put("bandRate", Money.formatRate(it.bandRate))
                        put("eastFactor", it.eastFactor?.let { f -> JsonPrimitive(Money.formatRate(f)) } ?: JsonNull)
                        put("rate", Money.formatRate(it.rate))
                        put("amount", Money.format2(it.amount))
                    }
                } ?: JsonNull,
            )
            put(
                "nextStep",
                next?.let {
                    buildJsonObject {
                        put("step", it.step)
                        put("from", it.from.toString())
                        put("monthly", it.pay?.let { pay -> JsonPrimitive(Money.format2(pay.amount)) } ?: JsonNull)
                        put("increase", it.increase?.let { inc -> JsonPrimitive(Money.format2(inc)) } ?: JsonNull)
                    }
                } ?: JsonNull,
            )
        }.toString()
    }

    private fun tableJson(t: TariffTable): JsonElement = buildJsonObject {
        put("id", t.id)
        put("validFrom", t.validFrom.toString())
        put("validTo", t.validTo?.let { JsonPrimitive(it.toString()) } ?: JsonNull)
        put(
            "source",
            buildJsonObject {
                put("document", t.source.documentId)
                put("page", t.source.page)
            },
        )
    }

    private fun sectorId(s: JszSector): String = if (s == JszSector.GENERAL) "general" else "hospital-care"

    private fun string(o: JsonObject, key: String): String =
        optString(o, key) ?: throw TariffInputException("$key is required")

    private fun optString(o: JsonObject, key: String): String? = when (val v = o[key]) {
        null, JsonNull -> null
        is JsonPrimitive -> if (v.isString) v.content else throw TariffInputException("$key must be a string")
        is JsonArray, is JsonObject -> throw TariffInputException("$key must be a string")
    }

    private fun decimal(o: JsonObject, key: String): BigDecimal {
        val s = optString(o, key) ?: throw TariffInputException("$key is required")
        if (!DECIMAL.matches(s)) throw TariffInputException("$key must be a decimal string such as \"75\" or \"19.5\", got '$s'")
        return Money.parse(s)
    }
}
