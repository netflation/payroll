# Gross to net

`SalaryCalculator` turns one month's gross into the net: wage tax, solidarity surcharge and church tax from the BMF's
program ([wage-tax.md](wage-tax.md)), the four social insurances ([social-contributions.md](social-contributions.md)),
and the benefits and one-time payments of the month.

## What it rests on

- **One ruleset per period.** Every rate, ceiling and limit of a period lives in `contracts/rulesets/<yyyy-mm>.json`, with
  the law, ordinance or announcement it comes from. A period starts where the law changes, which need not be the start of
  a calendar year.
- **The contract.** Input and result are JSON documents described by `contracts/schema`, with a version in their `schema`
  field. Valid and invalid examples sit in `contracts/examples`; the tests read every one of them.

## Choices

- **Money is never a float.** Every amount is a decimal string in the JSON and an arbitrary-precision decimal in the code.
  A JSON number in an amount field is refused, so a caller cannot lose a cent by accident.
- **A month without rules is an error.** A date before the first or after the last enacted ruleset fails and names the
  supported years. The engine never answers with the nearest year's rules.
- **Proposed rules are a preview, never a default.** A ruleset built from a draft (the BMF's draft program, a bill) is
  marked proposed and lists what is still pending, each with its date. Only a caller that asks for the preview gets it,
  and the result says so.
- **Each ruleset says who checked it.** Its `review` names the status: unreviewed, self-reviewed (checked against the
  primary sources by the author of the change) or reviewed (by a second person). No ruleset is marked reviewed without a
  named reviewer.
- **The engine version travels with every result**, under Semantic Versioning: a change that can alter a result for the
  same input raises the patch number, a new optional input or field the minor number.
- **The person's own statements stay theirs.** Where the engine cannot know a fact (whether someone may stay privately
  insured, for example), the input says so and the engine calculates with it; it does not refuse on its own.
