# Notices

This package holds four kinds of work, each under its own terms. The source of every file is
[github.com/netflation/payroll](https://github.com/netflation/payroll), at the tag of this package's version.

## Netflation's code: Mozilla Public License 2.0

`dist/payroll.mjs` (except the wage tax programs below), `dist/payroll.d.mts` and `tariff.d.ts`: the payroll engine,
compiled from Kotlin. Licence: [LICENSE](LICENSE).

## The BMF's program

The wage tax in `dist/payroll.mjs` is compiled from the files `src/commonMain/kotlin/com/netflation/payroll/pap/Lohnsteuer*.kt`
of the repository. They are the Bundesministerium der Finanzen's Programmablaufplan (PAP) for the maschinelle
Lohnsteuerabzug, translated mechanically into Kotlin, one file per program.

They are the BMF's work, not ours, and are not covered by the Mozilla Public License of this package: the BMF publishes the
program at [bmf-steuerrechner.de](https://www.bmf-steuerrechner.de/interface/pseudocodes.xhtml) and on its
[data portal](https://www.bundesfinanzministerium.de/Datenportal/Daten/frei-nutzbare-produkte/Anwendungen/Programmablaufplan-2026/Programmablaufplan-2026.html)
(CC BY-ND 4.0). Each source file names the program's SHA-256.

**2027 is not a BMF program.** The BMF has published no program for 2027. `Lohnsteuer2027` is Netflation's build of the
BMF's draft of 8 October 2026 (PDF only, since withdrawn): the BMF's program for 2026 with the changes the draft states.
It runs only when a caller asks for the 2027 preview. By the BMF's letter of 4 December 2026, employers calculate the wage
tax from January 2027 with the programs for 2026 until the BMF announces the programs for 2027.

## Bundled libraries: Apache License 2.0

These files are compiled from open-source libraries and redistributed under the Apache License 2.0
([LICENSE-Apache-2.0.txt](LICENSE-Apache-2.0.txt)). Only the parts the engine uses are included.

| File | Library | Version | Copyright |
| --- | --- | --- | --- |
| `dist/kotlin-kotlin-stdlib.mjs`, `dist/kotlin_org_jetbrains_kotlin_kotlin_dom_api_compat.mjs` | [Kotlin standard library](https://github.com/JetBrains/kotlin) | 2.4.21 | Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors |
| `dist/kotlinx-serialization-kotlinx-serialization-core.mjs`, `dist/kotlinx-serialization-kotlinx-serialization-json.mjs` | [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) | 1.11.0 | Copyright 2017-2024 JetBrains s.r.o. |
| `dist/KotlinBigInteger-bignum.mjs` | [Kotlin Multiplatform BigNum](https://github.com/ionspin/kotlin-multiplatform-bignum) | 0.3.10 | Copyright 2019 Ugljesa Jovanovic |

The Kotlin project's NOTICE file:

```text
Kotlin Compiler
Copyright 2010-2024 JetBrains s.r.o and respective authors and developers
```

Parts of the Kotlin standard library come from other projects, as Kotlin's own list states
([license/README.md](https://github.com/JetBrains/kotlin/blob/v2.4.21/license/README.md)): collections derived from GWT
(Apache 2.0, Copyright 2007-08 Google Inc.), unsigned arithmetic derived from Guava (Apache 2.0, Copyright 2011 The Guava
Authors), and `kotlin.time`, under this licence:

```text
Copyright (c) 2007-present, Stephen Colebourne & Michael Nascimento Santos.

All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

* Redistributions of source code must retain the above copyright notice,
  this list of conditions and the following disclaimer.

* Redistributions in binary form must reproduce the above copyright notice,
  this list of conditions and the following disclaimer in the documentation
  and/or other materials provided with the distribution.

* Neither the name of JSR-310 nor the names of its contributors
  may be used to endorse or promote products derived from this software
  without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
"AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```
