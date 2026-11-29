package com.jdluu.flexinsight.data.model

import com.google.gson.annotations.SerializedName

/**
 * Routine Folder API Response
 */
data class RoutineFolderResponse(
    @SerializedName("id")
    val id: Int,
    @SerializedName("title")
    val title: String,
    @SerializedName("index")
    val index: Int,
    @SerializedName("created_at")
    val createdAt: String,
    @SerializedName("updated_at")
    val updatedAt: String
)

/**
 * Paginated Routine Folders Response
 */
data class PaginatedRoutineFolderResponse(
    @SerializedName("page")
    val page: Int,
    @SerializedName("page_count")
    val pageCount: Int,
    @SerializedName("routine_folders")
    val folders: List<RoutineFolderResponse>?
)
