package com.jdluu.flexinsight.data.api

import kotlinx.serialization.json.Json

/**
 * JSON rules for the Hevy API. Hevy adds fields over time, so unknown keys are ignored. A
 * missing nullable field reads as null, nulls are left out of request bodies, and defaults
 * (such as a set's `"type": "normal"`) are still sent.
 */
val HevyJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    coerceInputValues = true
}
