package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import com.example.model.PhoneDeckEdit
import com.example.model.PhoneDeckButton
import com.example.model.DeckActionType
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM deck_profiles ORDER BY sortOrder ASC, id ASC")
    fun observeProfiles(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM deck_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ProfileEntity?

    @Query("SELECT COUNT(*) FROM deck_profiles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: ProfileEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(profiles: List<ProfileEntity>)

    @Update
    suspend fun update(profile: ProfileEntity)

    @Delete
    suspend fun delete(profile: ProfileEntity)
}

@Dao
interface DeckButtonDao {
    @Query("SELECT * FROM deck_buttons ORDER BY position ASC, id ASC")
    fun observeButtons(): Flow<List<DeckButtonEntity>>

    @Query("SELECT * FROM deck_buttons ORDER BY position ASC, id ASC")
    suspend fun currentButtons(): List<DeckButtonEntity>

    @Transaction
    suspend fun applyPhoneDeckEdit(edit: PhoneDeckEdit): List<DeckButtonEntity> {
        val current = currentButtons()
        val currentMetadata = current.toPhoneDeckMetadata()
        // Retry after a lost acknowledgment, or keep Android edits on conflicts.
        if (currentMetadata != edit.expected || currentMetadata == edit.desired ||
            currentMetadata.size != current.size || current.size > 256 ||
            edit.desired.size != current.size
        ) return current

        val byId = current.associateBy { it.id }
        val original = currentMetadata.associateBy { it.id }
        if (edit.desired.map { it.id }.toSet() != byId.keys) return current
        if (edit.desired.any {
            it.kind != original[it.id]?.kind || it.title.isBlank() ||
                it.title != safeDeckText(it.title, 80) || it.subtitle != safeDeckText(it.subtitle, 100)
        }) return current
        val updated = edit.desired.mapIndexed { index, next ->
            val row = byId.getValue(next.id)
            val before = original.getValue(next.id)
            row.copy(position = index,
                title = if (before.title == next.title) row.title else next.title,
                subtitle = if (before.subtitle == next.subtitle) row.subtitle else next.subtitle)
        }
        updateAll(updated)
        return updated
    }

    @Query("SELECT COUNT(*) FROM deck_buttons")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(button: DeckButtonEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(buttons: List<DeckButtonEntity>)

    @Update
    suspend fun update(button: DeckButtonEntity)

    @Update
    suspend fun updateAll(buttons: List<DeckButtonEntity>)

    @Delete
    suspend fun delete(button: DeckButtonEntity)
}

internal fun safeDeckText(raw: String, limit: Int): String {
    val text = raw.filterNot { it.isISOControl() }.trim()
    return text.take(text.offsetByCodePoints(0, minOf(limit, text.codePointCount(0, text.length)))).trimEnd()
}

internal fun List<DeckButtonEntity>.toPhoneDeckMetadata(): List<PhoneDeckButton> =
    mapNotNull { button ->
        val kind = DeckActionType.entries.firstOrNull { it.name == button.actionType } ?: return@mapNotNull null
        if (button.id <= 0) return@mapNotNull null
        // Windows only edits phone button titles/order. Keep the previous wire category for new
        // output modes; the original action and target remain private to the Android deck.
        val wireKind = when (kind) {
            DeckActionType.SWITCH_SONAR_OUTPUT, DeckActionType.SWITCH_WINDOWS_OUTPUT -> DeckActionType.SWITCH_OUTPUT
            else -> kind
        }
        PhoneDeckButton(button.id, safeDeckText(button.title, 80).ifBlank { kind.labelEs },
            safeDeckText(button.subtitle, 100), wireKind.name)
    }
