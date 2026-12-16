# The browser package

`@netflation/payroll` is the engine's Kotlin/JS build as an ES module: JSON in and JSON out, the same documents as on the
JVM.

## Choices

- **The same years everywhere.** The browser package carries the rulesets from 2025 and the pay tables from March 2024,
  as the JVM and iOS builds do. A month before that is an error that names the supported years, never another year's
  result.
- **The JVM is the reference.** A test writes the JVM's answer for thousands of cases, and the package's production bundle
  must return the same document, character for character. A fault of the JavaScript build alone, or of its minified form,
  fails there.
- **Strings across the boundary.** Every function takes and returns JSON text, so no JavaScript number ever carries an
  amount.
