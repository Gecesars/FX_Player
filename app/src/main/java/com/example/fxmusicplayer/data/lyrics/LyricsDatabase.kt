package com.example.fxmusicplayer.data.lyrics

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics WHERE trackKey = :trackKey")
    fun observe(trackKey: String): Flow<LyricsEntity?>

    @Query("SELECT * FROM lyrics WHERE trackKey = :trackKey")
    suspend fun get(trackKey: String): LyricsEntity?

    @Upsert
    suspend fun upsert(entity: LyricsEntity)
}

@Database(entities = [LyricsEntity::class], version = 1, exportSchema = true)
abstract class LyricsDatabase : RoomDatabase() {
    abstract fun lyricsDao(): LyricsDao

    companion object {
        @Volatile
        private var instance: LyricsDatabase? = null

        fun get(context: Context): LyricsDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                LyricsDatabase::class.java,
                "lyrics.db",
            ).build().also { instance = it }
        }
    }
}
