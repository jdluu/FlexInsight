package com.jdluu.flexinsight.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Routine Folder API Response
 */
@Serializable
data class RoutineFolderResponse(
    @SerialName("id")
    val id: Int,
    @SerialName("title")
    val title: String,
    @SerialName("index")
    val index: Int,
    @SerialName("created_at")
    val createdAt: String,
    @SerialName("updated_at")
    val updatedAt: String
)

/**
 * Paginated Routine Folders Response
 */
@Serializable
data class PaginatedRoutineFolderResponse(
    @SerialName("page")
    val page: Int,
    @SerialName("page_count")
    val pageCount: Int,
    @SerialName("routine_folders")
    val folders: List<RoutineFolderResponse>? = null
)
