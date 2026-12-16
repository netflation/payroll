// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath

/**
 * Taxable value of benefits in kind (geldwerter Vorteil), monthly.
 *
 * Company car, para 6 (1) Nr. 4 and para 8 (2) EStG: the gross list price times a fraction, rounded down to whole 100 EUR (the
 * fraction first: 35,326 EUR x 1/4 = 8,831.50 gives 8,800); 1 % per month for private use plus 0.03 % per kilometre of the
 * commute. The fraction depends on the drive type and on when the car was acquired (generated from
 * contracts/benefits/company-vehicles.json):
 * - combustion: the whole price;
 * - electric (no CO2): 1/4 up to a list-price limit that depends on the acquisition month (60,000 EUR, 70,000 from 2024-01,
 *   100,000 from 2025-07), 1/2 above it; in the payroll year 2019 1/2, the 1/4 rule applies from 2020;
 * - plug-in hybrid: 1/2. The technical conditions (CO2 up to 50 g/km, or an electric range of 40, 60 or 80 km by acquisition
 *   period) are assumed to be met, not asked;
 * - electric and hybrid cars acquired before 2019 are valued with a deduction for the battery that needs its capacity: refused,
 *   enter the value as a non-cash benefit instead.
 * The employee's contribution (Nutzungsentgelt: a monthly flat fee, a fee per km, leasing rates or car costs the employee
 * takes over, R 8.1 (9) Nr. 4 LStR and the BMF letter of 3 March 2022, Rn. 52 to 56) lowers the value after the fraction,
 * the commute part included, down to zero; what exceeds the value is neither negative pay nor Werbungskosten. The payment
 * itself comes off the net pay in full ([SalaryCalculator]). Not modelled: one-time payments towards the purchase price or a
 * leasing special payment, spread over their period (R 8.1 (9) Nr. 4a LStR); converted pay is no Nutzungsentgelt (Rn. 55).
 *
 * Company bike (para 6 (1) Nr. 4 Satz 6 EStG and the BMF decrees): for a bicycle first provided to the employee from 2019 to
 * 2030 1 % of the halved (payroll year 2019) or quartered (from 2020) list price, rounded down to whole 100 EUR after the fraction;
 * 1 % of the whole price when it was first provided before 2019; nothing when paid on top of the usual wage (para 3 Nr. 37 EStG).
 *
 * The electric reduction also applies to the commute part.
 */
internal object BenefitRules {
    private val HUNDRED = BigDecimal.fromInt(100)
    private val PRIVATE_USE = Money.parse("0.01")
    private val COMMUTE_PER_KM = Money.parse("0.0003")

    fun companyCar(car: CompanyCar, year: Int, month: Int): BigDecimal {
        require(car.listPrice.signum() > 0) { "company car list price must be positive" }
        require(car.distanceToWorkKm in 0..MAX_COMMUTE_KM) { "commute must be 0..$MAX_COMMUTE_KM km" }
        val now = AcquisitionMonth(year, month)
        val acquired = car.acquired ?: now
        require(acquired <= now) { "the car cannot be acquired after the calculation month ($acquired, calculation $now)" }
        val share = when (car.driveType) {
            DriveType.COMBUSTION -> BigDecimal.ONE
            DriveType.PLUGIN_HYBRID -> {
                requireSupported(acquired.index in GeneratedBenefitRules.HYBRID_ACQUIRED_FROM..GeneratedBenefitRules.HYBRID_ACQUIRED_UNTIL, acquired, "plug-in hybrid")
                GeneratedBenefitRules.HYBRID_SHARE
            }
            DriveType.ELECTRIC -> {
                requireSupported(acquired.index in GeneratedBenefitRules.ELECTRIC_ACQUIRED_FROM..GeneratedBenefitRules.ELECTRIC_ACQUIRED_UNTIL, acquired, "electric")
                val limit = GeneratedBenefitRules.ELECTRIC_LIMITS.last { it.acquiredFrom <= acquired.index }.limit
                when {
                    year < GeneratedBenefitRules.QUARTER_APPLIES_FROM_PAYROLL_YEAR -> GeneratedBenefitRules.ELECTRIC_HALF
                    car.listPrice <= limit -> GeneratedBenefitRules.ELECTRIC_QUARTER
                    else -> GeneratedBenefitRules.ELECTRIC_HALF
                }
            }
        }
        val base = roundDownToHundred(car.listPrice * share)
        val value = base * PRIVATE_USE + base * COMMUTE_PER_KM * BigDecimal.fromInt(car.distanceToWorkKm)
        val reduced = value - (companyCarContribution(car) ?: BigDecimal.ZERO)
        return Money.roundHalfUp(if (reduced.signum() < 0) BigDecimal.ZERO else reduced, 2)
    }

    /** What the employee pays per month for the company car; null when nothing. It comes off the net pay in full ([SalaryCalculator]). */
    fun companyCarContribution(car: CompanyCar): BigDecimal? =
        car.employeeContribution?.also { require(it.signum() >= 0) { "company car contribution must not be negative" } }?.takeIf { it.signum() > 0 }

    fun companyBike(bike: CompanyBike, year: Int, month: Int): BigDecimal {
        require(bike.listPrice.signum() > 0) { "company bike list price must be positive" }
        if (bike.salaryExtra) return Money.parse("0.00")
        val now = AcquisitionMonth(year, month)
        val provided = bike.providedFrom ?: now
        require(provided <= now) { "the bicycle cannot be provided after the calculation month ($provided, calculation $now)" }
        val share = when {
            provided.index < GeneratedBenefitRules.BIKE_FIRST_PROVIDED_FROM -> GeneratedBenefitRules.BIKE_SHARE_BEFORE
            provided.index > GeneratedBenefitRules.BIKE_FIRST_PROVIDED_UNTIL -> throw IllegalArgumentException("no rule for a bicycle first provided in $provided")
            year == 2019 -> GeneratedBenefitRules.BIKE_SHARE_2019
            else -> GeneratedBenefitRules.BIKE_SHARE_FROM_2020
        }
        return Money.roundHalfUp(roundDownToHundred(bike.listPrice * share) * GeneratedBenefitRules.BIKE_PERCENT, 2)
    }

    private fun requireSupported(ok: Boolean, acquired: AcquisitionMonth, kind: String) {
        require(ok) { "no rule for a $kind car acquired in $acquired: enter its value as a non-cash benefit" }
    }

    /** The employee's own share of VwL. */
    fun vwlEmployeeShare(vwl: Vwl): BigDecimal {
        require(vwl.total.signum() > 0) { "VwL total must be positive" }
        require(vwl.employer.signum() >= 0) { "VwL employer share must not be negative" }
        require(vwl.employer <= vwl.total) { "VwL employer share must not exceed the total" }
        return vwl.total - vwl.employer
    }

    private fun roundDownToHundred(value: BigDecimal): BigDecimal = Money.floor(PapMath.divideExact(value, HUNDRED)) * HUNDRED

    const val MAX_COMMUTE_KM = 200
}
