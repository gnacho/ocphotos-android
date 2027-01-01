package app.ocphotos.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface UploadDao {
    @Query("SELECT mediaId FROM uploads")
    suspend fun ids(): List<Long>

    @Upsert
    suspend fun insert(upload: UploadEntity)

    @Query("SELECT COUNT(*) FROM uploads")
    suspend fun count(): Int
}
