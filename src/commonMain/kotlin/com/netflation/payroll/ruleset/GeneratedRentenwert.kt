// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// GENERATED from contracts/pension/rentenwert.json. DO NOT EDIT.
// Source checksum (sha256): 88ce4a1155c0184536ac9be33d2ee6f76eb4c1fcd8897cc90fff652c0ee990dd
package com.netflation.payroll.ruleset

import com.netflation.payroll.Money

internal object GeneratedRentenwert {
    /** The aktueller Rentenwert from each date on, oldest first (Rentenwertbestimmungsverordnung of each year). */
    val values: List<Rentenwert.Value> = listOf(
        Rentenwert.Value(2023, 7, Money.parse("37.60"), "rwbestv-2023"),
        Rentenwert.Value(2024, 7, Money.parse("39.32"), "rwbestv-2024"),
        Rentenwert.Value(2025, 7, Money.parse("40.79"), "rwbestv-2025"),
        Rentenwert.Value(2026, 7, Money.parse("42.52"), "rwbestv-2026"),
    )
}
