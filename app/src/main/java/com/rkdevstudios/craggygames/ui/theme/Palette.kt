package com.rkdevstudios.craggygames.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Centralized design tokens for the Craggy Games "premium dark neon" theme.
 *
 * These are the exact values from the reference design - do not substitute
 * Material defaults. All UI colors should come from here (or from the
 * MaterialTheme mapping in Theme.kt, which is built from these).
 */
object Palette {
    /** App background: deep navy blue-black. */
    val Background = Color(0xFF0A0F1E)

    /** Card / sheet / bar surfaces. */
    val Surface = Color(0xFF111827)

    /** Chips, pills, secondary surfaces. */
    val ChipDark = Color(0xFF1F2937)

    /** Primary neon blue (glow, selected states, See All, active nav). */
    val PrimaryBlue = Color(0xFF00D0FF)

    /** Primary neon purple (gradient partner, glows). */
    val PrimaryPurple = Color(0xFFA855F7)

    /** Small pink/magenta accent (dots, favorite hearts). */
    val AccentPink = Color(0xFFEC4899)

    /** Primary text. */
    val TextPrimary = Color(0xFFFFFFFF)

    /** Muted blue-gray secondary text. */
    val TextSecondary = Color(0xFFA0A7B8)

    /** Warm star accent for the Featured section header. */
    val StarAmber = Color(0xFFFFB020)

    /** Fire accent for the Popular Now section header. */
    val FireOrange = Color(0xFFFF6A3D)

    /** The signature blue -> purple gradient used across the UI. */
    val BluePurple = listOf(PrimaryBlue, PrimaryPurple)

    /** Title gradient for "Games": cyan -> blue -> purple. */
    val TitleGradient = listOf(Color(0xFF7DE8FF), PrimaryBlue, PrimaryPurple)

    /** Subtle top-to-bottom background wash (base layer). */
    val BackgroundWash = listOf(Color(0xFF0A0F1E), Color(0xFF0C1328), Color(0xFF0A0F1E))

    // ---- Category pill palette (Popular Now cards) -------------------------

    /** Curated gradients for well-known categories; unmapped ones rotate deterministically. */
    private val curated = mapOf(
        "sports" to listOf(Color(0xFF22C55E), Color(0xFF15803D)),
        "arcade" to listOf(Color(0xFFA855F7), Color(0xFF7C3AED)),
        "puzzle" to listOf(Color(0xFF00D0FF), Color(0xFF2563EB)),
        "action" to listOf(Color(0xFFF43F5E), Color(0xFFBE123C)),
        "racing" to listOf(Color(0xFFFB923C), Color(0xFFEA580C)),
        "driving" to listOf(Color(0xFFFB923C), Color(0xFFEA580C)),
        ".io" to listOf(Color(0xFF22D3EE), Color(0xFF0EA5E9)),
        "adventure" to listOf(Color(0xFF34D399), Color(0xFF059669)),
        "shooting" to listOf(Color(0xFFEF4444), Color(0xFFB91C1C)),
        "card" to listOf(Color(0xFF2DD4BF), Color(0xFF0D9488)),
        "board" to listOf(Color(0xFFFBBF24), Color(0xFFD97706)),
        "beauty" to listOf(Color(0xFFEC4899), Color(0xFFBE185D)),
        "girls" to listOf(Color(0xFFEC4899), Color(0xFFBE185D)),
        "hypercasual" to listOf(Color(0xFF60A5FA), Color(0xFF7C3AED)),
        "puzzles" to listOf(Color(0xFF00D0FF), Color(0xFF2563EB)),
    )

    private val rotation = listOf(
        listOf(Color(0xFF00D0FF), Color(0xFF2563EB)),
        listOf(Color(0xFFA855F7), Color(0xFF6D28D9)),
        listOf(Color(0xFFEC4899), Color(0xFF9D174D)),
        listOf(Color(0xFF22D3EE), Color(0xFF0E7490)),
        listOf(Color(0xFF34D399), Color(0xFF047857)),
        listOf(Color(0xFFFBBF24), Color(0xFFB45309)),
    )

    /**
     * Gradient for a category pill. Stable per category name (hash-based
     * rotation for unmapped ones), so a game's pill never changes color
     * between recompositions.
     */
    fun categoryGradient(category: String): List<Color> {
        if (category.isBlank()) return listOf(ChipDark, ChipDark)
        curated[category.trim().lowercase()]?.let { return it }
        val idx = (category.hashCode() % rotation.size + rotation.size) % rotation.size
        return rotation[idx]
    }
}
