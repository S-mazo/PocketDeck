package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.BackgroundStyle
import com.example.model.DeckTextTone
import com.example.model.DeckHeading
import com.example.model.FavoriteOutputSlot
import com.example.model.ThemePreset
import com.example.model.ThemeSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.deckPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pocketdeck_theme_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

class ThemePreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val HEADING_COLORS = DeckHeading.entries.associateWith { stringPreferencesKey("heading_color_${it.name}") }
        val TEXT_TONE = stringPreferencesKey("deck_text_tone")
        val CUSTOM_ACCENT = stringPreferencesKey("custom_accent_hex")
        val BACKGROUND_STYLE = stringPreferencesKey("background_style")
        val DECK_COLUMNS = intPreferencesKey("deck_columns")
        val FAVORITE_OUTPUT_A = stringPreferencesKey("favorite_output_a")
        val FAVORITE_OUTPUT_B = stringPreferencesKey("favorite_output_b")
        val FAVORITE_OUTPUT_C = stringPreferencesKey("favorite_output_c")
        val PREVIEW_MODE = booleanPreferencesKey("preview_mode_enabled")
    }

    val settingsFlow: Flow<ThemeSettings> = context.deckPrefsDataStore.data.map { prefs ->
        val preset = prefs[Keys.THEME_PRESET]
            ?.let { runCatching { ThemePreset.valueOf(it) }.getOrNull() }
            ?: ThemePreset.OBSIDIAN_NEON
        val bgStyle = prefs[Keys.BACKGROUND_STYLE]
            ?.let { runCatching { BackgroundStyle.valueOf(it) }.getOrNull() }
            ?: BackgroundStyle.RADIAL_GLOW
        ThemeSettings(
            preset = preset,
            customAccentHex = prefs[Keys.CUSTOM_ACCENT]?.takeIf { it.isNotBlank() },
            textTone = prefs[Keys.TEXT_TONE]
                ?.let { name -> DeckTextTone.entries.firstOrNull { it.name == name } }
                ?: DeckTextTone.AUTOMATICO,
            backgroundStyle = bgStyle,
            deckColumns = (prefs[Keys.DECK_COLUMNS] ?: 2).coerceIn(2, 3),
            favoriteOutputAId = prefs[Keys.FAVORITE_OUTPUT_A],
            favoriteOutputBId = prefs[Keys.FAVORITE_OUTPUT_B],
            favoriteOutputCId = prefs[Keys.FAVORITE_OUTPUT_C],
            previewModeEnabled = prefs[Keys.PREVIEW_MODE] ?: true,
            headingColors = Keys.HEADING_COLORS.mapNotNull { (heading, key) ->
                prefs[key]?.takeIf(::isHeadingHex)?.let { heading to it }
            }.toMap()
        )
    }

    suspend fun updatePreset(preset: ThemePreset) {
        context.deckPrefsDataStore.edit { it[Keys.THEME_PRESET] = preset.name }
    }

    suspend fun updateCustomAccent(hex: String?) {
        context.deckPrefsDataStore.edit {
            if (hex.isNullOrBlank()) it.remove(Keys.CUSTOM_ACCENT)
            else it[Keys.CUSTOM_ACCENT] = hex
        }
    }

    suspend fun updateHeadingColor(heading: DeckHeading, hex: String?) {
        val normalized = hex?.uppercase()?.takeIf(::isHeadingHex)
        if (hex != null && normalized == null) return
        context.deckPrefsDataStore.edit { prefs ->
            val key = Keys.HEADING_COLORS.getValue(heading)
            if (normalized == null) prefs.remove(key) else prefs[key] = normalized
        }
    }

    private fun isHeadingHex(value: String) = value.matches(Regex("#[0-9A-Fa-f]{6}"))

    suspend fun updateTextTone(tone: DeckTextTone) {
        context.deckPrefsDataStore.edit { it[Keys.TEXT_TONE] = tone.name }
    }

    suspend fun updateBackgroundStyle(style: BackgroundStyle) {
        context.deckPrefsDataStore.edit { it[Keys.BACKGROUND_STYLE] = style.name }
    }

    suspend fun updateDeckColumns(columns: Int) {
        context.deckPrefsDataStore.edit { it[Keys.DECK_COLUMNS] = columns.coerceIn(2, 3) }
    }

    suspend fun setFavoriteOutputA(outputId: String) {
        context.deckPrefsDataStore.edit { it[Keys.FAVORITE_OUTPUT_A] = outputId }
    }

    suspend fun setFavoriteOutputB(outputId: String) {
        context.deckPrefsDataStore.edit { it[Keys.FAVORITE_OUTPUT_B] = outputId }
    }

    suspend fun setFavoriteOutputC(outputId: String) {
        context.deckPrefsDataStore.edit { it[Keys.FAVORITE_OUTPUT_C] = outputId }
    }

    suspend fun resetFavoriteOutput(slot: FavoriteOutputSlot) {
        val key = when (slot) {
            FavoriteOutputSlot.A -> Keys.FAVORITE_OUTPUT_A
            FavoriteOutputSlot.B -> Keys.FAVORITE_OUTPUT_B
            FavoriteOutputSlot.C -> Keys.FAVORITE_OUTPUT_C
        }
        context.deckPrefsDataStore.edit { it.remove(key) }
    }

    suspend fun setPreviewMode(enabled: Boolean) {
        context.deckPrefsDataStore.edit { it[Keys.PREVIEW_MODE] = enabled }
    }
}
