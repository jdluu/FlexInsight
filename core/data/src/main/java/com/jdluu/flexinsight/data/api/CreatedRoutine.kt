package com.jdluu.flexinsight.data.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads the routine id out of a `POST /v1/routines` response without trusting its shape.
 *
 * The body has not been checked against a live write. A strict parser would turn a routine Hevy
 * did create into an error, and the lifter would save it again. Accepted shapes: `{"id": ...}`,
 * `{"routine": {...}}` and `{"routine": [{...}]}`.
 */
object CreatedRoutine {

    fun idFrom(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val root = runCatching { HevyJson.parseToJsonElement(body) }.getOrNull() as? JsonObject
            ?: return null
        return root.idValue() ?: when (val routine = root["routine"]) {
            is JsonObject -> routine.idValue()
            is JsonArray -> (routine.firstOrNull() as? JsonObject)?.idValue()
            else -> null
        }
    }

    private fun JsonObject.idValue(): String? {
        val id = this["id"]
        return if (id is JsonPrimitive && id !is JsonNull) id.content else null
    }
}
