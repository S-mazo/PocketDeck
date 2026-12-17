package com.example.model

/** Sonar can report channel volumes independently of physical output routing. */
internal fun WindowsStateSnapshot?.hasSonarChannels(): Boolean =
    this?.sonarChannels?.isNotEmpty() == true

internal fun WindowsStateSnapshot?.hasSonarRouting(): Boolean =
    this?.sonarRouting?.let { routing ->
        routing.devices.isNotEmpty() &&
            routing.outputs.keys.any { it in setOf("gaming", "chat", "media", "aux") }
    } == true

internal fun WindowsStateSnapshot?.hasSonar(): Boolean = hasSonarChannels() || hasSonarRouting()

internal fun visibleHomeBlocks(blocks: List<HomeBlock>, sonarChannelsAvailable: Boolean): List<HomeBlock> =
    blocks.filter { it != HomeBlock.MINI_SONAR || sonarChannelsAvailable }

internal fun visibleDeckActions(sonarRoutingAvailable: Boolean, legacySelected: Boolean): List<DeckActionType> =
    DeckActionType.entries.filter {
        (it != DeckActionType.SWITCH_SONAR_OUTPUT || sonarRoutingAvailable) &&
            (it != DeckActionType.SWITCH_OUTPUT || legacySelected)
    }
