package com.jdluu.flexinsight.domain.ai

import com.jdluu.flexinsight.core.errors.ApiError

/** Progress of getting Gemini Nano onto the phone and loaded, reported by [FlexAIClient.prepare]. */
sealed interface AiPreparation {
    /** [totalBytes] is null until AICore reports the download size. */
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long?) : AiPreparation {
        /** 0..1, or null while the size is unknown. */
        val fraction: Float?
            get() = totalBytes?.takeIf { it > 0 }?.let { (downloadedBytes.toFloat() / it).coerceIn(0f, 1f) }
    }

    data object Ready : AiPreparation

    data class Failed(val error: ApiError) : AiPreparation
}
