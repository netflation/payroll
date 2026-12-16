// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// GENERATED from contracts/zusatzversorgung/*.json. DO NOT EDIT.
// Source checksum (sha256): 98fee8c8e9a9904553749d41af8493bbce38162019a70d46ab66d75c37a874c7
package com.netflation.payroll.salary

import com.netflation.payroll.Money

internal object GeneratedZusatzversorgung {
    val KASSEN: List<ZusatzversorgungKasse> = listOf(
        ZusatzversorgungKasse(
            id = "bvk-zvk",
            name = "Zusatzversorgungskasse der bayerischen Gemeinden (Bayerische Versorgungskammer), Abrechnungsverband I",
            shortName = "BVK ZVK",
            region = Rechtskreis.WEST,
            reviewStatus = "self-reviewed",
            periods = listOf(
                KassePeriod(202501, 202512, ZusatzversorgungRates(employerUmlage = Money.parse("0.0375"), employeeUmlage = Money.parse("0"), employerCapital = Money.parse("0.0376"), employeeCapital = Money.parse("0"), employerLevy = Money.parse("0.0024"), flatTaxLimitMonthly = Money.parse("89.48"), svevAddition = true)),
                KassePeriod(202601, 202612, ZusatzversorgungRates(employerUmlage = Money.parse("0.0375"), employeeUmlage = Money.parse("0"), employerCapital = Money.parse("0.0400"), employeeCapital = Money.parse("0"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("89.48"), svevAddition = true)),
                KassePeriod(202701, 202712, ZusatzversorgungRates(employerUmlage = Money.parse("0.0375"), employeeUmlage = Money.parse("0"), employerCapital = Money.parse("0.0400"), employeeCapital = Money.parse("0"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("89.48"), svevAddition = true)),
            ),
        ),
        ZusatzversorgungKasse(
            id = "vbl-ost",
            name = "Versorgungsanstalt des Bundes und der Länder, Abrechnungsverband Ost",
            shortName = "VBL Ost",
            region = Rechtskreis.OST,
            reviewStatus = "self-reviewed",
            periods = listOf(
                KassePeriod(202501, 202512, ZusatzversorgungRates(employerUmlage = Money.parse("0.0106"), employeeUmlage = Money.parse("0"), employerCapital = Money.parse("0.0200"), employeeCapital = Money.parse("0.0425"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("89.48"), svevAddition = true)),
                KassePeriod(202601, 202612, ZusatzversorgungRates(employerUmlage = Money.parse("0.0106"), employeeUmlage = Money.parse("0"), employerCapital = Money.parse("0.0200"), employeeCapital = Money.parse("0.0425"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("89.48"), svevAddition = true)),
                KassePeriod(202701, 202712, ZusatzversorgungRates(employerUmlage = Money.parse("0.0259"), employeeUmlage = Money.parse("0"), employerCapital = Money.parse("0.0200"), employeeCapital = Money.parse("0.0425"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("89.48"), svevAddition = true)),
            ),
        ),
        ZusatzversorgungKasse(
            id = "vbl-west",
            name = "Versorgungsanstalt des Bundes und der Länder, Abrechnungsverband West",
            shortName = "VBL West",
            region = Rechtskreis.WEST,
            reviewStatus = "self-reviewed",
            periods = listOf(
                KassePeriod(202501, 202512, ZusatzversorgungRates(employerUmlage = Money.parse("0.0549"), employeeUmlage = Money.parse("0.0181"), employerCapital = Money.parse("0"), employeeCapital = Money.parse("0"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("92.03"), svevAddition = true)),
                KassePeriod(202601, 202612, ZusatzversorgungRates(employerUmlage = Money.parse("0.0549"), employeeUmlage = Money.parse("0.0181"), employerCapital = Money.parse("0"), employeeCapital = Money.parse("0"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("92.03"), svevAddition = true)),
                KassePeriod(202701, 202712, ZusatzversorgungRates(employerUmlage = Money.parse("0.0549"), employeeUmlage = Money.parse("0.0181"), employerCapital = Money.parse("0"), employeeCapital = Money.parse("0"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("92.03"), svevAddition = true)),
            ),
        ),
        ZusatzversorgungKasse(
            id = "zvk-wiesbaden-av2",
            name = "Zusatzversorgungskasse für die Gemeinden und Gemeindeverbände in Wiesbaden (KDZ), Abrechnungsverband II",
            shortName = "ZVK Wiesbaden AV II",
            region = Rechtskreis.WEST,
            reviewStatus = "self-reviewed",
            periods = listOf(
                KassePeriod(202501, 202512, ZusatzversorgungRates(employerUmlage = Money.parse("0"), employeeUmlage = Money.parse("0"), employerCapital = Money.parse("0.0750"), employeeCapital = Money.parse("0.0040"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("0.00"), svevAddition = false)),
                KassePeriod(202601, 202612, ZusatzversorgungRates(employerUmlage = Money.parse("0"), employeeUmlage = Money.parse("0"), employerCapital = Money.parse("0.0750"), employeeCapital = Money.parse("0.0040"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("0.00"), svevAddition = false)),
                KassePeriod(202701, 202712, ZusatzversorgungRates(employerUmlage = Money.parse("0"), employeeUmlage = Money.parse("0"), employerCapital = Money.parse("0.0750"), employeeCapital = Money.parse("0.0040"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("0.00"), svevAddition = false)),
            ),
        ),
        ZusatzversorgungKasse(
            id = "zvk-wiesbaden",
            name = "Zusatzversorgungskasse für die Gemeinden und Gemeindeverbände in Wiesbaden (KDZ), Abrechnungsverband I",
            shortName = "ZVK Wiesbaden",
            region = Rechtskreis.WEST,
            reviewStatus = "self-reviewed",
            periods = listOf(
                KassePeriod(202501, 202512, ZusatzversorgungRates(employerUmlage = Money.parse("0.0610"), employeeUmlage = Money.parse("0.0090"), employerCapital = Money.parse("0"), employeeCapital = Money.parse("0"), employerLevy = Money.parse("0.0140"), flatTaxLimitMonthly = Money.parse("89.48"), svevAddition = true)),
                KassePeriod(202601, 202612, ZusatzversorgungRates(employerUmlage = Money.parse("0.0590"), employeeUmlage = Money.parse("0.0070"), employerCapital = Money.parse("0"), employeeCapital = Money.parse("0"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("89.48"), svevAddition = true)),
                KassePeriod(202701, 202712, ZusatzversorgungRates(employerUmlage = Money.parse("0.0590"), employeeUmlage = Money.parse("0.0070"), employerCapital = Money.parse("0"), employeeCapital = Money.parse("0"), employerLevy = Money.parse("0"), flatTaxLimitMonthly = Money.parse("89.48"), svevAddition = true)),
            ),
        ),
    )

    /** Share of the pension ceiling (West) up to which the employer's Umlage is tax-free, para 3 Nr. 56 EStG. */
    val TAX_FREE_UMLAGE_SHARE: List<LimitPeriod> = listOf(
        LimitPeriod(202501, 202712, Money.parse("0.04")),
    )

    /** The yearly limit of the flat tax, para 40b (2) EStG. */
    val FLAT_TAX_STATUTORY_ANNUAL = Money.parse("1752.00")
    /** The flat-tax rate, para 40b (1) EStG. */
    val FLAT_TAX_RATE = Money.parse("0.20")
    /** Para 1 (1) Satz 3 and 4 SvEV: the monthly cap, the share of the pay and the monthly allowance. */
    val SVEV_CAP = Money.parse("100.00")
    val SVEV_SHARE = Money.parse("0.025")
    val SVEV_ALLOWANCE = Money.parse("13.30")
}
