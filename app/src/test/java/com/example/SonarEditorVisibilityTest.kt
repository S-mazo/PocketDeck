package com.example

import com.example.model.DeckActionType
import com.example.model.HomeBlock
import com.example.model.visibleDeckActions
import com.example.model.visibleHomeBlocks
import com.example.model.moveHomeBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SonarEditorVisibilityTest {
    @Test fun hiddenBlockSurvivesEditingAndReturnsWhenChannelsReturn() {
        val saved = listOf(HomeBlock.NOW_PLAYING, HomeBlock.MINI_SONAR, HomeBlock.MASTER_VOLUME)
        val visible = visibleHomeBlocks(saved, false)
        assertEquals(listOf(HomeBlock.NOW_PLAYING, HomeBlock.MASTER_VOLUME), visible)
        val moved = moveHomeBlock(saved, saved.indexOf(visible[1]), saved.indexOf(visible[0]))
        assertTrue(HomeBlock.MINI_SONAR in moved)
        assertEquals(moved, visibleHomeBlocks(moved, true))
        assertEquals(saved, visibleHomeBlocks(saved, true))
    }

    @Test fun editorKeepsWindowsActionsAndRestoresSonarWhenRoutingReturns() {
        val offline = visibleDeckActions(false, true)
        assertTrue(DeckActionType.SWITCH_WINDOWS_OUTPUT in offline)
        assertTrue(DeckActionType.SWITCH_OUTPUT in offline)
        assertFalse(DeckActionType.SWITCH_SONAR_OUTPUT in offline)
        assertTrue(DeckActionType.SWITCH_SONAR_OUTPUT in visibleDeckActions(true, true))
        assertFalse(DeckActionType.SWITCH_OUTPUT in visibleDeckActions(true, false))
    }
}
