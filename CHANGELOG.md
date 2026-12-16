# Changelog

The engine's version follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html): a change that can alter a result for
the same input raises the third number, something new that older callers still work with the second. Every result carries
the version that made it (`engineVersion`).

## [Unreleased]

- The consumer prices of October and November 2026 (Destatis), for the real salary; not reviewed yet. No other result
  changes.
- The npm package ships the Apache License 2.0 of the Kotlin libraries it bundles, and its NOTICE.md names each file and
  its terms. The references to source maps the package does not ship are gone; the README states the years and Node 22 as the oldest supported line.
- 2027 is labelled for what it is: our build of the BMF's draft program, counted apart from the BMF's own programs, with
  the BMF's letter of 4 December 2026.
- Continuous integration on every pull request, and releases staged on npm with provenance, live only after a
  maintainer's approval.

## [0.10.0]

The first public release of the engine, published to npm on 15 December 2026. It was published by hand, before the
publish workflow existed, so it has no provenance statement.

- Gross to net for every month of 2025 and 2026, with 2027 as a preview on our build of the BMF's draft program.
- Desired net (`grossForNet`), the income tax estimate with the fifth rule and the Progressionsvorbehalt
  (`estimateIncomeTax`), the TVöD pay tables (`tariffPay`, `tariffCatalog`) and the real salary after prices (Kotlin).
- The proof against the BMF: 2,527 cases of 2026 and the `checkAgainstBmf` task.
