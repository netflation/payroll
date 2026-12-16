// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.proof

import com.netflation.payroll.PapMath
import com.netflation.payroll.pap.Lohnsteuer2026
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Asks the BMF's own Lohnsteuer calculator for every case in proof/cases and compares its answer with the engine's, to the cent.
 *
 * The cases hold inputs only, in the names of the BMF's program (Programmablaufplan, PAP). For each case this sends the inputs to
 * the BMF's external interface, checks that the interface read every input as sent (its echo), runs the engine's 2026 program on
 * the same inputs and compares the six outputs: the wage tax (LSTLZZ), the solidarity surcharge (SOLZLZZ) and the church tax base
 * (BK) of the pay period, and the same three of a one-time payment (STS, SOLZS, BKS).
 *
 * The BMF offers this interface for testing programs only. So this runs only when asked (`./gradlew checkAgainstBmf`, which sets
 * bmf.check), sends one request at a time with a pause between them, and names itself in its User-Agent. A full run of all cases
 * takes about an hour; -Pbmf.limit=N asks the first N cases, -Pbmf.profile=<name> one profile. The report is written to
 * build/bmf-check/report.json.
 */
class BmfInterfaceCheck {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).followRedirects(HttpClient.Redirect.NORMAL).build()
    private val pause = Duration.ofSeconds(1)

    private fun encode(s: String) = URLEncoder.encode(s, Charsets.UTF_8)

    /** The interface's STANDARD outputs and its echo of the inputs. */
    private fun ask(url: String): Pair<Map<String, String>, Map<String, Pair<String, String>>> {
        val request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(30))
            .header("User-Agent", "netflation-payroll-check/1 (program test; https://github.com/netflation/payroll)")
            .GET()
            .build()
        var last: Exception? = null
        for (attempt in 0 until 3) {
            try {
                val response = client.send(request, HttpResponse.BodyHandlers.ofByteArray())
                check(response.statusCode() == 200) { "HTTP ${response.statusCode()}" }
                val factory = DocumentBuilderFactory.newInstance().apply {
                    setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                }
                val doc = factory.newDocumentBuilder().parse(response.body().inputStream())
                val outputs = mutableMapOf<String, String>()
                val ausgaben = doc.getElementsByTagName("ausgabe")
                for (i in 0 until ausgaben.length) {
                    val e = ausgaben.item(i) as org.w3c.dom.Element
                    if (e.getAttribute("type") == "STANDARD") outputs[e.getAttribute("name")] = e.getAttribute("value")
                }
                val echo = mutableMapOf<String, Pair<String, String>>()
                val eingaben = doc.getElementsByTagName("eingabe")
                for (i in 0 until eingaben.length) {
                    val e = eingaben.item(i) as org.w3c.dom.Element
                    echo[e.getAttribute("name").uppercase()] = e.getAttribute("value") to e.getAttribute("status")
                }
                check(outputs.isNotEmpty()) { "no outputs in the answer" }
                return outputs to echo
            } catch (e: Exception) {
                last = e
                Thread.sleep(pause.toMillis() * 3 * (attempt + 1))
            }
        }
        throw IllegalStateException("the interface did not answer $url", last)
    }

    @Test
    fun theEngineAgreesWithTheBmfInterface() {
        if (System.getProperty("bmf.check") != "true") return // only through ./gradlew checkAgainstBmf

        val document = Json.parseToJsonElement(File("proof/cases/lohnsteuer-2026.json").readText()).jsonObject
        val base = document.getValue("interface").jsonPrimitive.content
        val code = document.getValue("code").jsonPrimitive.content
        val outputs = document.getValue("outputs").jsonArray.map { it.jsonPrimitive.content }
        val profile = System.getProperty("bmf.profile")
        val limit = System.getProperty("bmf.limit")?.toInt() ?: Int.MAX_VALUE
        val cases = document.getValue("cases").jsonArray.map { it.jsonObject }
            .filter { profile == null || it.getValue("profile").jsonPrimitive.content == profile }
            .take(limit)
        assertTrue(cases.isNotEmpty(), "no case to check (profile $profile)")

        val failures = mutableListOf<String>()
        val report = mutableListOf<JsonObject>()
        for ((n, case) in cases.withIndex()) {
            if (n > 0) Thread.sleep(pause.toMillis())
            val id = case.getValue("id").jsonPrimitive.content
            val inputs = case.getValue("inputs").jsonObject.mapValues { it.value.jsonPrimitive.content }
            val url = "$base?code=${encode(code)}&" + inputs.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
            val (bmf, echo) = ask(url)

            val unread = inputs.filter { (k, v) -> echo[k.uppercase()]?.let { it.first == v && it.second == "ok" } != true }.keys
            val pap = Lohnsteuer2026()
            for ((k, v) in inputs) pap.setInput(k, v)
            pap.MAIN()
            val differences = mutableListOf<String>()
            if (unread.isNotEmpty()) differences += "the interface did not read $unread as sent"
            for (name in outputs) {
                val want = bmf[name] ?: continue
                val got = pap.getOutput(name)
                if (PapMath.cmp(got, PapMath.bd(want)) != 0) differences += "$name BMF=$want engine=${got.toPlainString()}"
            }
            if (differences.isNotEmpty()) failures += "$id: ${differences.joinToString("; ")}"
            println("${n + 1}/${cases.size} $id ${if (differences.isEmpty()) "agrees" else "DIFFERS: " + differences.joinToString("; ")}")
            report += JsonObject(
                mapOf(
                    "id" to JsonPrimitive(id),
                    "agrees" to JsonPrimitive(differences.isEmpty()),
                    "bmf" to JsonObject(outputs.mapNotNull { name -> bmf[name]?.let { name to JsonPrimitive(it) } }.toMap()),
                    "differences" to JsonArray(differences.map(::JsonPrimitive)),
                ),
            )
        }

        System.getProperty("bmf.report")?.let { path ->
            File(path).also { it.parentFile.mkdirs() }.writeText(
                JsonObject(
                    mapOf(
                        "interface" to JsonPrimitive(base),
                        "cases" to JsonPrimitive(cases.size),
                        "agree" to JsonPrimitive(cases.size - failures.size),
                        "results" to JsonArray(report),
                    ),
                ).toString(),
            )
        }
        println("${cases.size - failures.size} of ${cases.size} cases agree with the BMF interface to the cent")
        assertTrue(failures.isEmpty(), "${failures.size} of ${cases.size} cases differ:\n" + failures.take(15).joinToString("\n"))
    }
}
