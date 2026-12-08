package com.clarify.evidence.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * The workbench palette: low-glare graphite panels around a near-black viewer, with a single blue
 * accent and thin rules. A neutral surround is the right thing to have around an image you are
 * judging for brightness and colour.
 */
object Workbench {
    val Window = Color(0xFF171A1E)
    val Chrome = Color(0xFF1D2126)
    val Ribbon = Color(0xFF23282E)
    val Panel = Color(0xFF1F2429)
    val PanelRaised = Color(0xFF272D34)
    val Row = Color(0xFF2B3239)
    val RowSelected = Color(0xFF1B3550)
    val Viewer = Color(0xFF0B0D10)
    val Border = Color(0xFF343C45)
    val BorderStrong = Color(0xFF47525E)
    val Text = Color(0xFFE8EDF3)
    val Muted = Color(0xFF97A3B0)
    val Faint = Color(0xFF8F9BA8)
    val Accent = Color(0xFF4DA3FF)
    val AccentDeep = Color(0xFF1C3B5A)
    val Warning = Color(0xFFE3B341)
    val Danger = Color(0xFFE06C75)
    val Good = Color(0xFF63C187)
    val Tag = Color(0xFF333B44)
    val Monospace = FontFamily.Monospace
}

private val WorkbenchScheme = darkColorScheme(
    primary = Workbench.Accent,
    onPrimary = Color(0xFF06131F),
    primaryContainer = Workbench.AccentDeep,
    onPrimaryContainer = Color(0xFFD9E9FF),
    secondary = Workbench.Muted,
    onSecondary = Color(0xFF101417),
    background = Workbench.Window,
    onBackground = Workbench.Text,
    surface = Workbench.Panel,
    onSurface = Workbench.Text,
    surfaceVariant = Workbench.PanelRaised,
    onSurfaceVariant = Workbench.Muted,
    outline = Workbench.Border,
    error = Workbench.Danger,
    onError = Color(0xFF1B0A0B)
)

private val WorkbenchTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = Workbench.Text
    ),
    titleMedium = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = Workbench.Text
    ),
    titleSmall = TextStyle(
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = Workbench.Text
    ),
    bodyLarge = TextStyle(fontSize = 13.sp, color = Workbench.Text),
    bodyMedium = TextStyle(fontSize = 12.sp, color = Workbench.Text),
    bodySmall = TextStyle(fontSize = 10.5.sp, color = Workbench.Muted),
    labelLarge = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 9.5.sp, letterSpacing = 0.6.sp),
    labelSmall = TextStyle(fontSize = 8.5.sp, letterSpacing = 0.8.sp)
)

@Composable
fun ClarifyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WorkbenchScheme,
        typography = WorkbenchTypography,
        content = content
    )
}

/** A compact panel title strip, used above the filter library, settings and history. */
@Composable
fun PanelHeader(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .background(Workbench.Chrome)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            fontSize = 8.5.sp,
            letterSpacing = 0.9.sp,
            fontWeight = FontWeight.Medium,
            color = Workbench.Muted,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        content()
    }
}

/** A ribbon button: line icon above a tiny caption. */
@Composable
fun ToolButton(
    glyph: WbGlyph,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    active: Boolean = false,
    accent: Boolean = false,
    modifier: Modifier = Modifier
) {
    val tint = when {
        !enabled -> Workbench.Faint
        active || accent -> Workbench.Accent
        else -> Workbench.Text
    }
    Column(
        modifier = modifier
            .width(58.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(if (active) Workbench.AccentDeep else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        WbIcon(glyph = glyph, size = 18.dp, tint = tint)
        Spacer(Modifier.height(3.dp))
        Text(
            text = label.uppercase(),
            fontSize = 8.sp,
            letterSpacing = 0.3.sp,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** A small square checkbox, so chain rows stay dense. */
@Composable
fun TinyCheck(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(if (checked) Workbench.Accent else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (checked) Workbench.Accent else Workbench.BorderStrong,
                shape = RoundedCornerShape(2.dp)
            )
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onChange
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Text(
                text = "✓",
                fontSize = 12.sp,
                lineHeight = 12.sp,
                color = Color(0xFF07131F),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text.uppercase(),
            fontSize = 9.sp,
            letterSpacing = 0.9.sp,
            fontWeight = FontWeight.Medium,
            color = Workbench.Muted,
            modifier = Modifier.weight(1f)
        )
        trailing?.let {
            Text(it, fontSize = 9.sp, fontFamily = Workbench.Monospace, color = Workbench.Faint)
        }
    }
}

@Composable
fun SmallAction(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tone: Color = Workbench.Muted,
    modifier: Modifier = Modifier
) {
    Text(
        text = label.uppercase(),
        fontSize = 9.sp,
        letterSpacing = 0.6.sp,
        fontWeight = FontWeight.Medium,
        color = if (enabled) tone else Workbench.Faint,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp)
    )
}

@Composable
fun WbTag(text: String, tint: Color, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        fontSize = 7.5.sp,
        letterSpacing = 0.5.sp,
        fontWeight = FontWeight.Medium,
        color = tint,
        maxLines = 1,
        modifier = modifier
            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(2.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp)
    )
}

@Composable
fun Hairline(color: Color = Workbench.Border, modifier: Modifier = Modifier) {
    HorizontalDivider(modifier = modifier.fillMaxWidth(), thickness = 1.dp, color = color)
}

/** The thin message strip that sits along the bottom of the workspace and the browser. */
@Composable
fun StatusStrip(left: String, right: String, tone: Color = Workbench.Muted) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .background(Color(0xFF14171A))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(tone)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = left,
            fontSize = 8.5.sp,
            fontFamily = Workbench.Monospace,
            color = Workbench.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = right,
            fontSize = 8.5.sp,
            fontFamily = Workbench.Monospace,
            color = Workbench.Faint,
            maxLines = 1
        )
    }
}

/** A filled action for empty states and first-run screens. */
@Composable
fun WorkbenchButton(
    label: String,
    glyph: WbGlyph,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(if (enabled) Workbench.Accent else Workbench.Border)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WbIcon(glyph = glyph, size = 15.dp, tint = if (enabled) Color(0xFF06131F) else Workbench.Faint)
        Spacer(Modifier.width(7.dp))
        Text(
            text = label.uppercase(),
            fontSize = 9.5.sp,
            letterSpacing = 0.8.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) Color(0xFF06131F) else Workbench.Faint
        )
    }
}

/** A vertical rule that separates ribbon groups. */
@Composable
fun RibbonDivider() {
    Spacer(Modifier.width(3.dp))
    Box(Modifier.width(1.dp).height(34.dp).background(Workbench.Border))
    Spacer(Modifier.width(3.dp))
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.2f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.1f kB", bytes / 1_000.0)
    else -> "$bytes B"
}

/** Formats milliseconds as a FIVE-style timecode: 00:12.480. */
fun timecode(millis: Long): String {
    val safe = millis.coerceAtLeast(0L)
    val minutes = safe / 60_000
    val seconds = (safe % 60_000) / 1000.0
    return String.format(Locale.US, "%02d:%06.3f", minutes, seconds)
}

@Composable
fun EmptyHint(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            title.uppercase(),
            fontSize = 9.sp,
            letterSpacing = 1.2.sp,
            color = Workbench.Muted
        )
        Spacer(Modifier.height(6.dp))
        Text(
            body,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = Workbench.Faint,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}
