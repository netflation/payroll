// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.contract

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.salary.Benefits
import com.netflation.payroll.salary.BenefitsBreakdown
import com.netflation.payroll.salary.Bundesland
import com.netflation.payroll.salary.CivilServantHealth
import com.netflation.payroll.salary.ChildTaxAllowances
import com.netflation.payroll.salary.AcquisitionMonth
import com.netflation.payroll.salary.CompanyBike
import com.netflation.payroll.salary.CompanyCar
import com.netflation.payroll.salary.DriveType
import com.netflation.payroll.salary.EmployerContributions
import com.netflation.payroll.salary.Employment
import com.netflation.payroll.salary.OneOffPayment
import com.netflation.payroll.salary.OneOffResult
import com.netflation.payroll.salary.PrivateHealth
import com.netflation.payroll.salary.PrivateHealthBasis
import com.netflation.payroll.salary.Rechtskreis
import com.netflation.payroll.salary.SalaryInput
import com.netflation.payroll.salary.SalaryResult
import com.netflation.payroll.salary.SpecialEmployment
import com.netflation.payroll.salary.TaxBreakdown
import com.netflation.payroll.salary.TaxClass
import com.netflation.payroll.salary.TaxFactor
import com.netflation.payroll.salary.Vwl
import com.netflation.payroll.salary.Zusatzversorgung
import com.netflation.payroll.salary.ZusatzversorgungRates
import com.netflation.payroll.salary.ZusatzversorgungResult
import com.netflation.payroll.social.ContributionItem
import com.netflation.payroll.social.SocialContributionsResult
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The text did not conform to the contract (contracts/schema). */
class ContractViolation(message: String) : IllegalArgumentException(message)

/**
 * JSON form of [SalaryInput] and [SalaryResult] as defined by
 * contracts/schema. Amounts are decimal strings, never numbers.
 * Unknown fields, wrong schema versions and malformed values are rejected.
 */
object SalaryJson {
    const val INPUT_SCHEMA = "netflation.payroll.salary-input/3"
    const val RESULT_SCHEMA = "netflation.payroll.salary-result/3"

    /**
     * Older documents stay readable. Version 1 has none of the version 2 fields, which all default to "does not apply".
     * Versions 1 and 2 have at most one one-time payment (`oneOff`), calculated in the calculation month; version 3 has a
     * list (`oneOffs`), each payment and each result with its month.
     */
    private val INPUT_SCHEMA_OLD = setOf("netflation.payroll.salary-input/1", "netflation.payroll.salary-input/2")
    private val RESULT_SCHEMA_OLD = setOf("netflation.payroll.salary-result/1", "netflation.payroll.salary-result/2")

    private val json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = true
        prettyPrint = false
    }

    private val PERIOD = Regex("^[0-9]{4}-(0[1-9]|1[0-2])$")
    private val GROSS = Regex("^(0|[1-9][0-9]{0,8})(\\.[0-9]{1,2})?$")
    private val ZUSATZ = Regex("^0(\\.0[0-9]{0,3})?$")
    private val MONEY = Regex("^(0|[1-9][0-9]{0,9})\\.[0-9]{2}$")
    private val RATE = Regex("^0(\\.[0-9]{1,10})?$")
    private val FACTOR = Regex("^0\\.[0-9]{3}$")
    private val CHILD_TAX_ALLOWANCES = Regex("^([0-5]\\.[05]|6\\.0)$")
    private val RULESET_ID = Regex("^de-[0-9]{4}-(0[1-9]|1[0-2])$")
    private val VERSION = Regex("^[0-9]+\\.[0-9]+\\.[0-9]+$")
    private val SIGNED_MONEY = Regex("^-?(0|[1-9][0-9]{0,9})\\.[0-9]{2}$")
    private val KASSE_ID = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")

    fun encodeInput(input: SalaryInput): String = json.encodeToString(InputDto.serializer(), input.toDto())

    fun decodeInput(text: String): SalaryInput = guarded {
        json.decodeFromJsonElement(InputDto.serializer(), upgradeInput(json.parseToJsonElement(text))).toDomain()
    }

    fun encodeResult(result: SalaryResult): String = json.encodeToString(ResultDto.serializer(), result.toDto())

    /**
     * A version 1 or 2 result does not say in which month its one-time payment was calculated: it was the calculation
     * month of its input, which the caller passes as [calculationMonth] (a saved record does). Without it such a result
     * with a one-time payment is refused.
     */
    fun decodeResult(text: String, calculationMonth: Int? = null): SalaryResult = guarded {
        json.decodeFromJsonElement(ResultDto.serializer(), upgradeResult(json.parseToJsonElement(text), calculationMonth)).toDomain()
    }

    /** A version 1 or 2 input in the version 3 form: its one-time payment, if any, paid in the calculation month. */
    private fun upgradeInput(tree: JsonElement): JsonElement {
        val doc = tree as? JsonObject ?: violation("an input must be a JSON object")
        val schema = (doc["schema"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (schema !in INPUT_SCHEMA_OLD) return doc
        check("oneOffs" !in doc) { "oneOffs needs schema $INPUT_SCHEMA, got $schema" }
        val period = (doc["period"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        check(PERIOD.matches(period)) { "period must be YYYY-MM, got $period" }
        val payments = when (val oneOff = doc["oneOff"]) {
            null, JsonNull -> emptyList()
            is JsonObject -> {
                check("month" !in oneOff) { "oneOff.month needs schema $INPUT_SCHEMA" }
                listOf(JsonObject(oneOff + ("month" to JsonPrimitive(period.substring(5, 7).toInt()))))
            }
            else -> violation("oneOff must be an object or null")
        }
        return JsonObject(doc - "oneOff" + ("schema" to JsonPrimitive(INPUT_SCHEMA)) + ("oneOffs" to JsonArray(payments)))
    }

    /** A version 1 or 2 result in the version 3 form: its one-time payment, if any, calculated in [calculationMonth]. */
    private fun upgradeResult(tree: JsonElement, calculationMonth: Int?): JsonElement {
        val doc = tree as? JsonObject ?: violation("a result must be a JSON object")
        val schema = (doc["schema"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (schema !in RESULT_SCHEMA_OLD) return doc
        check("oneOffs" !in doc) { "oneOffs needs schema $RESULT_SCHEMA, got $schema" }
        val results = when (val oneOff = doc["oneOff"]) {
            null, JsonNull -> emptyList()
            is JsonObject -> {
                check("month" !in oneOff) { "oneOff.month needs schema $RESULT_SCHEMA" }
                val month = calculationMonth ?: violation("a $schema result with a one-time payment needs the calculation month of its input")
                listOf(JsonObject(oneOff + ("month" to JsonPrimitive(month))))
            }
            else -> violation("oneOff must be an object or null")
        }
        return JsonObject(doc - "oneOff" + ("schema" to JsonPrimitive(RESULT_SCHEMA)) + ("oneOffs" to JsonArray(results)))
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

    // ---- input ----

    @Serializable
    private class InputDto(
        val schema: String,
        val period: String,
        val monthlyGross: String,
        val taxClass: String,
        val bundesland: String,
        val churchMember: Boolean = false,
        val childrenCount: Int = 0,
        val over23: Boolean = true,
        val zusatzbeitragTotal: String? = null,
        val employment: String = "STANDARD",
        val special: String = "NONE",
        val werkstudentHoursPerWeek: Int? = null,
        val werkstudentDuringSemester: Boolean = true,
        val privateHealth: PrivateHealthDto? = null,
        val benefits: BenefitsDto? = null,
        val oneOffs: List<OneOffDto> = emptyList(),
        val rechtskreis: String = "WEST",
        val minijobPensionExempt: Boolean = false,
        val taxFactor: String? = null,
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER)
        val zusatzversorgung: ZvInputDto? = null,
        /** Absent from documents without it, so a document that never had it is written as before. */
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER)
        val childTaxAllowances: String? = null,
        /** A civil servant's health insurance; absent from documents without it, so a document that never had it is written as before. */
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER)
        val civilServantHealth: CivilServantHealthDto? = null,
        /** Of the children, those under 25; absent from documents without it (all children under 25), so they are written as before. */
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER)
        val childrenUnder25: Int? = null,
    )

    @Serializable
    private class CivilServantHealthDto(val statutory: Boolean, val pauschaleBeihilfe: Boolean)

    /** Exactly one of [kasse] (an id of the engine's catalog) and [rates] (another Kasse). Absent from documents without it. */
    @Serializable
    private class ZvInputDto(
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER) val kasse: String? = null,
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER) val rates: ZvRatesDto? = null,
    )

    @Serializable
    private class ZvRatesDto(
        val employerUmlage: String,
        val employeeUmlage: String = "0",
        val employerCapital: String = "0",
        val employeeCapital: String = "0",
        val employerLevy: String? = "0",
        val flatTaxLimitMonthly: String = "89.48",
        val svevAddition: Boolean = true,
    )

    @Serializable
    private class PrivateHealthDto(
        val healthPremium: String,
        val carePremium: String,
        val employerSubsidy: String = "0.00",
        /** A [PrivateHealthBasis] name; absent from documents without one, so a document that never had it is written as before. */
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER) val basis: String? = null,
    )

    @Serializable
    private class CarDto(val listPrice: String, val driveType: String, val distanceToWorkKm: Int, val employeeContribution: String? = null, val acquired: String? = null)

    @Serializable
    private class BikeDto(val listPrice: String, val salaryExtra: Boolean = false, val providedFrom: String? = null)

    @Serializable
    private class VwlDto(val total: String, val employer: String)

    @Serializable
    private class BenefitsDto(
        val companyCar: CarDto? = null,
        val companyBike: BikeDto? = null,
        val pensionContribution: String? = null,
        val vwl: VwlDto? = null,
        val nonCashBenefit: String? = null,
        val netDeductions: String? = null,
        val taxAllowanceAnnual: String? = null,
    )

    @Serializable
    private class OneOffDto(
        val amount: String,
        val month: Int,
        val distributed: Boolean = false,
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER) val zusatzversorgungspflichtig: Boolean = true,
        /** Written only when true, so the inputs saved before it existed keep their exact form. */
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER) val entschaedigung: Boolean = false,
    )

    private fun SalaryInput.toDto() = InputDto(
        schema = INPUT_SCHEMA,
        period = "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}",
        monthlyGross = Money.format2(monthlyGross),
        taxClass = taxClass.name,
        bundesland = bundesland.name,
        churchMember = churchMember,
        childrenCount = childrenCount,
        over23 = over23,
        rechtskreis = rechtskreis.name,
        minijobPensionExempt = minijobPensionExempt,
        zusatzbeitragTotal = zusatzbeitragTotal?.let { Money.formatRate(it) },
        employment = employment.name,
        special = when (special) {
            is SpecialEmployment.None -> "NONE"
            is SpecialEmployment.MiniJob -> "MINIJOB"
            is SpecialEmployment.Uebergangsbereich -> "UEBERGANGSBEREICH"
            is SpecialEmployment.Werkstudent -> "WERKSTUDENT"
        },
        werkstudentHoursPerWeek = (special as? SpecialEmployment.Werkstudent)?.hoursPerWeek,
        werkstudentDuringSemester = (special as? SpecialEmployment.Werkstudent)?.duringSemester ?: true,
        privateHealth = privateHealth?.let {
            PrivateHealthDto(Money.format2(it.healthPremium), Money.format2(it.carePremium), Money.format2(it.employerSubsidy), it.basis?.name)
        },
        benefits = benefits.takeIf { it != Benefits() }?.toDto(),
        oneOffs = oneOffs.map { OneOffDto(Money.format2(it.amount), it.month, it.distributed, it.zusatzversorgungspflichtig, it.entschaedigung) },
        taxFactor = taxFactor?.let(TaxFactor::format),
        childTaxAllowances = childTaxAllowances?.let(ChildTaxAllowances::format),
        civilServantHealth = civilServantHealth?.let { CivilServantHealthDto(it.statutory, it.pauschaleBeihilfe) },
        childrenUnder25 = childrenUnder25,
        zusatzversorgung = zusatzversorgung?.let { zv ->
            ZvInputDto(
                kasse = zv.kasseId,
                rates = zv.rates?.let {
                    ZvRatesDto(
                        employerUmlage = Money.formatRate(it.employerUmlage),
                        employeeUmlage = Money.formatRate(it.employeeUmlage),
                        employerCapital = Money.formatRate(it.employerCapital),
                        employeeCapital = Money.formatRate(it.employeeCapital),
                        employerLevy = it.employerLevy?.let(Money::formatRate),
                        flatTaxLimitMonthly = Money.format2(it.flatTaxLimitMonthly),
                        svevAddition = it.svevAddition,
                    )
                },
            )
        },
    )

    private fun Benefits.toDto() = BenefitsDto(
        companyCar = companyCar?.let {
            CarDto(Money.format2(it.listPrice), it.driveType.name, it.distanceToWorkKm, it.employeeContribution?.let(Money::format2), it.acquired?.toString())
        },
        companyBike = companyBike?.let { BikeDto(Money.format2(it.listPrice), it.salaryExtra, it.providedFrom?.toString()) },
        pensionContribution = pensionContribution?.let(Money::format2),
        vwl = vwl?.let { VwlDto(Money.format2(it.total), Money.format2(it.employer)) },
        nonCashBenefit = nonCashBenefit?.let(Money::format2),
        netDeductions = netDeductions?.let(Money::format2),
        taxAllowanceAnnual = taxAllowanceAnnual?.let(Money::format2),
    )

    /** A month as "yyyy-mm". */
    private fun month(s: String, what: String): AcquisitionMonth =
        try {
            AcquisitionMonth.parse(s)
        } catch (e: IllegalArgumentException) {
            violation("$what must be yyyy-mm, got $s")
        }

    /** An entered amount: decimal string, whole cents, not negative. */
    private fun amount(s: String, what: String): BigDecimal {
        check(GROSS.matches(s)) { "$what must be a decimal string with up to two decimals, got $s" }
        return Money.parse(s)
    }

    private fun BenefitsDto.toDomain() = Benefits(
        companyCar = companyCar?.let {
            check(it.distanceToWorkKm in 0..200) { "companyCar.distanceToWorkKm must be 0..200, got ${it.distanceToWorkKm}" }
            CompanyCar(
                listPrice = amount(it.listPrice, "companyCar.listPrice"),
                driveType = DriveType.entries.firstOrNull { d -> d.name == it.driveType } ?: violation("unknown driveType ${it.driveType}"),
                distanceToWorkKm = it.distanceToWorkKm,
                employeeContribution = it.employeeContribution?.let { c -> amount(c, "companyCar.employeeContribution") },
                acquired = it.acquired?.let { a -> month(a, "companyCar.acquired") },
            )
        },
        companyBike = companyBike?.let { CompanyBike(amount(it.listPrice, "companyBike.listPrice"), it.salaryExtra, it.providedFrom?.let { m -> month(m, "companyBike.providedFrom") }) },
        pensionContribution = pensionContribution?.let { amount(it, "pensionContribution") },
        vwl = vwl?.let { Vwl(amount(it.total, "vwl.total"), amount(it.employer, "vwl.employer")) },
        nonCashBenefit = nonCashBenefit?.let { amount(it, "nonCashBenefit") },
        netDeductions = netDeductions?.let { amount(it, "netDeductions") },
        taxAllowanceAnnual = taxAllowanceAnnual?.let { amount(it, "taxAllowanceAnnual") },
    )

    private fun InputDto.toDomain(): SalaryInput {
        check(schema == INPUT_SCHEMA) { "schema must be $INPUT_SCHEMA, got $schema" }
        check(PERIOD.matches(period)) { "period must be YYYY-MM, got $period" }
        check(GROSS.matches(monthlyGross)) { "monthlyGross must be a decimal string with up to two decimals, got $monthlyGross" }
        check(childrenCount in 0..99) { "childrenCount must be 0..99, got $childrenCount" }
        childrenUnder25?.let { check(it in 0..childrenCount) { "childrenUnder25 must be 0 to childrenCount ($childrenCount), got $it" } }
        zusatzbeitragTotal?.let { check(ZUSATZ.matches(it)) { "zusatzbeitragTotal must be a fraction like 0.0269, got $it" } }
        val taxClassValue = TaxClass.entries.firstOrNull { it.name == taxClass } ?: violation("unknown taxClass $taxClass")
        val land = Bundesland.entries.firstOrNull { it.name == bundesland } ?: violation("unknown bundesland $bundesland")
        taxFactor?.let { check(FACTOR.matches(it)) { "taxFactor must have three decimals and be below 1, like 0.912, got $it" } }
        childTaxAllowances?.let { check(CHILD_TAX_ALLOWANCES.matches(it)) { "childTaxAllowances must be 0.0 to 6.0 in steps of 0.5, like 1.5, got $it" } }
        // A cross-field rule the schema cannot express: the factor belongs to class IV.
        check(taxFactor == null || taxClassValue == TaxClass.IV) { "taxFactor is only allowed with taxClass IV" }
        return SalaryInput(
            year = period.substring(0, 4).toInt(),
            month = period.substring(5, 7).toInt(),
            monthlyGross = Money.parse(monthlyGross),
            taxClass = taxClassValue,
            bundesland = land,
            churchMember = churchMember,
            childrenCount = childrenCount,
            over23 = over23,
            rechtskreis = Rechtskreis.entries.firstOrNull { it.name == rechtskreis } ?: violation("unknown rechtskreis $rechtskreis"),
            minijobPensionExempt = minijobPensionExempt,
            zusatzbeitragTotal = zusatzbeitragTotal?.let(Money::parse),
            employment = Employment.entries.firstOrNull { it.name == employment } ?: violation("unknown employment $employment"),
            special = specialDomain(),
            privateHealth = privateHealth?.let {
                PrivateHealth(
                    healthPremium = amount(it.healthPremium, "privateHealth.healthPremium"),
                    carePremium = amount(it.carePremium, "privateHealth.carePremium"),
                    employerSubsidy = amount(it.employerSubsidy, "privateHealth.employerSubsidy"),
                    basis = it.basis?.let { name ->
                        PrivateHealthBasis.entries.firstOrNull { b -> b.name == name } ?: violation("unknown privateHealth.basis $name")
                    },
                )
            },
            benefits = benefits?.toDomain() ?: Benefits(),
            oneOffs = oneOffs.mapIndexed { i, it ->
                check(it.month in 1..12) { "oneOffs[$i].month must be 1..12, got ${it.month}" }
                val value = amount(it.amount, "oneOffs[$i].amount")
                check(value.signum() > 0) { "oneOffs[$i].amount must be positive, got ${it.amount}" }
                check(!(it.entschaedigung && it.distributed)) { "oneOffs[$i]: an entschaedigung cannot be distributed" }
                OneOffPayment(value, it.month, it.distributed, it.zusatzversorgungspflichtig, it.entschaedigung)
            },
            taxFactor = taxFactor?.let(Money::parse),
            zusatzversorgung = zusatzversorgung?.toDomain(),
            childTaxAllowances = childTaxAllowances?.let(Money::parse),
            civilServantHealth = civilServantHealth?.let { CivilServantHealth(it.statutory, it.pauschaleBeihilfe) },
            childrenUnder25 = childrenUnder25,
        )
    }

    private fun ZvInputDto.toDomain(): Zusatzversorgung {
        check((kasse == null) != (rates == null)) { "zusatzversorgung needs exactly one of kasse and rates" }
        kasse?.let { check(KASSE_ID.matches(it)) { "zusatzversorgung.kasse must be a Kasse id like vbl-west, got $it" } }
        return Zusatzversorgung(kasseId = kasse, rates = rates?.let {
            fun r(value: String, what: String): BigDecimal {
                check(RATE.matches(value)) { "zusatzversorgung.rates.$what must be a fraction like 0.0549, got $value" }
                return Money.parse(value)
            }
            ZusatzversorgungRates(
                employerUmlage = r(it.employerUmlage, "employerUmlage"),
                employeeUmlage = r(it.employeeUmlage, "employeeUmlage"),
                employerCapital = r(it.employerCapital, "employerCapital"),
                employeeCapital = r(it.employeeCapital, "employeeCapital"),
                employerLevy = it.employerLevy?.let { l -> r(l, "employerLevy") },
                flatTaxLimitMonthly = money(it.flatTaxLimitMonthly, "zusatzversorgung.rates.flatTaxLimitMonthly"),
                svevAddition = it.svevAddition,
            )
        })
    }

    private fun InputDto.specialDomain(): SpecialEmployment {
        val student = special == "WERKSTUDENT"
        check(student || (werkstudentHoursPerWeek == null && werkstudentDuringSemester)) {
            "werkstudent fields are only allowed with special WERKSTUDENT"
        }
        return when (special) {
            "NONE" -> SpecialEmployment.None
            "MINIJOB" -> SpecialEmployment.MiniJob
            "UEBERGANGSBEREICH" -> SpecialEmployment.Uebergangsbereich
            "WERKSTUDENT" -> {
                val hours = werkstudentHoursPerWeek ?: violation("werkstudentHoursPerWeek is required with special WERKSTUDENT")
                check(hours in 1..60) { "werkstudentHoursPerWeek must be 1..60, got $hours" }
                SpecialEmployment.Werkstudent(hours, werkstudentDuringSemester)
            }
            else -> violation("unknown special $special")
        }
    }

    // ---- result ----

    @Serializable
    private class ItemDto(val amount: String, val nominalRate: String, val ceilingReached: Boolean, val cappedSalary: String?)

    @Serializable
    private class TaxesDto(
        val lohnsteuer: String,
        val solidaritaetszuschlag: String,
        val kirchensteuer: String,
        val kirchensteuerBasis: String,
        val total: String,
    )

    @Serializable
    private class SocialDto(val health: ItemDto, val pension: ItemDto, val unemployment: ItemDto, val care: ItemDto, val total: String)

    @Serializable
    private class ResultDto(
        val schema: String,
        val engineVersion: String,
        val rulesetId: String,
        val grossMonthly: String,
        val netMonthly: String,
        val taxes: TaxesDto,
        val social: SocialDto,
        val benefits: BenefitsResultDto? = null,
        val oneOffs: List<OneOffResultDto> = emptyList(),
        val employer: EmployerDto? = null,
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER)
        val zusatzversorgung: ZvResultDto? = null,
        /** Derived, written for readers and checked on decoding: the month's and the year's cost to the employer. */
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER)
        val employerCost: EmployerCostDto? = null,
    )

    @Serializable
    private class EmployerCostDto(val monthly: String, val yearly: String?)

    /** The derived totals ([employee], [employerTotal], [capitalTaxable]) are written for readers and checked on decoding. */
    @Serializable
    private class ZvResultDto(
        val kasse: String?,
        val base: String,
        val employeeUmlage: String,
        val employeeCapital: String,
        val employee: String,
        val employerUmlage: String,
        val employerCapital: String,
        val employerLevy: String?,
        val employerFlatTax: String,
        val employerTotal: String,
        val umlageTaxFree: String,
        val umlageFlatTaxed: String,
        val umlageTaxable: String,
        val capitalTaxFree: String,
        val capitalContributionFree: String,
        val capitalTaxable: String,
        val svevAddition: String,
        val taxableChange: String,
        val contributionBaseChange: String,
    )

    @Serializable
    private class EmployerDto(val health: String, val pension: String, val unemployment: String, val care: String, val total: String)

    @Serializable
    private class BenefitsResultDto(
        val companyCar: String? = null,
        val companyBike: String? = null,
        val nonCashBenefit: String? = null,
        val pensionContribution: String? = null,
        val vwlEmployerShare: String? = null,
        val vwlEmployeeShare: String? = null,
        val netDeductions: String? = null,
        val distributedOneOff: String? = null,
        val privateHealthNet: String? = null,
        /** Absent when null: results without it (every one written before it existed) read and write unchanged. */
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER)
        val companyCarContribution: String? = null,
    )

    @Serializable
    private class OneOffResultDto(
        val month: Int,
        val gross: String,
        val taxes: TaxesDto,
        val social: SocialDto,
        val net: String,
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER) val zusatzversorgung: ZvResultDto? = null,
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER) val employer: EmployerDto? = null,
        /** Written only when true (engines from 0.5.0 on): the Maerzklausel charged the payments to December of the previous year. */
        @OptIn(ExperimentalSerializationApi::class) @EncodeDefault(EncodeDefault.Mode.NEVER) val previousYear: Boolean = false,
    )

    private fun ZusatzversorgungResult.toDto() = ZvResultDto(
        kasse = kasseId,
        base = Money.format2(base),
        employeeUmlage = Money.format2(employeeUmlage),
        employeeCapital = Money.format2(employeeCapital),
        employee = Money.format2(employee),
        employerUmlage = Money.format2(employerUmlage),
        employerCapital = Money.format2(employerCapital),
        employerLevy = employerLevy?.let(Money::format2),
        employerFlatTax = Money.format2(employerFlatTax),
        employerTotal = Money.format2(employerTotal),
        umlageTaxFree = Money.format2(umlageTaxFree),
        umlageFlatTaxed = Money.format2(umlageFlatTaxed),
        umlageTaxable = Money.format2(umlageTaxable),
        capitalTaxFree = Money.format2(capitalTaxFree),
        capitalContributionFree = Money.format2(capitalContributionFree),
        capitalTaxable = Money.format2(capitalTaxable),
        svevAddition = Money.format2(svevAddition),
        taxableChange = Money.format2(taxableChange),
        contributionBaseChange = Money.format2(contributionBaseChange),
    )

    private fun ZvResultDto.toDomain(what: String): ZusatzversorgungResult {
        kasse?.let { check(KASSE_ID.matches(it)) { "$what.kasse must be a Kasse id, got $it" } }
        fun signed(s: String, field: String): BigDecimal {
            check(SIGNED_MONEY.matches(s)) { "$what.$field must be a decimal string with two decimals, got $s" }
            return Money.parse(s)
        }
        val result = ZusatzversorgungResult(
            kasseId = kasse,
            base = money(base, "$what.base"),
            employeeUmlage = money(employeeUmlage, "$what.employeeUmlage"),
            employeeCapital = money(employeeCapital, "$what.employeeCapital"),
            employerUmlage = money(employerUmlage, "$what.employerUmlage"),
            employerCapital = money(employerCapital, "$what.employerCapital"),
            employerLevy = employerLevy?.let { money(it, "$what.employerLevy") },
            umlageTaxFree = money(umlageTaxFree, "$what.umlageTaxFree"),
            umlageFlatTaxed = money(umlageFlatTaxed, "$what.umlageFlatTaxed"),
            umlageTaxable = money(umlageTaxable, "$what.umlageTaxable"),
            capitalTaxFree = money(capitalTaxFree, "$what.capitalTaxFree"),
            capitalContributionFree = money(capitalContributionFree, "$what.capitalContributionFree"),
            employerFlatTax = money(employerFlatTax, "$what.employerFlatTax"),
            svevAddition = money(svevAddition, "$what.svevAddition"),
            taxableChange = signed(taxableChange, "taxableChange"),
            contributionBaseChange = signed(contributionBaseChange, "contributionBaseChange"),
        )
        check(PapMath.cmp(money(employee, "$what.employee"), result.employee) == 0) { "$what.employee does not equal the sum of its parts" }
        check(PapMath.cmp(money(employerTotal, "$what.employerTotal"), result.employerTotal) == 0) { "$what.employerTotal does not equal the sum of its parts" }
        check(PapMath.cmp(money(capitalTaxable, "$what.capitalTaxable"), result.capitalTaxable) == 0) { "$what.capitalTaxable does not equal the capital shares less the tax-free part" }
        check(PapMath.cmp(result.umlageTaxFree + result.umlageFlatTaxed + result.umlageTaxable, result.employerUmlage) == 0) { "$what: the parts of the employer's Umlage do not add up" }
        return result
    }

    private fun ContributionItem.toDto() = ItemDto(
        amount = Money.format2(amount),
        nominalRate = Money.formatRate(nominalRate),
        ceilingReached = ceilingReached,
        cappedSalary = cappedSalary?.let { Money.format2(it) },
    )

    private fun TaxBreakdown.toDto() = TaxesDto(
        lohnsteuer = Money.format2(lohnsteuer),
        solidaritaetszuschlag = Money.format2(solidaritaetszuschlag),
        kirchensteuer = Money.format2(kirchensteuer),
        kirchensteuerBasis = Money.format2(kirchensteuerBasis),
        total = Money.format2(total),
    )

    private fun SocialContributionsResult.toDto() = SocialDto(
        health = health.toDto(),
        pension = pension.toDto(),
        unemployment = unemployment.toDto(),
        care = care.toDto(),
        total = Money.format2(total),
    )

    private fun SalaryResult.toDto() = ResultDto(
        schema = RESULT_SCHEMA,
        engineVersion = engineVersion,
        rulesetId = rulesetId,
        grossMonthly = Money.format2(grossMonthly),
        netMonthly = Money.format2(netMonthly),
        taxes = taxes.toDto(),
        social = social.toDto(),
        benefits = BenefitsResultDto(
            companyCar = benefits.companyCar?.let(Money::format2),
            companyBike = benefits.companyBike?.let(Money::format2),
            nonCashBenefit = benefits.nonCashBenefit?.let(Money::format2),
            pensionContribution = benefits.pensionContribution?.let(Money::format2),
            vwlEmployerShare = benefits.vwlEmployerShare?.let(Money::format2),
            vwlEmployeeShare = benefits.vwlEmployeeShare?.let(Money::format2),
            netDeductions = benefits.netDeductions?.let(Money::format2),
            distributedOneOff = benefits.distributedOneOff?.let(Money::format2),
            privateHealthNet = benefits.privateHealthNet?.let(Money::format2),
            companyCarContribution = benefits.companyCarContribution?.let(Money::format2),
        ),
        oneOffs = oneOffs.map {
            OneOffResultDto(it.month, Money.format2(it.gross), it.taxes.toDto(), it.social.toDto(), Money.format2(it.net), it.zusatzversorgung?.toDto(), it.employer?.toDto(), it.previousYear)
        },
        employer = employer?.toDto(),
        zusatzversorgung = zusatzversorgung?.toDto(),
        // Written by engines from 0.4.0 on: a result an older engine wrote reads back byte for byte (saved and synced records).
        employerCost = employerCost?.takeIf { knowsEmployerCost(engineVersion) }?.let { EmployerCostDto(Money.format2(it), employerCostYear?.let(Money::format2)) },
    )

    /** Whether results of [engineVersion] carry employerCost (and each one-off's employer shares): 0.4.0 and later. */
    private fun knowsEmployerCost(engineVersion: String): Boolean {
        val (major, minor) = engineVersion.split('.').map { it.toIntOrNull() ?: 0 }.let { it.getOrElse(0) { 0 } to it.getOrElse(1) { 0 } }
        return major > 0 || minor >= 4
    }

    private fun EmployerContributions.toDto() =
        EmployerDto(Money.format2(health), Money.format2(pension), Money.format2(unemployment), Money.format2(care), Money.format2(total))

    private fun EmployerDto.toDomain(what: String): EmployerContributions {
        val parts = EmployerContributions(money(health, "$what.health"), money(pension, "$what.pension"), money(unemployment, "$what.unemployment"), money(care, "$what.care"))
        check(PapMath.cmp(money(total, "$what.total"), parts.total) == 0) { "$what.total does not equal the sum of its parts" }
        return parts
    }

    private fun money(s: String, what: String): BigDecimal {
        check(MONEY.matches(s)) { "$what must be a decimal string with two decimals, got $s" }
        return Money.parse(s)
    }

    /** A signed amount: the net pay, which deductions from the net or a company car's charge can take below zero. */
    private fun signedMoney(s: String, what: String): BigDecimal {
        check(SIGNED_MONEY.matches(s)) { "$what must be a decimal string with two decimals, got $s" }
        return Money.parse(s)
    }

    private fun ItemDto.toDomain(what: String): ContributionItem {
        check(RATE.matches(nominalRate)) { "$what.nominalRate must be a rate like 0.0875, got $nominalRate" }
        return ContributionItem(
            amount = money(amount, "$what.amount"),
            nominalRate = Money.parse(nominalRate),
            ceilingReached = ceilingReached,
            cappedSalary = cappedSalary?.let { money(it, "$what.cappedSalary") },
        )
    }

    private fun SocialDto.toDomain(what: String): SocialContributionsResult {
        val result = SocialContributionsResult(
            health = health.toDomain("$what.health"),
            pension = pension.toDomain("$what.pension"),
            unemployment = unemployment.toDomain("$what.unemployment"),
            care = care.toDomain("$what.care"),
        )
        // A stored snapshot whose total disagrees with its parts is corrupt.
        check(PapMath.cmp(money(total, "$what.total"), result.total) == 0) { "$what.total does not equal the sum of its parts" }
        return result
    }

    private fun TaxesDto.toDomain(what: String): TaxBreakdown {
        val result = TaxBreakdown(
            lohnsteuer = money(lohnsteuer, "$what.lohnsteuer"),
            solidaritaetszuschlag = money(solidaritaetszuschlag, "$what.solidaritaetszuschlag"),
            kirchensteuer = money(kirchensteuer, "$what.kirchensteuer"),
            kirchensteuerBasis = money(kirchensteuerBasis, "$what.kirchensteuerBasis"),
        )
        check(PapMath.cmp(money(total, "$what.total"), result.total) == 0) { "$what.total does not equal the sum of its parts" }
        return result
    }

    private fun BenefitsResultDto.toDomain() = BenefitsBreakdown(
        companyCar = companyCar?.let { money(it, "benefits.companyCar") },
        companyBike = companyBike?.let { money(it, "benefits.companyBike") },
        nonCashBenefit = nonCashBenefit?.let { money(it, "benefits.nonCashBenefit") },
        pensionContribution = pensionContribution?.let { money(it, "benefits.pensionContribution") },
        vwlEmployerShare = vwlEmployerShare?.let { money(it, "benefits.vwlEmployerShare") },
        vwlEmployeeShare = vwlEmployeeShare?.let { money(it, "benefits.vwlEmployeeShare") },
        netDeductions = netDeductions?.let { money(it, "benefits.netDeductions") },
        distributedOneOff = distributedOneOff?.let { money(it, "benefits.distributedOneOff") },
        privateHealthNet = privateHealthNet?.let { money(it, "benefits.privateHealthNet") },
        companyCarContribution = companyCarContribution?.let { money(it, "benefits.companyCarContribution") },
    )

    private fun ResultDto.toDomain(): SalaryResult {
        check(schema == RESULT_SCHEMA) { "schema must be $RESULT_SCHEMA, got $schema" }
        check(VERSION.matches(engineVersion)) { "engineVersion must be x.y.z, got $engineVersion" }
        check(RULESET_ID.matches(rulesetId)) { "rulesetId must look like de-2026-01, got $rulesetId" }
        val oneOffResults = oneOffs.mapIndexed { i, it ->
            val what = "oneOffs[$i]"
            check(it.month in 1..12) { "$what.month must be 1..12, got ${it.month}" }
            val gross = money(it.gross, "$what.gross")
            val social = it.social.toDomain("$what.social")
            val taxes = it.taxes.toDomain("$what.taxes")
            check(!it.previousYear || it.month <= 3) { "$what.previousYear needs a month of January to March, got ${it.month}" }
            val result = OneOffResult(it.month, gross, taxes, social, it.zusatzversorgung?.toDomain("$what.zusatzversorgung"), it.employer?.toDomain("$what.employer"), it.previousYear)
            check(PapMath.cmp(money(it.net, "$what.net"), result.net) == 0) { "$what.net does not equal gross less taxes, contributions and the Zusatzversorgung" }
            result
        }
        // One entry per month, in month order: anything else is not a result the engine wrote.
        check(oneOffResults.zipWithNext().all { (a, b) -> a.month < b.month }) { "oneOffs must have one entry per month, in month order" }
        val result = SalaryResult(
            engineVersion = engineVersion,
            rulesetId = rulesetId,
            grossMonthly = money(grossMonthly, "grossMonthly"),
            netMonthly = signedMoney(netMonthly, "netMonthly"),
            taxes = taxes.toDomain("taxes"),
            social = social.toDomain("social"),
            benefits = benefits?.toDomain() ?: BenefitsBreakdown(),
            oneOffs = oneOffResults,
            employer = employer?.toDomain("employer"),
            zusatzversorgung = zusatzversorgung?.toDomain("zusatzversorgung"),
        )
        // The derived costs, where written, must be what the parts give.
        employerCost?.let { cost ->
            check(result.employerCost?.let { PapMath.cmp(money(cost.monthly, "employerCost.monthly"), it) == 0 } == true) { "employerCost.monthly does not equal the gross, the employer's shares and its Zusatzversorgung" }
            check((cost.yearly == null) == (result.employerCostYear == null) && (cost.yearly == null || PapMath.cmp(money(cost.yearly, "employerCost.yearly"), result.employerCostYear!!) == 0)) { "employerCost.yearly does not equal the twelve months and the one-time payments with their employer shares" }
        }
        return result
    }
}
