// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// The TVöD pay tables through the browser package's production bundle, as the website will call them.
//
// Run it through Gradle (`./gradlew allTests` or `./gradlew bundleCorpusTest`), which builds npm/dist first. The amounts are
// a worked example (oeffentlicher-dienst.info, VKA 2026, E 9b Stufe 3); every table cell was compared with that site
// before it went into the tables.

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { fileURLToPath, pathToFileURL } from 'node:url';

// The module under test: this package's bundle, or (ENGINE_MODULE) another module that re-exports the functions.
const { calculateSalary, payrollMeta, tariffCatalog, tariffPay } = await import(process.env.ENGINE_MODULE ? pathToFileURL(process.env.ENGINE_MODULE).href : '../dist/payroll.mjs');

const types = readFileSync(fileURLToPath(new URL('../tariff.d.ts', import.meta.url)), 'utf8');

/** The field names of an interface in tariff.d.ts. */
function fields(name) {
  const body = types.match(new RegExp(`export interface ${name} \\{([\\s\\S]*?)\\n\\}`));
  assert.ok(body, `tariff.d.ts has no interface ${name}`);
  return [...body[1].matchAll(/^\s{2}([a-zA-Z][a-zA-Z0-9]*)\??:/gm)].map((m) => m[1]).sort();
}

const input = {
  schema: 'netflation.payroll.tariff-pay-input/1',
  area: 'tvoed-vka',
  group: 'E 9b',
  step: 3,
  period: '2026-05',
  inStepSince: '2024-03',
};

test('the catalog lists the four areas and names the engine version', () => {
  const catalog = JSON.parse(tariffCatalog());
  assert.equal(catalog.schema, 'netflation.payroll.tariff-catalog/1');
  assert.equal(catalog.engineVersion, JSON.parse(payrollMeta()).engineVersion);
  assert.deepEqual(catalog.areas.map((a) => a.id), ['tvoed-bund', 'tvoed-vka', 'tvoed-sue', 'tvoed-p']);
  for (const area of catalog.areas) {
    // The browser bundle ships the tables from 2024-03 on; the JVM engine has them from 2018-03.
    assert.equal(area.coveredFrom, '2024-03');
    assert.match(area.tables[0].validFrom, /^2024-03/);
    assert.equal(area.tables.length, area.id === 'tvoed-sue' ? 4 : 3, 'the tables of 2024-03, (2024-10 for SuE,) 2025-04 and 2026-05');
    assert.equal(area.coveredUntil, '2027-03');
    for (const t of area.tables) assert.ok(catalog.documents.some((d) => d.id === t.source.document), t.id);
  }
});

test('the catalog documents have exactly the fields of tariff.d.ts', () => {
  const catalog = JSON.parse(tariffCatalog());
  assert.deepEqual(Object.keys(catalog).sort(), fields('TariffCatalog'));
  assert.deepEqual(Object.keys(catalog.areas[0]).sort(), fields('TariffAreaInfo'));
  assert.deepEqual(Object.keys(catalog.areas[0].groups[0]).sort(), fields('TariffGroup'));
  assert.deepEqual(Object.keys(catalog.areas[0].tables[0]).sort(), fields('TariffTableRef'));
  assert.deepEqual(Object.keys(catalog.areas[0].tables[0].source).sort(), fields('TariffSourceRef'));
  assert.deepEqual(Object.keys(catalog.documents[0]).sort(), fields('TariffDocument'));
});

test('tariffPay returns the monthly pay, the Jahressonderzahlung and the next Stufe', () => {
  const r = JSON.parse(tariffPay(JSON.stringify(input)));
  assert.deepEqual(Object.keys(r).sort(), fields('TariffPayResult'));
  assert.deepEqual(Object.keys(r.jahressonderzahlung).sort(), fields('TariffJahressonderzahlung'));
  assert.deepEqual(Object.keys(r.nextStep).sort(), fields('TariffNextStep'));
  assert.equal(r.table.id, 'tvoed-vka-2026-05');
  assert.equal(r.monthly, '4203.56');
  assert.equal(r.jahressonderzahlung.amount, '3573.03');
  assert.equal(r.jahressonderzahlung.paidIn, '2026-11');
  assert.equal(r.nextStep.from, '2027-03');
  assert.equal(r.nextStep.monthly, '4690.55');
});

test('part time is pro rata and every amount is a decimal string', () => {
  const r = JSON.parse(tariffPay(JSON.stringify({ ...input, workingTime: { weeklyHours: '30' } })));
  assert.equal(r.monthly, '3233.51');
  for (const a of [r.fullTimeMonthly, r.monthly, r.jahressonderzahlung.base, r.jahressonderzahlung.amount]) assert.match(a, /^\d+\.\d{2}$/);
  assert.equal(typeof r.jahressonderzahlung.rate, 'string');
});

test('a month outside the tables, an empty cell and a malformed request are errors', () => {
  assert.throws(() => tariffPay(JSON.stringify({ ...input, period: '2027-04' })), /2027-04/);
  assert.throws(() => tariffPay(JSON.stringify({ ...input, period: '2018-02' })), Error);
  assert.throws(() => tariffPay(JSON.stringify({ ...input, period: '2024-02' })), /no table covers 2024-02.*the first starts 2024-03/);
  assert.doesNotThrow(() => tariffPay(JSON.stringify({ ...input, period: '2024-03' })));
  assert.throws(() => tariffPay(JSON.stringify({ ...input, group: 'E 1', step: 1 })), /no Stufe 1/);
  assert.throws(() => tariffPay(JSON.stringify({ ...input, step: '3' })), /step/);
  assert.throws(() => tariffPay(JSON.stringify({ ...input, workingTime: { percent: 50 } })), /percent/);
  assert.throws(() => tariffPay(JSON.stringify({ ...input, unknown: true })), /unknown field/);
});

// The outside check: oeffentlicher-dienst.info answers VKA E 9b Stufe 3, class I, NRW, church tax, 17,5 % health (2,9 % Zusatzbeitrag), VBL West
// with a net of 2.551,18 EUR in October 2026 (asked on its TVöD-Rechner). The bundle gives it
// from the pay table to the net, with the Jahressonderzahlung as the November payment, and holds its lines too.
test('the oracle case through the shipped bundle: VKA E 9b/3, October 2026, VBL West, class I, NRW, church tax: net 2.551,18', () => {
  const pay = JSON.parse(tariffPay(JSON.stringify({ ...input, period: '2026-10', inStepSince: undefined })));
  assert.equal(pay.monthly, '4203.56');
  assert.equal(pay.jahressonderzahlung.amount, '3573.03');
  assert.equal(pay.jahressonderzahlung.paidIn, '2026-11');
  const result = JSON.parse(calculateSalary(JSON.stringify({
    schema: 'netflation.payroll.salary-input/3',
    period: '2026-10',
    monthlyGross: pay.monthly,
    taxClass: 'I',
    bundesland: 'NW',
    churchMember: true,
    childrenCount: 0,
    over23: true,
    zusatzbeitragTotal: '0.029',
    employment: 'STANDARD',
    special: 'NONE',
    werkstudentHoursPerWeek: null,
    werkstudentDuringSemester: true,
    privateHealth: null,
    benefits: null,
    oneOffs: [{ amount: pay.jahressonderzahlung.amount, month: 11, distributed: false }],
    rechtskreis: 'WEST',
    minijobPensionExempt: false,
    taxFactor: null,
    zusatzversorgung: { kasse: 'vbl-west' },
  })));
  assert.equal(result.netMonthly, '2551.18');
  assert.equal(result.taxes.lohnsteuer, '574.83');
  assert.equal(result.taxes.kirchensteuer, '51.73');
  assert.equal(result.zusatzversorgung.employee, '76.08');
  assert.equal(result.social.health.amount, '382.08');
  assert.equal(result.social.pension.amount, '406.09');
});
