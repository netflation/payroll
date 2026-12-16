// This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not
// distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

package com.netflation.payroll.contract

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/**
 * Validator for the JSON Schema subset the contract uses: type (single or
 * list), const, enum, pattern, required, properties, additionalProperties
 * false, minimum, maximum, items, oneOf and local $ref into $defs. Any other keyword
 * in a schema is rejected, so the schemas cannot quietly grow beyond what is
 * actually checked.
 */
class MiniJsonSchema(schemaText: String) {
    private val root: JsonObject = Json.parseToJsonElement(schemaText).jsonObject

    private val annotations = setOf("\$schema", "\$id", "title", "description", "default", "\$defs")
    private val checked = setOf("type", "const", "enum", "pattern", "required", "properties", "additionalProperties", "minimum", "maximum", "items", "oneOf", "\$ref")

    fun validate(instanceText: String): List<String> = validate(Json.parseToJsonElement(instanceText))

    fun validate(instance: JsonElement): List<String> {
        val errors = mutableListOf<String>()
        check(root, instance, "$", errors)
        return errors
    }

    private fun resolve(ref: String): JsonObject {
        require(ref.startsWith("#/\$defs/")) { "unsupported \$ref $ref" }
        return root.getValue("\$defs").jsonObject.getValue(ref.removePrefix("#/\$defs/")).jsonObject
    }

    private fun typeOf(e: JsonElement): String = when (e) {
        is JsonNull -> "null"
        is JsonObject -> "object"
        is JsonArray -> "array"
        is JsonPrimitive -> when {
            e.isString -> "string"
            e.booleanOrNull != null -> "boolean"
            e.longOrNull != null -> "integer"
            e.doubleOrNull != null -> "number"
            else -> "unknown"
        }
    }

    private fun check(schema: JsonObject, value: JsonElement, path: String, errors: MutableList<String>) {
        val unknown = schema.keys - annotations - checked
        require(unknown.isEmpty()) { "schema keyword(s) $unknown at $path are not supported by MiniJsonSchema" }

        schema["\$ref"]?.let { check(resolve((it as JsonPrimitive).content), value, path, errors) }

        schema["type"]?.let { t ->
            val allowed = if (t is JsonArray) t.map { (it as JsonPrimitive).content } else listOf((t as JsonPrimitive).content)
            val actual = typeOf(value)
            val ok = actual in allowed || (actual == "integer" && "number" in allowed)
            if (!ok) {
                errors += "$path: expected type $allowed, got $actual"
                return
            }
        }
        schema["const"]?.let { if (it != value) errors += "$path: expected const $it, got $value" }
        schema["enum"]?.let { if (value !in (it as JsonArray)) errors += "$path: $value is not one of $it" }
        schema["pattern"]?.let { p ->
            val s = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (s != null && !Regex((p as JsonPrimitive).content).containsMatchIn(s)) errors += "$path: '$s' does not match $p"
        }
        (value as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.let { n ->
            schema["minimum"]?.let { if (n < (it as JsonPrimitive).content.toDouble()) errors += "$path: $n is below minimum $it" }
            schema["maximum"]?.let { if (n > (it as JsonPrimitive).content.toDouble()) errors += "$path: $n is above maximum $it" }
        }
        schema["oneOf"]?.let { alts ->
            val matching = (alts as JsonArray).count { alt -> mutableListOf<String>().also { check(alt.jsonObject, value, path, it) }.isEmpty() }
            if (matching != 1) errors += "$path: matches $matching oneOf alternatives, expected exactly 1"
        }
        if (value is JsonArray) schema["items"]?.let { items -> value.forEachIndexed { i, e -> check(items.jsonObject, e, "$path[$i]", errors) } }
        if (value is JsonObject) {
            val props = schema["properties"]?.jsonObject ?: JsonObject(emptyMap())
            (schema["required"] as? JsonArray)?.forEach { r ->
                val name = (r as JsonPrimitive).content
                if (name !in value) errors += "$path: missing required '$name'"
            }
            if ((schema["additionalProperties"] as? JsonPrimitive)?.booleanOrNull == false) {
                (value.keys - props.keys).forEach { errors += "$path: unknown property '$it'" }
            }
            for ((name, sub) in props) value[name]?.let { check(sub.jsonObject, it, "$path.$name", errors) }
        }
    }
}
