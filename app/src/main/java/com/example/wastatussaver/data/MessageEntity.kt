package com.example.wastatussaver.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "saved_messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val sender: String,
    val content: String,
    val timestamp: Long,
    val isDeleted: Boolean = false
)
