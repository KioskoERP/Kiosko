package com.naxa.core.ui.theme

import androidx.compose.ui.graphics.Color

/** Exact brand colors specified by Prompt 0.9. */
data class ProductPalette(
    val primaryHex: Long,
    val accentHex: Long,
    val successHex: Long = 0xFF197A33,
    val alertHex: Long = 0xFFC62828,
    val warningHex: Long = 0xFF8F5400,
    val tertiaryHex: Long? = null,
    val quaternaryHex: Long? = null,
    val defaultDark: Boolean = false,
)

object ProductPalettes {
    val all: Map<String, ProductPalette> = mapOf(
        "kiosko" to ProductPalette(0xFF0D2E57, 0xFF89B255),
        "bootik" to ProductPalette(0xFF052163, 0xFFFC7820),
        "zipple" to ProductPalette(0xFF0E224D, 0xFFF56202),
        "naxa_services" to ProductPalette(0xFF111111, 0xFFDD3A33, defaultDark = true),
        "cotiz" to ProductPalette(0xFF012952, 0xFF018A44, tertiaryHex = 0xFFD81224, quaternaryHex = 0xFFFDCC1D),
        "loyable" to ProductPalette(0xFF002C98, 0xFFFD6213),
        "naxa_hotel" to ProductPalette(0xFF2058F4, 0xFFFDA601),
    )

    fun get(appKey: String): ProductPalette = requireNotNull(all[appKey.lowercase()]) {
        "Unknown Kiosko app key: $appKey"
    }
}

fun Long.toComposeColor(): Color = Color(this)

/** WCAG 2.1 contrast helper: always chooses the stronger of black and white. */
fun accessibleForeground(background: Color): Color {
    val luminance = background.relativeLuminance()
    val blackContrast = (luminance + 0.05f) / 0.05f
    val whiteContrast = 1.05f / (luminance + 0.05f)
    return if (whiteContrast >= blackContrast) Color.White else Color.Black
}

private fun Color.relativeLuminance(): Float {
    fun linear(component: Float): Float = if (component <= 0.04045f) component / 12.92f
        else Math.pow(((component + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    return 0.2126f * linear(red) + 0.7152f * linear(green) + 0.0722f * linear(blue)
}

/** Contrast-safe brand text for links and small labels on light/dark surfaces. */
fun accessibleLinkColor(background: Color, preferred: Color): Color {
    fun contrast(a: Color, b: Color): Float {
        val la = a.relativeLuminance()
        val lb = b.relativeLuminance()
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }
    if (contrast(background, preferred) >= 4.5f) return preferred
    val toward = if (background.relativeLuminance() > 0.5f) 0f else 1f
    var candidate = preferred
    repeat(24) {
        candidate = if (toward == 0f) Color(candidate.red * 0.88f, candidate.green * 0.88f, candidate.blue * 0.88f)
            else Color(candidate.red + (1f - candidate.red) * 0.12f,
                candidate.green + (1f - candidate.green) * 0.12f,
                candidate.blue + (1f - candidate.blue) * 0.12f)
        if (contrast(background, candidate) >= 4.5f) return candidate
    }
    return accessibleForeground(background)
}

fun ProductPalette.additionalAccents(): List<Color> =
    listOfNotNull(tertiaryHex?.toComposeColor(), quaternaryHex?.toComposeColor())
