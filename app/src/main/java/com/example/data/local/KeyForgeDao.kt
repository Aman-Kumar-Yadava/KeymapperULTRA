package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface KeyForgeDao {

    // Games
    @Query("SELECT * FROM games ORDER BY isFavorite DESC, lastPlayedAt DESC, displayName ASC")
    fun observeGames(): Flow<List<GameEntryEntity>>

    @Query("SELECT * FROM games WHERE packageName = :pkg LIMIT 1")
    suspend fun getGameByPackage(pkg: String): GameEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGame(game: GameEntryEntity)

    @Query("DELETE FROM games WHERE packageName = :pkg")
    suspend fun deleteGame(pkg: String)

    @Query("UPDATE games SET lastPlayedAt = :timestamp WHERE packageName = :pkg")
    suspend fun updateLastPlayed(pkg: String, timestamp: Long)

    @Query("UPDATE games SET activeProfileId = :profileId WHERE packageName = :pkg")
    suspend fun updateActiveProfile(pkg: String, profileId: Long)

    // Profiles
    @Query("SELECT * FROM profiles ORDER BY updatedAt DESC")
    fun observeAllProfiles(): Flow<List<KeymapProfileEntity>>

    @Query("SELECT * FROM profiles WHERE gamePackageName = :pkg ORDER BY updatedAt DESC")
    fun observeProfilesForGame(pkg: String): Flow<List<KeymapProfileEntity>>

    @Query("SELECT * FROM profiles WHERE id = :id LIMIT 1")
    suspend fun getProfileById(id: Long): KeymapProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: KeymapProfileEntity): Long

    @Update
    suspend fun updateProfile(profile: KeymapProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteProfileById(id: Long)

    @Query("UPDATE profiles SET isActive = CASE WHEN id = :activeId THEN 1 ELSE 0 END WHERE gamePackageName = :pkg")
    suspend fun setActiveProfileFlag(pkg: String, activeId: Long)

    // Nodes
    @Query("SELECT * FROM key_nodes WHERE profileId = :profileId ORDER BY id ASC")
    fun observeNodesForProfile(profileId: Long): Flow<List<KeyNodeEntity>>

    @Query("SELECT * FROM key_nodes WHERE profileId = :profileId ORDER BY id ASC")
    suspend fun getNodesForProfile(profileId: Long): List<KeyNodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNode(node: KeyNodeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNodes(nodes: List<KeyNodeEntity>)

    @Update
    suspend fun updateNode(node: KeyNodeEntity)

    @Query("DELETE FROM key_nodes WHERE id = :nodeId")
    suspend fun deleteNodeById(nodeId: Long)

    @Query("DELETE FROM key_nodes WHERE profileId = :profileId")
    suspend fun clearNodesForProfile(profileId: Long)

    @Transaction
    suspend fun replaceNodesForProfile(profileId: Long, nodes: List<KeyNodeEntity>) {
        clearNodesForProfile(profileId)
        insertNodes(nodes.map { it.copy(id = 0L, profileId = profileId) })
    }
}
