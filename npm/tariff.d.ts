// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// The JSON documents of tariffCatalog() and tariffPay() (contracts/tariffs, Kotlin: com.netflation.payroll.tariff.TariffJson).
//
// Both functions take and return text, like calculateSalary: parse the result with JSON.parse and type it with these
// interfaces. Amounts, rates and hours are decimal strings ("4203.56", "0.85", "39.5"), never numbers; months are "yyyy-MM".
// test/tariff.test.mjs checks that the documents the bundle returns have exactly the fields listed here.
//
//   import { tariffPay } from '@netflation/payroll';
//   import type { TariffPayInput, TariffPayResult } from '@netflation/payroll/tariff';
//   const result: TariffPayResult = JSON.parse(tariffPay(JSON.stringify(input satisfies TariffPayInput)));

/** An area id: Anlage A (Bund), Anlage A (VKA), Anlage C (Sozial- und Erziehungsdienst), Anlage E (Pflegedienst). */
export type TariffAreaId = 'tvoed-bund' | 'tvoed-vka' | 'tvoed-sue' | 'tvoed-p';

/** Where the Jahressonderzahlung differs from 2026 on: hospital-care is the TVöD-K and TVöD-B (hospitals, care homes). */
export type JahressonderzahlungSector = 'general' | 'hospital-care';

export type Tarifgebiet = 'west' | 'east';

/** A page of an archived primary source; `document` is an id of `TariffCatalog.documents`. */
export interface TariffSourceRef {
  document: string;
  page: number;
}

export interface TariffTableRef {
  /** For example "tvoed-vka-2026-05". */
  id: string;
  validFrom: string;
  /** null: valid until replaced (but never later than the area's coveredUntil). */
  validTo: string | null;
  source: TariffSourceRef;
}

export interface TariffGroup {
  /** As printed: "E 9b", "S 8b", "P 8". */
  id: string;
  /** Stufen the tables leave empty: [1] for E 1 and for P 7 to P 16. */
  emptySteps: number[];
}

export interface TariffAreaInfo {
  id: TariffAreaId;
  name: string;
  title: string;
  /** True once a person other than the author checked the data against the sources. */
  reviewed: boolean;
  /** The first and last month any request may name; outside them tariffPay throws. */
  coveredFrom: string;
  coveredUntil: string;
  steps: number[];
  /** Entgeltgruppen in the order of the Entgeltordnung, lowest first. */
  groups: TariffGroup[];
  /** Empty when the Jahressonderzahlung is the same in every sector of the area. */
  jahressonderzahlungSectors: JahressonderzahlungSector[];
  tables: TariffTableRef[];
}

export interface TariffDocument {
  id: string;
  party: string;
  title: string;
  date: string;
  url: string;
  /** The Wayback Machine capture the archived copy came from, or null when the party still publishes the document. */
  wayback: string | null;
  sha256: string;
}

/** tariffCatalog() */
export interface TariffCatalog {
  schema: 'netflation.payroll.tariff-catalog/1';
  engineVersion: string;
  areas: TariffAreaInfo[];
  documents: TariffDocument[];
}

/** tariffPay(input) */
export interface TariffPayInput {
  schema: 'netflation.payroll.tariff-pay-input/1';
  area: TariffAreaId;
  group: string;
  step: number;
  /** The month the pay is for. */
  period: string;
  /** Full time when absent or null; otherwise exactly one of the two, as a decimal string. */
  workingTime?: { percent: string } | { weeklyHours: string } | null;
  tarifgebiet?: Tarifgebiet | null;
  /** Default: the year of `period`, left out of the result (null) when that year is not covered yet. */
  jahressonderzahlungYear?: number | null;
  jahressonderzahlungSector?: JahressonderzahlungSector | null;
  /** The month the current Stufe began; without it nextStep is null. */
  inStepSince?: string | null;
}

export interface TariffJahressonderzahlung {
  year: number;
  /** Always November of `year`. */
  paidIn: string;
  /** The monthly pay in September of `year` it is a share of. */
  base: string;
  bandRate: string;
  eastFactor: string | null;
  rate: string;
  amount: string;
}

export interface TariffNextStep {
  step: number;
  /** The month the next Stufe is paid from. */
  from: string;
  /** null when no table covers `from` yet. */
  monthly: string | null;
  increase: string | null;
}

export interface TariffPayResult {
  schema: 'netflation.payroll.tariff-pay-result/1';
  engineVersion: string;
  area: TariffAreaId;
  group: string;
  step: number;
  period: string;
  tarifgebiet: Tarifgebiet;
  table: TariffTableRef;
  regularWeeklyHours: string;
  fullTimeMonthly: string;
  monthly: string;
  jahressonderzahlung: TariffJahressonderzahlung | null;
  nextStep: TariffNextStep | null;
}
