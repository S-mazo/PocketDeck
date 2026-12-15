package com.example.model

enum class FavoriteOutputSlot(val defaultSonar: SonarChannel) {
    A(SonarChannel.CHAT),
    B(SonarChannel.GAMING),
    C(SonarChannel.MEDIA)
}

data class FavoriteOutput(
    val slot: FavoriteOutputSlot,
    val selectedId: String?,
    val output: AudioOutputDevice?
)

fun AudioOutputDevice.sonarChannel(): SonarChannel? {
    val label = name.trim().lowercase()
    val prefix = "steelseries sonar - "
    if (!label.startsWith(prefix)) return null
    return when (label.removePrefix(prefix).substringBefore(" (").trim()) {
        "chat" -> SonarChannel.CHAT
        "gaming", "game" -> SonarChannel.GAMING
        "media" -> SonarChannel.MEDIA
        "aux" -> SonarChannel.AUX
        else -> null
    }
}

fun ThemeSettings.resolveFavoriteOutputs(outputs: List<AudioOutputDevice>): List<FavoriteOutput> {
    val chosen = mapOf(
        FavoriteOutputSlot.A to favoriteOutputAId,
        FavoriteOutputSlot.B to favoriteOutputBId,
        FavoriteOutputSlot.C to favoriteOutputCId
    )
    // Reserve explicit choices first, even if those outputs are currently unavailable.
    val used = chosen.values.filterNotNull().toMutableSet()
    val active = outputs.filter { it.available }
    val automatic = mutableMapOf<FavoriteOutputSlot, AudioOutputDevice>()
    // Reserve each preferred Sonar endpoint before any generic fallback uses it.
    for (slot in FavoriteOutputSlot.entries) {
        if (chosen[slot] != null) continue
        active.firstOrNull { it.id !in used && it.sonarChannel() == slot.defaultSonar }?.let {
            automatic[slot] = it
            used.add(it.id)
        }
    }
    return FavoriteOutputSlot.entries.map { slot ->
        val id = chosen[slot]
        val output = if (id != null) outputs.firstOrNull { it.id == id } else {
            automatic[slot] ?: active.firstOrNull { it.id !in used }?.also { used.add(it.id) }
        }
        FavoriteOutput(slot, id, output)
    }
}
