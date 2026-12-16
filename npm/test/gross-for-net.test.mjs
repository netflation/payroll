// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// Wunschnetto through the browser package's production bundle: grossForNet is the engine's ReverseCalculator.
//
// Run through Gradle (`./gradlew bundleCorpusTest`), which builds npm/dist first. ENGINE_MODULE runs it against another
// module that exports the same function.

import assert from 'node:assert/strict';
import { test } from 'node:test';
import { pathToFileURL } from 'node:url';

const { calculateSalary, grossForNet } = await import(process.env.ENGINE_MODULE ? pathToFileURL(process.env.ENGINE_MODULE).href : '../dist/payroll.mjs');

const template = {
  schema: 'netflation.payroll.salary-input/3',
  period: '2026-01',
  monthlyGross: '1.00',
  taxClass: 'I',
  bundesland: 'BE',
  churchMember: true,
  childrenCount: 0,
  over23: true,
  zusatzbeitragTotal: null,
  employment: 'STANDARD',
  special: 'NONE',
  werkstudentHoursPerWeek: null,
  werkstudentDuringSemester: true,
  privateHealth: null,
  benefits: null,
  oneOffs: [],
  rechtskreis: 'WEST',
  minijobPensionExempt: false,
  taxFactor: null,
};

const net = (gross) => JSON.parse(calculateSalary(JSON.stringify({ ...template, monthlyGross: gross }))).netMonthly;
const cents = (amount) => BigInt(amount.replace('.', ''));

test('a wished-for net gives the smallest gross that reaches it, with the input and result documents', () => {
  const found = JSON.parse(grossForNet(JSON.stringify(template), '2500.00'));
  assert.equal(found.schema, 'netflation.payroll.gross-for-net-result/1');
  assert.equal(found.reachable, true);
  assert.equal(found.desiredNet, '2500.00');
  assert.equal(found.input.schema, 'netflation.payroll.salary-input/3');
  assert.equal(found.result.schema, 'netflation.payroll.salary-result/3');
  assert.equal(found.result.netMonthly, net(found.input.monthlyGross), 'the result is the engine\'s calculation of the gross found');
  assert.ok(cents(found.result.netMonthly) >= 250000n);
  assert.equal(found.exact, found.result.netMonthly === '2500.00');
  // The smallest: one cent less does not reach the wish.
  const below = (cents(found.input.monthlyGross) - 1n).toString().padStart(3, '0');
  assert.ok(cents(net(`${below.slice(0, -2)}.${below.slice(-2)}`)) < 250000n, 'one cent less must not reach the wish');
});

test('a wish no gross reaches is reported, not approximated', () => {
  assert.deepEqual(JSON.parse(grossForNet(JSON.stringify(template), '2000000.00')), {
    schema: 'netflation.payroll.gross-for-net-result/1',
    reachable: false,
  });
});

test('a wish that is not whole cents or not positive is an error', () => {
  assert.throws(() => grossForNet(JSON.stringify(template), '2500.005'));
  assert.throws(() => grossForNet(JSON.stringify(template), '0.00'));
});
