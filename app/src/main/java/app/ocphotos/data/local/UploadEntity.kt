package app.ocphotos.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

// Bookkeeping of photos/videos already uploaded to the server by the camera backup.
// The primary key is the MediaStore id, so a row means "do not upload this again".
@Entity(tableName = "uploads")
data class UploadEntity(
    @PrimaryKey val mediaId: Long,
    val size: Long,
    val dateModified: Long,
    val remotePath: String,
)
