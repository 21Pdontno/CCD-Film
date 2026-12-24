package com.lx3.mfilm.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import com.lx3.mfilm.ai.AiBatchPlan
import com.lx3.mfilm.ai.AiConfig
import com.lx3.mfilm.ai.AiOptimizePlan
import com.lx3.mfilm.ai.AiOptimizeResult
import com.lx3.mfilm.ai.BatchPlanPreview
import com.lx3.mfilm.model.FilmStock
import com.lx3.mfilm.platform.*
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlinx.coroutines.launch

@Composable
fun AiConfigCard(
    config: AiConfig,
    onUpdateConfig: ((AiConfig) -> AiConfig) -> Unit,
    onTestConnection: suspend (AiConfig) -> Result<String>
) {
    val scope = rememberCoroutineScope()
    var baseUrl by remember(config.baseUrl) { mutableStateOf(config.baseUrl) }
    var model by remember(config.model) { mutableStateOf(config.model) }
    var apiKey by remember(config.apiKey) { mutableStateOf(config.apiKey) }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DarkroomColors.BgSurface,
        border = BorderStroke(1.dp, DarkroomColors.BorderHairline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "接入 DeepSeek API（兼容所有 OpenAI 多模态接口），仅在你主动点「AI 优化」或「一句话暗房」时发送缩略图与指令。",
                color = DarkroomColors.TextMuted,
                fontSize = 11.sp
            )
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it; onUpdateConfig { c -> c.copy(baseUrl = it) } },
                label = { Text("Base URL", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it; onUpdateConfig { c -> c.copy(model = it) } },
                label = { Text("模型（默认 deepseek-flash）", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; onUpdateConfig { c -> c.copy(apiKey = it) } },
                label = { Text("API Key（仅保存在本机）", fontSize = 11.sp) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    enabled = !testing && apiKey.isNotBlank(),
                    onClick = {
                        testing = true
                        status = "正在测试连接…"
                        scope.launch {
                            val res = onTestConnection(config.copy(baseUrl = baseUrl, model = model, apiKey = apiKey))
                            testing = false
                            status = res.getOrElse { "失败：${it.message}" }
                        }
                    }
                ) { Text(if (testing) "测试中…" else "测试连接", color = DarkroomColors.AmberAccent, fontSize = 12.sp) }
                status?.let {
                    Text(
                        it,
                        color = if (it.startsWith("连接成功")) DarkroomColors.GreenOk else Color(0xFFFF9284),
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiOptimizeBottomSheet(
    isConfigured: Boolean,
    filmStocks: List<FilmStock>,
    onRunOptimize: suspend (String) -> Result<Pair<AiOptimizeResult, List<Bitmap?>>>,
    onApplyPlan: (AiOptimizePlan) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var hint by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Pair<AiOptimizeResult, List<Bitmap?>>?>(null) }

    fun trigger() {
        if (!isConfigured) {
            error = "请先到「我的 → AI 暗房助手」填写 DeepSeek API Key"
            return
        }
        loading = true
        error = null
        scope.launch {
            val res = onRunOptimize(hint.trim())
            loading = false
            res.onSuccess { result = it }.onFailure { error = it.message ?: "分析失败" }
        }
    }

    LaunchedEffect(Unit) { if (isConfigured) trigger() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DarkroomColors.BgSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("AI 一键优化 · 多方案重构", color = DarkroomColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = DarkroomColors.TextSecondary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = hint,
                    onValueChange = { hint = it },
                    placeholder = { Text("偏好：更复古 / 保留高光 / 试黑白", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    enabled = !loading,
                    onClick = { trigger() },
                    colors = ButtonDefaults.buttonColors(containerColor = DarkroomColors.AmberAccent, contentColor = Color(0xFF14120F))
                ) {
                    Text(if (loading) "思考中" else if (result == null) "优化" else "换一批", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (!isConfigured) {
                OutlinedButton(onClick = { onDismiss(); onOpenSettings() }, modifier = Modifier.fillMaxWidth()) {
                    Text("去「我的」填写 DeepSeek API Key", color = DarkroomColors.AmberAccent, fontSize = 12.sp)
                }
            }
            error?.let { Text(it, color = Color(0xFFFF9284), fontSize = 12.sp) }
            if (loading) {
                Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = DarkroomColors.AmberAccent, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                        Text("正在点评画面并生成真实暗房方案…", color = DarkroomColors.TextSecondary, fontSize = 12.sp)
                    }
                }
            }
            result?.let { (optRes, thumbs) ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DarkroomColors.BgRaised,
                    border = BorderStroke(0.8.dp, DarkroomColors.AmberAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "AI 点评：${optRes.critique}",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                optRes.plans.forEachIndexed { idx, plan ->
                    val bmp = thumbs.getOrNull(idx)
                    val filmLabel = filmStocks.firstOrNull { it.index == plan.settings.filmIndex }?.shortName ?: "胶卷"
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DarkroomColors.BgRaised,
                        border = BorderStroke(0.8.dp, DarkroomColors.BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onApplyPlan(plan)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 88.dp, height = 66.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0A0A09)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (bmp != null) {
                                    Image(bmp.displayImage(), plan.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(plan.title, color = DarkroomColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(plan.styleTag, color = DarkroomColors.AmberAccent, fontSize = 10.sp)
                                }
                                Text(filmLabel, color = DarkroomColors.TextSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                Text(plan.reason, color = DarkroomColors.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiCommandBottomSheet(
    isConfigured: Boolean,
    photoCount: Int,
    onPlanCommand: suspend (String, (Int, Int, String) -> Unit) -> Result<Pair<AiBatchPlan, BatchPlanPreview>>,
    onCommitPlan: (BatchPlanPreview) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var command by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var planned by remember { mutableStateOf<Pair<AiBatchPlan, BatchPlanPreview>?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DarkroomColors.BgSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("一句话暗房（当前 $photoCount 张）", color = DarkroomColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = DarkroomColors.TextSecondary)
                }
            }
            Text("本地 OpenCV 先免费检测虚焦与曝光，再由 DeepSeek 生成安全执行计划（绝不直接删原片）。", color = DarkroomColors.TextMuted, fontSize = 11.sp)
            OutlinedTextField(
                value = command,
                onValueChange = { command = it; planned = null },
                placeholder = { Text("例：把糊的扔到待删，其余用富士经典负片，过曝压高光", fontSize = 12.sp) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            if (!isConfigured) {
                OutlinedButton(onClick = { onDismiss(); onOpenSettings() }, modifier = Modifier.fillMaxWidth()) {
                    Text("去「我的」填写 DeepSeek API Key", color = DarkroomColors.AmberAccent, fontSize = 12.sp)
                }
            }
            progress?.let { Text(it, color = DarkroomColors.AmberAccent, fontSize = 11.sp) }
            error?.let { Text(it, color = Color(0xFFFF9284), fontSize = 12.sp) }
            planned?.let { (plan, prev) ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = DarkroomColors.BgRaised,
                    border = BorderStroke(0.9.dp, DarkroomColors.AmberAccent.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("计划卡：${plan.summary}", color = DarkroomColors.AmberAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("· 命中照片：${prev.matchedKeys.size} 张", color = DarkroomColors.TextPrimary, fontSize = 12.sp)
                        if (plan.markBlurryExcluded) Text("· 虚焦移入「待删」：${prev.blurryKeys.size} 张", color = Color(0xFFFF9284), fontSize = 12.sp)
                        prev.resolvedRecipeName?.let { Text("· 套用配方：$it", color = DarkroomColors.TextPrimary, fontSize = 12.sp) }
                        if (prev.resolvedRecipeName == null) prev.resolvedFilmName?.let { Text("· 切换胶卷：$it", color = DarkroomColors.TextPrimary, fontSize = 12.sp) }
                        if (plan.autoFixOverexposed) Text("· 过曝压高光：${prev.overexposedKeys.size} 张", color = DarkroomColors.TextPrimary, fontSize = 12.sp)
                        if (plan.autoFixUnderexposed) Text("· 偏暗提阴影：${prev.underexposedKeys.size} 张", color = DarkroomColors.TextPrimary, fontSize = 12.sp)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    enabled = !busy && command.isNotBlank() && isConfigured && photoCount > 0,
                    onClick = {
                        busy = true; error = null; planned = null
                        scope.launch {
                            val res = onPlanCommand(command) { i, n, name -> progress = "本地体检 $i/$n · $name" }
                            busy = false; progress = null
                            res.onSuccess { planned = it }.onFailure { error = it.message ?: "解析失败" }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (busy) "分析中…" else "生成计划", fontSize = 13.sp) }
                Button(
                    enabled = planned != null,
                    onClick = {
                        planned?.let { (_, prev) -> onCommitPlan(prev) }
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DarkroomColors.AmberAccent, contentColor = Color(0xFF14120F)),
                    modifier = Modifier.weight(1f)
                ) { Text("确认执行", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
