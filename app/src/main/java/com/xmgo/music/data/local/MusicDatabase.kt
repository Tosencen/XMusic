package com.xmgo.music.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.xmgo.music.data.local.dao.LocalSongDao
import com.xmgo.music.data.local.dao.PlaylistDao
import com.xmgo.music.data.local.dao.RecentPlayDao
import com.xmgo.music.data.local.dao.SourcePrefDao
import com.xmgo.music.data.local.entity.LocalSongEntity
import com.xmgo.music.data.local.entity.PlaylistEntity
import com.xmgo.music.data.local.entity.PlaylistSongEntity
import com.xmgo.music.data.local.entity.RecentPlayEntity
import com.xmgo.music.data.local.entity.SourcePrefEntity

@Database(
    entities = [
        LocalSongEntity::class,
        RecentPlayEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        SourcePrefEntity::class
    ],
    version = 5,
    // 导出 schema JSON（build.gradle.kts ksp arg room.schemaLocation）：改表结构时
    // 有历史 schema 才能用 MigrationTestHelper 校验迁移兼容性
    exportSchema = true
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun localSongDao(): LocalSongDao
    abstract fun recentPlayDao(): RecentPlayDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun sourcePrefDao(): SourcePrefDao

    companion object {
        /** v2：移除播放清单（playlists / playlist_songs 两张表）。 */
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS playlist_songs")
                db.execSQL("DROP TABLE IF EXISTS playlists")
            }
        }

        /** v3：重建跨源自建歌单（playlists / playlist_songs），与 v1 的旧表结构完全不同。 */
        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `playlists` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `artworkUri` TEXT,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )""".trimIndent()
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `playlist_songs` (
                        `playlistId` TEXT NOT NULL,
                        `mediaId` TEXT NOT NULL,
                        `position` INTEGER NOT NULL,
                        `kind` TEXT NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT,
                        `durationMs` INTEGER NOT NULL,
                        `artworkUri` TEXT,
                        `sourceId` TEXT,
                        `rawId` TEXT,
                        `rawSongJson` TEXT,
                        PRIMARY KEY(`playlistId`, `mediaId`)
                    )""".trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playlist_songs_mediaId` " +
                        "ON `playlist_songs` (`mediaId`)"
                )
            }
        }

        /** v4：歌单条目补 canonicalKey（跨源同曲对齐用）并加索引。 */
        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `playlist_songs` ADD COLUMN `canonicalKey` TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playlist_songs_canonicalKey` " +
                        "ON `playlist_songs` (`canonicalKey`)"
                )
            }
        }

        /** v5：新增音源偏好表（固定首选音源 + 优先级）。 */
        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `source_prefs` (
                        `sourceId` TEXT NOT NULL,
                        `priority` INTEGER NOT NULL,
                        `pinned` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`sourceId`)
                    )""".trimIndent()
                )
            }
        }

        @Volatile
        private var instance: MusicDatabase? = null

        fun get(context: Context): MusicDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MusicDatabase::class.java,
                    "music.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build().also { instance = it }
            }
    }
}
