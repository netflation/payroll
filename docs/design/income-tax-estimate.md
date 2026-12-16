# Income tax estimate and severance pay

`IncomeTaxEstimate` estimates a year's income tax assessment: the tariff of § 32a EStG, the fifth rule of § 34 (1) EStG on
extraordinary income (a severance payment, Abfindung), the Progressionsvorbehalt of § 32b on wage replacements, the
solidarity surcharge and church tax. It answers the question the wage tax cannot: what a severance payment costs once
the year is assessed.

## How it is checked

The tariff of every year is the one the BMF's wage tax program uses for the same income, and the tests hold the fifth rule
and the Progressionsvorbehalt to the rules of § 34 and § 32b, case by case.

## Choices

- **From wages or from incomes.** The input may give a year of wages, from which the estimate derives the flat-rate
  allowances and the deductible contributions, or the incomes directly.
- **The difference is the answer.** The result shows the tax with and without the extraordinary income and their
  difference, so a page can say what the severance payment itself costs.
- **An estimate, labelled as one.** It leaves out everything an assessment would add from outside the input (other
  incomes not given, special expenses beyond the flat rates), and a preview year says `preview: true`.
