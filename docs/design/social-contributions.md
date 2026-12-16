# Social contributions

Health, care, pension and unemployment insurance for the employee and the employer: the rates and ceilings of the ruleset,
the employee's share of the insurer's additional rate, the care surcharge for the childless and the reduction per child,
the transition zone (Midijob, Übergangsbereich) and the Minijob.

## How it is checked

A second implementation, written from the law without looking at the engine, calculates 4,332 cases across every ruleset
period: regular pay, Midijob, Minijob, one-time payments, East and West, with and without children, at both edges of each
period (`contracts/vectors/social-reference.json`). The engine must agree on every line to the cent. A test then sets one
parameter of each period wrong and checks that its cases fail, so the cases are known to be able to fail.

## Choices

- **The second implementation stays independent.** Its values are never derived from the engine or the rulesets; when the
  two disagree, the law decides, not either program.
- **The insurer's additional rate is the caller's input.** The engine holds no list of insurers. Without a rate it uses the
  year's average additional rate announced by the Federal Ministry of Health.
- **The Märzklausel** (§ 23a (4) SGB IV) moves a one-time payment made from January to March into the previous year when
  the current year's ceiling is already reached, as the law requires; the engine applies it, the caller does not have to.
- **Private health insurance** comes off the net as the person's own premium less the employer's subsidy, for employees,
  civil servants, apprentices and working students alike.
- **A Minijob's employer flat rates** are not modelled; the result shows the employee's side only.
