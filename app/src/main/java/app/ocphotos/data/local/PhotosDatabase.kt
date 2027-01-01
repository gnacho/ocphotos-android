package app.ocphotos.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [AssetEntity::class, AlbumEntity::class, UploadEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class PhotosDatabase : RoomDatabase() {
    abstract fun assetDao(): AssetDao
    abstract fun albumDao(): AlbumDao
    abstract fun uploadDao(): UploadDao

    companion object {
        // Adds the camera-backup bookkeeping table (#85). No destructive fallback.
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `uploads` (" +
                        "`mediaId` INTEGER NOT NULL, " +
                        "`size` INTEGER NOT NULL, " +
                        "`dateModified` INTEGER NOT NULL, " +
                        "`remotePath` TEXT NOT NULL, " +
                        "PRIMARY KEY(`mediaId`)" +
                        ")"
                )
            }
        }
    }
}
