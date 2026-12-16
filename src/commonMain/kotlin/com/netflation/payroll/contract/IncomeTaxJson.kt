// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.contract

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Engine
import com.netflation.payroll.Money
import com.netflation.payroll.assessment.AssessedTax
import com.netflation.payroll.assessment.IncomeTaxEstimate
import com.netflation.payroll.assessment.IncomeTaxInput
import com.netflation.payroll.assessment.IncomeTaxResult
import com.netflation.payroll.assessment.TaxableFromWages
import com.netflation.payroll.assessment.WageYear
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * JSON form of the income tax estimate ([IncomeTaxEstimate]) as defined by contracts/schema/income-tax-input.schema.json
 * and income-tax-result.schema.json. Amounts are decimal strings, never numbers; unknown fields, a wrong schema and malformed
 * values are refused.
 *
 * An input gives either the incomes themselves (`taxableIncome`, with `extraordinaryIncome` and `progressionIncome`) or a year of
 * wages (`wages`, single assessment only), from which [IncomeTaxEstimate.fromWages] derives them.
 */
object IncomeTaxJson {
    const val INPUT_SCHEMA = "netflation.payroll.income-tax-input/1"
    const val RESULT_SCHEMA = "netflation.payroll.income-tax-result/1"

    private val json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = true
        prettyPrint = false
    }

    private val AMOUNT = Regex("^(0|[1-9][0-9]{0,9})(\\.[0-9]{1,2})?$")
    private val SIGNED = Regex("^-?(0|[1-9][0-9]{0,9})(\\.[0-9]{1,2})?$")
    private val RATE = Regex("^0(\\.[0-9]{1,4})?$")

    /** A decoded input: the estimate's input and, when it was given as wages, the year of wages it came from. */
    class Decoded(val input: IncomeTaxInput, val wages: WageYear?)

    /** Decodes [text], deriving the incomes from wages with [estimate] where the input gives wages. */
    fun decodeInput(text: String, estimate: IncomeTaxEstimate = IncomeTaxEstimate()): Pair<Decoded, TaxableFromWages?> = guarded {
        val dto = json.decodeFromString(InputDto.serializer(), text)
        check(dto.schema == INPUT_SCHEMA) { "schema must be $INPUT_SCHEMA, got ${dto.schema}" }
        check(dto.year in 2000..2100) { "year must be a calendar year, got ${dto.year}" }
        val church = dto.churchTaxRate?.let {
            check(RATE.matches(it)) { "churchTaxRate must be a fraction such as 0.09, got $it" }
            Money.parse(it)
        }
        val w = dto.wages
        if (w != null) {
            check(dto.taxableIncome == null && dto.extraordinaryIncome == null && dto.progressionIncome == null) {
                "give either wages or taxableIncome (with extraordinaryIncome and progressionIncome), not both"
            }
            check(!dto.joint) { "wages are for one person: joint must be false" }
            val year = WageYear(
                year = dto.year,
                wages = amount(w.wages, "wages.wages"),
                extraordinaryWages = amount(w.extraordinaryWages, "wages.extraordinaryWages"),
                wageReplacement = amount(w.wageReplacement, "wages.wageReplacement"),
                pensionContributions = amount(w.pensionContributions, "wages.pensionContributions"),
                healthContributions = amount(w.healthContributions, "wages.healthContributions"),
                careContributions = amount(w.careContributions, "wages.careContributions"),
                unemploymentContributions = amount(w.unemploymentContributions, "wages.unemploymentContributions"),
                sickPayEntitlement = w.sickPayEntitlement,
            )
            val derived = estimate.fromWages(year)
            val input = IncomeTaxInput(dto.year, derived.taxableIncome, derived.extraordinaryIncome, derived.progressionIncome, joint = false, churchTaxRate = church)
            Decoded(input, year) to derived
        } else {
            val taxable = dto.taxableIncome ?: violation("taxableIncome or wages is required")
            check(SIGNED.matches(taxable)) { "taxableIncome must be a decimal string with up to two decimals, got $taxable" }
            val input = IncomeTaxInput(
                year = dto.year,
                taxableIncome = Money.parse(taxable),
                extraordinaryIncome = dto.extraordinaryIncome?.let { amount(it, "extraordinaryIncome") } ?: BigDecimal.ZERO,
                progressionIncome = dto.progressionIncome?.let { amount(it, "progressionIncome") } ?: BigDecimal.ZERO,
                joint = dto.joint,
                churchTaxRate = church,
            )
            Decoded(input, null) to null
        }
    }

    /** Estimates [text] (an income-tax-input document) and returns the income-tax-result document. */
    fun estimate(text: String, estimate: IncomeTaxEstimate = IncomeTaxEstimate()): String {
        val (decoded, derived) = decodeInput(text, estimate)
        val result = guarded { estimate.estimate(decoded.input) }
        return encodeResult(decoded.input, result, derived)
    }

    fun encodeResult(input: IncomeTaxInput, result: IncomeTaxResult, derived: TaxableFromWages? = null): String =
        json.encodeToString(
            ResultDto.serializer(),
            ResultDto(
                schema = RESULT_SCHEMA,
                engineVersion = Engine.VERSION,
                rulesetId = result.rulesetId,
                year = result.year,
                preview = result.preview,
                joint = input.joint,
                fifthRule = result.fifthRule.name,
                taxableIncome = Money.format2(input.taxableIncome),
                extraordinaryIncome = Money.format2(input.extraordinaryIncome),
                progressionIncome = Money.format2(input.progressionIncome),
                zve = Money.format2(result.taxableIncome),
                fromWages = derived?.let {
                    FromWagesDto(
                        pauschbetragOnWages = Money.format2(it.pauschbetragOnWages),
                        pauschbetragOnExtraordinary = Money.format2(it.pauschbetragOnExtraordinary),
                        pauschbetragOnReplacement = Money.format2(it.pauschbetragOnReplacement),
                        sonderausgabenPauschbetrag = Money.format2(it.sonderausgabenPauschbetrag),
                        pensionDeduction = Money.format2(it.pensionDeduction),
                        basicDeduction = Money.format2(it.basicDeduction),
                        otherDeduction = Money.format2(it.otherDeduction),
                        vorsorgeDeduction = Money.format2(it.vorsorgeDeduction),
                    )
                },
                assessed = result.assessed.toDto(),
                withoutExtraordinary = result.withoutExtraordinary.toDto(),
                extraordinaryShare = result.extraordinaryShare.toDto(),
                withoutFifthRule = result.withoutFifthRule.toDto(),
                specialRateRemaining = result.specialRateRemaining?.toPlainString(),
                specialRateWithFifth = result.specialRateWithFifth?.toPlainString(),
            ),
        )

    private fun AssessedTax.toDto() = TaxDto(
        incomeTax = Money.format2(incomeTax),
        solidaritaetszuschlag = Money.format2(solidaritaetszuschlag),
        kirchensteuer = Money.format2(kirchensteuer),
        total = Money.format2(total),
    )

    private fun amount(s: String, what: String): BigDecimal {
        check(AMOUNT.matches(s)) { "$what must be a decimal string with up to two decimals, not negative, got $s" }
        return Money.parse(s)
    }

    private fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: ContractViolation) {
        throw e
    } catch (e: kotlinx.serialization.SerializationException) {
        throw ContractViolation(e.message ?: "invalid JSON")
    } catch (e: IllegalArgumentException) {
        throw ContractViolation(e.message ?: "invalid value")
    }

    private fun violation(message: String): Nothing = throw ContractViolation(message)

    private fun check(ok: Boolean, message: () -> String) {
        if (!ok) violation(message())
    }

    @Serializable
    private class InputDto(
        val schema: String,
        val year: Int,
        val joint: Boolean = false,
        val churchTaxRate: String? = null,
        val taxableIncome: String? = null,
        val extraordinaryIncome: String? = null,
        val progressionIncome: String? = null,
        val wages: WagesDto? = null,
    )

    @Serializable
    private class WagesDto(
        val wages: String,
        val extraordinaryWages: String = "0",
        val wageReplacement: String = "0",
        val pensionContributions: String = "0",
        val healthContributions: String = "0",
        val careContributions: String = "0",
        val unemploymentContributions: String = "0",
        val sickPayEntitlement: Boolean = true,
    )

    @Serializable
    private class TaxDto(val incomeTax: String, val solidaritaetszuschlag: String, val kirchensteuer: String, val total: String)

    @Serializable
    private class FromWagesDto(
        val pauschbetragOnWages: String,
        val pauschbetragOnExtraordinary: String,
        val pauschbetragOnReplacement: String,
        val sonderausgabenPauschbetrag: String,
        val pensionDeduction: String,
        val basicDeduction: String,
        val otherDeduction: String,
        val vorsorgeDeduction: String,
    )

    @Serializable
    private class ResultDto(
        val schema: String,
        val engineVersion: String,
        val rulesetId: String,
        val year: Int,
        val preview: Boolean,
        val joint: Boolean,
        val fifthRule: String,
        val taxableIncome: String,
        val extraordinaryIncome: String,
        val progressionIncome: String,
        val zve: String,
        val fromWages: FromWagesDto?,
        val assessed: TaxDto,
        val withoutExtraordinary: TaxDto,
        val extraordinaryShare: TaxDto,
        val withoutFifthRule: TaxDto,
        val specialRateRemaining: String?,
        val specialRateWithFifth: String?,
    )
}
