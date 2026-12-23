package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bills")
data class BillEntity(
    @PrimaryKey val id: String,
    val clientName: String,
    val date: String,
    val location: String,
    val itemCount: Int,
    val totalAmount: String,
    val rowsJson: String,
    val createdAt: Long,
    val updatedAt: Long
)
