// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.web

import com.netflation.payroll.Engine
import com.netflation.payroll.contract.ContractFiles
import com.netflation.payroll.contract.ContractViolation
import com.netflation.payroll.contract.SalaryJson
import com.netflation.payroll.ruleset.UnsupportedRulesetException
import com.netflation.payroll.salary.SalaryCalculator
import com.netflation.payroll.tariff.TariffNotCoveredException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The browser entry point on the JS test build (fast feedback); the shipped bundle is checked by npm/test. */
class PayrollWebTest {
    private val basic = ContractFiles.files.getValue("examples/salary-input-basic.json")

    @Test
    fun theResultIsTheContractDocumentOfTheEngineAndNamesVersionAndRuleset() {
        val text = calculateSalary(basic)
        assertEquals(SalaryJson.encodeResult(SalaryCalculator().calculate(SalaryJson.decodeInput(basic))), text)
        assertTrue("\"engineVersion\":\"${Engine.VERSION}\"" in text)
        assertTrue("\"rulesetId\":\"de-2026-01\"" in text)
    }

    @Test
    fun aDocumentThatBreaksTheContractIsAnError() {
        assertFailsWith<ContractViolation> { calculateSalary(basic.replace("\"4000.00\"", "4000.0")) }
    }

    @Test
    fun aMonthWithoutAnEnactedRulesetIsAnErrorAlsoInPreview() {
        val far = basic.replace("2026-01", "2031-01")
        assertFailsWith<UnsupportedRulesetException> { calculateSalary(far) }
        assertFailsWith<UnsupportedRulesetException> { calculateSalary(far, preview = true) }
    }

    @Test
    fun theMetaDocumentListsTheRulesets() {
        val meta = payrollMeta()
        assertTrue("\"engineVersion\":\"${Engine.VERSION}\"" in meta)
        assertTrue("\"id\":\"de-2026-01\"" in meta)
        assertTrue("\"id\":\"vbl-west\",\"name\":\"Versorgungsanstalt des Bundes und der Länder, Abrechnungsverband West\",\"shortName\":\"VBL West\",\"region\":\"WEST\",\"from\":\"2025-01\",\"to\":\"2027-12\"" in meta, meta)
    }

    @Test
    fun theTariffEntryPointsAnswerInJson() {
        assertTrue("\"engineVersion\":\"${Engine.VERSION}\"" in tariffCatalog())
        val result = tariffPay(
            """{"schema":"netflation.payroll.tariff-pay-input/1","area":"tvoed-vka","group":"E 9b","step":3,"period":"2026-05"}""",
        )
        assertTrue("\"monthly\":\"4203.56\"" in result)
        assertTrue("\"amount\":\"3573.03\"" in result)
        assertFailsWith<TariffNotCoveredException> {
            tariffPay("""{"schema":"netflation.payroll.tariff-pay-input/1","area":"tvoed-vka","group":"E 9b","step":3,"period":"2027-04"}""")
        }
    }

    @Test
    fun aWishedForNetGivesTheGrossItNeeds() {
        val found = grossForNet(basic, "2500.00")
        assertTrue("\"schema\":\"netflation.payroll.gross-for-net-result/1\"" in found)
        assertTrue("\"reachable\":true" in found)
        assertTrue("\"desiredNet\":\"2500.00\"" in found)
        assertEquals("{\"schema\":\"netflation.payroll.gross-for-net-result/1\",\"reachable\":false}", grossForNet(basic, "2000000.00"))
        assertFailsWith<IllegalArgumentException> { grossForNet(basic, "0.00") }
    }

    // ---- The browser build ships the current years only ----

    @Test
    fun theBrowserBuildCarriesTheCurrentYearsOnly() {
        val meta = payrollMeta()
        assertTrue("\"supportedYears\":[2025,2026]" in meta, meta)
        assertTrue("\"id\":\"de-2025-01\"" in meta && "\"id\":\"de-2026-01\"" in meta)
        assertTrue("de-2024-12" !in meta && "de-2019-01" !in meta)
        assertTrue("\"coveredFrom\":\"2024-03\"" in tariffCatalog())
        assertTrue("\"coveredFrom\":\"2018-03\"" !in tariffCatalog())
    }

    @Test
    fun aYearBeforeThemIsAnErrorThatNamesTheSupportedYearsNeverAnotherYearsResult() {
        for (period in listOf("2024-12", "2022-05", "2019-01")) {
            val e = assertFailsWith<UnsupportedRulesetException> { calculateSalary(basic.replace("2026-01", period)) }
            assertTrue("No enacted ruleset for $period" in e.message.orEmpty() && "Supported years: [2025, 2026]" in e.message.orEmpty(), e.message)
            assertFailsWith<UnsupportedRulesetException> { grossForNet(basic.replace("2026-01", period), "2500.00") }
        }
        // The first month of the first year still calculates.
        assertTrue("\"rulesetId\":\"de-2025-01\"" in calculateSalary(basic.replace("2026-01", "2025-01")))
    }

    @Test
    fun aPayTableBeforeTheFirstOneIsAnErrorThatNamesTheFirstMonth() {
        fun pay(period: String) = tariffPay("""{"schema":"netflation.payroll.tariff-pay-input/1","area":"tvoed-vka","group":"E 9b","step":3,"period":"$period"}""")
        val e = assertFailsWith<TariffNotCoveredException> { pay("2024-02") }
        assertTrue("2024-02" in e.message.orEmpty() && "the first starts 2024-03" in e.message.orEmpty(), e.message)
        assertTrue("\"table\"" in pay("2024-03"))
    }
}
