package com.mkx.hrttracker.model.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeCardLayoutTest {

    @Test
    fun `decode of empty input yields default order and no hidden`() {
        val layout = HomeCardLayout.decode(orderNames = emptyList(), hiddenNames = emptyList())
        assertEquals(DEFAULT_HOME_CARD_ORDER, layout.order)
        assertEquals(emptySet<HomeCardType>(), layout.hidden)
    }

    @Test
    fun `decode preserves stored order and hidden set round-trip`() {
        val storedOrder = listOf("TIMELINE", "E2_CHART", "E2_HERO", "PATCH", "ANTIANDROGEN", "LOW_STOCK")
        val layout = HomeCardLayout.decode(storedOrder, listOf("E2_CHART", "TIMELINE"))
        assertEquals(
            listOf(
                HomeCardType.TIMELINE,
                HomeCardType.E2_CHART,
                HomeCardType.E2_HERO,
                HomeCardType.PATCH,
                HomeCardType.ANTIANDROGEN,
                HomeCardType.LOW_STOCK,
            ),
            layout.order,
        )
        assertEquals(setOf(HomeCardType.E2_CHART, HomeCardType.TIMELINE), layout.hidden)
    }

    @Test
    fun `the Patch card can't be hidden, and a stored hidden one shows`() {
        assertEquals(listOf(HomeCardType.PATCH), HomeCardType.entries.filterNot { it.canHide })
        val layout = HomeCardLayout.decode(emptyList(), listOf("PATCH", "TIMELINE"))
        assertEquals(setOf(HomeCardType.TIMELINE), layout.hidden)
    }

    @Test
    fun `decode puts each missing card before the next one the default order puts after it`() {
        // Only two stored: the others go before the card that follows them by default.
        val layout = HomeCardLayout.decode(listOf("TIMELINE", "E2_HERO"), emptyList())
        assertEquals(
            listOf(
                HomeCardType.E2_CHART,
                HomeCardType.PATCH,
                HomeCardType.ANTIANDROGEN,
                HomeCardType.TIMELINE,
                HomeCardType.LOW_STOCK,
                HomeCardType.E2_HERO,
            ),
            layout.order,
        )
    }

    @Test
    fun `a layout saved before the patch card gets it right before the antiandrogen card`() {
        val layout = HomeCardLayout.decode(
            orderNames = listOf("TIMELINE", "ANTIANDROGEN", "E2_HERO", "LOW_STOCK", "E2_CHART"),
            hiddenNames = listOf("TIMELINE"),
        )
        assertEquals(
            listOf(
                HomeCardType.TIMELINE,
                HomeCardType.PATCH,
                HomeCardType.ANTIANDROGEN,
                HomeCardType.E2_HERO,
                HomeCardType.LOW_STOCK,
                HomeCardType.E2_CHART,
            ),
            layout.order,
        )
        assertEquals(setOf(HomeCardType.TIMELINE), layout.hidden)
    }

    @Test
    fun `decode ignores unknown names in order and hidden`() {
        val layout = HomeCardLayout.decode(
            orderNames = listOf("E2_HERO", "GHOST_CARD", "LOW_STOCK"),
            hiddenNames = listOf("LOW_STOCK", "NOT_A_CARD"),
        )
        // Unknown order name dropped, the rest placed by the default order.
        assertEquals(
            listOf(
                HomeCardType.E2_HERO,
                HomeCardType.LOW_STOCK,
                HomeCardType.E2_CHART,
                HomeCardType.PATCH,
                HomeCardType.ANTIANDROGEN,
                HomeCardType.TIMELINE,
            ),
            layout.order,
        )
        assertEquals(setOf(HomeCardType.LOW_STOCK), layout.hidden)
    }

    @Test
    fun `decode de-dupes duplicate order entries by first occurrence`() {
        val layout = HomeCardLayout.decode(
            orderNames = listOf("E2_HERO", "E2_HERO", "LOW_STOCK", "LOW_STOCK"),
            hiddenNames = emptyList(),
        )
        assertEquals(
            listOf(
                HomeCardType.E2_HERO,
                HomeCardType.LOW_STOCK,
                HomeCardType.E2_CHART,
                HomeCardType.PATCH,
                HomeCardType.ANTIANDROGEN,
                HomeCardType.TIMELINE,
            ),
            layout.order,
        )
    }
}
