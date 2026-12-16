# Supplementary pension (Zusatzversorgung)

The supplementary pension of the public sector (the VBL and the municipal and church funds): the employee's contribution,
the employer's contribution and levy, and the part of the employer's share that counts as taxable pay or is taxed at a flat
rate. Input `zusatzversorgung` in the salary input; the result shows it per month and per one-time payment.

## What it rests on

`contracts/zusatzversorgung` holds the rates of each fund and tariff area by period, each with the statute or
announcement it comes from. Where a fund's statute leaves a point open, the data says so in a note on that value.

## Choices

- **The fund's rates or the caller's.** A caller may name a fund from the data or pass the rates of a fund that is not in
  it; both are calculated the same way.
- **The tax limits in the law's order.** The employer's contribution is tax-free up to the limits of § 3 Nr. 56 and Nr. 63
  EStG; above them it is taxable pay or taxed at the employer's flat rate of § 40b EStG.
- **Every part is listed** in the result, so a page can explain where each euro goes.
