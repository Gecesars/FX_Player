package com.example.fxmusicplayer.data.editorial

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [EditorialTrackEntity::class, EditorialImageEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class EditorialDatabase : RoomDatabase() {
    abstract fun editorialDao(): EditorialDao

    companion object {
        @Volatile
        private var instance: EditorialDatabase? = null

        fun get(context: Context): EditorialDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                EditorialDatabase::class.java,
                "editorial.db",
            ).build().also { instance = it }
        }
    }
}
