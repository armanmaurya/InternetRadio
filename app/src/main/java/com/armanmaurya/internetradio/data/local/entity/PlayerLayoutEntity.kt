package com.armanmaurya.internetradio.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A custom player layout. A selected built-in preset is also kept as a row, which only marks the
 * selection: its id is a preset id and both layouts are empty. No active row means Default.
 */
@Entity(
    tableName = "player_grid_layouts",
    indices = [
        Index(value = ["mode", "isActive"])
    ]
)
data class PlayerLayoutEntity(
    @PrimaryKey val id: String,
    val name: String,
    val mode: String,
    val isActive: Boolean,
    val schemaVersion: Int,
    val portraitJson: String,
    val landscapeJson: String,
    val updatedAt: Long
)
