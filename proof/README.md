# Check the engine against the BMF yourself

[cases/lohnsteuer-2026.json](cases/lohnsteuer-2026.json) holds 2,527 wage tax cases of 2026, inputs only, in the names of the
BMF's program (amounts in cents):

| Profile | Cases | What it covers |
| --- | ---: | --- |
| `sample` | 640 | Every tax class and pay period, child allowances, church tax, with and without pension insurance |
| `boundary` | 950 | The edges of the tax zones, the solidarity surcharge's threshold and the contribution ceilings |
| `one-off` | 647 | One-time payments: every tax class, the first and last month, allowances and children |
| `private-insurance` | 248 | Private health and care insurance, with and without the employer's subsidy |
| `entschaedigung` | 26 | Severance pay (§ 24 Nr. 1 EStG), alone and beside other one-time pay |
| `named` | 16 | Single cases kept by name because an earlier calculator got them wrong |

In Netflation's own tests the engine agrees with the BMF's answer on every one of them, to the cent.

## Run it

```bash
./gradlew checkAgainstBmf -Pbmf.limit=20                    # the first 20 cases
./gradlew checkAgainstBmf -Pbmf.profile=one-off             # one profile
./gradlew checkAgainstBmf                                   # all 2,527, about an hour
```

For each case the check sends the inputs to the BMF's interface at
`https://www.bmf-steuerrechner.de/interface/2026Version1.xhtml`, checks that the interface read every input as sent, runs the
engine's 2026 program on the same inputs and compares the wage tax, solidarity surcharge and church tax base of the month
(`LSTLZZ`, `SOLZLZZ`, `BK`) and of a one-time payment (`STS`, `SOLZS`, `BKS`). It prints one line per case, fails on any
difference and writes `build/bmf-check/report.json`.

## The BMF's terms

The BMF offers its interface for testing programs only („ausschließlich für die Nutzung zu Programmtests“); running
calculations through it for others, or using it commercially, needs the BMF's consent. This check is a program test: it sends
each case once, one request a second, and names itself in its User-Agent. Please keep it that way, and do not build a
service on the interface. The BMF's answers are not stored in this repository; the check asks for them each time.
