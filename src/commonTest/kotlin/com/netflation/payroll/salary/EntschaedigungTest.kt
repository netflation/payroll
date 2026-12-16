// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.ionspin.kotlin.bignum.decimal.BigDecimal
import com.netflation.payroll.Money
import com.netflation.payroll.PapMath
import com.netflation.payroll.contract.ContractViolation
import com.netflation.payroll.contract.SalaryJson
import com.netflation.payroll.social.SocialContributionsResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What an Entschädigung ([OneOffPayment.entschaedigung], an Abfindung for the loss of the job) does besides its tax (held to the
 * BMF interface, proof/cases): it is not Arbeitsentgelt, so it bears no contribution of either side and no Zusatzversorgung, uses
 * none of the year's ceilings, does not count as regular pay, and leaves the month's own result alone. Each case is compared
 * with the same input without the Entschädigung, so no figure here is derived by hand.
 */
class EntschaedigungTest {
    private val calculator = SalaryCalculator()

    private fun d(s: String): BigDecimal = Money.parse(s)

    private fun abfindung(amount: String, month: Int) = OneOffPayment(d(amount), month, entschaedigung = true)

    private fun zero(value: BigDecimal, what: String) = assertTrue(value.signum() == 0, "$what: expected 0, got ${value.toPlainString()}")

    private fun same(expected: BigDecimal, actual: BigDecimal, what: String) =
        assertTrue(PapMath.cmp(expected, actual) == 0, "$what: expected ${expected.toPlainString()}, got ${actual.toPlainString()}")

    private fun sameSocial(expected: SocialContributionsResult, actual: SocialContributionsResult, what: String) {
        same(expected.health.amount, actual.health.amount, "$what health")
        same(expected.care.amount, actual.care.amount, "$what care")
        same(expected.pension.amount, actual.pension.amount, "$what pension")
        same(expected.unemployment.amount, actual.unemployment.amount, "$what unemployment")
    }

    private fun sameEmployer(expected: EmployerContributions?, actual: EmployerContributions?, what: String) {
        same(expected!!.total, actual!!.total, "$what employer total")
        same(expected.health, actual.health, "$what employer health")
        same(expected.pension, actual.pension, "$what employer pension")
    }

    private val base = SalaryInput(2026, 12, d("4000"), TaxClass.I, Bundesland.NW)

    @Test
    fun theAbfindungBearsNoContributionOfEitherSide() {
        val r = calculator.calculate(base.copy(oneOffs = listOf(abfindung("50000", 12)))).oneOffs.single()
        zero(r.social.total, "employee contributions")
        zero(r.employer!!.total, "employer contributions")
        assertFalse(r.previousYear)
        assertNull(r.zusatzversorgung)
        same(d("50000") - r.taxes.total, r.net, "net of the Abfindung")
        assertTrue(r.taxes.lohnsteuer.signum() > 0, "it is taxed")
    }

    @Test
    fun theRegularMonthIsUnchanged() {
        // 1,800 EUR is in the Uebergangsbereich (up to 2,000 EUR in 2026); a twelfth of 30,000 EUR would lift it above.
        for (gross in listOf("1800", "4000", "9000")) {
            val without = base.copy(monthlyGross = d(gross))
            val with = without.copy(oneOffs = listOf(abfindung("30000", 3)))
            val a = calculator.calculate(without)
            val b = calculator.calculate(with)
            assertEquals(a, b.copy(oneOffs = emptyList()), "the month at $gross EUR")
            same(a.netMonthly, b.netMonthly, "net at $gross EUR")
            sameSocial(a.social, b.social, "contributions at $gross EUR")
        }
    }

    /** A bonus and an Abfindung in one month: contributions on the bonus alone, tax on both (SONSTB 33,000, SONSTENT 30,000). */
    @Test
    fun aMixInOneMonthChargesTheBonusAlone() {
        val bonus = OneOffPayment(d("3000"), 12)
        val alone = calculator.calculate(base.copy(oneOffs = listOf(bonus))).oneOffs.single()
        val mixed = calculator.calculate(base.copy(oneOffs = listOf(bonus, abfindung("30000", 12)))).oneOffs.single()
        same(d("33000"), mixed.gross, "gross of the month's payments")
        sameSocial(alone.social, mixed.social, "contributions")
        sameEmployer(alone.employer, mixed.employer, "mix")
        assertTrue(mixed.social.total.signum() > 0, "the bonus is charged")
        assertTrue(mixed.taxes.lohnsteuer > alone.taxes.lohnsteuer, "both are taxed")
    }

    /** An Abfindung in February uses none of the year's room: a later bonus is charged as without it, and nothing goes to December. */
    @Test
    fun theAbfindungUsesNoneOfTheYearsCeilings() {
        val high = base.copy(monthlyGross = d("5500"), month = 11)
        val bonus = OneOffPayment(d("10000"), 11)
        val without = calculator.calculate(high.copy(oneOffs = listOf(bonus))).oneOffs.single()
        val with = calculator.calculate(high.copy(oneOffs = listOf(abfindung("60000", 2), bonus)))
        val feb = with.oneOffs.first { it.month == 2 }
        assertFalse(feb.previousYear, "an Abfindung is not charged to the previous December")
        zero(feb.social.total, "February contributions")
        sameSocial(without.social, with.oneOffs.first { it.month == 11 }.social, "November bonus")
    }

    @Test
    fun noZusatzversorgungOnTheAbfindung() {
        val zv = base.copy(zusatzversorgung = Zusatzversorgung(kasseId = "vbl-west"))
        val bonus = OneOffPayment(d("2000"), 12)
        val alone = calculator.calculate(zv.copy(oneOffs = listOf(bonus))).oneOffs.single()
        val mixed = calculator.calculate(zv.copy(oneOffs = listOf(bonus, abfindung("40000", 12)))).oneOffs.single()
        assertEquals(alone.zusatzversorgung, mixed.zusatzversorgung, "the Zusatzversorgung is that of the bonus")
        sameSocial(alone.social, mixed.social, "contributions")
        val only = calculator.calculate(zv.copy(oneOffs = listOf(abfindung("40000", 12)))).oneOffs.single()
        assertNull(only.zusatzversorgung)
        zero(only.social.total, "contributions")
    }

    @Test
    fun anAbfindungCannotBeDistributed() {
        assertFailsWith<IllegalArgumentException> { OneOffPayment(d("10000"), 12, distributed = true, entschaedigung = true) }
        val json = """{"schema":"netflation.payroll.salary-input/3","period":"2026-12","monthlyGross":"4000.00","taxClass":"I","bundesland":"NW",""" +
            """"oneOffs":[{"amount":"10000.00","month":12,"distributed":true,"entschaedigung":true}]}"""
        assertFailsWith<ContractViolation> { SalaryJson.decodeInput(json) }
    }

    @Test
    fun aMinijobsAbfindungIsRejected() {
        val e = assertFailsWith<IllegalArgumentException> {
            calculator.calculate(base.copy(monthlyGross = d("500"), special = SpecialEmployment.MiniJob, oneOffs = listOf(abfindung("2000", 12))))
        }
        assertTrue("Minijob" in e.message.orEmpty(), e.message)
    }

    @Test
    fun theFieldIsWrittenOnlyWhenTrue() {
        val with = SalaryJson.encodeInput(base.copy(oneOffs = listOf(abfindung("50000", 12), OneOffPayment(d("1000"), 6))))
        assertEquals(1, Regex("\"entschaedigung\"").findAll(with).count(), with)
        assertEquals(listOf(true, false), SalaryJson.decodeInput(with).oneOffs.map { it.entschaedigung })
        assertFalse("entschaedigung" in SalaryJson.encodeInput(base.copy(oneOffs = listOf(OneOffPayment(d("1000"), 6)))))
    }
}
