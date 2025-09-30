package com.pro.book.model

import java.io.Serializable

data class ChatMessage(
    val id: Long = System.currentTimeMillis(),
    val sender: String, // "user" or "model"
    val message: String
) : Serializable


