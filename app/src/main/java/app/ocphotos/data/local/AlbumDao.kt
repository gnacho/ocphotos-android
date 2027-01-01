package app.ocphotos.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AlbumDao {
    @Upsert
    suspend fun upsertAll(albums: List<AlbumEntity>)

    @Query("SELECT * FROM albums ORDER BY createdAt DESC, id DESC")
    fun all(): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM albums WHERE id = :id")
    suspend fun byId(id: Long): AlbumEntity?

    @Query("DELETE FROM albums")
    suspend fun clear()

    /** One transaction, so the list is never seen empty in between. */
    @Transaction
    suspend fun replaceAll(albums: List<AlbumEntity>) {
        clear()
        upsertAll(albums)
    }
}
