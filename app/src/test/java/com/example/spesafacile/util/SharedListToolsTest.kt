package com.example.spesafacile.util

import com.example.spesafacile.data.model.ShoppingItem
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedListToolsTest {
    @Test fun parsesWhatsAppText() {
        val items = SharedListTools.parseText("Supermercato: Coop\nlatte 1 l, pane 2\n2 kg pomodori")
        assertEquals(listOf("Latte", "Pane", "Pomodori"), items.map { it.name })
        assertEquals("Coop", SharedListTools.storeFromText("Supermercato: Coop\nlatte"))
    }
    @Test fun diffNames() {
        val diff = SharedListTools.diff(
            listOf(ShoppingItem(listId = 1, name = "Latte"), ShoppingItem(listId = 1, name = "Pane")),
            listOf(ShoppingItem(listId = 0, name = "latte", quantity = 2.0), ShoppingItem(listId = 0, name = "Uova"))
        )
        assertEquals(listOf("Uova"), diff.added); assertEquals(listOf("Pane"), diff.removed); assertEquals(listOf("latte"), diff.changed)
    }
}
