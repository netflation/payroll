// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// GENERATED from contracts/inflation/cpi-annual.json. DO NOT EDIT.
// Source checksum (sha256): 26ad9fef82bde6197a6aa063431568019ae616aedb894996a9333d6ed7587da9
package com.netflation.payroll.purchasing

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money

internal object GeneratedInflation {
    const val SOURCE = "Statistisches Bundesamt (Destatis), Verbraucherpreisindex für Deutschland, GENESIS-Online"
    const val RETRIEVED = "2026-12-15"
    const val REVIEWED = true

    /** The year whose rate is the mean of the months published so far, or null when every year is final. */
    val yearToDate: PurchasingPower.YearToDate? = PurchasingPower.YearToDate(year = 2026, monthsPublished = 11)

    val annualRates: Map<Int, BigDecimal> = mapOf(
        1992 to Money.parse("0.050"),
        1993 to Money.parse("0.045"),
        1994 to Money.parse("0.027"),
        1995 to Money.parse("0.019"),
        1996 to Money.parse("0.014"),
        1997 to Money.parse("0.019"),
        1998 to Money.parse("0.008"),
        1999 to Money.parse("0.007"),
        2000 to Money.parse("0.013"),
        2001 to Money.parse("0.020"),
        2002 to Money.parse("0.014"),
        2003 to Money.parse("0.010"),
        2004 to Money.parse("0.016"),
        2005 to Money.parse("0.016"),
        2006 to Money.parse("0.016"),
        2007 to Money.parse("0.023"),
        2008 to Money.parse("0.026"),
        2009 to Money.parse("0.003"),
        2010 to Money.parse("0.010"),
        2011 to Money.parse("0.022"),
        2012 to Money.parse("0.019"),
        2013 to Money.parse("0.015"),
        2014 to Money.parse("0.010"),
        2015 to Money.parse("0.005"),
        2016 to Money.parse("0.005"),
        2017 to Money.parse("0.015"),
        2018 to Money.parse("0.018"),
        2019 to Money.parse("0.014"),
        2020 to Money.parse("0.005"),
        2021 to Money.parse("0.031"),
        2022 to Money.parse("0.069"),
        2023 to Money.parse("0.059"),
        2024 to Money.parse("0.022"),
        2025 to Money.parse("0.022"),
        2026 to Money.parse("0.0263"),
    )
}
