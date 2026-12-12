package com.mkx.hrttracker.model.home

/** The configurable home-screen cards. Enum name is the persisted token. */
enum class HomeCardType {
    LOW_STOCK,
    E2_HERO,
    E2_CHART,
    PATCH,
    ANTIANDROGEN,
    TIMELINE,
}

/** Default order matches today's hard-coded home layout. */
val DEFAULT_HOME_CARD_ORDER: List<HomeCardType> = listOf(
    HomeCardType.LOW_STOCK,
    HomeCardType.E2_HERO,
    HomeCardType.E2_CHART,
    HomeCardType.PATCH,
    HomeCardType.ANTIANDROGEN,
    HomeCardType.TIMELINE,
)

/**
 * Whether Home's layout lets the card be hidden: not the Patch card, where a removal reminder's
 * tap lands. It shows only while a patch is on or just came off.
 */
val HomeCardType.canHide: Boolean
    get() = this != HomeCardType.PATCH

/** Persisted home-card preferences: display [order] plus the [hidden] set. */
data class HomeCardLayout(
    val order: List<HomeCardType> = DEFAULT_HOME_CARD_ORDER,
    val hidden: Set<HomeCardType> = emptySet(),
) {
    companion object {
        /**
         * Single tolerant decoder shared by the DataStore flow and backup restore:
         * - unknown names are ignored (forward/back compat),
         * - duplicate order entries are de-duped by first occurrence,
         * - an enum value missing from [orderNames] goes right before the next card that follows it
         *   in [DEFAULT_HOME_CARD_ORDER] (a new card type lands where the default puts it), or at
         *   the end when none follows,
         * - unknown hidden names are ignored, and so is a card that can't be hidden ([canHide]).
         */
        fun decode(orderNames: List<String>, hiddenNames: Collection<String>): HomeCardLayout {
            val order = orderNames.mapNotNull { it.toHomeCardTypeOrNull() }.distinct().toMutableList()
            // Last first, so each one's follower is already placed.
            DEFAULT_HOME_CARD_ORDER.asReversed().filter { it !in order }.forEach { missing ->
                val follower = DEFAULT_HOME_CARD_ORDER
                    .drop(DEFAULT_HOME_CARD_ORDER.indexOf(missing) + 1)
                    .firstOrNull { it in order }
                order.add(follower?.let(order::indexOf) ?: order.size, missing)
            }
            val hidden = hiddenNames.mapNotNull { it.toHomeCardTypeOrNull() }.filterTo(mutableSetOf()) { it.canHide }
            return HomeCardLayout(order = order, hidden = hidden)
        }

        private fun String.toHomeCardTypeOrNull(): HomeCardType? =
            runCatching { HomeCardType.valueOf(this) }.getOrNull()
    }
}
