package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DeckButtonEntity
import com.example.data.local.DeckLocalRepository
import com.example.data.local.PocketDeckDatabase
import com.example.data.local.ProfileEntity
import com.example.data.local.ThemePreferencesRepository
import com.example.data.security.CredentialVault
import com.example.model.DeckActionType
import com.example.model.DeckIconKey
import com.example.model.PairedPcCredential
import com.example.viewmodel.PocketDeckViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfilesAndDeckTest {

    private lateinit var db: PocketDeckDatabase
    private lateinit var repo: DeckLocalRepository
    private lateinit var viewModel: PocketDeckViewModel

    private class FakeVault : CredentialVault {
        private var cred: PairedPcCredential? = null
        override fun save(credential: PairedPcCredential) { cred = credential }
        override fun load(): PairedPcCredential? = cred
        override fun clear() { cred = null }
    }

    @Before
    fun setup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        db = PocketDeckDatabase.createInMemory(app)
        repo = DeckLocalRepository(db.profileDao(), db.deckButtonDao())
        viewModel = PocketDeckViewModel(
            application = app,
            localRepository = repo,
            themePrefs = ThemePreferencesRepository(app),
            credentialVault = FakeVault()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun drainMainLooperUntil(timeoutMs: Long = 2000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    @Test
    fun applyMusicAndNightProfilesUpdatesOutputAndVolume() = runBlocking {
        repo.ensureSeeded()
        val collectorScope = CoroutineScope(Dispatchers.Unconfined)
        collectorScope.launch { viewModel.uiState.collect {} }

        try {
            val profiles = repo.profiles.first()
            val nightProfile = profiles.first { it.name == "Noche" }
            val musicProfile = profiles.first { it.name == "Música" }

            // Apply Noche -> Headphones at 22%
            viewModel.applyProfile(nightProfile)
            drainMainLooperUntil { viewModel.uiState.value.windowsState?.masterVolume == 22 }
            assertEquals("out_headphones_usb", viewModel.uiState.value.windowsState?.defaultOutput?.id)
            assertEquals(22, viewModel.uiState.value.windowsState?.masterVolume)

            // Apply Música -> Speakers at 65%
            viewModel.applyProfile(musicProfile)
            drainMainLooperUntil { viewModel.uiState.value.windowsState?.masterVolume == 65 }
            assertEquals("out_speakers_realtek", viewModel.uiState.value.windowsState?.defaultOutput?.id)
            assertEquals(65, viewModel.uiState.value.windowsState?.masterVolume)
        } finally {
            collectorScope.cancel()
        }
    }

    @Test
    fun createCustomProfileAndReorderDeckButtonsPersistsInRoom() = runBlocking {
        repo.ensureSeeded()

        val customId = repo.saveProfile(
            ProfileEntity(
                name = "Cine",
                description = "Monitor HDMI al 70%",
                iconKey = DeckIconKey.VIDEO.name,
                colorHex = "#F59E0B",
                targetOutputId = "out_monitor_hdmi",
                targetOutputName = "Monitor 27\" (HDMI Audio)",
                targetVolumePercent = 70
            )
        )
        assertTrue(customId > 0)
        val allProfiles = repo.profiles.first()
        assertTrue(allProfiles.any { it.name == "Cine" && it.targetVolumePercent == 70 })

        // Add and reorder deck buttons
        repo.saveButton(
            DeckButtonEntity(
                title = "Calculadora",
                subtitle = "Abrir app",
                iconKey = DeckIconKey.APPS.name,
                colorHex = "#22D3EE",
                actionType = DeckActionType.LAUNCH_APP.name,
                targetId = "calculator",
                position = 6
            )
        )
        val before = repo.buttons.first()
        val firstTitle = before[0].title
        val secondTitle = before[1].title

        repo.swapButtonPositions(before, 0, 1)
        val after = repo.buttons.first()
        assertEquals(secondTitle, after[0].title)
        assertEquals(firstTitle, after[1].title)
    }
}
