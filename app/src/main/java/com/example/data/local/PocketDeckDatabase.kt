package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.model.DeckActionType
import com.example.model.DeckIconKey

@Database(
    entities = [ProfileEntity::class, DeckButtonEntity::class],
    version = 3,
    exportSchema = false
)
abstract class PocketDeckDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun deckButtonDao(): DeckButtonDao

    companion object {
        @Volatile
        private var INSTANCE: PocketDeckDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE deck_profiles ADD COLUMN targetOutputType TEXT NOT NULL DEFAULT 'WINDOWS'")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE deck_profiles ADD COLUMN sonarGamingVolume INTEGER")
                db.execSQL("ALTER TABLE deck_profiles ADD COLUMN sonarChatVolume INTEGER")
                db.execSQL("ALTER TABLE deck_profiles ADD COLUMN sonarMediaVolume INTEGER")
                db.execSQL("ALTER TABLE deck_profiles ADD COLUMN sonarAuxVolume INTEGER")
            }
        }

        fun getInstance(context: Context): PocketDeckDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PocketDeckDatabase::class.java,
                    "pocketdeck_local.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        fun createInMemory(context: Context): PocketDeckDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                PocketDeckDatabase::class.java
            ).allowMainThreadQueries().build()
        }
    }
}

class DeckLocalRepository(
    private val profileDao: ProfileDao,
    private val buttonDao: DeckButtonDao
) {
    val profiles = profileDao.observeProfiles()
    val buttons = buttonDao.observeButtons()

    suspend fun currentButtons() = buttonDao.currentButtons()
    suspend fun applyPhoneDeckEdit(edit: com.example.model.PhoneDeckEdit) = buttonDao.applyPhoneDeckEdit(edit)

    suspend fun ensureSeeded() {
        if (profileDao.count() == 0) {
            profileDao.insertAll(defaultProfiles())
        }
        if (buttonDao.count() == 0) {
            buttonDao.insertAll(defaultButtons())
        }
    }

    suspend fun saveProfile(profile: ProfileEntity): Long {
        return if (profile.id == 0L) {
            profileDao.insert(profile)
        } else {
            profileDao.update(profile)
            profile.id
        }
    }

    suspend fun deleteProfile(profile: ProfileEntity) = profileDao.delete(profile)

    suspend fun getProfileById(id: Long): ProfileEntity? = profileDao.getById(id)

    suspend fun saveButton(button: DeckButtonEntity): Long {
        return if (button.id == 0L) {
            buttonDao.insert(button)
        } else {
            buttonDao.update(button)
            button.id
        }
    }

    suspend fun deleteButton(button: DeckButtonEntity) = buttonDao.delete(button)

    suspend fun swapButtonPositions(ordered: List<DeckButtonEntity>, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in ordered.indices || toIndex !in ordered.indices || fromIndex == toIndex) return
        val mutable = ordered.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val reindexed = mutable.mapIndexed { idx, item -> item.copy(position = idx) }
        buttonDao.updateAll(reindexed)
    }

    companion object {
        fun defaultProfiles(): List<ProfileEntity> = listOf(
            ProfileEntity(
                name = "Música",
                description = "Parlantes activos al 65% listos para escuchar música",
                iconKey = DeckIconKey.MUSIC.name,
                colorHex = "#22D3EE",
                targetOutputId = "out_speakers_realtek",
                targetOutputName = "Parlantes (Realtek Audio)",
                targetOutputType = "WINDOWS",
                targetVolumePercent = 65,
                muteMaster = false,
                mediaAction = "PLAY",
                sortOrder = 0
            ),
            ProfileEntity(
                name = "Noche",
                description = "Audífonos a volumen bajo (22%) para sesiones nocturnas",
                iconKey = DeckIconKey.NIGHT.name,
                colorHex = "#A78BFA",
                targetOutputId = "out_headphones_usb",
                targetOutputName = "Audífonos USB Studio",
                targetOutputType = "WINDOWS",
                targetVolumePercent = 22,
                muteMaster = false,
                mediaAction = "NONE",
                sortOrder = 1
            ),
            ProfileEntity(
                name = "Reunión",
                description = "Pausa la música y cambia a audífonos al 48%",
                iconKey = DeckIconKey.MIC.name,
                colorHex = "#F59E0B",
                targetOutputId = "out_headphones_usb",
                targetOutputName = "Audífonos USB Studio",
                targetOutputType = "WINDOWS",
                targetVolumePercent = 48,
                muteMaster = false,
                mediaAction = "PAUSE",
                sortOrder = 2
            )
        )

        fun defaultButtons(): List<DeckButtonEntity> = listOf(
            DeckButtonEntity(
                title = "Spotify",
                subtitle = "Abrir app",
                iconKey = DeckIconKey.MUSIC.name,
                colorHex = "#10B981",
                actionType = DeckActionType.LAUNCH_APP.name,
                targetId = "spotify",
                position = 0
            ),
            DeckButtonEntity(
                title = "Discord",
                subtitle = "Abrir app",
                iconKey = DeckIconKey.CHAT.name,
                colorHex = "#6366F1",
                actionType = DeckActionType.LAUNCH_APP.name,
                targetId = "discord",
                position = 1
            ),
            DeckButtonEntity(
                title = "Navegador",
                subtitle = "Abrir app",
                iconKey = DeckIconKey.BROWSER.name,
                colorHex = "#38BDF8",
                actionType = DeckActionType.LAUNCH_APP.name,
                targetId = "browser",
                position = 2
            ),
            DeckButtonEntity(
                title = "OBS Studio",
                subtitle = "Abrir app",
                iconKey = DeckIconKey.VIDEO.name,
                colorHex = "#EC4899",
                actionType = DeckActionType.LAUNCH_APP.name,
                targetId = "obs",
                position = 3
            ),
            DeckButtonEntity(
                title = "Perfil Música",
                subtitle = "Parlantes 65%",
                iconKey = DeckIconKey.SPEAKER.name,
                colorHex = "#22D3EE",
                actionType = DeckActionType.APPLY_PROFILE.name,
                targetId = "1",
                position = 4
            ),
            DeckButtonEntity(
                title = "Perfil Noche",
                subtitle = "Audífonos 22%",
                iconKey = DeckIconKey.NIGHT.name,
                colorHex = "#A78BFA",
                actionType = DeckActionType.APPLY_PROFILE.name,
                targetId = "2",
                position = 5
            )
        )
    }
}
