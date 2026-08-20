package com.example.fxmusicplayer.data.intelligence.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AudioAnalysisEntity::class,
        ListeningEventEntity::class,
        TrackPreferenceEntity::class,
        TrackSimilarityEntity::class,
        AutoEqProfileEntity::class,
        SmartGainEntity::class,
        LibraryIssueEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class FxIntelligenceDatabase : RoomDatabase() {
    abstract fun intelligenceDao(): IntelligenceDao

    companion object {
        @Volatile
        private var instance: FxIntelligenceDatabase? = null

        fun get(context: Context): FxIntelligenceDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                FxIntelligenceDatabase::class.java,
                "fx_intelligence.db",
            ).build().also { instance = it }
        }
    }
}
