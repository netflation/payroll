// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.ruleset

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RulesetRegistryTest {
    private val registry = RulesetRegistry.bundled

    @Test
    fun selectsBundledRulesetByYearAndMonth() {
        assertEquals("de-2025-01", registry.forDate(2025, 1).id)
        assertEquals("de-2025-01", registry.forDate(2025, 12).id)
        assertEquals("de-2026-01", registry.forDate(2026, 1).id)
        assertEquals("de-2026-01", registry.forDate(2026, 12).id)
        assertEquals(listOf(2025, 2026), registry.supportedYears)
    }

    @Test
    fun rejectsDatesOutsideSupportedYearsInsteadOfFallingBack() {
        assertFailsWith<UnsupportedRulesetException> { registry.forDate(2027, 1) }
        assertFailsWith<UnsupportedRulesetException> { registry.forDate(2018, 12) }
        assertFailsWith<UnsupportedRulesetException> { registry.forDate(2099, 6) }
    }

    @Test
    fun rejectsInvalidMonth() {
        assertFailsWith<IllegalArgumentException> { registry.forDate(2026, 0) }
        assertFailsWith<IllegalArgumentException> { registry.forDate(2026, 13) }
    }

    @Test
    fun midYearRevisionTakesOverFromItsMonth() {
        val base = registry.byId("de-2026-01")
        val revision = base.copy(id = "de-2026-07", validFromMonth = 7)
        val r = RulesetRegistry(listOf(base, revision))
        assertEquals("de-2026-01", r.forDate(2026, 6).id)
        assertEquals("de-2026-07", r.forDate(2026, 7).id)
        assertEquals("de-2026-07", r.forDate(2026, 12).id)
    }

    @Test
    fun proposedAndDraftRulesetsAreNeverSelectedByDate() {
        val enacted = registry.byId("de-2026-01")
        val proposed = enacted.copy(id = "de-2027-01", year = 2027, status = RulesetStatus.PROPOSED)
        val draft = enacted.copy(id = "de-2028-01", year = 2028, status = RulesetStatus.DRAFT)
        val r = RulesetRegistry(listOf(enacted, proposed, draft))
        assertFailsWith<UnsupportedRulesetException> { r.forDate(2027, 3) }
        assertFailsWith<UnsupportedRulesetException> { r.forDate(2028, 3) }
        assertEquals(listOf(2026), r.supportedYears)
        // Explicit selection by id is the only way in.
        assertEquals(RulesetStatus.PROPOSED, r.byId("de-2027-01").status)
    }

    @Test
    fun thePreviewRegistrySelectsTheNextYearsProposedRuleset() {
        val enacted = registry.byId("de-2026-01")
        val pending = listOf(PendingItem(PendingKind.PAP_DRAFT, "2026-10-08"))
        val proposed = enacted.copy(id = "de-2027-01", year = 2027, status = RulesetStatus.PROPOSED, pending = pending)
        val draft = enacted.copy(id = "de-2028-01", year = 2028, status = RulesetStatus.DRAFT)
        val preview = RulesetRegistry(listOf(enacted, proposed, draft)).withPreview()
        assertEquals(listOf(2027), preview.previewYears)
        assertEquals("de-2027-01", preview.forDate(2027, 1).id)
        assertEquals("de-2027-01", preview.forDate(2027, 12).id)
        assertEquals("de-2026-01", preview.forDate(2026, 12).id)
        assertFailsWith<UnsupportedRulesetException> { preview.forDate(2028, 1) }
        // A preview year is not a supported year: nothing that needs enacted rules offers it.
        assertEquals(listOf(2026), preview.supportedYears)
        assertSame(preview, preview.withPreview())
    }

    @Test
    fun enactedRulesBeatAPreviewOfTheSameYear() {
        val enacted = registry.byId("de-2026-01")
        // A revision of the current year that is not law yet is never a preview.
        val revision = enacted.copy(id = "de-2026-07", validFromMonth = 7, status = RulesetStatus.PROPOSED)
        val preview = RulesetRegistry(listOf(enacted, revision)).withPreview()
        assertEquals(emptyList(), preview.previewYears)
        assertEquals("de-2026-01", preview.forDate(2026, 9).id)
    }

    @Test
    fun onlyTheYearRightAfterTheNewestEnactedOneIsAPreview() {
        val enacted = registry.byId("de-2026-01")
        val farAhead = enacted.copy(id = "de-2028-01", year = 2028, status = RulesetStatus.PROPOSED)
        val preview = RulesetRegistry(listOf(enacted, farAhead)).withPreview()
        assertEquals(emptyList(), preview.previewYears)
        assertFailsWith<UnsupportedRulesetException> { preview.forDate(2028, 1) }
        assertFailsWith<UnsupportedRulesetException> { preview.forDate(2027, 1) }
    }

    @Test
    fun theBundledPreviewIs2027AndOnlyItListsWhatIsPending() {
        // 2027 is bundled as a proposed ruleset since 2026-11-28: its program is built
        // by hand from the BMF draft of 8 October 2026, the ceilings await the Bundesgesetzblatt, the care values are a bill.
        val preview = registry.withPreview()
        assertEquals(listOf(2027), preview.previewYears)
        assertEquals(2026, registry.supportedYears.last(), "a preview year is never a supported year")
        assertFailsWith<UnsupportedRulesetException> { registry.forDate(2027, 1) }
        val proposed = preview.forDate(2027, 1)
        assertEquals("de-2027-01", proposed.id)
        assertEquals(RulesetStatus.PROPOSED, proposed.status)
        assertEquals(ReviewStatus.UNREVIEWED, proposed.reviewStatus)
        assertEquals("Lohnsteuer2027", proposed.papProgram)
        assertEquals(
            listOf(
                PendingItem(PendingKind.PAP_DRAFT, "2026-10-08"),
                PendingItem(PendingKind.CEILINGS_CONSENTED, "2026-11-20"),
                PendingItem(PendingKind.CARE_BILL, "2026-09-30"),
            ),
            proposed.pending,
        )
        for (year in registry.supportedYears) assertEquals(emptyList(), registry.forDate(year, 1).pending)
    }

    @Test
    fun unknownIdIsRejected() {
        assertFailsWith<UnsupportedRulesetException> { registry.byId("de-1999-01") }
    }

    @Test
    fun duplicateIdsAndStartsAreRejected() {
        val a = registry.byId("de-2026-01")
        // same year and start month, different id
        assertFailsWith<IllegalArgumentException> { RulesetRegistry(listOf(a, a.copy(id = "other"))) }
        // same id, different start month
        assertFailsWith<IllegalArgumentException> { RulesetRegistry(listOf(a, a.copy(validFromMonth = 3))) }
    }

    @Test
    fun noEnactedRulesetIsUnreviewed() {
        // 2025 and 2026 were checked against the sources on 2026-11-12.
        for (ruleset in GeneratedRulesets.all.filter { it.status == RulesetStatus.ENACTED }) {
            assertTrue(ruleset.reviewStatus != ReviewStatus.UNREVIEWED, "${ruleset.id} is enacted but unreviewed")
        }
    }
}
