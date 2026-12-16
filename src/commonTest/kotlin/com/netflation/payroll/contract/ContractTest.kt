// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.contract

import com.netflation.payroll.Engine
import com.netflation.payroll.salary.CivilServantHealth
import com.netflation.payroll.salary.PrivateHealthBasis
import com.netflation.payroll.salary.SalaryCalculator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ContractTest {
    private val inputSchema = MiniJsonSchema(ContractFiles.get("schema/salary-input.schema.json"))
    private val resultSchema = MiniJsonSchema(ContractFiles.get("schema/salary-result.schema.json"))
    private val validInputs = ContractFiles.under("examples/salary-input-")
    // The saved records' invalid examples (record-*) belong to the apps, not to this repository.
    private val invalid = ContractFiles.under("examples/invalid/").filterKeys { !it.substringAfterLast('/').startsWith("record-") }

    private fun tree(text: String): JsonElement = Json.parseToJsonElement(text)

    @Test
    fun contractFilesArePresent() {
        assertTrue(validInputs.size >= 4, "input examples: ${validInputs.keys}")
        assertTrue(invalid.size >= 27, "invalid examples: ${invalid.keys}")
        assertTrue(ContractFiles.files.containsKey("examples/salary-result-basic.json"))
    }

    @Test
    fun validExamplesConformToTheirSchema() {
        for ((path, text) in validInputs) assertEquals(emptyList(), inputSchema.validate(text), path)
        assertEquals(emptyList(), resultSchema.validate(ContractFiles.get("examples/salary-result-basic.json")))
    }

    @Test
    fun invalidExamplesAreRejectedBySchemaAndByTheCodec() {
        for ((path, text) in invalid) {
            val name = path.substringAfterLast('/')
            val schema = when {
                name.startsWith("input-") -> inputSchema
                else -> resultSchema
            }
            assertTrue(schema.validate(text).isNotEmpty(), "$path was accepted by the schema")
            when {
                name.startsWith("input-") -> assertFailsWith<ContractViolation>("$path was accepted by the codec") { SalaryJson.decodeInput(text) }
                else -> assertFailsWith<ContractViolation>("$path was accepted by the codec") { SalaryJson.decodeResult(text) }
            }
        }
    }

    @Test
    fun inputExamplesRoundTripUnchanged() {
        for ((path, text) in validInputs) {
            val decoded = SalaryJson.decodeInput(text)
            assertEquals(tree(text), tree(SalaryJson.encodeInput(decoded)), path)
        }
    }

    @Test
    fun encodedInputConformsToTheSchemaEvenWhenInputUsesDefaults() {
        val minimal = """{"schema":"netflation.payroll.salary-input/3","period":"2025-07","monthlyGross":"3000","taxClass":"IV","bundesland":"NW"}"""
        assertEquals(emptyList(), inputSchema.validate(minimal))
        val decoded = SalaryJson.decodeInput(minimal)
        assertEquals(false, decoded.churchMember)
        assertEquals(0, decoded.childrenCount)
        assertEquals(true, decoded.over23)
        val encoded = SalaryJson.encodeInput(decoded)
        assertEquals(emptyList(), inputSchema.validate(encoded))
        assertTrue(encoded.contains("\"monthlyGross\":\"3000.00\""), encoded)
    }

    @Test
    fun goldenResultMatchesTheEngine() {
        val input = SalaryJson.decodeInput(ContractFiles.get("examples/salary-input-basic.json"))
        val encoded = SalaryJson.encodeResult(SalaryCalculator().calculate(input))
        assertEquals(emptyList(), resultSchema.validate(encoded))
        val golden = tree(ContractFiles.get("examples/salary-result-basic.json")) as JsonObject
        val actual = tree(encoded) as JsonObject
        // engineVersion changes with the engine by design; everything else is pinned.
        assertEquals(JsonPrimitive(Engine.VERSION), actual["engineVersion"])
        assertEquals(JsonObject(golden - "engineVersion"), JsonObject(actual - "engineVersion"))
    }

    @Test
    fun resultRoundTripsThroughTheCodec() {
        val golden = ContractFiles.get("examples/salary-result-basic.json")
        assertEquals(tree(golden), tree(SalaryJson.encodeResult(SalaryJson.decodeResult(golden))))
        val family = SalaryCalculator().calculate(SalaryJson.decodeInput(ContractFiles.get("examples/salary-input-family.json")))
        val text = SalaryJson.encodeResult(family)
        assertEquals(emptyList(), resultSchema.validate(text))
        assertEquals(family.netMonthly.toPlainString(), SalaryJson.decodeResult(text).netMonthly.toPlainString())
    }

    @Test
    fun ceilingResultEncodesCappedSalary() {
        val high = SalaryJson.decodeInput(
            """{"schema":"netflation.payroll.salary-input/3","period":"2026-03","monthlyGross":"9000.00","taxClass":"I","bundesland":"SN"}""",
        )
        val text = SalaryJson.encodeResult(SalaryCalculator().calculate(high))
        assertEquals(emptyList(), resultSchema.validate(text))
        assertTrue(text.contains("\"cappedSalary\":\"5812.50\""), text)
        assertTrue(text.contains("\"cappedSalary\":\"8450.00\""), text)
    }

    @Test
    fun snapshotWhoseTotalsDisagreeWithTheirPartsIsRejected() {
        val golden = ContractFiles.get("examples/salary-result-basic.json")
        val corrupt = golden.replace("\"total\": \"870.00\"", "\"total\": \"871.00\"")
        assertTrue(corrupt != golden)
        assertEquals(emptyList(), resultSchema.validate(corrupt)) // schema cannot check sums
        assertFailsWith<ContractViolation> { SalaryJson.decodeResult(corrupt) }
    }

    @Test
    fun validatorRefusesKeywordsItDoesNotImplement() {
        val schema = MiniJsonSchema("""{"type":"object","patternProperties":{"^a":{"type":"string"}}}""")
        assertFailsWith<IllegalArgumentException> { schema.validate("{}") }
    }

    @Test
    fun brokenJsonIsAContractViolation() {
        assertFailsWith<ContractViolation> { SalaryJson.decodeInput("not json") }
        assertFailsWith<ContractViolation> { SalaryJson.decodeResult("{}") }
    }

    @Test
    fun versionOneDocumentsAreStillReadAndWrittenAsVersionThree() {
        val v1 = """{"schema":"netflation.payroll.salary-input/1","period":"2025-07","monthlyGross":"3000","taxClass":"IV","bundesland":"NW"}"""
        val decoded = SalaryJson.decodeInput(v1)
        assertTrue(SalaryJson.encodeInput(decoded).contains("salary-input/3"))
        assertEquals(com.netflation.payroll.salary.Employment.STANDARD, decoded.employment)
        assertEquals(com.netflation.payroll.salary.SpecialEmployment.None, decoded.special)
        assertEquals(com.netflation.payroll.salary.Benefits(), decoded.benefits)
        val goldenV1 = ContractFiles.get("examples/salary-result-basic.json").replace("salary-result/3", "salary-result/1").replace("\"oneOffs\": []", "\"oneOff\": null")
        val result = SalaryJson.decodeResult(goldenV1)
        assertEquals(emptyList(), result.oneOffs)
        assertTrue(SalaryJson.encodeResult(result).contains("salary-result/3"))
    }

    /**
     * Version 2 had one one-time payment, calculated as paid in the calculation month. It is read as exactly that: one payment
     * in the period's month, and a result for that month. A result alone does not know the month, so it needs the input's.
     */
    @Test
    fun aVersionTwoOneOffIsReadAsPaidInTheCalculationMonth() {
        val v2 = """{"schema":"netflation.payroll.salary-input/2","period":"2026-03","monthlyGross":"4000.00","taxClass":"I","bundesland":"BE","oneOff":{"amount":"1500.00","distributed":false}}"""
        val input = SalaryJson.decodeInput(v2)
        assertEquals(listOf(com.netflation.payroll.salary.OneOffPayment(com.netflation.payroll.Money.parse("1500.00"), month = 3)), input.oneOffs)
        val encoded = SalaryJson.encodeInput(input)
        assertTrue(encoded.contains("\"oneOffs\":[{\"amount\":\"1500.00\",\"month\":3,\"distributed\":false}]"), encoded)
        assertEquals(emptyList(), inputSchema.validate(encoded))
        assertEquals(emptyList<com.netflation.payroll.salary.OneOffPayment>(), SalaryJson.decodeInput(v2.replace(""","oneOff":{"amount":"1500.00","distributed":false}""", ""","oneOff":null""")).oneOffs)

        val v3 = SalaryJson.encodeResult(SalaryCalculator().calculate(input))
        val oneOff = Regex("\"oneOffs\":\\[\\{\"month\":3,(.*)\\}\\]").find(v3)!!.groupValues[1]
        val v2Result = v3.replace("salary-result/3", "salary-result/2").replace(Regex("\"oneOffs\":\\[.*\\}\\]"), "\"oneOff\":{$oneOff}")
        assertTrue(v2Result.contains("\"oneOff\":{\"gross\":\"1500.00\""), v2Result)
        assertFailsWith<ContractViolation> { SalaryJson.decodeResult(v2Result) }
        val read = SalaryJson.decodeResult(v2Result, calculationMonth = 3)
        assertEquals(SalaryJson.decodeResult(v3), read)
        // Version 2 has no list and no month; version 3 has no single payment.
        assertFailsWith<ContractViolation> { SalaryJson.decodeInput(v2.replace("\"oneOff\":{", "\"oneOffs\":[],\"oneOff\":{")) }
        assertFailsWith<ContractViolation> { SalaryJson.decodeInput(v2.replace("\"distributed\":false", "\"distributed\":false,\"month\":3")) }
        assertFailsWith<ContractViolation> { SalaryJson.decodeInput(v2.replace("salary-input/2", "salary-input/3")) }
    }

    @Test
    fun aResultHasOneEntryPerMonthInMonthOrder() {
        val input = SalaryJson.decodeInput(ContractFiles.get("examples/salary-input-employment-benefits.json"))
        val result = SalaryCalculator().calculate(input)
        assertEquals(listOf(6, 11), result.oneOffs.map { it.month })
        val text = SalaryJson.encodeResult(result)
        assertEquals(result, SalaryJson.decodeResult(text))
        val swapped = text.replace("\"month\":6,", "\"month\":12,")
        assertEquals(emptyList(), resultSchema.validate(swapped)) // the schema cannot check the order
        assertFailsWith<ContractViolation> { SalaryJson.decodeResult(swapped) }
        assertFailsWith<ContractViolation> { SalaryJson.decodeResult(text.replace("\"month\":6,", "\"month\":11,")) }
    }

    @Test
    fun employmentAndBenefitsInputsRoundTripAndTheirResultConformsToTheSchema() {
        for (name in listOf("employment-benefits", "werkstudent-private")) {
            val input = SalaryJson.decodeInput(ContractFiles.get("examples/salary-input-$name.json"))
            val text = SalaryJson.encodeResult(SalaryCalculator().calculate(input))
            assertEquals(emptyList(), resultSchema.validate(text), name)
            val decoded = SalaryJson.decodeResult(text)
            assertEquals(text, SalaryJson.encodeResult(decoded), name)
        }
    }

    @Test
    fun oneOffResultSurvivesTheCodecAndItsNetIsChecked() {
        val input = SalaryJson.decodeInput(ContractFiles.get("examples/salary-input-employment-benefits.json"))
        val text = SalaryJson.encodeResult(SalaryCalculator().calculate(input))
        assertTrue(text.contains("\"oneOffs\":[{"), text)
        val oneOffNet = Regex("\"net\":\"([0-9.]+)\"").find(text)!!.groupValues[1]
        val tampered = text.replace("\"net\":\"$oneOffNet\"", "\"net\":\"1.00\"")
        assertFailsWith<ContractViolation> { SalaryJson.decodeResult(tampered) }
    }

    @Test
    fun workingStudentFieldsAreOnlyAllowedForAWorkingStudent() {
        // A cross-field rule: JSON Schema (as used here) cannot express it, the codec enforces it.
        val text = """{"schema":"netflation.payroll.salary-input/2","period":"2026-05","monthlyGross":"1100.00","taxClass":"I","bundesland":"BE","special":"NONE","werkstudentHoursPerWeek":15}"""
        assertFailsWith<ContractViolation> { SalaryJson.decodeInput(text) }
        val missing = """{"schema":"netflation.payroll.salary-input/2","period":"2026-05","monthlyGross":"1100.00","taxClass":"I","bundesland":"BE","special":"WERKSTUDENT"}"""
        assertFailsWith<ContractViolation> { SalaryJson.decodeInput(missing) }
    }

    @Test
    fun civilServantHealthIsReadWrittenAndAbsentWhereItNeverWas() {
        val text = ContractFiles.get("examples/salary-input-civil-servant.json")
        val input = SalaryJson.decodeInput(text)
        assertEquals(CivilServantHealth(statutory = true, pauschaleBeihilfe = true), input.civilServantHealth)
        assertTrue(SalaryJson.encodeInput(input).contains("\"civilServantHealth\":{\"statutory\":true,\"pauschaleBeihilfe\":true}"))
        assertEquals(input, SalaryJson.decodeInput(SalaryJson.encodeInput(input)))
        // A document that never had it is written as before, without the key.
        val before = SalaryJson.decodeInput(ContractFiles.get("examples/salary-input-basic.json"))
        assertEquals(null, before.civilServantHealth)
        assertTrue(!SalaryJson.encodeInput(before).contains("civilServantHealth"))
    }

    @Test
    fun privateHealthBasisIsReadWrittenAndAbsentWhereItNeverWas() {
        val input = SalaryJson.decodeInput(ContractFiles.get("examples/salary-input-private-basis.json"))
        assertEquals(PrivateHealthBasis.AGE_55, input.privateHealth?.basis)
        assertTrue(SalaryJson.encodeInput(input).contains("\"basis\":\"AGE_55\""))
        assertEquals(input, SalaryJson.decodeInput(SalaryJson.encodeInput(input)))
        // A document that never had it is written as before, without the key.
        val before = SalaryJson.decodeInput(ContractFiles.get("examples/salary-input-werkstudent-private.json"))
        assertEquals(null, before.privateHealth?.basis)
        assertTrue(!SalaryJson.encodeInput(before).contains("basis"))
    }

    @Test
    fun taxFactorIsReadAndWrittenWithThreeDecimalsAndOnlyWithClassIV() {
        val text = ContractFiles.get("examples/salary-input-tax-factor.json")
        val input = SalaryJson.decodeInput(text)
        assertEquals("0.912", input.taxFactor?.toPlainString())
        assertTrue(SalaryJson.encodeInput(input).contains("\"taxFactor\":\"0.912\""))
        assertTrue(SalaryCalculator().calculate(input).taxes.lohnsteuer < SalaryCalculator().calculate(input.copy(taxFactor = null)).taxes.lohnsteuer)
        // A cross-field rule the schema cannot express; the codec enforces it.
        val classThree = text.replace("\"taxClass\": \"IV\"", "\"taxClass\": \"III\"")
        assertEquals(emptyList(), inputSchema.validate(classThree))
        assertFailsWith<ContractViolation> { SalaryJson.decodeInput(classThree) }
        // Documents written before the field existed have no factor.
        val before = """{"schema":"netflation.payroll.salary-input/2","period":"2026-03","monthlyGross":"5200.00","taxClass":"IV","bundesland":"NW"}"""
        assertEquals(null, SalaryJson.decodeInput(before).taxFactor)
        assertTrue(SalaryJson.encodeInput(SalaryJson.decodeInput(before)).contains("\"taxFactor\":null"))
    }
}
