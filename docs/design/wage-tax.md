# Wage tax

The monthly wage tax, solidarity surcharge and church tax base come from the BMF's Programmablaufplan (PAP), the program
every payroll system in Germany must follow for the maschinelle Lohnsteuerabzug. Each program the BMF published for 2025 and later
is in `src/commonMain/kotlin/com/netflation/payroll/pap`, translated mechanically from the BMF's XML; each file names the
SHA-256 of the XML it came from. These files are the BMF's work (README, "The BMF's program").

## How it is checked

Two sources, none of them the engine:

1. **The BMF's own calculator.** 2,527 cases of 2026 (every tax class, the zone and ceiling boundaries, one-time payments,
   private health insurance, severance pay) agree with the BMF's interface to the cent. The inputs are in `proof/cases`;
   the `checkAgainstBmf` task asks the BMF again ([proof/README.md](../../proof/README.md)).
2. **The BMF's program run on its own.** For the programs of 2025 and 2026, the BMF's XML is translated to Java by a
   separate tool and run with Java's BigDecimal; 2,020 cases (`contracts/vectors/lohnsteuer-*-java.json`) must give the
   same answer as the engine. That separate translation was first held to the BMF's own answers, so it can stand in where
   the BMF's calculator does not answer.

**2027 is not a BMF program.** The BMF has published no program for 2027. The preview runs on our build of the BMF's draft
of 8 October 2026: the program for 2026 with the changes the draft states, page by page. The same Java translation runs
it on 978 cases, and it reproduces all 516 values of the draft's own test table. That shows the build follows the draft;
the BMF has since withdrawn the draft, and by its letter of 4 December 2026 employers use the programs for 2026 from January
2027 until the programs for 2027 are announced.

## Choices

- **Generated, never hand-written.** No line of a PAP file is edited; a fix goes into the generator or the XML, and the
  file is written again. A wrong figure therefore always traces back to the BMF's program or to the translation, never to
  a hand edit.
- **The program decides, the calculator only feeds it.** `PapAdapter` maps the salary to the program's inputs (pay period,
  allowances, the Vorsorgepauschale's insurance flags, one-time payments with the projected annual wage) and reads its
  outputs. Every rule that belongs to the tax is left to the program, even where a shortcut would be simpler.
- **Mid-year programs are separate programs.** Where the BMF changes the program within a year, each version runs for
  exactly its months.
- **One-time payments follow § 39b (3) EStG:** taxed against the regular pay of the whole year plus the one-time payments
  already made, never the later ones.
