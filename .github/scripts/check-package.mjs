// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.
// Checks the npm package as `npm pack` builds it from npm/ (run from the repository's root, after `./gradlew payrollNpmPackage`):
// exactly the files below, no reference to a source map the package does not ship, every bundled file named in NOTICE.md,
// and the version the engine reports. Run by ci.yml on every change and by publish.yml before packing a release.

import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

const EXPECTED = [
  'LICENSE',
  'LICENSE-Apache-2.0.txt',
  'NOTICE.md',
  'README.md',
  'dist/KotlinBigInteger-bignum.mjs',
  'dist/kotlin-kotlin-stdlib.mjs',
  'dist/kotlin_org_jetbrains_kotlin_kotlin_dom_api_compat.mjs',
  'dist/kotlinx-serialization-kotlinx-serialization-core.mjs',
  'dist/kotlinx-serialization-kotlinx-serialization-json.mjs',
  'dist/payroll.d.mts',
  'dist/payroll.mjs',
  'package.json',
  'tariff.d.ts',
];

const problems = [];
const packed = JSON.parse(execFileSync('npm', ['pack', '--dry-run', '--json'], { cwd: 'npm', encoding: 'utf8' }));
const report = Array.isArray(packed) ? packed[0] : Object.values(packed)[0]; // npm 10 and 11: a list; npm 12: by name
const files = report.files.map((f) => f.path).sort();

for (const f of EXPECTED.filter((f) => !files.includes(f))) problems.push(`missing from the package: ${f}`);
for (const f of files.filter((f) => !EXPECTED.includes(f))) problems.push(`not expected in the package: ${f}`);

const notice = readFileSync('npm/NOTICE.md', 'utf8');
for (const f of files.filter((f) => f.startsWith('dist/') && f.endsWith('.mjs'))) {
  if (readFileSync(`npm/${f}`, 'utf8').includes('sourceMappingURL')) problems.push(`${f} references a source map`);
  if (!f.startsWith('dist/payroll.') && !notice.includes('`' + f + '`')) problems.push(`NOTICE.md does not name ${f}`);
}

const engine = readFileSync('src/commonMain/kotlin/com/netflation/payroll/Engine.kt', 'utf8').match(/VERSION = "([^"]+)"/)[1];
if (report.version !== engine) problems.push(`package.json says ${report.version}, the engine ${engine}`);

if (problems.length) {
  for (const p of problems) console.error(p);
  process.exit(1);
}
console.log(`${report.name}@${report.version}: ${files.length} files as expected, ${report.unpackedSize} bytes unpacked`);
