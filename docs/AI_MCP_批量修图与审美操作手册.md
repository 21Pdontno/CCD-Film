# CCD-Film Desktop MCP · 批量操作逻辑与修图审美实战手册

> **给另一个窗口 AI 的说明**：在开始操作照片之前，请先通读本手册，再按「**接入自检 → 扫盘抽样 → 视觉看图反馈 → 小步微调 → 固化配方 → 批量导出 → 结果复核**」的闭环执行。**严格禁止臆造任何枚举名、修改/删除原片，或未经抽样预览就直接批量渲染整个目录。**

---

## 一、接入配置与运行环境

- **MCP 启动命令（Windows 无窗口 stdio，基于官方 `io.modelcontextprotocol:kotlin-sdk:0.4.0`）**：
  - `D:\LX3-MFilm\deliverables\Windows\CCD-Film-v6\ccd-film-mcp.cmd`
- **客户端配置示例**：
  ```json
  {
    "mcpServers": {
      "ccd-film": {
        "command": "D:\\LX3-MFilm\\deliverables\\Windows\\CCD-Film-v6\\ccd-film-mcp.cmd",
        "args": []
      }
    }
  }
  ```
- **共享数据路径（与桌面 GUI 实时互通）**：
  - 配方与偏好：`D:\LX3-MFilm\deliverables\Windows\CCD-Film-v6\Data\settings\`（Jetpack DataStore `.preferences_pb`）
  - 自定义 `.cube` LUT 仓库：`Data\settings\recipe_luts\`
  - 默认导出目录：`D:\LX3-MFilm\deliverables\Windows\CCD-Film-v6\Pictures\CCD-Film\`
- **协议内自带的指南（建议启动后优先调用）**：
  - Tool：`get_project_guide`（含完整架构、反馈闭环与报错自愈表）
  - Resources：`ccd-film://docs/architecture`、`ccd-film://docs/playbook`、`ccd-film://catalog/films`、`ccd-film://catalog/papers`、`ccd-film://catalog/frames`、`ccd-film://state/recipes`、`ccd-film://state/preferences`
  - Prompts：`ccd_film_quickstart`、`batch_develop_workflow`、`portrait_retouch_guide`

---

## 二、项目底层运行逻辑（真实渲染顺序）

理解处理顺序才能判断参数该怎么调、为什么某个参数会相互影响：

1. **解码与 RAW+JPG 配对**：
   - RAW（ARW/CR2/CR3/NEF/RW2/DNG/RAF/ORF/PEF 等）走 **LibRaw 0.22.3**，保留 16-bit 线性高光余量；普通位图（JPG/PNG/WebP/TIFF/BMP）走 **TwelveMonkeys ImageIO 3.15.3**，HEIC/AVIF 兜底走 `pillow-heif`。
   - 同目录同名 RAW+JPG 自动合并成一组；默认 `preferRaw=true`，若首选文件解码失败会自动回退到另一份（返回 `usedFallback: true`）。
2. **几何与人像层（`PhotoEditor` + `GPUPixel curveWarp`）**：
   - 先做裁切构图（`ratio/zoom/x/y`），再对最多 16 张人脸做轮廓形变（`slim` 瘦脸、`jawTrim` 收下颌，保留五官与下巴尖）与手动局部收腰（`waist/waistX/waistY`）。
3. **线性影调层（在进入胶片曲线之前执行，避免高光死白/暗部死黑）**：
   - `brightness`、`brilliance`、`contrast`、`highlights`（**负值会压缩 RAW 线性过曝余量**）、`shadows`、`whites`、`blacks`、`fade`（黑位微抬空气感）、`vibrance`、`saturation`。
4. **胶片显影层（`FilmEngine` + `smol-cube`）**：
   - 应用 32 款内置 Cineon 33³ 胶片 LUT（`filmIndex: 0..31` 或 `filmKey`）或自定义 `.cube` 3D-LUT（`filmIndex: -1` + `cubeHash`）。
   - 随后叠加暗房参数：`exposureEv(-4..4)`、`warmth(-1..1)`、`tint(-1..1)`、`pushStops(-1..3)`、`bwFilter`、`halationScale`/`halationThreshold`、`bloomScale`、`grainScale`/`grainSize`、`vignetteScale`、`printPaper`。
5. **OpenCV 空间滤波层（`OpenCvOps`，在胶片显影后执行）**：
   - `chromaNoise`（YCrCb 色度通道 `bilateralFilter`，去高 ISO 彩噪不糊纹理）、`smooth`（双边磨皮，自动椭圆避开眼带）、`clarity`（大半径 `GaussianBlur` 反锐化遮罩，增强中频立体感）、`sharpness`（小半径精细锐化）。
6. **封装导出层（`FrameRenderer` + `Apache Commons Imaging 1.0.0-alpha6` / `ImageIO PNG`）**：
   - 日期印（`dateStampEnabled`）→ 13 款预设或 DIY 边框 → 默认导出 JPEG（无损写入 EXIF 与胶片标记）；传入 `format: "png"`（或在软件「我的 → 导出格式」选 `PNG 无损`）则输出无损 24-bit RGB PNG（体积较大，不含相机 EXIF）。

> **核心审美推论**：**先救光比（线性层），再定色调（胶片+相纸），最后加质感（颗粒/红晕/清晰度/边框）**。如果原图高光炸白或欠曝 1.5 档，直接换胶卷只会越来越脏，必须先在 `highlights`/`shadows`/`exposureEv` 把影调地基拉稳。

---

## 三、批量操作标准 SOP（16 个工具怎么组合）

### 1. 安全红线（必须遵守）
- 相机/存储卡源目录**严格只读**，绝不写入或删除任何原片。
- `batch_export` **禁止**将 `outputDir` 指向 `DCIM` 目录；优先放进独立输出目录（如 `D:\Output\2026-12-XX`）或留空使用默认 `Pictures\CCD-Film\<subFolder>`。
- 若需从相机卡拷回备份，用 `batch_import_copy`（默认 `skipExisting=true`，保留 RAW+JPG 配对与子目录结构）。

### 2. 标准 7 步批量流程

1. **查目录与已有配方**：
   - 调 `list_catalog`（可按 `category` / `sceneTag` 筛选）与 `list_recipes`，**所有枚举名以返回值为准**。
2. **分页扫盘（防大目录刷爆上下文）**：
   - 调 `list_photos(dir="...", limit=50, offset=0)` 获取 `total`、`rawCount`、`pairedCount`。
   - 目录超过 200 张时，按光线/时间/场景**分组抽样**（例如白天外景、逆光人像、室内弱光、夜景霓虹各选 1–2 张，不要只看第 1 张就一刀切套全卷！）。
3. **样片探测（可选人脸/EXIF 摸底）**：
   - 调 `inspect_photo(path, detectFaces=true)` 确认曝光参数、机型、日期及是否有人脸。
4. **看图预览与闭环反馈微调**：
   - 调 `render_preview(path, maxDim=768, includeImageBase64=true, settings=...)` 直接观察成片；
   - 再调一次 `render_preview(compareOriginal=true, maxDim=768, includeImageBase64=true)` 与原图对比；
   - 每次只改 **1–3 个参数**，重新预览验证，直到色调、反差、肤色和颗粒都干净自然。
5. **固化命名配方（与桌面 GUI 实时同步）**：
   - 调 `save_recipe(name="...", overwrite=true, settings=...)`。建议按「场景 + 风格」命名，例如：`日光人像_Portra400柔光`、`阴天街拍_ClassicNeg`、`夜景霓虹_800T轻微红晕`。
6. **批量导出（按数量分流）**：
   - **输出格式**：默认读软件偏好（JPEG），需要无损归档/二次精修时传 `format: "png"`（24-bit 无损 PNG，不含相机 EXIF，单张体积显著大于 JPG）。
   - **≤ 20 张**：直接用 `batch_export` 同步执行（建议同时传 `keepFilename=true`、`skipExisting=true` 方便断点续跑，避免重复生成时间戳副本）。
   - **> 20 张或全尺寸 RAW**：必须用 **`batch_job_start`**，拿到 `jobId` 后每 **1–2 秒**轮询 `batch_job_status`（`includeResults=false`），直到 `status` 为 `completed`/`cancelled`/`failed`。如需中止调 `batch_job_cancel`。
7. **结果复核与汇报**：
   - 完成时检查 `succeeded` / `failed` / `skipped` / `elapsedMs` / `outputDir`；
   - 若 `failed > 0`，再调 `batch_job_status(jobId, includeResults=true)` 提取具体失败文件名与原因；
   - 最终向 CC 汇报：用了什么胶片/配方、核心参数、为什么这么调、导出统计与路径，以及随机抽检 1–2 张导出成片后的质量评价。

### 3. 批量分组策略（提升整组成片率的秘诀）
不要把 **晴天正午 + 室内黄灯 + 夜景霓虹** 用同一套 `exposureEv` 和 `warmth` 硬套！正确做法：
- 先按 `list_photos` 的目录/时间/EXIF（或抽样预览）分成 2–4 个光线组；
- 每组分别定 1 个配方（可共用同一主胶卷保持影集统一感，只微调 `exposureEv`、`warmth`、`highlights`、`shadows`、`chromaNoise` 和 `halationScale`）；
- 分组导出到 `subFolder`（如 `01_日光`、`02_室内`、`03_夜景`）。

---

## 四、怎么操作才能明显提高修图审美（核心准则）

> 好的胶片感 = **克制 + 层次 + 情绪统一**，不是把所有滑块拉满。老 CCD（如松下 LX3）本身的魅力在于**厚润的中调、自然的高光过渡和轻微颗粒**，AI 调色最容易犯的 4 个毛病是：**① 过度提亮阴影导致发灰发脏 ② 过曝/饱和过头变塑料糖水片 ③ 红晕/颗粒/清晰度全拉满显廉价 ④ 瘦脸过猛把背景拉弯**。

### 1. 五步审美自检法（每次 `render_preview` 必看）

看返回图片时，逐项回答这 5 个问题，发现一项不对就针对性改 1–2 个参数：

1. **高光是否“奶油”而不是“死白”？**
   - 天空/额头/白衬衫出现刺眼大片死白 → `highlights: -0.25 .. -0.55`、`whites: -0.15 .. -0.35`（RAW 可同时 `exposureEv: -0.2 .. -0.5`）。
2. **暗部是否“有呼吸感”而不是“灰雾或死黑”？**
   - 黑发/外套糊成一团没纹理 → `shadows: +0.20 .. +0.45`（慎超过 `+0.60`，否则整张发平）；
   - 画面发灰发飘、黑位不实 → `blacks: -0.10 .. -0.25`、`contrast: +0.08 .. +0.18`（比猛拉 `saturation` 高级得多！）。
3. **肤色是否通透干净、不发黄发绿？**
   - 人像先避开重绿偏卷（除非刻意做日系氛围）；肤色发暗 → `brilliance: +0.12 .. +0.25`、`warmth: +0.05 .. +0.15`；肤色发闷 → 略减 `clarity(-0.08 .. 0)`、轻开 `smooth(0.15 .. 0.30)`；肤色发橙发脏 → 降 `saturation(-0.08 .. -0.15)`、微调 `tint` 向青/品微修。
4. **胶片质感是否“似有若无、耐看高级”？**
   - **颗粒**：日光低感卷 `grainScale: 0.45 .. 0.85`、`grainSize: 0.8 .. 1.0`；夜景/黑白纪实 `grainScale: 0.90 .. 1.45`。
   - **红晕**：只有画面存在**强点光源/霓虹/逆光发丝**时才开 `halationScale: 0.6 .. 1.3`，白天阴天/室内白墙关低到 `0.0 .. 0.3`。
   - **清晰度与锐化**：风光建筑 `clarity: +0.12 .. +0.28`、`sharpness: +0.15 .. +0.30`；人像 `clarity: -0.05 .. +0.10`、`sharpness: +0.10 .. +0.20`（永远记住：**高清不是把毛孔锐成砂纸**）。
5. **边框与比例是否服务主题？**
   - 成组发朋友圈/归档：**先统一无框或统一同一款画廊白边**（`GALLERY_EXIF`），不要每张换不同边框造成杂乱。
   - 摄影感最稳组合：`GALLERY_EXIF`（美术馆 EXIF 排印）、`POLAROID_BLACK`（暗调/夜景）、`FILM_120_6X6`（方构图静物/人像）、`INSTAX_WIDE`（横幅合影/旅行）。

### 2. 场景化审美起步配方（全部使用项目真实枚举，直接可抄）

| 场景风格 | `filmKey` | `printPaper` | 核心起步参数（按样片微调） |
|---|---|---|---|
| **温柔日光人像** | `sf_portra400` 或 `portra_classic` | `KODAK_PORTRA_ENDURA` | `exposureEv:+0.2`, `highlights:-0.30`, `shadows:+0.28`, `whites:-0.10`, `contrast:+0.08`, `fade:0.08`, `brilliance:+0.15`, `grainScale:0.65`, `halationScale:0.25` |
| **日系空气清透** | `sf_pro400h` 或 `fuji_c200` | `FUJI_DEEP_MATTE` | `exposureEv:+0.35`, `highlights:-0.35`, `shadows:+0.35`, `blacks:+0.08`, `contrast:-0.05`, `fade:0.15`, `warmth:-0.06`, `vibrance:+0.10`, `grainScale:0.55` |
| **复古暖金晴日** | `sf_gold200` 或 `colorplus200` | `KODAK_PORTRA_ENDURA` | `highlights:-0.25`, `shadows:+0.20`, `contrast:+0.12`, `warmth:+0.12`, `saturation:+0.08`, `bloomScale:0.18`, `grainScale:0.80` |
| **硬朗街头纪实** | `classic_neg` 或 `agfa_vista200` | `FUJI_CRYSTAL` | `highlights:-0.35`, `shadows:+0.18`, `blacks:-0.18`, `contrast:+0.16`, `clarity:+0.18`, `saturation:-0.05`, `vignetteScale:1.15`, `grainScale:0.85` |
| **低饱和杂志感** | `classic_chrome` | `FUJI_3513DI` | `highlights:-0.40`, `shadows:+0.22`, `contrast:+0.14`, `clarity:+0.12`, `saturation:-0.12`, `fade:0.10`, `grainScale:0.70` |
| **霓虹夜景电影** | `cinestill800t` 或 `vision3_500t` | `CINE_2383` | `highlights:-0.45`, `shadows:+0.32`, `warmth:-0.12`, `halationScale:1.15`, `halationThreshold:-0.08`, `bloomScale:0.25`, `chromaNoise:0.45`, `grainScale:1.05` |
| **室内微光人像** | `natura1600` 或 `sf_portra800` | `FUJI_3513DI` | `exposureEv:+0.25`, `highlights:-0.25`, `shadows:+0.38`, `fade:0.12`, `chromaNoise:0.50`, `grainScale:0.95`, `smooth:0.22` |
| **经典黑白人文** | `trix400` / `doublex5222` / `acros100` | `ILFORD_WARMTONE` | `bwFilter:ORANGE`（风光压天空用 `RED`）, `highlights:-0.30`, `shadows:+0.22`, `blacks:-0.16`, `contrast:+0.18`, `clarity:+0.22`, `grainScale:1.10` |
| **浓郁风光正片** | `ektachrome_e100` 或 `velvia50` | `KODAK_SUPRA_ENDURA` | `exposureEv:-0.15`, `highlights:-0.45`, `shadows:+0.15`, `clarity:+0.18`, `vibrance:+0.15`, `grainScale:0.35`, `halationScale:0.0` |

### 3. 人像微调安全边界（杜绝“AI 网红假脸”）
- 必须先调 `inspect_photo(detectFaces=true)`，确认 `faceCount >= 1`；
- 推荐自然阈值：`slim: 0.15..0.25`、`jawTrim: 0.08..0.18`、`smooth: 0.15..0.32`；
- 每次调整后必查：**① 眼睛/鼻尖/嘴角没位移 ② 背景门框/栏杆/地平线没弯曲 ③ 皮肤保留毛孔纹理而不是塑料磨皮**。
- 大合照或多角度侧脸宁可降低到 `slim: 0.10, jawTrim: 0.05`，避免误伤边缘人物。

### 4. 参数反馈速查表（看到问题立刻对应调整）
| 画面反馈 | 优先调整 | 单步幅度 |
|---|---|---|
| 高光爆白 / 细节丢失 | `highlights ↓`、`whites ↓`、`exposureEv ↓` | `-0.20..-0.40` |
| 暗部死黑 / 死板 | `shadows ↑`、`blacks ↑` | `+0.20..+0.40` |
| 整体发灰 / 没立体感 | `blacks ↓`、`contrast ↑`、`clarity ↑` | `0.10..0.22` |
| 偏黄 / 偏暖过腻 | `warmth ↓`、`saturation ↓` | `-0.08..-0.15` |
| 偏冷 / 肤色发青 | `warmth ↑`、`tint ↑`（微向品） | `+0.06..+0.15` |
| 高 ISO 彩噪脏 | `chromaNoise ↑` | `0.30..0.60` |
| 想要胶片雾面高级感 | `fade ↑` + `FUJI_DEEP_MATTE` | `0.08..0.22` |
| 数码味太重 / 太锋利 | `clarity ↓`、`bloomScale ↑`、`grainScale ↑` | 小步微调 |

---

## 五、常见报错与自愈处理

| 报错关键词 | 原因与处理方式 |
|---|---|
| `未检测到带 DCIM 的相机盘符` | 改用显式 `dir` 参数指定本地文件夹；或提醒 CC 检查相机处于 PC/读卡器模式 |
| `已有同名配方` | 先 `list_recipes` 确认；要覆盖则传 `overwrite=true`，否则换新名字 |
| `安全限制：禁止直接向相机 DCIM 目录写入` | 留空 `outputDir`（默认 `Pictures/CCD-Film`）或指定本地非 `DCIM` 输出目录 |
| `解码失败` | 检查文件是否损坏、扩展名是否在 `supportedRawExts` / `supportedRasterExts`；配对 RAW+JPG 会自动回退另一份 |
| 批量任务中途超时/中断 | 调 `batch_job_status` 查看已完成进度；重新以 `skipExisting=true, keepFilename=true` 发起即可断点续跑 |

---

## 六、可直接发给另一个窗口 AI 的开场指令模板

> 你可以通过已连接的 `ccd-film` MCP 服务操作我的 CCD-Film 桌面版。请先调用 `get_project_guide`（或读取 `ccd-film://docs/playbook` 与本文件 `AI_MCP_批量修图与审美操作手册.md`）理解运行逻辑。
>
> 目标目录：`<填你的照片目录>`  
> 风格目标：`<例如：日系清透 / 温柔人像 / 复古街头 / 夜景电影>`  
> 要求：先按光线分组抽样，用 `render_preview(includeImageBase64=true)` 看图并对比原图，按手册审美标准小步微调后保存配方，再用 `batch_job_start` 批量导出到 `<输出目录>`，完成后汇报胶片配方、参数理由和成功/失败统计。
