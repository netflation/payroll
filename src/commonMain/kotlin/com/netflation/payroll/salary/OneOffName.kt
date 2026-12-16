// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

/**
 * Why a one-time payment is paid, as the user named it. The wire names are part of
 * the saved-record format (version 3, `oneOffNames`).
 */
enum class OneOffNameReason(val wire: String) {
    CHRISTMAS_PAY("christmasPay"),
    HOLIDAY_PAY("holidayPay"),
    BONUS("bonus"),
    THIRTEENTH_SALARY("thirteenthSalary"),
    PREMIUM("premium"),

    /** The user's own name, [OneOffName.custom]. */
    CUSTOM("custom"),
    ;

    companion object {
        fun fromWire(wire: String): OneOffNameReason? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * The name of a one-time payment ([OneOffPayment.name]): its [reason], and with [OneOffNameReason.CUSTOM] the user's own
 * [custom] name as typed (1 to [MAX_CUSTOM] characters, not blank). Display only: no figure depends on it. It is salary data
 * like the amount and never leaves the device outside the user's own records (their sync).
 */
data class OneOffName(val reason: OneOffNameReason, val custom: String? = null) {
    init {
        require((custom != null) == (reason == OneOffNameReason.CUSTOM)) { "a custom name goes with the reason CUSTOM, and only with it" }
        require(custom == null || isValidCustom(custom)) { "a custom name must be 1-$MAX_CUSTOM characters and not blank" }
    }

    companion object {
        /** The longest name of one's own. */
        const val MAX_CUSTOM = 30

        fun isValidCustom(name: String): Boolean = name.isNotBlank() && name.length <= MAX_CUSTOM
    }
}
