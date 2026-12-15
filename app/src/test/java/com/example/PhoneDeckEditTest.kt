package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DeckLocalRepository
import com.example.data.local.PocketDeckDatabase
import com.example.data.local.toPhoneDeckMetadata
import com.example.model.PhoneDeckEdit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhoneDeckEditTest {
    @Test fun editsAreAtomicPreserveActionsAndDoNotOverwriteLaterChanges() = runBlocking {
        val db = PocketDeckDatabase.createInMemory(ApplicationProvider.getApplicationContext<Application>())
        try {
            val repo = DeckLocalRepository(db.profileDao(), db.deckButtonDao())
            repo.ensureSeeded()
            val originals = repo.currentButtons()
            val before = originals.toPhoneDeckMetadata()
            val after = before.toMutableList().apply {
                val item = removeAt(0)
                add(1, item.copy(title = "Editable", subtitle = "Nueva nota"))
            }
            val edit = PhoneDeckEdit("1", before, after)
            val changed = repo.applyPhoneDeckEdit(edit)
            assertEquals(after, changed.toPhoneDeckMetadata())
            assertEquals(changed, repo.applyPhoneDeckEdit(edit))
            assertEquals(originals[0].targetId, changed[1].targetId)
            assertEquals(originals[0].iconKey, changed[1].iconKey)
            repo.saveButton(changed[1].copy(title = "Cambio local"))
            val local = repo.currentButtons()
            assertNotEquals(after, local.toPhoneDeckMetadata())
            assertEquals(local, repo.applyPhoneDeckEdit(edit))
            val malicious = local.toPhoneDeckMetadata().let { valid ->
                PhoneDeckEdit("2", valid, valid.map { it.copy(kind = "VOLUME_STEP_UP") })
            }
            assertEquals(local, repo.applyPhoneDeckEdit(malicious))
            assertEquals(local, repo.currentButtons())
        } finally {
            db.close()
        }
    }
}
