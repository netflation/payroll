// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// The income tax assessment through the browser package's production bundle: estimateIncomeTax is the engine's
// IncomeTaxEstimate, JSON in and JSON out.
//
// Run through Gradle (`./gradlew bundleCorpusTest`), which builds npm/dist first. ENGINE_MODULE runs it against another
// module that exports the same function.

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { pathToFileURL } from 'node:url';

const { estimateIncomeTax } = await import(process.env.ENGINE_MODULE ? pathToFileURL(process.env.ENGINE_MODULE).href : '../dist/payroll.mjs');

const examples = new URL('../../contracts/examples/', import.meta.url);
const example = (name) => readFileSync(new URL(name, examples), 'utf8');

test('the wages example gives the golden result, character for character after parsing', () => {
  const got = JSON.parse(estimateIncomeTax(example('income-tax-input-wages.json')));
  assert.deepEqual(got, JSON.parse(example('income-tax-result-wages.json')));
  // December 2026 of the Abfindungsrechner's worked example: 50,000 EUR Abfindung, the tax on it with the Fünftelregelung.
  assert.equal(got.extraordinaryShare.total, '16444.77');
});

test('EStH 2024 H 34.2 Beispiel 1: joint, 47,150 EUR and 25,000 EUR extraordinary', () => {
  const got = JSON.parse(estimateIncomeTax(JSON.stringify({
    schema: 'netflation.payroll.income-tax-input/1', year: 2025, joint: true, taxableIncome: '47150', extraordinaryIncome: '25000',
  })));
  assert.equal(got.fifthRule, 'REMAINING_INCOME');
  assert.equal(got.zve, '72150.00');
});

test('the preview year needs the preview flag and says so', () => {
  const input = JSON.stringify({ schema: 'netflation.payroll.income-tax-input/1', year: 2027, taxableIncome: '40000' });
  assert.throws(() => estimateIncomeTax(input), /2027/);
  const got = JSON.parse(estimateIncomeTax(input, true));
  assert.equal(got.preview, true);
});

test('a year before the bundle and a negative Progressionsvorbehalt are errors, never another year', () => {
  assert.throws(() => estimateIncomeTax(JSON.stringify({ schema: 'netflation.payroll.income-tax-input/1', year: 2024, taxableIncome: '40000' })));
  assert.throws(() => estimateIncomeTax(JSON.stringify({
    schema: 'netflation.payroll.income-tax-input/1', year: 2026, taxableIncome: '40000', progressionIncome: '-1',
  })));
});
