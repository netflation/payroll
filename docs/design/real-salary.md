# Real salary after prices

`RealSalary` answers what a raise is worth once prices are counted: today's net against the net before the raise, and the
consumer price index of Destatis (`contracts/inflation`, every year since 1992, the first with a rate for Germany as a
whole). Kotlin only for now.

## Choices

- **Factors are divided, never subtracted.** A 10 % raise against 15 % higher prices is 1.10 / 1.15 − 1 = −4.3 %, not −5 %.
- **Each net by its own year's rules.** The earlier net is calculated with the rules of its year where the engine has them,
  and the result says which rules it used. The raise alone, without the rule changes in between, is shown separately.
- **The open year is provisional.** The current year's rate is the mean of the monthly rates published so far, and the
  result says so until December is out.
- **What it takes to keep up.** The result includes the net that buys today what the earlier net bought, and the smallest
  gross that reaches it.
