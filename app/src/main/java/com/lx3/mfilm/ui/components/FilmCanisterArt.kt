package com.lx3.mfilm.ui.components

import com.lx3.mfilm.platform.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.produceState
import coil3.compose.AsyncImage
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Renders the studio-photographed 35mm film canister WebP asset asynchronously via Coil 3
 * (eliminates main-thread BitmapFactory decoding & unbounded CanisterBitmapCache).
 */
@Composable
private fun loadCanisterBytes(context: Context, key: String, isCcd: Boolean): ByteArray? {
    val bytes by produceState<ByteArray?>(initialValue = null, key, isCcd) {
        value = if (isCcd) null else withContext(Dispatchers.IO) {
            runCatching { context.assets.open("canisters/$key.webp").use { it.readBytes() } }.getOrNull()
        }
    }
    return bytes
}

/**
 * Tactile spring-physics bounce modifier for buttons & interactive cards.
 */
fun Modifier.springBounceClick(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "bounce_scale"
    )
    val haptic = LocalHapticFeedback.current
    this
        .graphicsLayer(scaleX = scale, scaleY = scale)
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
        )
}

/**
 * Renders the studio-photographed 35mm film canister WebP asset with a soft darkroom floor shadow.
 */
@Composable
fun FilmCanisterPhoto(
    stock: FilmStock,
    modifier: Modifier = Modifier.size(92.dp)
) {
    val context = platformContext()
    val canisterBytes = loadCanisterBytes(context, stock.key, stock.isCcd)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (!stock.isCcd && canisterBytes != null) {
            AsyncImage(
                model = canisterBytes,
                contentDescription = stock.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.matchParentSize()
            )
        } else if (stock.isCcd) {
            // Skeuomorphic retro compact digital CCD camera body
            Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    // Shutter button on top-right
                    drawRoundRect(
                        color = Color(0xFFD4CFC7),
                        topLeft = Offset(w * 0.68f, h * 0.17f),
                        size = Size(w * 0.16f, h * 0.08f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                    // Metallic compact camera body
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                stock.canisterBg.copy(alpha = 0.96f),
                                stock.canisterBg.copy(alpha = 0.78f)
                            )
                        ),
                        topLeft = Offset(w * 0.08f, h * 0.23f),
                        size = Size(w * 0.84f, h * 0.56f),
                        cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
                    )
                    // Subtle grip stripe on left
                    drawRoundRect(
                        color = stock.canisterStripe.copy(alpha = 0.85f),
                        topLeft = Offset(w * 0.08f, h * 0.23f),
                        size = Size(w * 0.16f, h * 0.56f),
                        cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
                    )
                    // Flash window (top-left of front face)
                    drawRoundRect(
                        color = Color(0xFFF2EFE6),
                        topLeft = Offset(w * 0.29f, h * 0.30f),
                        size = Size(w * 0.17f, h * 0.08f),
                        cornerRadius = CornerRadius(3f, 3f)
                    )
                    // Lens barrel outer metallic ring
                    val cx = w * 0.57f
                    val cy = h * 0.54f
                    val rOuter = w * 0.22f
                    drawCircle(color = Color(0xFF1A1A1A), radius = rOuter, center = Offset(cx, cy))
                    drawCircle(color = stock.accentColor, radius = rOuter * 0.88f, center = Offset(cx, cy), style = Stroke(width = 2.2f))
                    // Inner glass element with subtle blue-violet coating glint
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF334B6B), Color(0xFF10151C), Color(0xFF07080A)),
                            center = Offset(cx - rOuter * 0.22f, cy - rOuter * 0.22f),
                            radius = rOuter * 0.85f
                        ),
                        radius = rOuter * 0.66f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(color = Color.White.copy(alpha = 0.55f), radius = rOuter * 0.14f, center = Offset(cx - rOuter * 0.24f, cy - rOuter * 0.24f))
                }
                Text(
                    text = stock.codeLabel.substringBefore(' '),
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        } else {
            // Stylized 35mm metal film canister for newly added stocks without a studio WebP yet
            Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    // Top spool knob
                    drawRoundRect(
                        color = Color(0xFF242321),
                        topLeft = Offset(w * 0.36f, h * 0.06f),
                        size = Size(w * 0.28f, h * 0.11f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                    // Top & bottom metal caps
                    drawRoundRect(
                        color = Color(0xFF1A1918),
                        topLeft = Offset(w * 0.18f, h * 0.15f),
                        size = Size(w * 0.64f, h * 0.08f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                    drawRoundRect(
                        color = Color(0xFF1A1918),
                        topLeft = Offset(w * 0.18f, h * 0.84f),
                        size = Size(w * 0.64f, h * 0.08f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                    // Cylindrical canister body with subtle metallic shading
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                stock.canisterBg.copy(alpha = 0.78f),
                                stock.canisterBg,
                                stock.canisterBg.copy(alpha = 0.70f)
                            )
                        ),
                        topLeft = Offset(w * 0.20f, h * 0.22f),
                        size = Size(w * 0.60f, h * 0.63f)
                    )
                    // Accent brand stripe
                    drawRect(
                        color = stock.canisterStripe,
                        topLeft = Offset(w * 0.20f, h * 0.64f),
                        size = Size(w * 0.60f, h * 0.13f)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stock.brand.take(6),
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = stock.isoLabel,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

/**
 * Tactile large-scale 35mm film canister snapping wheel.
 * - No redundant bottom photo thumbnails!
 * - Large studio-photographed canisters snap smoothly to the center reticle with spring physics.
 * - Rolling left/right fires mechanical haptic detents and live-updates the main photo above.
 */
@Composable
fun SkeuomorphicFilmWheel(
    stocks: List<FilmStock>,
    selectedFilmIndex: Int,
    favoriteFilmKeys: Set<String>,
    onSelectFilm: (Int) -> Unit,
    onToggleFavorite: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    if (stocks.isEmpty()) return

    val initialListIdx = remember(stocks) {
        stocks.indexOfFirst { it.index == selectedFilmIndex }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialListIdx)
    val snapBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val itemWidthDp = if (compact) 86.dp else 98.dp
    val canisterSizeDp = if (compact) 78.dp else 94.dp

    // Detect which canister is currently centered in the wheel
    val centeredListIndex by remember(stocks) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return@derivedStateOf -1
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            visible.minByOrNull { item ->
                abs((item.offset + item.size / 2) - viewportCenter)
            }?.index ?: -1
        }
    }

    // Live-switch film & fire tactile click ONLY when user is actively scrolling the wheel
    LaunchedEffect(centeredListIndex, listState.isScrollInProgress, stocks) {
        if (listState.isScrollInProgress && centeredListIndex in stocks.indices) {
            val centeredStock = stocks[centeredListIndex]
            if (centeredStock.index != selectedFilmIndex) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelectFilm(centeredStock.index)
            }
        }
    }

    // If external state changes category/selection, snap wheel cleanly to match without fighting scroll
    LaunchedEffect(selectedFilmIndex, stocks) {
        val target = stocks.indexOfFirst { it.index == selectedFilmIndex }
        if (target >= 0 && target != centeredListIndex && !listState.isScrollInProgress) {
            listState.scrollToItem(target)
        }
    }

    val activeStock = stocks.firstOrNull { it.index == selectedFilmIndex } ?: stocks.first()
    val isFav = activeStock.key in favoriteFilmKeys

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Subtle brass center reticle indicator dot
        Box(
            modifier = Modifier
                .size(width = 18.dp, height = 2.5.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(DarkroomColors.AmberAccent.copy(alpha = 0.85f))
        )

        Spacer(Modifier.height(if (compact) 4.dp else 6.dp))

        // Snapping 35mm Canister Wheel
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val sidePadding = ((maxWidth - itemWidthDp) / 2f).coerceAtLeast(16.dp)

            LazyRow(
                state = listState,
                flingBehavior = snapBehavior,
                contentPadding = PaddingValues(horizontal = sidePadding),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 104.dp else 122.dp)
                    .wheelStep { step ->
                        val cur = stocks.indexOfFirst { it.index == selectedFilmIndex }.coerceAtLeast(0)
                        val next = (cur + step).coerceIn(0, stocks.lastIndex)
                        if (next != cur) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectFilm(stocks[next].index)
                            scope.launch { listState.animateScrollToItem(next) }
                        }
                    }
            ) {
                itemsIndexed(stocks, key = { _, s -> s.key }) { idx, stock ->
                    val isCenter = idx == centeredListIndex || (centeredListIndex < 0 && stock.index == selectedFilmIndex)

                    val scale by animateFloatAsState(
                        targetValue = if (isCenter) 1.14f else 0.82f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow
                        ),
                        label = "canister_scale"
                    )
                    val liftY by animateDpAsState(
                        targetValue = if (isCenter) (-6).dp else 5.dp,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow
                        ),
                        label = "canister_lift"
                    )
                    val alpha by animateFloatAsState(
                        targetValue = if (isCenter) 1.0f else 0.54f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "canister_alpha"
                    )

                    Box(
                        modifier = Modifier
                            .width(itemWidthDp)
                            .height(if (compact) 98.dp else 116.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectFilm(stock.index)
                                scope.launch { listState.animateScrollToItem(idx) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Soft warm darkroom glow underneath the active canister
                        if (isCenter) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .size(width = 74.dp, height = 16.dp)
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(
                                                stock.accentColor.copy(alpha = 0.28f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                            )
                        }

                        FilmCanisterPhoto(
                            stock = stock,
                            modifier = Modifier
                                .size(canisterSizeDp)
                                .offset(y = liftY)
                                .graphicsLayer(scaleX = scale, scaleY = scale)
                                .alpha(alpha)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(if (compact) 2.dp else 4.dp))

        // Poetic Editorial Footer for the centered film roll
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 18.dp)
        ) {
            Text(
                text = activeStock.displayName,
                color = DarkroomColors.TextPrimary,
                fontSize = if (compact) 14.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Serif,
                letterSpacing = 0.4.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .springBounceClick { onToggleFavorite(activeStock.key) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(DarkroomColors.BgRaised),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = "收藏胶卷",
                        tint = if (isFav) DarkroomColors.AmberAccent else DarkroomColors.TextMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(3.dp))

        // Flavor note + #tags
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 18.dp)
        ) {
            Text(
                text = activeStock.subtitle,
                color = DarkroomColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            activeStock.tags.forEach { tag ->
                Text(
                    text = tag,
                    color = DarkroomColors.AmberAccent.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/**
 * Miniature visual diagram of each FilmFrameStyle with spring bounce selection.
 */
@Composable
fun FrameStyleMiniCard(
    style: FilmFrameStyle,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .width(82.dp)
            .springBounceClick(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) DarkroomColors.BgRaised else DarkroomColors.BgCard,
        border = BorderStroke(
            if (isSelected) 1.5.dp else 0.8.dp,
            if (isSelected) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Canvas(modifier = Modifier.size(width = 46.dp, height = 52.dp)) {
                val w = size.width
                val h = size.height
                when (style) {
                    FilmFrameStyle.NONE -> {
                        drawRoundRect(
                            color = Color(0xFF3E3C38),
                            topLeft = Offset(w * 0.1f, h * 0.12f),
                            size = Size(w * 0.8f, h * 0.76f),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                    FilmFrameStyle.GALLERY_EXIF -> {
                        drawRect(Color(0xFFF6F4EE), Offset(w * 0.06f, h * 0.08f), Size(w * 0.88f, h * 0.84f))
                        drawRect(Color(0xFF3E3C38), Offset(w * 0.14f, h * 0.15f), Size(w * 0.72f, h * 0.56f))
                        drawLine(Color(0xFF8C867B), Offset(w * 0.16f, h * 0.80f), Offset(w * 0.45f, h * 0.80f), strokeWidth = 2f)
                        drawLine(Color(0xFFB3ADA2), Offset(w * 0.62f, h * 0.80f), Offset(w * 0.84f, h * 0.80f), strokeWidth = 1.5f)
                    }
                    FilmFrameStyle.ALBUMEN_CARD -> {
                        drawRoundRect(Color(0xFFE6DCC8), Offset(w * 0.14f, h * 0.04f), Size(w * 0.72f, h * 0.92f), CornerRadius(3f, 3f))
                        drawRect(Color(0xFF5A4E42), Offset(w * 0.19f, h * 0.09f), Size(w * 0.62f, h * 0.72f))
                        drawRect(Color(0xFF9E8866), Offset(w * 0.19f, h * 0.09f), Size(w * 0.62f, h * 0.72f), style = Stroke(width = 1.2f))
                        drawLine(Color(0xFF8A7A62), Offset(w * 0.30f, h * 0.88f), Offset(w * 0.70f, h * 0.88f), strokeWidth = 1.6f)
                    }
                    FilmFrameStyle.INSTAX_MINI -> {
                        drawRoundRect(
                            Color(0xFFF9F7F1),
                            Offset(w * 0.12f, h * 0.05f),
                            Size(w * 0.76f, h * 0.90f),
                            CornerRadius(3f, 3f)
                        )
                        drawRect(Color(0xFF3A3936), Offset(w * 0.20f, h * 0.13f), Size(w * 0.60f, h * 0.58f))
                    }
                    FilmFrameStyle.POLAROID_600 -> {
                        drawRoundRect(
                            Color(0xFFF3EFE5),
                            Offset(w * 0.06f, h * 0.06f),
                            Size(w * 0.88f, h * 0.88f),
                            CornerRadius(2f, 2f)
                        )
                        drawRect(Color(0xFF3A3936), Offset(w * 0.14f, h * 0.13f), Size(w * 0.72f, h * 0.56f))
                    }
                    FilmFrameStyle.FILM_35MM -> {
                        drawRect(Color(0xFF0E0D0C), Offset(w * 0.04f, h * 0.12f), Size(w * 0.92f, h * 0.76f))
                        drawRect(Color(0xFF47443F), Offset(w * 0.10f, h * 0.27f), Size(w * 0.80f, h * 0.46f))
                        for (i in 0..4) {
                            val hx = w * (0.12f + i * 0.17f)
                            drawRect(Color(0xFF2B2927), Offset(hx, h * 0.16f), Size(w * 0.09f, h * 0.07f))
                            drawRect(Color(0xFF2B2927), Offset(hx, h * 0.77f), Size(w * 0.09f, h * 0.07f))
                        }
                    }
                    FilmFrameStyle.SLIDE_MOUNT -> {
                        drawRoundRect(
                            Color(0xFFEDE9DF),
                            Offset(w * 0.06f, h * 0.08f),
                            Size(w * 0.88f, h * 0.84f),
                            CornerRadius(6f, 6f)
                        )
                        drawRoundRect(
                            Color(0xFF2E2C29),
                            Offset(w * 0.18f, h * 0.24f),
                            Size(w * 0.64f, h * 0.52f),
                            CornerRadius(4f, 4f)
                        )
                        drawLine(Color(0xFFBA3024), Offset(w * 0.20f, h * 0.16f), Offset(w * 0.50f, h * 0.16f), strokeWidth = 2.2f)
                    }
                    FilmFrameStyle.POLAROID_BLACK -> {
                        drawRoundRect(Color(0xFF1D1C1B), Offset(w * 0.06f, h * 0.06f), Size(w * 0.88f, h * 0.88f), CornerRadius(2f, 2f))
                        drawRect(Color(0xFF474542), Offset(w * 0.14f, h * 0.13f), Size(w * 0.72f, h * 0.56f))
                    }
                    FilmFrameStyle.INSTAX_WIDE -> {
                        drawRoundRect(Color(0xFFF6F3EB), Offset(w * 0.04f, h * 0.14f), Size(w * 0.92f, h * 0.72f), CornerRadius(3f, 3f))
                        drawRect(Color(0xFF3E3C38), Offset(w * 0.10f, h * 0.20f), Size(w * 0.80f, h * 0.44f))
                    }
                    FilmFrameStyle.FILM_120_6X6 -> {
                        drawRect(Color(0xFF0E0D0C), Offset(w * 0.08f, h * 0.06f), Size(w * 0.84f, h * 0.88f))
                        drawRect(Color(0xFF4A4742), Offset(w * 0.16f, h * 0.20f), Size(w * 0.68f, h * 0.60f))
                        drawLine(Color(0xFFE8A842), Offset(w * 0.18f, h * 0.13f), Offset(w * 0.62f, h * 0.13f), strokeWidth = 1.8f)
                    }
                    FilmFrameStyle.DARKROOM_FILED -> {
                        drawRect(Color(0xFFF3EFE6), Offset(w * 0.06f, h * 0.08f), Size(w * 0.88f, h * 0.84f))
                        drawRect(Color(0xFF121110), Offset(w * 0.13f, h * 0.15f), Size(w * 0.74f, h * 0.70f))
                        drawRect(Color(0xFF524E48), Offset(w * 0.20f, h * 0.22f), Size(w * 0.60f, h * 0.56f))
                    }
                    FilmFrameStyle.BLUR_GLASS -> {
                        drawRoundRect(Color(0xFF3D474D), Offset(w * 0.06f, h * 0.08f), Size(w * 0.88f, h * 0.84f), CornerRadius(6f, 6f))
                        drawRoundRect(Color(0xFF8C867B), Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.56f), CornerRadius(4f, 4f))
                    }
                    FilmFrameStyle.DIY_CUSTOM -> {
                        drawRoundRect(Color(0xFF2B2824), Offset(w * 0.06f, h * 0.08f), Size(w * 0.88f, h * 0.84f), CornerRadius(6f, 6f))
                        drawRoundRect(Color(0xFFECA834), Offset(w * 0.16f, h * 0.18f), Size(w * 0.68f, h * 0.54f), CornerRadius(4f, 4f), style = Stroke(width = 2f))
                        drawLine(Color(0xFFECA834), Offset(w * 0.22f, h * 0.82f), Offset(w * 0.78f, h * 0.82f), strokeWidth = 2f)
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text = style.shortLabel,
                color = if (isSelected) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
