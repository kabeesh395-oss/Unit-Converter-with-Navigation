package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FirestoreConversionDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "LENGTH",
    val inputValue: Double = 0.0,
    val fromUnit: String = "m",
    val toUnit: String = "km",
    val resultValue: Double = 0.0,
    val starred: Boolean = false,
    val note: String? = null,
    val clientUpdatedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
