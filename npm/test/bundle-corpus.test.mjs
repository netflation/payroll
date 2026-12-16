// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// The reference corpus through the browser package's production bundle.
//
// This imports npm/dist exactly as a web page does: the tree-shaken production library of the Kotlin/JS target, not the test
// build. The corpus file is written by the JVM engine (BundleCorpusExportTest) from the contribution vectors of every ruleset
// period, the contract examples and every TVöD table cell. Run it through Gradle (`./gradlew allTests`, or
// `./gradlew bundleCorpusTest`), which builds both first.

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';

const { calculateSalary, payrollMeta, tariffCatalog, tariffPay } = await import('../dist/payroll.mjs');

const corpusPath = process.env.BUNDLE_CORPUS;
assert.ok(corpusPath, 'BUNDLE_CORPUS is not set: run this through `./gradlew bundleCorpusTest`, which writes the corpus first');
const corpus = JSON.parse(readFileSync(corpusPath, 'utf8'));
const pkg = JSON.parse(readFileSync(fileURLToPath(new URL('../package.json', import.meta.url)), 'utf8'));
const meta = JSON.parse(payrollMeta());
// The bundle carries the same years as the JVM engine (BundledData.kt), so every case of the corpus is held to the JVM's document.
const yearOf = (c) => Number(JSON.parse(c.input).period.slice(0, 4));
const inRange = corpus.cases.filter((c) => meta.supportedYears.includes(yearOf(c)));
const outOfRange = corpus.cases.filter((c) => !meta.supportedYears.includes(yearOf(c)));

test('the package version is the engine version', () => {
  assert.equal(meta.engineVersion, corpus.engineVersion);
  assert.equal(pkg.version, meta.engineVersion, 'bump npm/package.json together with Engine.VERSION');
});

test('the meta document names the schemas and the rulesets', () => {
  assert.equal(meta.inputSchema, 'netflation.payroll.salary-input/3');
  assert.equal(meta.resultSchema, 'netflation.payroll.salary-result/3');
  assert.deepEqual(meta.supportedYears, [2025, 2026]);
  // de-2027-01 is the provisional ruleset (proposed, built from the BMF draft of 8 October 2026): a preview year, never a supported one.
  assert.deepEqual(meta.rulesets.map((r) => r.id), ['de-2025-01', 'de-2026-01', 'de-2027-01']);
  assert.ok(meta.rulesets.some((r) => r.id === 'de-2026-01' && r.status === 'ENACTED'));
  assert.ok(meta.rulesets.some((r) => r.id === 'de-2027-01' && r.status === 'PROPOSED'));
  assert.deepEqual(meta.previewYears, [2027]);
  // What a page must say is provisional, with the date of each stage; an enacted ruleset lists nothing.
  assert.deepEqual(meta.rulesets.find((r) => r.id === 'de-2027-01').pending, [
    { kind: 'PAP_DRAFT', date: '2026-10-08' }, { kind: 'CEILINGS_CONSENTED', date: '2026-11-20' }, { kind: 'CARE_BILL', date: '2026-09-30' },
  ]);
  assert.equal(meta.rulesets.find((r) => r.id === 'de-2026-01').pending, undefined);
});

test('the corpus is present', () => {
  assert.equal(corpus.schema, 'netflation.payroll.bundle-corpus/1');
  assert.ok(corpus.cases.length > 500, `only ${corpus.cases.length} cases`);
  assert.ok(corpus.invalid.length >= 4, `only ${corpus.invalid.length} invalid examples`);
  assert.equal(corpus.tariffCases.length, 2 * 3 * 101 + 4 * 96 + 3 * 62);
});

// The same for the pay tables: the JVM corpus and the bundle both start at the areas' coveredFrom.
const coveredFrom = Object.fromEntries(JSON.parse(tariffCatalog()).areas.map((a) => [a.id, a.coveredFrom]));
const tariffCovered = (c) => {
  const input = JSON.parse(c.input);
  return input.period >= coveredFrom[input.area];
};

test('every tariff cell of a table the bundle carries returns the JVM engine\'s document, character for character', () => {
  const covered = corpus.tariffCases.filter(tariffCovered);
  assert.ok(covered.length >= 700, `only ${covered.length} tariff cells are in the bundle's tables`);
  const failures = covered.filter((c) => tariffPay(c.input) !== c.jvmResult).map((c) => c.id);
  assert.deepEqual(failures.slice(0, 5), [], `${failures.length} of ${covered.length} tariff cells differ`);
});

test('the bundle carries every table of the corpus', () => {
  assert.deepEqual(corpus.tariffCases.filter((c) => !tariffCovered(c)).map((c) => c.id), []);
});

test('every case of a year the bundle carries returns the JVM engine\'s document, character for character, and the vector\'s contributions', () => {
  const failures = [];
  let compared = 0;
  assert.ok(inRange.length >= 550, `only ${inRange.length} cases are in the bundle's years`);
  for (const c of inRange) {
    const text = calculateSalary(c.input);
    if (text !== c.jvmResult) {
      failures.push(`${c.id}: the bundle's result differs from the JVM engine's\n  bundle ${text}\n  jvm    ${c.jvmResult}`);
      continue;
    }
    const result = JSON.parse(text);
    assert.equal(typeof result.engineVersion, 'string');
    assert.match(result.rulesetId, /^de-\d{4}-\d{2}$/);
    for (const [key, want] of Object.entries(c.expected)) {
      compared += 1;
      const got = result.social[key.slice('social.'.length)].amount;
      if (got !== want) failures.push(`${c.id}: ${key} expected ${want} (vector) got ${got}`);
    }
  }
  assert.ok(compared > 1500, `only ${compared} contribution amounts were compared`);
  assert.deepEqual(failures.slice(0, 5), [], `${failures.length} of ${inRange.length} cases fail`);
});

test('the bundle carries every year of the corpus', () => {
  assert.deepEqual(outOfRange.map((c) => c.id), []);
});

test('amounts come back as decimal strings, never numbers', () => {
  const result = JSON.parse(calculateSalary(inRange[0].input));
  const amounts = [
    result.grossMonthly,
    result.netMonthly,
    ...Object.values(result.taxes),
    result.social.total,
    ...['health', 'pension', 'unemployment', 'care'].map((k) => result.social[k].amount),
    ...Object.values(result.employer),
  ];
  for (const a of amounts) assert.match(a, /^\d+\.\d{2}$/);
});

test('every invalid input of the contract is refused with a readable error', () => {
  for (const c of corpus.invalid) {
    assert.throws(() => calculateSalary(c.input), (e) => e instanceof Error && e.message.length > 0, c.id);
  }
});

test('an input must not be a number: money in a JSON number is refused', () => {
  const doc = JSON.parse(inRange[0].input);
  doc.monthlyGross = 4000;
  assert.throws(() => calculateSalary(JSON.stringify(doc)), Error);
});

test('a month without an enacted ruleset is an error, never the newest year', () => {
  const doc = JSON.parse(inRange[0].input);
  doc.period = '2031-01';
  assert.throws(() => calculateSalary(JSON.stringify(doc)), /No enacted ruleset for 2031-01/);
  doc.period = '2018-12';
  assert.throws(() => calculateSalary(JSON.stringify(doc)), /No enacted ruleset for 2018-12/);
  doc.period = '2024-12';
  assert.throws(() => calculateSalary(JSON.stringify(doc)), /No enacted ruleset for 2024-12\. Supported years: \[2025, 2026\]/);
});

test('the preview flag selects only proposed rulesets of a preview year', () => {
  const doc = JSON.parse(inRange[0].input);
  doc.period = '2031-01';
  assert.throws(() => calculateSalary(JSON.stringify(doc), true), /No enacted ruleset|ruleset/);
  if (meta.previewYears.length > 0) {
    doc.period = `${meta.previewYears[0]}-01`;
    assert.throws(() => calculateSalary(JSON.stringify(doc)), /No enacted ruleset/);
    const result = JSON.parse(calculateSalary(JSON.stringify(doc), true));
    assert.equal(meta.rulesets.find((r) => r.id === result.rulesetId).status, 'PROPOSED');
  }
});
