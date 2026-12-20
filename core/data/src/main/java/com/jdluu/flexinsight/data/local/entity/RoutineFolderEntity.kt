package com.jdluu.flexinsight.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "routine_folders")
data class RoutineFolderEntity(
    @PrimaryKey
    val id: Int,
    val index: Int,
    val title: String,
    val updatedAt: String,
    val createdAt: String
)
