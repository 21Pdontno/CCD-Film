package com.lx3.mfilm.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.ai.AiConfig
import com.lx3.mfilm.model.AppPreferences
import com.lx3.mfilm.ui.components.AiConfigCard
import com.lx3.mfilm.model.DateStampFormat
import com.lx3.mfilm.model.ExportFormat
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.model.PrintPaperProfile
import com.lx3.mfilm.settings.FilmRecipe
import com.lx3.mfilm.ui.components.FilmCanisterPhoto
import com.lx3.mfilm.ui.theme.DarkroomColors

@Composable
fun ProfileTabScreen(
    preferences: AppPreferences,
    filmStocks: List<FilmStock>,
    recipes: List<FilmRecipe>,
    cacheSizeBytes: Long,
    onToggleFavoriteFilm: (String) -> Unit,
    onToggleFavoritePaper: (PrintPaperProfile) -> Unit,
    onDeleteRecipe: (String) -> Unit,
    onShareRecipe: (FilmRecipe) -> Unit = {},
    onGetRecipeShareCode: (FilmRecipe) -> String = { "" },
    onImportRecipeText: suspend (String) -> String? = { null },
    onImportRecipeFile: () -> Unit = {},
    onImportCubeLut: () -> Unit,
    onUpdatePreferences: ((AppPreferences) -> AppPreferences) -> Unit,
    onClearCache: () -> Unit,
    aiConfig: AiConfig = AiConfig(),
    onUpdateAiConfig: ((AiConfig) -> AiConfig) -> Unit = {},
    onTestAiConnection: suspend (AiConfig) -> Result<String> = { Result.failure(IllegalStateException("未接入")) },
    mcpConfigJson: String? = null
) {
    val favFilms = filmStocks.filter { it.key in preferences.favoriteFilmKeys }
    val favPapers = PrintPaperProfile.entries.filter { it.name in preferences.favoritePaperNames }
    val customLuts = filmStocks.filter { it.isCustom }
    val clipboard = LocalClipboardManager.current
    var showImportRecipeDialog by remember { mutableStateOf(false) }
    var recipeShareNotice by remember { mutableStateOf<String?>(null) }
    if (showImportRecipeDialog) {
        RecipeImportDialog(
            onImportText = onImportRecipeText,
            onPickFile = {
                showImportRecipeDialog = false
                onImportRecipeFile()
            },
            onDismiss = { showImportRecipeDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkroomColors.BgGround)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "我的",
                color = DarkroomColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DarkroomColors.BgSurface,
                border = BorderStroke(1.dp, DarkroomColors.BorderHairline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(DarkroomColors.RedDot)
                    )
                    Text(
                        text = "CCD-Film",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // 1. Favorite Film Rolls Collection
        SectionTitle(title = "收藏的胶卷", count = "${favFilms.size} 卷")
        if (favFilms.isEmpty()) {
            EmptyCollectionHint("在修图或批量导出中点亮星标即可收藏常用胶卷")
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(favFilms, key = { it.key }) { stock ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DarkroomColors.BgSurface,
                        border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
                        modifier = Modifier.width(126.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                FilmCanisterPhoto(
                                    stock = stock,
                                    modifier = Modifier.size(52.dp)
                                )
                                Spacer(Modifier.weight(1f))
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = "取消收藏",
                                    tint = DarkroomColors.AmberAccent,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { onToggleFavoriteFilm(stock.key) }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stock.shortName,
                                color = DarkroomColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stock.tags.joinToString(" "),
                                color = DarkroomColors.TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // 2. Favorite Darkroom Print Papers
        SectionTitle(title = "收藏的相纸", count = "${favPapers.size} 款")
        if (favPapers.isEmpty()) {
            EmptyCollectionHint("在暗房光学面板或批量导出中可收藏常用印放相纸")
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(favPapers, key = { it.name }) { paper ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DarkroomColors.BgSurface,
                        border = BorderStroke(1.dp, DarkroomColors.BorderHairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column {
                                Text(
                                    text = paper.shortLabel,
                                    color = DarkroomColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = paper.desc.substringBefore(" ·"),
                                    color = DarkroomColors.TextMuted,
                                    fontSize = 10.sp
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = "取消收藏",
                                tint = DarkroomColors.AmberAccent,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onToggleFavoritePaper(paper) }
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // 2.5 Saved Film Recipes
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已保存配方",
                color = DarkroomColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "导入分享码",
                color = DarkroomColors.AmberAccent,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable { showImportRecipeDialog = true }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        recipeShareNotice?.let {
            Text(
                text = it,
                color = DarkroomColors.AmberAccent,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
            )
        }
        if (recipes.isEmpty()) {
            EmptyCollectionHint("在修图页点「配方」保存常用暗房参数，可一键套用或生成分享码发给朋友/电脑端")
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(recipes, key = { it.id }) { recipe ->
                    val filmLabel = recipe.filmName
                        ?: filmStocks.firstOrNull { it.index == recipe.settings.filmIndex }?.shortName
                        ?: "胶卷"
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DarkroomColors.BgSurface,
                        border = BorderStroke(1.dp, DarkroomColors.BorderHairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column {
                                Text(
                                    text = recipe.name,
                                    color = DarkroomColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "$filmLabel · ${recipe.settings.printPaper.shortLabel}",
                                    color = DarkroomColors.TextMuted,
                                    fontSize = 10.sp
                                )
                            }
                            Text(
                                text = "分享",
                                color = DarkroomColors.AmberAccent,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clickable {
                                        clipboard.setText(AnnotatedString(onGetRecipeShareCode(recipe)))
                                        onShareRecipe(recipe)
                                        recipeShareNotice = "已复制「${recipe.name}」口令并打开分享"
                                    }
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clickable { onDeleteRecipe(recipe.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "删除配方",
                                    tint = DarkroomColors.TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // 3. Custom .cube 3D-LUT Library
        SectionTitle(title = "自定义 LUT", count = if (customLuts.isEmpty()) "支持 .cube" else "${customLuts.size} 个")
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = DarkroomColors.BgSurface,
            border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clickable(onClick = onImportCubeLut)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.FileUpload,
                    contentDescription = null,
                    tint = DarkroomColors.AmberAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (customLuts.isEmpty()) "导入外部 .cube 3D-LUT" else "当前 LUT：${customLuts.first().displayName}",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "兼容 17 / 33 / 65 网格电影级调色查找表",
                        color = DarkroomColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
                Text(
                    text = "导入",
                    color = DarkroomColors.AmberAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // 3.5 AI Darkroom Assistant (DeepSeek API)
        SectionTitle(title = "AI 暗房助手（DeepSeek）", count = if (aiConfig.isConfigured) "已配置" else "未配置")
        AiConfigCard(
            config = aiConfig,
            onUpdateConfig = onUpdateAiConfig,
            onTestConnection = onTestAiConnection
        )

        Spacer(Modifier.height(18.dp))

        // 4. Export & Privacy Settings
        SectionTitle(title = "导出与设置", count = "")
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = DarkroomColors.BgSurface,
            border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingSwitchRow(
                    title = "保留原始 EXIF",
                    subtitle = "关闭后将清除机型、焦段、光圈与位置信息",
                    checked = preferences.exportExif,
                    onCheckedChange = { checked -> onUpdatePreferences { it.copy(exportExif = checked) } }
                )
                SettingDivider()

                SettingSwitchRow(
                    title = "写入胶卷标记",
                    subtitle = "在软件信息栏记录所用胶卷名称",
                    checked = preferences.writeFilmTag,
                    onCheckedChange = { checked -> onUpdatePreferences { it.copy(writeFilmTag = checked) } }
                )
                SettingDivider()

                SettingSwitchRow(
                    title = "优先读取 RAW",
                    subtitle = "同张照片同时含 RAW 与 JPG 时优先 16-bit 显影",
                    checked = preferences.preferRaw,
                    onCheckedChange = { checked -> onUpdatePreferences { it.copy(preferRaw = checked) } }
                )
                SettingDivider()

                SettingSwitchRow(
                    title = "默认开启日期印",
                    subtitle = "在画面右下角压印复古石英日期",
                    checked = preferences.defaultDateStamp,
                    onCheckedChange = { checked -> onUpdatePreferences { it.copy(defaultDateStamp = checked) } }
                )
                SettingDivider()

                SettingSwitchRow(
                    title = "打星后自动跳下一张",
                    subtitle = "单手初筛大批量照片时打 1–4 星自动翻页",
                    checked = preferences.autoAdvanceOnRate,
                    onCheckedChange = { checked -> onUpdatePreferences { it.copy(autoAdvanceOnRate = checked) } }
                )
                SettingDivider()

                SettingSwitchRow(
                    title = "音量键切上/下一张",
                    subtitle = "修图页按手机音量上下键快速切换照片",
                    checked = preferences.volumeKeyNavigate,
                    onCheckedChange = { checked -> onUpdatePreferences { it.copy(volumeKeyNavigate = checked) } }
                )

                // Date format segmented choice
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "日期格式",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    DateStampFormat.entries.forEach { fmt ->
                        val active = preferences.dateStampFormat == fmt
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                            border = BorderStroke(
                                1.dp,
                                if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                            ),
                            modifier = Modifier.clickable {
                                onUpdatePreferences { it.copy(dateStampFormat = fmt) }
                            }
                        ) {
                            Text(
                                text = fmt.label,
                                color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                SettingDivider()

                // Export format selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "导出格式",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    ExportFormat.entries.forEach { fmt ->
                        val active = preferences.exportFormat == fmt
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                            border = BorderStroke(
                                1.dp,
                                if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                            ),
                            modifier = Modifier.clickable {
                                onUpdatePreferences { it.copy(exportFormat = fmt) }
                            }
                        ) {
                            Text(
                                text = fmt.label,
                                color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                if (preferences.exportFormat == ExportFormat.JPEG) {
                    // JPEG quality row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "JPEG 画质",
                            color = DarkroomColors.TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        listOf(85, 92, 95, 100).forEach { q ->
                            val active = preferences.jpegQuality == q
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (active) DarkroomColors.AmberDim else DarkroomColors.BgRaised,
                                border = BorderStroke(
                                    1.dp,
                                    if (active) DarkroomColors.AmberAccent else DarkroomColors.BorderHairline
                                ),
                                modifier = Modifier.clickable {
                                    onUpdatePreferences { it.copy(jpegQuality = q) }
                                }
                            ) {
                                Text(
                                    text = "$q%",
                                    color = if (active) DarkroomColors.AmberAccent else DarkroomColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "无损 24-bit PNG 输出，体积较大；不含相机 EXIF",
                        color = DarkroomColors.TextMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                    )
                }
                SettingDivider()

                // Cache cleanup row
                val cacheMb = String.format("%.1f MB", cacheSizeBytes / (1024.0 * 1024.0))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onClearCache)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = DarkroomColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "清理本地临时缓存",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = cacheMb,
                        color = DarkroomColors.TextMuted,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        if (!mcpConfigJson.isNullOrBlank()) {
            val clipboard = LocalClipboardManager.current
            Spacer(Modifier.height(18.dp))
            SectionTitle(title = "AI MCP 批量接口", count = "stdio")
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DarkroomColors.BgSurface,
                border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "供 AI 客户端通过 MCP 协议批量扫盘、调参、预览、保存配方并导出成片（与当前软件实时共享配方与偏好）。",
                        color = DarkroomColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = DarkroomColors.BgGround,
                        border = BorderStroke(0.6.dp, DarkroomColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = mcpConfigJson,
                            color = DarkroomColors.TextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DarkroomColors.AmberDim,
                        border = BorderStroke(0.8.dp, DarkroomColors.AmberAccent),
                        modifier = Modifier.clickable { clipboard.setText(AnnotatedString(mcpConfigJson)) }
                    ) {
                        Text(
                            text = "复制 MCP 配置 JSON",
                            color = DarkroomColors.AmberAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, count: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = DarkroomColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        if (count.isNotEmpty()) {
            Text(
                text = count,
                color = DarkroomColors.TextMuted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun EmptyCollectionHint(text: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DarkroomColors.BgSurface,
        border = BorderStroke(1.dp, DarkroomColors.BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
    ) {
        Text(
            text = text,
            color = DarkroomColors.TextMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, color = DarkroomColors.TextPrimary, fontSize = 13.sp)
            Spacer(Modifier.height(2.dp))
            Text(text = subtitle, color = DarkroomColors.TextMuted, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF14120F),
                checkedTrackColor = DarkroomColors.AmberAccent,
                uncheckedThumbColor = DarkroomColors.TextSecondary,
                uncheckedTrackColor = DarkroomColors.BgRaised
            )
        )
    }
}

@Composable
private fun SettingDivider() {
    HorizontalDivider(
        color = DarkroomColors.BorderSubtle,
        thickness = 0.6.dp,
        modifier = Modifier.padding(horizontal = 14.dp)
    )
}
