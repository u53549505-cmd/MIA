package com.example.memory

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [ChatMessageEntity::class, PersonalMemoryEntity::class],
  version = 2,
  exportSchema = false,
)
abstract class MiAiDatabase : RoomDatabase() {

  abstract fun miAiDao(): MiAiDao

  companion object {
    @Volatile private var instance: MiAiDatabase? = null

    fun getInstance(context: Context): MiAiDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                MiAiDatabase::class.java,
                "mi_ai_memory.db",
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { instance = it }
        }
    }
  }
}
