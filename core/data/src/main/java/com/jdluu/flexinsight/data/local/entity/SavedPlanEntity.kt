package com.jdluu.flexinsight.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "saved_plans",
    indices = [Index(value = ["createdAt"])]
)
data class SavedPlanEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val exercisesJson: String,
    val createdAt: Long,
    val pushedToHevy: Boolean = false,
    val hevyRoutineId: String? = null
)
