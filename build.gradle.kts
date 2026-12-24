// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootExtension

plugins {
    kotlin("multiplatform") version "2.4.21"
    kotlin("plugin.serialization") version "2.4.21"
}

group = "com.netflation"
// One version: the engine's VERSION (Engine.kt), which every result carries as engineVersion and npm/package.json repeats.
version = Regex("""const val VERSION = "([^"]+)"""")
    .find(file("src/commonMain/kotlin/com/netflation/payroll/Engine.kt").readText())!!.groupValues[1]

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(21)
    jvm()
    // Apple targets: on Linux they compile to klibs only; linking and tests need a Mac.
    iosArm64()
    iosSimulatorArm64()
    js(IR) {
        // Node runs the tests; the browser target builds the library the website imports.
        nodejs {
            testTask {
                useMocha { timeout = "30s" }
            }
        }
        // Library only: the browser target has no test task of its own (it would need a Chrome); the Node tests above and
        // the bundle corpus check below cover the same code.
        browser {
            testTask { enabled = false }
        }
        binaries.library()
        useEsModules()
        // 64-bit integers as the browser's own BigInt instead of Kotlin's emulated pair of numbers: the decimal library computes
        // on them, and a calculation ran about 1.6 times faster with it (10 November 2026). Every browser since 2020 has BigInt.
        compilerOptions {
            target.set("es2015")
            freeCompilerArgs.add("-Xes-long-as-bigint")
        }
        generateTypeScriptDefinitions()
    }

    sourceSets {
        commonMain.dependencies {
            implementation("com.ionspin.kotlin:bignum:0.3.10")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// Mocha 11 (pinned by the Kotlin plugin) pulls in vulnerable transitive packages. They only run in the JS test task,
// never in a shipped app. glob 14 asks for minimatch 11 itself and needs no cross-spawn. Drop these
// pins once the Kotlin plugin ships a Mocha that depends on the fixed versions (Mocha 12 still asks for glob 13 and minimatch 10).
val testToolPins = mapOf("serialize-javascript" to "7.1.4", "diff" to "8.0.3", "glob" to "14.0.9", "minimatch" to "11.0.10")
rootProject.extensions.getByType<YarnRootExtension>().apply {
    testToolPins.forEach { (name, version) -> resolution(name, version) }
}

// The Kotlin plugin does not see these pins as an input: without this, a checkout with an older build folder keeps the old
// versions, fails with "Lock file was changed", and the upgrade task it then suggests would write them back into the lock file.
rootProject.tasks.matching { it.name == "rootPackageJson" }.configureEach { inputs.property("yarnResolutions", testToolPins) }

// ---- The browser package ----
//
// `npm/` is the package @netflation/payroll: package.json and tests are committed, `npm/dist` is built here from the
// production library of the Kotlin/JS target and never committed. The website imports it from there.

val npmDist = layout.projectDirectory.dir("npm/dist")

val payrollNpmPackage by tasks.registering(Sync::class) {
    group = "build"
    description = "Assembles the browser package @netflation/payroll in npm/dist (ES modules and TypeScript definitions)."
    dependsOn("jsBrowserProductionLibraryDistribution")
    from(layout.buildDirectory.dir("dist/js/productionLibrary")) { include("*.mjs", "*.d.mts") }
    into(npmDist)
    // The source maps stay out of the package, so their references go too: a reference to a missing map makes a debugger warn.
    doLast {
        npmDist.asFileTree.matching { include("*.mjs") }.forEach { f ->
            val text = f.readText()
            val stripped = text.replace(Regex("""\n?//# sourceMappingURL=\S+\s*$"""), "\n")
            if (stripped != text) f.writeText(stripped)
        }
    }
}

// The reference corpus, exported by the JVM engine (the reference build) from the same vectors every test uses. Its own task
// (BundleCorpusExportTest alone), so the bundle check gets it without every JVM test.
val bundleCorpusFile = layout.buildDirectory.file("bundle-corpus/corpus.json")

val exportBundleCorpus by tasks.registering(Test::class) {
    group = "verification"
    description = "Writes the reference corpus (build/bundle-corpus/corpus.json) for the browser bundle."
    val jvmTest = tasks.named<Test>("jvmTest")
    testClassesDirs = jvmTest.get().testClassesDirs
    classpath = jvmTest.get().classpath
    javaLauncher.set(jvmTest.flatMap { it.javaLauncher })
    filter { includeTestsMatching("com.netflation.payroll.web.BundleCorpusExportTest") }
    systemProperty("bundleCorpus.out", bundleCorpusFile.get().asFile.absolutePath)
    outputs.file(bundleCorpusFile)
}

val nodeSpec = rootProject.extensions.getByType<NodeJsEnvSpec>()

// The shipped bundle, not the test build: the production library as the package exports it, run through the corpus with
// Node's built-in test runner. A regression that only the minified, tree-shaken JavaScript has fails here.
val bundleCorpusTest by tasks.registering(Exec::class) {
    group = "verification"
    description = "Runs the reference corpus and the tariff checks through the browser package's production bundle (npm/test)."
    dependsOn(payrollNpmPackage, exportBundleCorpus, "kotlinNodeJsSetup")
    val testDir = layout.projectDirectory.dir("npm/test")
    inputs.dir(testDir)
    inputs.dir(npmDist)
    inputs.file(layout.projectDirectory.file("npm/package.json"))
    inputs.file(layout.projectDirectory.file("npm/tariff.d.ts"))
    inputs.file(bundleCorpusFile)
    outputs.upToDateWhen { false }
    workingDir = layout.projectDirectory.dir("npm").asFile
    environment("BUNDLE_CORPUS", bundleCorpusFile.get().asFile.absolutePath)
    doFirst { executable = nodeSpec.executable.get() }
    args(
        "--test", testDir.file("bundle-corpus.test.mjs").asFile.absolutePath, testDir.file("tariff.test.mjs").asFile.absolutePath,
        testDir.file("income-tax.test.mjs").asFile.absolutePath, testDir.file("gross-for-net.test.mjs").asFile.absolutePath,
    )
}

tasks.named("allTests") { dependsOn(bundleCorpusTest) }

// ---- The check against the BMF (proof/README.md) ----
//
// Not part of allTests: it asks the BMF's external interface, which the BMF offers for testing programs only. Each case of
// proof/cases is sent once, one request a second; -Pbmf.limit=N asks the first N cases only, -Pbmf.profile=<name> one profile.
val checkAgainstBmf by tasks.registering(Test::class) {
    group = "verification"
    description = "Asks the BMF's interface for every case of proof/cases and compares its answer with the engine's, to the cent."
    val jvmTest = tasks.named<Test>("jvmTest")
    testClassesDirs = jvmTest.get().testClassesDirs
    classpath = jvmTest.get().classpath
    javaLauncher.set(jvmTest.flatMap { it.javaLauncher })
    filter { includeTestsMatching("com.netflation.payroll.proof.BmfInterfaceCheck") }
    systemProperty("bmf.check", "true")
    providers.gradleProperty("bmf.limit").orNull?.let { systemProperty("bmf.limit", it) }
    providers.gradleProperty("bmf.profile").orNull?.let { systemProperty("bmf.profile", it) }
    systemProperty("bmf.report", layout.buildDirectory.file("bmf-check/report.json").get().asFile.absolutePath)
    testLogging { showStandardStreams = true }
    outputs.upToDateWhen { false }
}

// The JVM tests read vector files from contracts/vectors (PapJavaVectorsTest): a change there must rerun them.
tasks.named<Test>("jvmTest") {
    inputs.dir(layout.projectDirectory.dir("contracts/vectors"))
        .withPropertyName("contractVectors").withPathSensitivity(PathSensitivity.RELATIVE)
}
