package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.security.AndroidKeystoreCredentialStore
import com.example.model.PairedPcCredential
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.KeyStoreException
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun encryptedCredentialStorePersistsWithoutPlaintextLeak() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val store = AndroidKeystoreCredentialStore(ctx, "test_aes") { key }
        val fp = "0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF"
        val cred = PairedPcCredential(
            host = "192.168.1.50",
            port = 8443,
            pcName = "DESKTOP-TEST",
            deviceId = "dev-123",
            authToken = "super_secret_bearer_token_9876543210",
            certFingerprintSha256 = fp,
            pairedAtMs = 123456789L
        )
        store.save(cred)

        val rawPrefs = ctx.getSharedPreferences("pocketdeck_secure_vault", Context.MODE_PRIVATE)
        val allValues = rawPrefs.all.values.joinToString()
        assertFalse(allValues.contains("super_secret_bearer_token_9876543210"))

        val loaded = AndroidKeystoreCredentialStore(ctx, "test_aes") { key }.load()
        assertNotNull(loaded)
        assertEquals(cred.authToken, loaded?.authToken)
        assertEquals(cred.certFingerprintSha256, loaded?.certFingerprintSha256)

        val unavailableStore = AndroidKeystoreCredentialStore(ctx, "test_aes") {
            throw KeyStoreException("Test provider unavailable")
        }
        assertThrows(KeyStoreException::class.java) {
            unavailableStore.save(cred.copy(authToken = "replacement-token"))
        }
        assertEquals(cred, store.load())

        store.clear()
        assertEquals(null, store.load())
    }

    @Test
    fun mainDeckControlsAndSimulatedPreviewWorkEndToEnd() {
        composeRule.waitForIdle()

        // Clearly identifies simulated preview mode when no PC is paired yet
        composeRule.onNodeWithTag("simulated_mode_banner").assertIsDisplayed()

        // Play -> Pause toggle reflects confirmed state
        composeRule.onNodeWithTag("media_status_label").assertTextContains("Reproduciendo", substring = true)
        composeRule.onNodeWithTag("media_play_pause_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodes(hasTestTag("media_status_label") and hasText("En pausa", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("media_status_label").assertTextContains("En pausa", substring = true)

        // Scroll to Master Volume console and toggle mute
        composeRule.onNodeWithTag("deck_home_list")
            .performScrollToNode(hasAnyDescendant(hasTestTag("master_mute_button")))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("master_mute_button").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodes(hasTestTag("master_volume_text") and hasText("Silenciado"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("master_volume_text").assertTextContains("Silenciado")

        // Navigate to Profiles tab and verify profiles render
        composeRule.onNodeWithTag("nav_profiles").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("create_profile_fab").assertIsDisplayed()
    }
}
