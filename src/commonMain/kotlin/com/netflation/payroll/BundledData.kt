// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll

import com.netflation.payroll.ruleset.GeneratedRulesets
import com.netflation.payroll.ruleset.Ruleset
import com.netflation.payroll.salary.GeneratedPapPrograms
import com.netflation.payroll.tariff.GeneratedTariffs
import com.netflation.payroll.tariff.TariffAreaData
import com.netflation.payroll.tariff.TariffDocument

// The data this engine ships, the same on every platform: the rulesets from 2025 on and the TVöD pay tables still in force in
// 2025. A date before them is an UnsupportedRulesetException, the same error as any month without a ruleset.

/** The rulesets of this build: 2025 and later. */
internal fun bundledRulesets(): List<Ruleset> = GeneratedRulesets.all

/**
 * December 2024, never selected by date: only the contributions of a one-time payment of January to March 2025 that the
 * Maerzklausel (para 23a (4) SGB IV) charges to December of the year before.
 */
internal fun bundledPreviousYearRulesets(): List<Ruleset> = listOf(GeneratedRulesets.previousYear)

/** The generated Lohnsteuer program named by a ruleset's `papProgram`, or null when this build does not carry it. */
internal fun bundledPapProgram(name: String): PapProgram? = GeneratedPapPrograms.create(name)

/** The TVöD pay tables of this build. */
internal fun bundledTariffAreas(): List<TariffAreaData> = GeneratedTariffs.areas

/** The archived sources the pay tables of this build cite. */
internal fun bundledTariffDocuments(): Map<String, TariffDocument> = GeneratedTariffs.documents
