# Desired net (Wunschnetto)

`ReverseCalculator` finds the gross a desired monthly net needs.

## Choices

- **Found on the real calculation.** It searches by bisection over the gross, running the full gross-to-net calculation at
  every step. There is no inverse formula, so every rule of the forward calculation (tax class, Midijob, ceilings, church
  tax) applies without being written twice.
- **The answer is a cent, and honest about it.** Where no gross gives exactly the desired net (the tax moves in steps),
  the result is the smallest gross that reaches it, marked `exact: false`. Where no gross the employment allows can reach
  it (a Minijob's limit, for example), the result says `reachable: false` instead of a figure.
