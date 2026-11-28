package com.example.memory

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val role: String,
  val text: String,
  val timestamp: Long = System.currentTimeMillis(),
  val localImagePath: String? = null,
  val cloudDocId: String? = null,
)

@Entity(tableName = "personal_memories")
data class PersonalMemoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val fact: String,
  val approvedAt: Long = System.currentTimeMillis(),
  val cloudDocId: String? = null,
)
