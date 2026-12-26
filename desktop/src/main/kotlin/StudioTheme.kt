package com.lx3.mfilm.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlin.math.roundToInt

/**
 * Reuses the exact CCD-Film DarkroomColors tokens so the desktop studio
 * unmistakably shares the same warm darkroom / amber-brass visual DNA as the original app.
 */
object StudioColors {
    val CanvasBg = DarkroomColors.BgGround              // #0B0B0A warm obsidian
    val PanelBg = DarkroomColors.BgSurface              // #141413 matte darkroom surface
    val PanelAlt = DarkroomColors.BgRaised              // #1C1B19 raised chrome
    val Surface = DarkroomColors.BgCard                 // #171614 darkroom card
    val SurfaceHover = Color(0xFF262420)                // warm lifted hover
    val Border = DarkroomColors.BorderHairline          // #2B2A27
    val BorderStrong = Color(0xFF423F39)                // warm hairline emphasis
    val TextPrimary = DarkroomColors.TextPrimary        // #ECE8E1 warm ivory
    val TextSecondary = DarkroomColors.TextSecondary    // #9B958C warm taupe
    val TextMuted = DarkroomColors.TextMuted            // #6B665E archival muted
    val Accent = DarkroomColors.AmberAccent             // #ECA834 signature darkroom amber
    val AccentSoft = Color(0x2BECA834)                  // soft amber wash
    val AccentDim = DarkroomColors.AmberDim             // #3A2C14
    val OnAccent = Color(0xFF1A1306)                    // rich espresso ink on amber CTA
    val StarGold = DarkroomColors.AmberAccent           // unified brass star amber
    val EditedDot = DarkroomColors.GreenOk              // #4CAF78 analog green
    val Danger = DarkroomColors.RedDot                  // #E0442F Leica red dot
    val DangerSoft = Color(0x29E0442F)
}

fun studioDarkColorScheme() = darkColorScheme(
    primary = StudioColors.Accent,
    onPrimary = StudioColors.OnAccent,
    secondary = StudioColors.Accent,
    onSecondary = StudioColors.OnAccent,
    background = StudioColors.CanvasBg,
    onBackground = StudioColors.TextPrimary,
    surface = StudioColors.PanelBg,
    onSurface = StudioColors.TextPrimary,
    surfaceVariant = StudioColors.Surface,
    onSurfaceVariant = StudioColors.TextSecondary,
    outline = StudioColors.Border,
    error = StudioColors.Danger,
    onError = Color.White
)

@Composable
fun StudioSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    badge: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(0.5.dp, DarkroomColors.BorderSubtle)
            .background(StudioColors.PanelBg)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(StudioColors.PanelAlt)
                .clickable(onClick = onToggle)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = if (expanded) StudioColors.Accent else StudioColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                title,
                color = StudioColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (badge != null) {
                Text(
                    badge,
                    color = StudioColors.Accent,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(StudioColors.AccentDim)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            trailing?.invoke(this)
        }
        if (expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = content
            )
        }
    }
}

@Composable
fun StudioSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    defaultValue: Float = 0f,
    formatValue: (Float) -> String = { v ->
        val pct = (v * 100f).roundToInt()
        if (pct > 0 && range.start < 0f) "+$pct" else "$pct"
    },
    onChange: (Float) -> Unit
) {
    val isDirty = kotlin.math.abs(value - defaultValue) > 0.004f
    val glowDomains = com.lx3.mfilm.ui.screens.LocalAiGlowDomains.current
    val isAiGlowing = com.lx3.mfilm.ai.DarkroomToolCore.domainForSliderLabel(label)?.id?.let { it in glowDomains } == true
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (isAiGlowing) Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0x1E52C48A))
                    .border(0.6.dp, Color(0x8852C48A), RoundedCornerShape(5.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                else Modifier
            )
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    label,
                    color = when {
                        isAiGlowing -> Color(0xFF52C48A)
                        isDirty -> StudioColors.TextPrimary
                        else -> StudioColors.TextSecondary
                    },
                    fontSize = 11.5.sp,
                    fontWeight = if (isDirty || isAiGlowing) FontWeight.Medium else FontWeight.Normal,
                    modifier = Modifier.clickable { onChange(defaultValue) }
                )
                if (isAiGlowing) {
                    Text(
                        "AI",
                        color = Color.Black,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF52C48A))
                            .padding(horizontal = 3.dp, vertical = 0.5.dp)
                    )
                }
            }
            Text(
                formatValue(value),
                color = if (isDirty) StudioColors.Accent else StudioColors.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .clickable { onChange(defaultValue) }
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
        // Slim darkroom brass slider with zero-center tick
        val frac = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val zeroFrac = ((defaultValue - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val activeColor = if (isDirty) StudioColors.Accent else Color(0xFF7B756B)
        val trackBg = StudioColors.SurfaceHover
        val thumbColor = if (isDirty) StudioColors.Accent else StudioColors.TextPrimary
        val currentOnChange by rememberUpdatedState(onChange)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                .pointerInput(range) {
                    detectTapGestures { pos ->
                        val f = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnChange(range.start + f * (range.endInclusive - range.start))
                    }
                }
                .pointerInput(range) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnChange(range.start + f * (range.endInclusive - range.start))
                    }
                }
        ) {
            val cy = size.height / 2f
            val pad = 5.dp.toPx()
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
            val x0 = pad
            val x1 = pad + usableW
            val xZero = pad + usableW * zeroFrac
            val xVal = pad + usableW * frac

            drawLine(trackBg, Offset(x0, cy), Offset(x1, cy), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
            if (range.start < 0f && range.endInclusive > 0f) {
                drawLine(StudioColors.BorderStrong, Offset(xZero, cy - 4.dp.toPx()), Offset(xZero, cy + 4.dp.toPx()), strokeWidth = 1.dp.toPx())
            }
            drawLine(activeColor, Offset(xZero, cy), Offset(xVal, cy), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(StudioColors.CanvasBg, radius = 6.dp.toPx(), center = Offset(xVal, cy))
            drawCircle(thumbColor, radius = 4.5.dp.toPx(), center = Offset(xVal, cy))
        }
    }
}

@Composable
fun StudioToolbarButton(
    icon: ImageVector,
    label: String? = null,
    enabled: Boolean = true,
    active: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val bg = when {
        active -> StudioColors.AccentDim
        danger && enabled -> StudioColors.DangerSoft
        else -> Color.Transparent
    }
    val fg = when {
        !enabled -> StudioColors.TextMuted.copy(alpha = 0.7f)
        danger -> StudioColors.Danger
        active -> StudioColors.Accent
        else -> StudioColors.TextPrimary
    }
    Row(
        Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) StudioColors.Accent.copy(alpha = 0.55f) else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (label != null) 8.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(15.dp))
        if (label != null) {
            Text(label, color = fg, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
fun StudioPillButton(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 8.dp,
    onClick: () -> Unit
) {
    Box(
        modifier
            .height(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) StudioColors.AccentDim else StudioColors.Surface)
            .border(
                1.dp,
                if (selected) StudioColors.Accent.copy(alpha = 0.72f) else StudioColors.Border,
                RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (selected) StudioColors.Accent else StudioColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
fun StarRatingRow(
    rating: Int,
    starSize: Dp = 13.dp,
    allowClearSame: Boolean = true,
    onRate: (Int) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        for (i in 1..4) {
            val filled = i <= rating
            Icon(
                if (filled) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                contentDescription = "${i}星",
                tint = if (filled) StudioColors.StarGold else StudioColors.TextMuted.copy(alpha = 0.72f),
                modifier = Modifier
                    .size(starSize)
                    .clickable {
                        onRate(if (allowClearSame && rating == i) 0 else i)
                    }
            )
        }
    }
}

@Composable
fun StudioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(StudioColors.CanvasBg)
            .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = StudioColors.TextMuted, fontSize = 11.5.sp, maxLines = 1)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = StudioColors.TextPrimary, fontSize = 11.5.sp),
            cursorBrush = SolidColor(StudioColors.Accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
