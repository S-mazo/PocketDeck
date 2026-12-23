package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "deck_profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val iconKey: String,
    val colorHex: String,
    val targetOutputId: String?,
    val targetOutputName: String?,
    val targetOutputType: String = "WINDOWS", // "WINDOWS" (salida predeterminada de Windows) o "SONAR_ALL" (rutear Gaming/Chat/Media/Aux en Sonar)
    val targetVolumePercent: Int,
    val muteMaster: Boolean = false,
    val sonarGamingVolume: Int? = null,
    val sonarChatVolume: Int? = null,
    val sonarMediaVolume: Int? = null,
    val sonarAuxVolume: Int? = null,
    val mediaAction: String = "NONE", // "NONE", "PLAY", "PAUSE"
    val sortOrder: Int = 0
)

@Entity(tableName = "deck_buttons")
data class DeckButtonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subtitle: String = "",
    val iconKey: String,
    val colorHex: String,
    val actionType: String, // DeckActionType.name
    val targetId: String? = null,
    val position: Int = 0
)
