package com.blindnavai.app.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "reading_history")
data class ReadingHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val recognizedText: String,
    val characterCount: Int,
    val createdAtEpochMs: Long,
    val isFavorite: Boolean = false
)

@Entity(tableName = "saved_waypoints")
data class SavedWaypointEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val notes: String,
    val addressQuery: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val accuracyMeters: Float = 0f,
    val hasCoordinates: Boolean = true,
    val createdAtEpochMs: Long
)

typealias SavedDestinationEntity = SavedWaypointEntity

@Entity(tableName = "obstacle_logs")
data class ObstacleLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val label: String,
    val zone: String,
    val urgency: String,
    val confidence: Float,
    val timestampEpochMs: Long
)

@Entity(tableName = "emergency_contacts")
data class EmergencyContactEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val phoneNumber: String,
    val relationship: String = "",
    val isPrimary: Boolean = false,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)
