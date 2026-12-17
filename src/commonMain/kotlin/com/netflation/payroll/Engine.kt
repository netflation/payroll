// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll

/** Identity of the shared engine. Every result carries it. */
object Engine {
    /**
     * Semantic Versioning 2.0.0.
     * Bump on any change that can alter a result for the same input and ruleset: the third number for a fix, the second for a
     * new input, result field or ruleset, the first for a change older saved records or callers cannot read.
     */
    const val VERSION = "0.10.1"
}
