package com.lx3.mfilm.ui.components

import android.content.Context
import android.graphics.BitmapFactory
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.model.FilmFrameStyle
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

object CanisterBitmapCache {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    fun get(context: Context, key: String): ImageBitmap? {
        cache[key]?.let { return it }
        return runCatching {
            context.assets.open("canisters/$key.webp").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()?.also { bmp ->
            cache[key] = bmp
        }
    }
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
    val context = LocalContext.current
    val bmp = remember(stock.key) {
        CanisterBitmapCache.get(context, stock.key)
            ?: CanisterBitmapCache.get(context, "sf_portra400")
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = stock.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.matchParentSize()
            )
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
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(DarkroomColors.BgRaised)
                    .springBounceClick { onToggleFavorite(activeStock.key) },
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
                    FilmFrameStyle.ALBUMEN_CARD, FilmFrameStyle.GALLERY_EXIF -> {
                        drawRect(Color(0xFFF6F4EE), Offset(w * 0.06f, h * 0.08f), Size(w * 0.88f, h * 0.84f))
                        drawRect(Color(0xFF3E3C38), Offset(w * 0.14f, h * 0.15f), Size(w * 0.72f, h * 0.56f))
                        drawLine(Color(0xFF8C867B), Offset(w * 0.16f, h * 0.80f), Offset(w * 0.45f, h * 0.80f), strokeWidth = 2f)
                        drawLine(Color(0xFFB3ADA2), Offset(w * 0.62f, h * 0.80f), Offset(w * 0.84f, h * 0.80f), strokeWidth = 1.5f)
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
