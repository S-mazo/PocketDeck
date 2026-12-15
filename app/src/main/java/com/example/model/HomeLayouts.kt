package com.example.model

enum class HomeBlock(val label: String) {
    NOW_PLAYING("En reproducción"),
    WINDOWS_PADS("Macros de Windows"),
    PHONE_DECK("Mis botones"),
    MASTER_VOLUME("Volumen de Windows"),
    MINI_SONAR("Mini Sonar"),
    FAVORITE_OUTPUTS("Salidas favoritas")
}

internal val defaultHomeOrder = HomeBlock.entries.toList()

internal fun normalizeHomeOrder(names: List<String>): List<HomeBlock> {
    val saved = names.mapNotNull { name -> HomeBlock.entries.firstOrNull { it.name == name } }.distinct()
    return saved + defaultHomeOrder.filterNot(saved::contains)
}

internal fun moveHomeBlock(order: List<HomeBlock>, from: Int, to: Int): List<HomeBlock> {
    if (from !in order.indices || to !in order.indices || from == to) return order
    return order.toMutableList().apply { add(to, removeAt(from)) }
}

internal data class HomeLayout(val id: String, val name: String, val blocks: List<HomeBlock>)

internal data class HomeLayouts(val activeId: String? = null, val saved: List<HomeLayout> = emptyList()) {
    val active: HomeLayout? get() = saved.firstOrNull { it.id == activeId }
    val blocks: List<HomeBlock> get() = active?.blocks ?: defaultHomeOrder
}
