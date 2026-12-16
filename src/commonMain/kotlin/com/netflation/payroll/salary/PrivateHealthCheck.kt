// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.salary

import com.netflation.payroll.social.HealthLimitCheck

/**
 * Why an employee who would be compulsorily insured may still be privately insured with pay at or below the
 * Jahresarbeitsentgeltgrenze. Each case is in the law or in the GKV-Spitzenverband's Grundsätzliche Hinweise of 20 March 2019.
 * The person has to say which applies; the engine cannot see a person's history. An entry that is not possible is refused,
 * unless one of these applies.
 */
enum class PrivateHealthBasis {
    /**
     * Free and privately insured on 31 December 2002 because the pay exceeded the limit then (para 6 (7) SGB V): the lower limit
     * applies instead (2026: 69,750 EUR), in this and every later job. Below that one too, it is no basis.
     */
    PRIVATE_SINCE_2002,

    /**
     * Liable only from age 55, not statutorily insured in the five years before and for at least half of them free, exempt or
     * self-employed, or married to such a person (para 6 (3a) SGB V); or a foreign cover counted as statutory begun after 55 (para 6 (3b)).
     */
    AGE_55,

    /** Exempted on application when the limit was raised past the pay (para 8 (1) Nr. 1 SGB V): for that job and one that follows within a month. */
    EXEMPT_LIMIT_RAISED,

    /** Exempted on application for part-time work during Elternzeit (para 8 (1) Nr. 2 SGB V): for the Elternzeit only. */
    EXEMPT_PARENTAL_LEAVE,

    /** Exempted on application for fewer hours during a Pflegezeit or Familienpflegezeit (para 8 (1) Nr. 2a SGB V): for its length only. */
    EXEMPT_CARE_LEAVE,

    /**
     * Exempted on application after cutting the hours to half or less of comparable full-time staff, after at least five years
     * free because of the limit (para 8 (1) Nr. 3 SGB V); lasts, never revocable (para 8 (2)).
     */
    EXEMPT_HALF_TIME,

    /**
     * Exempted as a pension applicant or pensioner, or as a student (para 8 (1) Nr. 4 and 5 SGB V); para 6 (3) carries the
     * exemption into a job for as long as it lasts.
     */
    EXEMPT_PENSION_OR_STUDY,

    /**
     * Free for another status or job that para 6 (3) SGB V carries into any job: entitled to Beihilfe as a civil servant, judge,
     * soldier, clergy or teacher at an approved private school, or as their pensioner (para 6 (1) Nr. 2, 4 to 6), e.g. a civil
     * servant's second job; a member of a religious order (Nr. 7); covered by the sickness scheme of the European Union (Nr. 8);
     * free in another job held at the same time, by its pay above the limit or an exemption there (para 6 (1) Nr. 1, para 8;
     * circular no. 7.2), e.g. an apprenticeship beside a main job.
     */
    OTHER_FREE_STATUS,

    /** Mainly self-employed, the job on the side (para 5 (5) SGB V): not compulsorily insured through it. */
    MAINLY_SELF_EMPLOYED,

    /**
     * The pay is below the limit only for a short while and the status stays: a cut of not more than about three months that ends
     * as foreseen, Kurzarbeit, a stufenweise Wiedereingliederung (circular no. 5.1).
     */
    TEMPORARY_CUT,
    ;

    companion object {
        /**
         * The bases that can apply to [employment]. An apprentice is never free by the pay of the apprenticeship (para 6 (1) Nr. 1
         * SGB V names only Arbeiter und Angestellte), so the lower limit of 2002 and a short cut, which only keep that freedom, do not
         * apply; every status carried in by para 6 (3), 6 (3a) or 5 (5) does.
         */
        fun offeredFor(employment: Employment): List<PrivateHealthBasis> =
            if (employment == Employment.AZUBI) entries.filter { it != PRIVATE_SINCE_2002 && it != TEMPORARY_CUT } else entries
    }
}

/** Why the limit is not tested at all for this input: the job itself brings no compulsory health insurance. */
enum class NotCompulsoryReason {
    /** Para 6 (1) Nr. 2 SGB V ([Employment.BEAMTE]). */
    CIVIL_SERVANT,
    /** [Employment.SONSTIGE]: the input says the job carries no statutory contributions. */
    NO_STATUTORY_CONTRIBUTIONS,
    /** Para 7 SGB V ([SpecialEmployment.MiniJob]). */
    MINIJOB,
    /** Para 6 (1) Nr. 3 SGB V ([SpecialEmployment.Werkstudent] in the semester within the hours limit). */
    WERKSTUDENT,
}

/** The answer of [SalaryCalculator.privateHealthCheck]. Only [Refused] is an input that cannot be. */
sealed interface PrivateHealthCheck {
    /** No private insurance in the input: nothing to test. */
    data object NotPrivate : PrivateHealthCheck

    /** The job brings no compulsory health insurance; private insurance is possible at any pay. */
    data class NotCompulsory(val reason: NotCompulsoryReason) : PrivateHealthCheck

    /** The regular yearly pay exceeds the applicable limit. */
    data class AboveLimit(val limit: HealthLimitCheck) : PrivateHealthCheck

    /** At or below the limit, private through the stated [basis]. */
    data class Exception(val basis: PrivateHealthBasis, val limit: HealthLimitCheck) : PrivateHealthCheck

    /** At or below the limit with no basis that allows it: compulsorily insured, the private entry is refused. */
    data class Refused(val limit: HealthLimitCheck) : PrivateHealthCheck

    val allowed: Boolean get() = this !is Refused
}
