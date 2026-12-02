package com.blindnavai.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingHistoryDao {
    @Query("SELECT * FROM reading_history ORDER BY createdAtEpochMs DESC LIMIT 100")
    fun observeRecentReadings(): Flow<List<ReadingHistoryEntity>>

    @Query(
        "SELECT * FROM reading_history " +
            "WHERE recognizedText LIKE '%' || :query || '%' ESCAPE '\\' " +
            "ORDER BY createdAtEpochMs DESC LIMIT 100"
    )
    fun searchReadings(query: String): Flow<List<ReadingHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReading(entry: ReadingHistoryEntity): Long

    @Query("UPDATE reading_history SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("DELETE FROM reading_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM reading_history")
    suspend fun clearAll()
}

@Dao
interface SavedWaypointDao {
    @Query("SELECT * FROM saved_waypoints ORDER BY createdAtEpochMs DESC")
    fun observeWaypoints(): Flow<List<SavedWaypointEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWaypoint(waypoint: SavedWaypointEntity): Long

    @Query("DELETE FROM saved_waypoints WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM saved_waypoints")
    suspend fun clearAll()
}

typealias SavedDestinationDao = SavedWaypointDao

@Dao
interface ObstacleLogDao {
    @Query("SELECT * FROM obstacle_logs ORDER BY timestampEpochMs DESC LIMIT 100")
    fun observeRecentObstacles(): Flow<List<ObstacleLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: ObstacleLogEntity): Long

    @Query("DELETE FROM obstacle_logs")
    suspend fun clearAll()
}

@Dao
interface EmergencyContactDao {
    @Query("SELECT * FROM emergency_contacts ORDER BY isPrimary DESC, updatedAtEpochMs DESC")
    fun observeContacts(): Flow<List<EmergencyContactEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: EmergencyContactEntity): Long

    @Update
    suspend fun updateContact(contact: EmergencyContactEntity)

    @Query("DELETE FROM emergency_contacts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM emergency_contacts")
    suspend fun clearAll()

    @Query("UPDATE emergency_contacts SET isPrimary = 0")
    suspend fun clearPrimaryFlags()

    @Query("UPDATE emergency_contacts SET isPrimary = 1 WHERE id = :id")
    suspend fun markPrimary(id: Long)

    @Transaction
    suspend fun setPrimaryContact(id: Long) {
        clearPrimaryFlags()
        markPrimary(id)
    }
}
