package com.example

import com.example.model.HomeBlock
import com.example.model.HomeLayout
import com.example.model.HomeLayouts
import com.example.model.defaultHomeOrder
import com.example.model.moveHomeBlock
import com.example.model.normalizeHomeOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLayoutsTest {
    @Test fun normalizesOldOrderWithoutDroppingNewSections() {
        val order = normalizeHomeOrder(listOf("MINI_SONAR", "PHONE_DECK", "MINI_SONAR", "UNKNOWN"))
        assertEquals(listOf(HomeBlock.MINI_SONAR, HomeBlock.PHONE_DECK),
            order.take(2))
        assertEquals(defaultHomeOrder.toSet(), order.toSet())
        assertEquals(defaultHomeOrder.size, order.size)
    }

    @Test fun moveChangesOnlyOrderAndRejectsOutOfBounds() {
        val order = moveHomeBlock(defaultHomeOrder, 4, 0)
        assertEquals(HomeBlock.MINI_SONAR, order.first())
        assertEquals(HomeBlock.NOW_PLAYING, order[1])
        assertEquals(defaultHomeOrder, moveHomeBlock(defaultHomeOrder, 0, -1))
    }

    @Test fun chosenLayoutDoesNotModifyDefaultOrOtherLayouts() {
        val custom = HomeLayout("layout-1", "Juego", defaultHomeOrder.reversed())
        assertEquals(custom.blocks, HomeLayouts(custom.id, listOf(custom)).blocks)
        assertEquals(defaultHomeOrder, HomeLayouts(null, listOf(custom)).blocks)
        assertEquals(defaultHomeOrder, HomeLayouts("missing", listOf(custom)).blocks)
    }
}
