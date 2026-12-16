// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.web

import com.netflation.payroll.Engine
import com.netflation.payroll.Money
import com.netflation.payroll.assessment.IncomeTaxEstimate
import com.netflation.payroll.contract.IncomeTaxJson
import com.netflation.payroll.contract.SalaryJson
import com.netflation.payroll.bundledRulesets
import com.netflation.payroll.ruleset.RulesetRegistry
import com.netflation.payroll.salary.ReverseCalculator
import com.netflation.payroll.salary.SalaryCalculator
import com.netflation.payroll.salary.ZusatzversorgungKassen
import com.netflation.payroll.tariff.TariffJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The engine in the browser: one JSON-in/JSON-out entry point over the existing contract.
//
// Both functions take and return text. Amounts are decimal strings exactly as in `contracts/schema`; no number
// crosses this boundary, so no float can touch money. Everything runs on the device; nothing here reaches a network.
//
// Errors are thrown as ordinary JavaScript errors: a document that breaks the contract, or a month without an enacted
// ruleset, surfaces as an `Error` whose `message` names the problem. There is no silent fallback to another year.

/**
 * Calculates [inputJson], a `netflation.payroll.salary-input/3` document (versions 1 and 2 are read too), and returns the
 * `netflation.payroll.salary-result/3` document as text. The result carries `engineVersion` and `rulesetId`.
 *
 * With [preview] the next year's proposed ruleset is selected by date, where [payrollMeta] lists a preview year; the caller must
 * label such a result as a preview. Without it only enacted rulesets are used.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun calculateSalary(inputJson: String, preview: Boolean = false): String {
    val calculator = if (preview) previewCalculator else enactedCalculator
    return SalaryJson.encodeResult(calculator.calculate(SalaryJson.decodeInput(inputJson)))
}

/**
 * What this build can calculate, as a JSON document: `engineVersion`, the two schema ids, the enacted `supportedYears`,
 * the `previewYears` (proposed rulesets of the year after the newest enacted one) and every bundled ruleset with its
 * `id`, `year`, `validFromMonth` and `status` (`ENACTED`, `PROPOSED` or `DRAFT`); a proposed ruleset also lists its `pending`
 * items (`kind`: `PAP_DRAFT`, `CEILINGS_CABINET`, `CEILINGS_CONSENTED` or `CARE_BILL`, and the `date` of that stage), which a
 * page shows with its preview label.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun payrollMeta(): String {
    val registry = RulesetRegistry.bundled
    return buildJsonObject {
        put("engineVersion", Engine.VERSION)
        put("inputSchema", SalaryJson.INPUT_SCHEMA)
        put("resultSchema", SalaryJson.RESULT_SCHEMA)
        put("supportedYears", buildJsonArray { registry.supportedYears.forEach { add(JsonPrimitive(it)) } })
        put("previewYears", buildJsonArray { registry.previewYears.forEach { add(JsonPrimitive(it)) } })
        put(
            "rulesets",
            buildJsonArray {
                for (r in bundledRulesets()) {
                    add(
                        buildJsonObject {
                            put("id", r.id)
                            put("year", r.year)
                            put("validFromMonth", r.validFromMonth)
                            put("status", r.status.name)
                            // What is still provisional in a proposed ruleset, each with the ISO date of its stage; absent otherwise.
                            if (r.pending.isNotEmpty()) {
                                put(
                                    "pending",
                                    buildJsonArray {
                                        for (item in r.pending) add(buildJsonObject { put("kind", item.kind.name); put("date", item.date) })
                                    },
                                )
                            }
                        },
                    )
                }
            },
        )
        // The Kassen a form can offer for the Zusatzversorgung, with the months their sourced rates cover (yyyy-mm).
        put(
            "zusatzversorgungKassen",
            buildJsonArray {
                for (k in ZusatzversorgungKassen.all) {
                    add(
                        buildJsonObject {
                            put("id", k.id)
                            put("name", k.name)
                            put("shortName", k.shortName)
                            put("region", k.region.name)
                            put("from", "${k.firstMonth / 100}-${(k.firstMonth % 100).toString().padStart(2, '0')}")
                            put("to", "${k.lastMonth / 100}-${(k.lastMonth % 100).toString().padStart(2, '0')}")
                            put("reviewStatus", k.reviewStatus)
                        },
                    )
                }
            },
        )
    }.toString()
}

/**
 * The TVöD pay tables this build carries, as a `netflation.payroll.tariff-catalog/1` document: every area (`tvoed-bund`,
 * `tvoed-vka`, `tvoed-sue`, `tvoed-p`) with its groups (and the Stufen a group leaves empty), the months its tables cover
 * (`coveredFrom`, `coveredUntil`), each table with its validity and primary source, and the archived source documents.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun tariffCatalog(): String = TariffJson.catalog()

/**
 * The pay of a tariff position: [inputJson] is a `netflation.payroll.tariff-pay-input/1` document (area, group, step, period,
 * optional working time, Tarifgebiet, Jahressonderzahlung year and sector, and the month the current Stufe began). Returns the
 * `netflation.payroll.tariff-pay-result/1` document: the table used, full-time and pro-rata monthly pay, the
 * Jahressonderzahlung and the next Stufe. A month no table covers, an unknown group or an empty cell is an `Error`.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun tariffPay(inputJson: String): String = TariffJson.pay(TariffJson.decodePayRequest(inputJson))

/**
 * Wunschnetto: the gross a desired monthly net needs (the engine's [ReverseCalculator], found by bisection on the real
 * calculation, so every rule of [calculateSalary] applies). [inputJson] is a `netflation.payroll.salary-input/3` document whose
 * own `monthlyGross` is ignored; [desiredNetMonthly] is a decimal string in whole cents ("2500.00"). With [preview] the next
 * year's proposed ruleset is used, as in [calculateSalary].
 *
 * Returns a `netflation.payroll.gross-for-net-result/1` document: `reachable` false when no gross the employment allows reaches
 * the wish, else `reachable` true, `exact` (false when no gross gives exactly the wish; the result then reaches it with the
 * least to spare), `desiredNet`, and the `input` and `result` documents of the gross found.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun grossForNet(inputJson: String, desiredNetMonthly: String, preview: Boolean = false): String {
    val registry = if (preview) RulesetRegistry.bundled.withPreview() else RulesetRegistry.bundled
    val calculator = if (preview) previewCalculator else enactedCalculator
    val template = SalaryJson.decodeInput(inputJson)
    val wish = Money.parse(desiredNetMonthly)
    return when (val found = ReverseCalculator(calculator, registry).grossFor(wish, template)) {
        ReverseCalculator.Outcome.NotReachable -> buildJsonObject {
            put("schema", GROSS_FOR_NET_SCHEMA)
            put("reachable", false)
        }
        is ReverseCalculator.Outcome.Found -> buildJsonObject {
            put("schema", GROSS_FOR_NET_SCHEMA)
            put("reachable", true)
            put("exact", found.exact)
            put("desiredNet", Money.format2(found.desiredNet))
            put("input", Json.parseToJsonElement(SalaryJson.encodeInput(found.input)))
            put("result", Json.parseToJsonElement(SalaryJson.encodeResult(found.result)))
        }
    }.toString()
}

private const val GROSS_FOR_NET_SCHEMA = "netflation.payroll.gross-for-net-result/1"

/**
 * Estimates the income tax assessment of a year from [inputJson], a `netflation.payroll.income-tax-input/1` document, and returns
 * the `netflation.payroll.income-tax-result/1` document as text: the year's income tax, Soli and church tax with para 34 (1) EStG
 * on extraordinary income (the Fünftelregelung of an Abfindung) and the Progressionsvorbehalt (para 32b), the same without the
 * extraordinary income, and their difference, the tax on the extraordinary income. The input gives the incomes, or a year of
 * wages from which they are derived (the Pauschbeträge and the deductible contributions).
 *
 * With [preview] the year after the newest enacted one is estimated on its proposed ruleset's tariff, where [payrollMeta] lists
 * it as a preview year; the result says `preview: true` and the caller must label it.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun estimateIncomeTax(inputJson: String, preview: Boolean = false): String =
    IncomeTaxJson.estimate(inputJson, if (preview) previewEstimate else enactedEstimate)

private val enactedEstimate by lazy { IncomeTaxEstimate(RulesetRegistry.bundled) }
private val previewEstimate by lazy { IncomeTaxEstimate(RulesetRegistry.bundled.withPreview()) }
private val enactedCalculator by lazy { SalaryCalculator(RulesetRegistry.bundled) }
private val previewCalculator by lazy { SalaryCalculator(RulesetRegistry.bundled.withPreview()) }
