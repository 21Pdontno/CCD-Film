package com.lx3.mfilm.studio

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.lx3.mfilm.ai.AiBatchPlan
import com.lx3.mfilm.ai.AiOptimizeResult
import com.lx3.mfilm.ai.BatchPlanPreview
import com.lx3.mfilm.model.CameraPhotoItem
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.settings.PhotoCatalogEntry
import com.lx3.mfilm.settings.PhotoCatalogEntry as SharedCatalogEntry
import com.lx3.mfilm.ui.MainViewModel
import kotlinx.coroutines.launch

@Composable
internal fun DesktopAiConfigSection(vm: MainViewModel, onFocusText: (Boolean) -> Unit) {
    val cfg by vm.aiConfig.collectAsState()
    val scope = rememberCoroutineScope()
    var baseUrl by remember(cfg.baseUrl) { mutableStateOf(cfg.baseUrl) }
    var model by remember(cfg.model) { mutableStateOf(cfg.model) }
    var apiKey by remember(cfg.apiKey) { mutableStateOf(cfg.apiKey) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("AI 暗房总监 API（OpenAI 兼容，默认 DeepSeek）", color = StudioColors.Accent, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it; vm.updateAiConfig { c -> c.copy(baseUrl = it) } },
            label = { Text("Base URL", fontSize = 10.5.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            textStyle = LocalTextStyle.current.copy(fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = model,
                onValueChange = { model = it; vm.updateAiConfig { c -> c.copy(model = it) } },
                label = { Text("模型", fontSize = 10.5.sp) },
                singleLine = true,
                modifier = Modifier.weight(0.45f),
                textStyle = LocalTextStyle.current.copy(fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; vm.updateAiConfig { c -> c.copy(apiKey = it) } },
                label = { Text("API Key（本地保存）", fontSize = 10.5.sp) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.weight(0.55f),
                textStyle = LocalTextStyle.current.copy(fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = !testing && apiKey.isNotBlank(),
                onClick = {
                    testing = true
                    status = "正在测试连接..."
                    scope.launch {
                        val res = vm.testAiConnection(cfg.copy(baseUrl = baseUrl, model = model, apiKey = apiKey))
                        testing = false
                        status = res.getOrElse { "失败：${it.message}" }
                    }
                },
                modifier = Modifier.height(28.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
            ) { Text(if (testing) "测试中..." else "测试连接", fontSize = 11.sp) }
            status?.let {
                Text(
                    it,
                    color = if (it.startsWith("连接成功")) Color(0xFF6BCB77) else StudioColors.Danger,
                    fontSize = 10.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun DesktopAiOptimizeDialog(
    vm: MainViewModel,
    filmStocks: List<FilmStock>,
    onOpenSettings: () -> Unit,
    onApplied: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val cfg by vm.aiConfig.collectAsState()
    val scope = rememberCoroutineScope()
    var userHint by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Pair<AiOptimizeResult, List<Bitmap?>>?>(null) }

    fun trigger() {
        if (!cfg.isConfigured) {
            error = "尚未配置 API Key，请先点击「去配置」填入 DeepSeek Key"
            return
        }
        loading = true
        error = null
        scope.launch {
            val res = vm.runAiOptimizeActive(userHint.trim())
            loading = false
            res.onSuccess { result = it }.onFailure { error = it.message ?: "分析失败" }
        }
    }

    LaunchedEffect(Unit) { if (cfg.isConfigured) trigger() }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(760.dp)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.PanelAlt)
                .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(10.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("AI 一键优化 · 画面点评与多方案重构", color = StudioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onDismiss) { Text("关闭", color = StudioColors.TextMuted, fontSize = 12.sp) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = userHint,
                    onValueChange = { userHint = it },
                    placeholder = { Text("可选偏好：如“更日系一点 / 保留更多高光 / 做成电影感 / 试黑白”", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = LocalTextStyle.current.copy(fontSize = 11.5.sp)
                )
                Button(enabled = !loading, onClick = { trigger() }) {
                    Text(if (loading) "思考中..." else if (result == null) "开始分析" else "再换一批", fontSize = 11.5.sp)
                }
            }
            if (!cfg.isConfigured) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(StudioColors.CanvasBg).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("请先配置 DeepSeek API Key（默认 deepseek-flash 多模态视觉模型）。", color = StudioColors.TextSecondary, fontSize = 11.5.sp)
                    OutlinedButton(onClick = { onDismiss(); onOpenSettings() }) { Text("去配置", fontSize = 11.sp) }
                }
            }
            error?.let { Text(it, color = StudioColors.Danger, fontSize = 11.5.sp) }
            if (loading) {
                Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = StudioColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        Text("正在发送缩略图与 OpenCV 体检指标给 DeepSeek，并本地渲染方案预览...", color = StudioColors.TextSecondary, fontSize = 11.5.sp)
                    }
                }
            }
            result?.let { (optRes, thumbs) ->
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(StudioColors.CanvasBg)
                        .border(0.8.dp, StudioColors.Accent.copy(alpha = 0.4f), RoundedCornerShape(6.dp)).padding(10.dp)
                ) {
                    Text("AI 点评：${optRes.critique}", color = StudioColors.TextPrimary, fontSize = 12.sp)
                }
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    optRes.plans.chunked(2).forEachIndexed { rowIdx, pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEachIndexed { colIdx, plan ->
                                val idx = rowIdx * 2 + colIdx
                                val bmp = thumbs.getOrNull(idx)
                                val filmName = filmStocks.firstOrNull { it.index == plan.settings.filmIndex }?.shortName ?: "胶卷"
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(StudioColors.CanvasBg)
                                        .border(0.8.dp, StudioColors.Border, RoundedCornerShape(8.dp))
                                        .clickable {
                                            vm.applyAiOptimizePlan(plan)
                                            onApplied("已应用 AI 方案：${plan.title}（Ctrl+Z 可撤销）")
                                            onDismiss()
                                        }
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF0A0A09)), contentAlignment = Alignment.Center) {
                                        if (bmp != null) {
                                            Image(bmp.displayImage(), plan.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                                        }
                                        Text(
                                            plan.styleTag,
                                            color = StudioColors.Accent,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                                .clip(RoundedCornerShape(4.dp)).background(Color(0xCC111110)).padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(plan.title, color = StudioColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text(filmName, color = StudioColors.Accent, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                    }
                                    Text(plan.reason, color = StudioColors.TextSecondary, fontSize = 10.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesktopAiCommandDialog(
    vm: MainViewModel,
    controller: StudioController,
    targetPhotos: List<CameraPhotoItem>,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val cfg by vm.aiConfig.collectAsState()
    val scope = rememberCoroutineScope()
    var command by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var planned by remember { mutableStateOf<Pair<AiBatchPlan, BatchPlanPreview>?>(null) }

    val sharedExisting = remember(controller.catalog.entries) {
        controller.catalog.entries.mapValues { (_, e) ->
            SharedCatalogEntry(e.rating, e.excluded, e.group, e.note, e.settings, e.cube)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioColors.PanelAlt)
                .border(1.dp, StudioColors.BorderStrong, RoundedCornerShape(10.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("一句话暗房 · 口语批量 MCP 化（${targetPhotos.size} 张）", color = StudioColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onDismiss) { Text("关闭", color = StudioColors.TextMuted, fontSize = 12.sp) }
            }
            Text("先用本地 OpenCV 免费体检虚焦与曝光，再由 DeepSeek 生成安全可确认的执行计划（绝不直接销毁原片）。", color = StudioColors.TextSecondary, fontSize = 11.sp)
            OutlinedTextField(
                value = command,
                onValueChange = { command = it; planned = null },
                placeholder = { Text("例：把早上9点到晚上10点拍的糊片标待删，剩下的换富士经典负片，过曝压高光、太暗提亮", fontSize = 11.sp) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
                textStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "把糊片移到待删",
                    "过曝压高光、偏暗提亮",
                    "早9点到晚10点套用富士经典负片"
                ).forEach { chip ->
                    StudioPillButton(chip, false) { command = chip; planned = null }
                }
            }
            if (!cfg.isConfigured) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(StudioColors.CanvasBg).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("请先填写 DeepSeek API Key。", color = StudioColors.TextSecondary, fontSize = 11.5.sp)
                    OutlinedButton(onClick = { onDismiss(); onOpenSettings() }) { Text("去配置", fontSize = 11.sp) }
                }
            }
            progress?.let { Text(it, color = StudioColors.Accent, fontSize = 11.sp) }
            error?.let { Text(it, color = StudioColors.Danger, fontSize = 11.5.sp) }

            planned?.let { (plan, prev) ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(StudioColors.CanvasBg)
                        .border(1.dp, StudioColors.Accent.copy(alpha = 0.55f), RoundedCornerShape(8.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("执行计划卡：${plan.summary}", color = StudioColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("· 命中时间/范围照片：${prev.matchedKeys.size} 张", color = StudioColors.TextPrimary, fontSize = 11.5.sp)
                    if (plan.markBlurryExcluded) {
                        Text("· 检测虚焦并移入「待删」分组：${prev.blurryKeys.size} 张（安全不直接删原片）", color = StudioColors.Danger, fontSize = 11.5.sp)
                    }
                    prev.resolvedRecipeName?.let { Text("· 套用已存配方：$it", color = StudioColors.TextPrimary, fontSize = 11.5.sp) }
                    if (prev.resolvedRecipeName == null) prev.resolvedFilmName?.let { Text("· 切换胶卷：$it", color = StudioColors.TextPrimary, fontSize = 11.5.sp) }
                    if (plan.autoFixOverexposed) Text("· 自动压高光修复过曝：${prev.overexposedKeys.size} 张", color = StudioColors.TextPrimary, fontSize = 11.5.sp)
                    if (plan.autoFixUnderexposed) Text("· 自动提阴影修复偏暗：${prev.underexposedKeys.size} 张", color = StudioColors.TextPrimary, fontSize = 11.5.sp)
                    plan.setRating?.let { Text("· 统一标为 ★$it", color = StudioColors.StarGold, fontSize = 11.5.sp) }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    enabled = !busy && command.isNotBlank() && cfg.isConfigured,
                    onClick = {
                        busy = true; error = null; planned = null
                        scope.launch {
                            val res = vm.planSpokenBatchCommand(command, targetPhotos, sharedExisting) { i, n, name ->
                                progress = "本地 OpenCV 体检中 $i/$n · $name"
                            }
                            busy = false; progress = null
                            res.onSuccess { planned = it }.onFailure { error = it.message ?: "解析失败" }
                        }
                    }
                ) { Text(if (busy) "分析中..." else "生成执行计划", fontSize = 12.sp) }
                Spacer(Modifier.width(8.dp))
                Button(
                    enabled = planned != null,
                    onClick = {
                        val (_, prev) = planned ?: return@Button
                        val nextEntries = controller.catalog.entries.toMutableMap()
                        for ((k, e) in prev.updatedEntries) {
                            nextEntries[k] = PhotoCatalogEntry(e.rating, e.excluded, e.group, e.note, e.settings, e.cube)
                        }
                        controller.catalog = controller.catalog.copy(entries = nextEntries)
                        controller.persist()
                        controller.lastStatus = "已执行 AI 计划：更新 ${prev.updatedEntries.size} 张（虚焦待删 ${prev.blurryKeys.size} 张，过曝修复 ${prev.overexposedKeys.size} 张，提暗 ${prev.underexposedKeys.size} 张）"
                        onDismiss()
                    }
                ) { Text("确认执行", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
