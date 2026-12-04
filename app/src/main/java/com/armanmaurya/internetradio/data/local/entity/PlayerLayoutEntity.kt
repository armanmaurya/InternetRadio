package com.armanmaurya.internetradio.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "player_grid_layouts",
    indices = [
        Index(value = ["mode", "orientation", "isActive"])
    ]
)
data class PlayerLayoutEntity(
    @PrimaryKey val id: String,
    val name: String,
    val mode: String,
    val orientation: String,
    val isActive: Boolean,
    val schemaVersion: Int,
    val layoutJson: String,
    val updatedAt: Long
)
