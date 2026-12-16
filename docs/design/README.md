# Design notes

One short note per part of the engine: what it does, what it rests on, and the choices Netflation made where the law or the
BMF's program left room. The code says how; these notes say why it is built this way and not another.

| Part | Note |
| --- | --- |
| Gross to net, the rulesets and the JSON contract | [gross-to-net.md](gross-to-net.md) |
| Wage tax: the BMF's program and how it is checked | [wage-tax.md](wage-tax.md) |
| Social contributions, Midijob and Minijob | [social-contributions.md](social-contributions.md) |
| Desired net (Wunschnetto) | [desired-net.md](desired-net.md) |
| Income tax estimate and severance pay | [income-tax-estimate.md](income-tax-estimate.md) |
| TVöD pay tables | [tvoed.md](tvoed.md) |
| Supplementary pension (Zusatzversorgung) | [zusatzversorgung.md](zusatzversorgung.md) |
| Real salary after prices | [real-salary.md](real-salary.md) |
| The browser package | [browser-package.md](browser-package.md) |

The generated files (`GENERATED … DO NOT EDIT`) are written by Netflation's own generators from the files under
`contracts`; the generators are not part of this repository.
