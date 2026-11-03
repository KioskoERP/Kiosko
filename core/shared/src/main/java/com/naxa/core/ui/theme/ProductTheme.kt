package com.naxa.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.naxa.core.R

private val LightCanvas = Color(0xFFF7F8FA)
private val LightSurface = Color(0xFFFFFFFF)
private val DarkCanvas = Color(0xFF111318)
private val DarkSurface = Color(0xFF1B1F26)
private val DarkOutline = Color(0xFF68717E)

@Composable
fun ProductTheme(
    appKey: String,
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val palette = ProductPalettes.get(appKey)
    val useDark = darkTheme ?: palette.defaultDark
    val brandPrimary = palette.primaryHex.toComposeColor()
    val accent = palette.accentHex.toComposeColor()
    // On a dark surface the exact dark brand primary can disappear (notably NAXA Services).
    // The brand token remains unchanged; the Material primary action uses the contrast-safe accent.
    val primary = if (useDark) accessibleLinkColor(DarkCanvas, accent) else brandPrimary
    val tertiary = (palette.tertiaryHex ?: palette.warningHex).toComposeColor()
    val error = palette.alertHex.toComposeColor()
    val scheme = if (useDark) {
        darkColorScheme(
            primary = primary, onPrimary = accessibleForeground(primary),
            secondary = accent, onSecondary = accessibleForeground(accent),
            tertiary = tertiary, onTertiary = accessibleForeground(tertiary),
            error = error, onError = accessibleForeground(error),
            background = DarkCanvas, onBackground = Color(0xFFF5F6F8),
            surface = DarkSurface, onSurface = Color(0xFFF5F6F8),
            outline = DarkOutline,
        )
    } else {
        lightColorScheme(
            primary = primary, onPrimary = accessibleForeground(primary),
            secondary = accent, onSecondary = accessibleForeground(accent),
            tertiary = tertiary, onTertiary = accessibleForeground(tertiary),
            error = error, onError = accessibleForeground(error),
            background = LightCanvas, onBackground = Color(0xFF151922),
            surface = LightSurface, onSurface = Color(0xFF151922),
            outline = Color(0xFF667085),
        )
    }
    // All font files are packaged inside the APK. Poppins is provisioned by the shared
    // module's checksum-pinned Gradle task before Android resource merging; runtime is offline.
    val montserrat = FontFamily(Font(R.font.montserrat_regular, FontWeight.Normal))
    val poppins = FontFamily(Font(R.font.poppins_regular, FontWeight.Normal))
    val nunito = FontFamily(Font(R.font.nunito_regular, FontWeight.Normal))
    val defaults = Typography()
    val typography = defaults.copy(
        displayLarge = defaults.displayLarge.copy(fontFamily = montserrat),
        displayMedium = defaults.displayMedium.copy(fontFamily = montserrat),
        displaySmall = defaults.displaySmall.copy(fontFamily = montserrat),
        headlineLarge = defaults.headlineLarge.copy(fontFamily = montserrat),
        headlineMedium = defaults.headlineMedium.copy(fontFamily = montserrat),
        headlineSmall = defaults.headlineSmall.copy(fontFamily = montserrat),
        titleLarge = defaults.titleLarge.copy(fontFamily = montserrat),
        titleMedium = defaults.titleMedium.copy(fontFamily = poppins),
        titleSmall = defaults.titleSmall.copy(fontFamily = poppins),
        bodyLarge = defaults.bodyLarge.copy(fontFamily = poppins),
        bodyMedium = defaults.bodyMedium.copy(fontFamily = nunito),
        bodySmall = defaults.bodySmall.copy(fontFamily = nunito),
        labelLarge = defaults.labelLarge.copy(fontFamily = poppins),
        labelMedium = defaults.labelMedium.copy(fontFamily = nunito),
        labelSmall = defaults.labelSmall.copy(fontFamily = nunito),
    )
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}

@Composable
fun SemanticStatusColor(kind: SemanticStatusKind): Pair<Color, Color> = when (kind) {
    SemanticStatusKind.SUCCESS -> Color(0xFF197A33) to accessibleForeground(Color(0xFF197A33))
    SemanticStatusKind.ALERT -> Color(0xFFC62828) to accessibleForeground(Color(0xFFC62828))
    SemanticStatusKind.WARNING -> Color(0xFF8F5400) to accessibleForeground(Color(0xFF8F5400))
}

enum class SemanticStatusKind { SUCCESS, ALERT, WARNING }

@Composable
fun KioskoTheme(darkTheme: Boolean? = null, content: @Composable () -> Unit) = ProductTheme("kiosko", darkTheme, content)
@Composable
fun BootikTheme(darkTheme: Boolean? = null, content: @Composable () -> Unit) = ProductTheme("bootik", darkTheme, content)
@Composable
fun ZippleTheme(darkTheme: Boolean? = null, content: @Composable () -> Unit) = ProductTheme("zipple", darkTheme, content)
@Composable
fun NaxaServicesTheme(darkTheme: Boolean? = null, content: @Composable () -> Unit) = ProductTheme("naxa_services", darkTheme, content)
@Composable
fun CotiZTheme(darkTheme: Boolean? = null, content: @Composable () -> Unit) = ProductTheme("cotiz", darkTheme, content)
@Composable
fun LoyableTheme(darkTheme: Boolean? = null, content: @Composable () -> Unit) = ProductTheme("loyable", darkTheme, content)
@Composable
fun NaxaHotelTheme(darkTheme: Boolean? = null, content: @Composable () -> Unit) = ProductTheme("naxa_hotel", darkTheme, content)
