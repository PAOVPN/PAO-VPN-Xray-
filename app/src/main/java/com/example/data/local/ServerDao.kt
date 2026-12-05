package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {
  @Query("SELECT * FROM servers ORDER BY isCustom DESC, sortOrder ASC, name ASC")
  fun observeAllServers(): Flow<List<ServerEntity>>

  @Query("SELECT * FROM servers WHERE id = :id LIMIT 1")
  suspend fun getServerById(id: String): ServerEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertServers(servers: List<ServerEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertServer(server: ServerEntity)

  @Query("DELETE FROM servers WHERE isCustom = 0")
  suspend fun deleteRemoteServers()

  @Query("DELETE FROM servers WHERE id = :id")
  suspend fun deleteServerById(id: String)

  @Query("UPDATE servers SET latencyMs = :latencyMs WHERE id = :id")
  suspend fun updateLatency(id: String, latencyMs: Long?)

  @Transaction
  suspend fun replaceRemoteServers(remoteServers: List<ServerEntity>) {
    deleteRemoteServers()
    insertServers(remoteServers)
  }
}
