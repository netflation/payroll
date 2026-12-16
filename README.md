# Netflation payroll engine

The German gross-to-net engine behind [netflation.com](https://netflation.com): wage tax, solidarity surcharge, church tax and
social contributions for every month of 2025 and 2026, JSON in and JSON out, amounts as decimal strings. One Kotlin code base
runs on the JVM, in the browser and in Node (`@netflation/payroll`), and on iOS.

- **Held to the BMF to the cent.** The wage tax is the BMF's own program (Programmablaufplan), translated into Kotlin for every
  year. The tests below compare it with the BMF's answers, and you can ask the BMF yourself.
- **Money is never a float.** Every amount is a decimal string in and out (`"4000.00"`), calculated with arbitrary precision.
- **Every rule has a source.** Each year's rates, ceilings and limits live in a ruleset file that names the law or ordinance it
  comes from.

> These are estimates, not tax advice. The engine covers the employee's monthly wage tax and contributions for the tax years
> 2025 and 2026, with 2027 as a preview on our build of the BMF's draft program. It does not replace a payslip or a tax
> assessment: see [Limits](#limits).

## The proof against the BMF

| What | Cases | Source of the expected answer |
| --- | ---: | --- |
| Wage tax 2026 | 2,527 | The BMF's own Lohnsteuer calculator, asked through its interface ([proof/](proof/README.md)) |
| Wage tax 2025 and 2026, the BMF's program run on its own | 2,020 | The BMF's PAP XML, run as Java, independently of the engine |
| Contributions of every ruleset period | 582 | A second implementation, written from the law without the engine |

**2027, counted apart.** The BMF has published no program for 2027 yet, so the 2027 preview has no BMF answer to be held
to. Its program is our build of the BMF's draft of 8 October 2026 (the 2026 program with the changes the draft states);
978 cases run that build as Java the same way, and it reproduces all 516 values of the draft's own test table. That
proves the build follows the draft, not that the draft will be the law.

**Check it yourself.** [proof/cases](proof/cases/lohnsteuer-2026.json) holds the inputs of 2,527 cases: every tax class, the
zone and ceiling boundaries, one-time payments, private health insurance and severance pay. One command sends them to the
BMF's interface and compares its answer with the engine's, to the cent:

```bash
./gradlew checkAgainstBmf -Pbmf.limit=20
```

The BMF offers that interface for testing programs only, which is what this does: one request a second, each case once. A
full run takes about an hour. Details: [proof/README.md](proof/README.md).

## Installation

For the browser and Node, from npm ([@netflation/payroll](https://www.npmjs.com/package/@netflation/payroll), the tax
years 2025 and 2026, ES modules with `BigInt`, Node 22 or later, TypeScript types included):

```bash
npm install @netflation/payroll
```

For the JVM, or to build the package yourself, from this repository (JDK 21; Gradle fetches everything else):

```bash
./gradlew payrollNpmPackage   # writes npm/dist
./gradlew allTests            # the JVM, JS and bundle tests
```

## Gross to net

What is left of a monthly gross after wage tax, solidarity surcharge, church tax and the four social insurances, for any
month from January 2025. On netflation.com: [Brutto-Netto-Rechner](https://netflation.com/rechner/brutto-netto-rechner/).

- Tax classes I to VI and the factor method, children, church tax by state, East and West
- Statutory or private health insurance, civil servants, apprentices, working students
- One-time payments, company car, tax-free extras and employer pension contributions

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

Every field of the input and the result is described in [contracts/schema](contracts/schema).

## Desired net (Wunschnetto)

The gross a desired net needs, found on the real calculation, so every rule above applies. On netflation.com:
[Wunschnetto-Rechner](https://netflation.com/wunschnetto/).

```ts
import { grossForNet } from '@netflation/payroll';

// input: the document of the example above; its monthlyGross is ignored
const found = JSON.parse(grossForNet(JSON.stringify(input), '2500.00'));
found.reachable;                // true
found.input.monthlyGross;       // '3804.80'
found.result.netMonthly;        // '2500.00'
```

## Midijob and Minijob

The transition zone (Übergangsbereich) with its reduced employee contributions, and the Minijob with or without its pension
contribution. On netflation.com: [Midijob](https://netflation.com/midijob/) and [Minijob](https://netflation.com/minijob/).

```ts
const midijob = JSON.parse(calculateSalary(JSON.stringify({ ...input, monthlyGross: '1500.00' })));
midijob.netMonthly;  // '1164.50'

const minijob = JSON.parse(calculateSalary(JSON.stringify({ ...input, monthlyGross: '556.00', special: 'MINIJOB' })));
minijob.netMonthly;  // '535.98'
```

## Severance pay and the income tax estimate

The tax on a severance payment (Abfindung) with the fifth rule of § 34 EStG, as the year's income tax assessment will see it,
next to the wage tax the employer withholds. On netflation.com:
[Abfindungsrechner](https://netflation.com/rechner/abfindungsrechner/).

```ts
import { estimateIncomeTax } from '@netflation/payroll';

const estimate = JSON.parse(estimateIncomeTax(JSON.stringify({
  schema: 'netflation.payroll.income-tax-input/1',
  year: 2026,
  joint: false,
  churchTaxRate: null,
  wages: {
    wages: '48000.00', extraordinaryWages: '50000.00', wageReplacement: '0.00',
    pensionContributions: '4464.00', healthContributions: '4200.00', careContributions: '1152.00',
    unemploymentContributions: '624.00', sickPayEntitlement: true,
  },
})));

estimate.extraordinaryShare.total;  // '16444.77', the tax on the severance payment
```

## TVöD pay

The monthly pay of the public sector agreements TVöD Bund, VKA, SuE and P by group and step, with the annual special payment.
On netflation.com: [TVöD-Rechner](https://netflation.com/rechner/tvoed-rechner/).

```ts
import { tariffPay } from '@netflation/payroll';

const pay = JSON.parse(tariffPay(JSON.stringify({
  schema: 'netflation.payroll.tariff-pay-input/1',
  area: 'tvoed-vka', group: 'E 9b', step: 3, period: '2026-10',
})));

pay.monthly;                       // '4203.56'
pay.jahressonderzahlung.amount;    // '3573.03'
```

## Real salary

What a raise is worth after prices: today's net against the net before the raise, each by its own year's rules, and the
consumer price index of Destatis. Kotlin only for now. On netflation.com: [Reallohn](https://netflation.com/reallohn/).

```kotlin
val today = SalaryInput(year = 2026, month = 1, monthlyGross = Money.parse("4000.00"), taxClass = TaxClass.I, bundesland = Bundesland.BE)
val check = RealSalary().check(today = today, earlierGross = Money.parse("3800.00"), earlierYear = 2025)
check.netChange        // the nominal change of the net
check.priceChange      // the change in prices over the same years
```

## Limits

- **Estimates, not tax advice.** The result is what the rules give for the inputs; it is not a payslip and not a tax assessment.
  Talk to a tax adviser (Steuerberater) or an income tax help association (Lohnsteuerhilfeverein) about your case.
- **Years.** Every month from January 2025 to December 2026, on every platform. 2027 is a preview, calculated only on request (the ruleset `de-2027-01`, status `PROPOSED`): its wage tax
  runs on our build of the BMF's draft program of 8 October 2026, its ceilings are those the Bundesrat consented to. The
  BMF has withdrawn that draft, and by its letter of 4 December 2026 employers calculate the wage tax from January 2027
  with the programs for 2026 until the BMF announces the programs for 2027. The preview changes when they are out.
- **What it leaves out.** The age relief (Altersentlastungsbetrag) and company pensions (Versorgungsbezüge), the employer's
  flat-rate taxes beyond the cases in the schema, and anything the BMF's program itself does not calculate.
- **The insurer's additional rate** (Zusatzbeitrag) is passed in by the caller; without it, the year's average applies.

## Design notes

Each part has a short note on what it does, its sources and the choices behind it: [docs/design](docs/design/README.md).

## Support and contributions

This repository is published as it is. Issues are open, but no reply is promised, and no outside code is merged: every
change comes from Netflation ([CONTRIBUTING.md](CONTRIBUTING.md)). Fork it under the licence below. A security problem goes
through GitHub's private report, not an issue ([SECURITY.md](SECURITY.md)).

## Licence

[Mozilla Public License 2.0](LICENSE). You may use the engine in your own product, open or closed; changes to these files
stay under the MPL. "Netflation" is the name of our product: a fork takes a name of its own. Publisher:
[netflation.com/impressum](https://netflation.com/impressum/).

### The BMF's program

The files `src/commonMain/kotlin/com/netflation/payroll/pap/Lohnsteuer*.kt` are the Bundesministerium der Finanzen's
Programmablaufplan for the maschinelle Lohnsteuerabzug, translated mechanically into Kotlin, one file per program. They are
the BMF's work, not ours, and carry no MPL notice: the BMF publishes the program at
[bmf-steuerrechner.de](https://www.bmf-steuerrechner.de/interface/pseudocodes.xhtml) and on its
[data portal](https://www.bundesfinanzministerium.de/Datenportal/Daten/frei-nutzbare-produkte/Anwendungen/Programmablaufplan-2026/Programmablaufplan-2026.html)
(CC BY-ND 4.0). Each file names the program's SHA-256.

`Lohnsteuer2027.kt` is the exception: the BMF has published no program for 2027. It is our build of the BMF's draft of
8 October 2026, the BMF's program for 2026 with the changes the draft states, and its header says so.

### The npm package

The package bundles the Kotlin standard library, kotlinx.serialization and BigNum, compiled to JavaScript, under the
Apache License 2.0. Its [NOTICE.md](npm/NOTICE.md) names each file and its terms.
