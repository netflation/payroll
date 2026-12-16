# @netflation/payroll

The German gross-to-net engine behind [netflation.com](https://netflation.com), for the browser and Node: wage tax,
solidarity surcharge, church tax and social contributions, JSON in and JSON out, amounts as decimal strings.

- **Held to the BMF to the cent.** The wage tax is the BMF's own program (Programmablaufplan), translated into Kotlin for
  every year and compiled to JavaScript. 2,527 cases of 2026 are checked against the BMF's own calculator, 2,020 more
  (2025 and 2026) against its program run on its own; you can ask the BMF yourself
  ([the proof](https://github.com/netflation/payroll#the-proof-against-the-bmf)). The 2027 preview is counted apart.
- **Money is never a float.** Every amount is a decimal string in and out (`"4000.00"`), calculated with arbitrary precision.
- **Every rule has a source.** Each year's rates, ceilings and limits live in a ruleset that names the law it comes from.

> Estimates, not tax advice. See [Limits](https://github.com/netflation/payroll#limits).

```bash
npm install @netflation/payroll
```

## Years and platforms

| | Tax years | 2027 |
| --- | --- | --- |
| This package (browser, Node) | 2025 and 2026 | Preview, on request |
| The engine on the JVM and iOS ([repository](https://github.com/netflation/payroll)) | 2025 and 2026 | Preview, on request |

A month before 2025 is an error that names the supported years, never another year's result; `payrollMeta()` lists the
years and rulesets of this build. **2027** is calculated only when you ask for it (`calculateSalary(json, true)`); the
result names the ruleset `de-2027-01`, which `payrollMeta()` lists as `PROPOSED` with what is still pending. Its wage tax runs on Netflation's build of the BMF's draft program of 8 October 2026, because the
BMF has published no program for 2027; by the BMF's letter of 4 December 2026, employers calculate the wage tax from
January 2027 with the programs for 2026 until the BMF announces the new ones. Its ceilings are those the Bundesrat
consented to on 20 November 2026. Show such a result as a preview.

**Runtime.** ES modules with `BigInt`: every current browser, and Node 22 or later (the oldest Node line still supported
by the Node project; the tests run on it). TypeScript types are included.

## Gross to net

```ts
import { calculateSalary } from '@netflation/payroll';

const input = {
  schema: 'netflation.payroll.salary-input/3',
  period: '2026-01',
  monthlyGross: '4000.00',
  taxClass: 'I',
  bundesland: 'BE',
  churchMember: false,
  childrenCount: 0,
  over23: true,
};
const result = JSON.parse(calculateSalary(JSON.stringify(input)));

result.netMonthly;        // '2605.50'
result.taxes.lohnsteuer;  // '524.50'
result.social.total;      // '870.00'
```

On netflation.com: [Brutto-Netto-Rechner](https://netflation.com/rechner/brutto-netto-rechner/).

## Desired net (Wunschnetto)

```ts
import { grossForNet } from '@netflation/payroll';

const found = JSON.parse(grossForNet(JSON.stringify(input), '2500.00'));
found.input.monthlyGross;  // '3804.80'
found.result.netMonthly;   // '2500.00'
```

## TVöD pay

```ts
import { tariffPay } from '@netflation/payroll';
import type { TariffPayResult } from '@netflation/payroll/tariff';

const pay: TariffPayResult = JSON.parse(tariffPay(JSON.stringify({
  schema: 'netflation.payroll.tariff-pay-input/1',
  area: 'tvoed-vka', group: 'E 9b', step: 3, period: '2026-10',
})));
pay.monthly;  // '4203.56'
```

Also in the package: `estimateIncomeTax` (the year's income tax with the fifth rule for severance pay), `tariffCatalog` (the
TVöD tables) and `payrollMeta` (the supported years and rulesets). Every function takes and returns JSON text; the fields of
each document are in [contracts/schema](https://github.com/netflation/payroll/tree/main/contracts/schema), more examples in
the [repository's README](https://github.com/netflation/payroll#readme).

## Support

Published as it is. Issues are open, but no reply is promised, and no outside code is merged.

## Licence

[Mozilla Public License 2.0](LICENSE) for Netflation's code. The wage tax part of `dist/payroll.mjs` is compiled from the
BMF's own program, which is the BMF's work, not ours; the Kotlin standard library, kotlinx.serialization and BigNum are
bundled under the Apache License 2.0 ([LICENSE-Apache-2.0.txt](LICENSE-Apache-2.0.txt)). Which file is whose:
[NOTICE.md](NOTICE.md). "Netflation" is the name of our product: a fork takes a name
of its own. Publisher: [netflation.com/impressum](https://netflation.com/impressum/).
