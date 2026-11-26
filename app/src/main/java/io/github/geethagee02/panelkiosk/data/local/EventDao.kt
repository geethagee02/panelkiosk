package io.github.geethagee02.panelkiosk.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    /** Live log for the operator screen. Room re-emits whenever the table changes. */
    @Query("SELECT * FROM events ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<EventEntity>>

    @Query("SELECT COUNT(*) FROM events WHERE synced = 0 AND failedPermanently = 0")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM events WHERE synced = 0 AND failedPermanently = 0")
    suspend fun unsynced(): List<EventEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: EventEntity)

    @Update
    suspend fun update(event: EventEntity)
}
