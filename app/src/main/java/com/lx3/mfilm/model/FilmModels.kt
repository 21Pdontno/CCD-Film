package com.lx3.mfilm.model

import android.net.Uri
import androidx.compose.ui.graphics.Color

enum class MainTab(val label: String) {
    CAMERA("相机"),
    FRAMES("边框"),
    PROFILE("我的")
}

enum class FilmCategory(val label: String) {
    FAVORITES("收藏"),
    ALL("全部"),
    NEGATIVE("负片"),
    CINEMA("电影"),
    SLIDE("反转片"),
    BW("黑白")
}

enum class BwColorFilter(val label: String, val tintColor: Color) {
    NONE("无滤镜", Color(0xFF8A847B)),
    YELLOW("黄镜", Color(0xFFF2C94C)),
    ORANGE("橙镜", Color(0xFFEB8A3E)),
    RED("红镜", Color(0xFFE0442F)),
    GREEN("绿镜", Color(0xFF4CA67B))
}

enum class PrintPaperProfile(val label: String, val shortLabel: String, val desc: String) {
    STANDARD("标准扫描", "标准", "底片直扫 · 保持原卷色彩"),
    KODAK_PORTRA_ENDURA("Kodak Portra Endura", "Portra纸", "人像暖调 · 奶油高光与柔肤"),
    KODAK_SUPRA_ENDURA("Kodak Supra Endura", "Supra纸", "商业明快 · 利落反差与鲜活色彩"),
    KODAK_METALLIC("Kodak Endura Metallic", "金属纸", "冷锐珍珠光泽 · 深邃立体黑位"),
    FUJI_CRYSTAL("Fuji Crystal Archive", "富士水晶", "纯净高光 · 暗部清冷青绿"),
    FUJI_DEEP_MATTE("Fuji Deep Matte", "天鹅绒哑光", "高级雾面低反差 · 柔和微抬黑位"),
    CINE_2383("Kodak Vision 2383", "2383电影", "经典好莱坞印片 · 青绿暗部暖高光"),
    CINE_2393("Kodak Vision 2393", "2393电影", "高反差影院印片 · 深沉戏剧张力"),
    FUJI_3513DI("Fuji Eterna 3513DI", "3513日系", "日系电影发行片 · 柔和肩部青调"),
    ILFORD_WARMTONE("Ilford Warmtone FB", "巴里塔暖纸", "米白暖纸基 · 温润棕黑银盐影调")
}

enum class FilmFrameStyle(val label: String, val shortLabel: String, val desc: String) {
    NONE("无边框", "无框", "原始画幅直出"),
    GALLERY_EXIF("画廊白边", "画廊白边", "美术馆留白 · 可排印机型与参数"),
    INSTAX_MINI("拍立得相纸", "拍立得", "经典奶油白边 · 支持纯白留白"),
    POLAROID_600("宝丽来 600", "宝丽来", "复古方幅纸质纹理 · 支持纯白留白"),
    FILM_35MM("35mm 底片", "35mm底片", "黑色齿孔胶片边 · 暖橙边码"),
    ALBUMEN_CARD("蛋白印相纸托", "名片纸托", "十九世纪馆藏扫描 · 竖幅署名纸托"),
    SLIDE_MOUNT("反转片幻灯框", "反转片", "经典 2×2 复古纸夹幻灯片框")
}

enum class DateStampFormat(val label: String) {
    CLASSIC_SHORT("'YY MM DD"),
    FULL_DOT("YYYY.MM.DD")
}

data class AppPreferences(
    val exportExif: Boolean = true,
    val writeFilmTag: Boolean = true,
    val jpegQuality: Int = 95,
    val preferRaw: Boolean = true,
    val defaultDateStamp: Boolean = false,
    val dateStampFormat: DateStampFormat = DateStampFormat.CLASSIC_SHORT,
    val favoriteFilmKeys: Set<String> = setOf("sf_portra400", "classic_neg", "cinestill800t", "trix400"),
    val favoritePaperNames: Set<String> = setOf("KODAK_PORTRA_ENDURA", "FUJI_DEEP_MATTE", "CINE_2383"),
    val lastSafTreeUri: String? = null
)

data class FilmStock(
    val index: Int,              // 0..25 builtin, -1 custom .cube
    val key: String,
    val brand: String,           // "KODAK", "FUJI", "CINESTILL", "ILFORD", "AGFA"
    val displayName: String,
    val shortName: String,
    val codeLabel: String,
    val isoLabel: String,
    val subtitle: String,
    val tags: List<String>,      // e.g. listOf("#人像", "#日光")
    val category: FilmCategory,
    val engineBadge: String,
    val accentColor: Color,
    val canisterBg: Color,       // Realistic film canister body color
    val canisterStripe: Color,   // Secondary brand stripe on canister
    val isMono: Boolean = false,
    val isCustom: Boolean = false
)

val BuiltinFilmStocks: List<FilmStock> = listOf(
    // --- Color Negatives (12) ---
    FilmStock(0, "sf_portra400", "KODAK", "Kodak Portra 400", "Portra 400", "PORTRA 400", "400", "温柔肤色 · 宽容阴影", listOf("#人像", "#日光"), FilmCategory.NEGATIVE, "Spektra", Color(0xFFECA834), Color(0xFFD69A2B), Color(0xFF1F1B16)),
    FilmStock(1, "sf_portra160", "KODAK", "Kodak Portra 160", "Portra 160", "PORTRA 160", "160", "细腻柔润 · 清透人像", listOf("#人像", "#室内"), FilmCategory.NEGATIVE, "Spektra", Color(0xFFE5B87A), Color(0xFFDEC18A), Color(0xFF2B241B)),
    FilmStock(2, "sf_portra800", "KODAK", "Kodak Portra 800", "Portra 800", "PORTRA 800", "800", "暗光暖润 · 细腻颗粒", listOf("#弱光", "#人像"), FilmCategory.NEGATIVE, "Spektra", Color(0xFFD98B3E), Color(0xFFC97824), Color(0xFF1A1612)),
    FilmStock(3, "sf_gold200", "KODAK", "Kodak Gold 200", "Gold 200", "GOLD 200", "200", "复古暖金 · 晴日日常", listOf("#日光", "#复古"), FilmCategory.NEGATIVE, "Spektra", Color(0xFFF2C94C), Color(0xFFE8B923), Color(0xFF9E261B)),
    FilmStock(4, "sf_ektar100", "KODAK", "Kodak Ektar 100", "Ektar 100", "EKTAR 100", "100", "高饱和度 · 极细微粒", listOf("#风光", "#室外"), FilmCategory.NEGATIVE, "Spektra", Color(0xFFE05A47), Color(0xFFC93A2B), Color(0xFF1E1A18)),
    FilmStock(5, "sf_pro400h", "FUJI", "Fujifilm Pro 400H", "Pro 400H", "PRO 400H", "400", "空气青绿 · 日系柔肤", listOf("#人像", "#日系"), FilmCategory.NEGATIVE, "Spektra", Color(0xFF63B995), Color(0xFF2D7A5E), Color(0xFFE8ECE9)),
    FilmStock(17, "classic_neg", "FUJI", "Fuji Classic Neg", "Classic Neg", "NC 400", "400", "硬朗街拍 · 青绿暗部", listOf("#街拍", "#复古"), FilmCategory.NEGATIVE, "Lab", Color(0xFF53A68A), Color(0xFF1F5C48), Color(0xFFD9A648)),
    FilmStock(10, "superia400", "FUJI", "Fujifilm Superia 400", "Superia 400", "SUPERIA 400", "400", "清透翠绿 · 街头日常", listOf("#街拍", "#日光"), FilmCategory.NEGATIVE, "M-Film", Color(0xFF4CA67B), Color(0xFF1E824C), Color(0xFFC9302C)),
    FilmStock(18, "fuji_c200", "FUJI", "Fujicolor C200", "Fuji C200", "C200", "200", "清新淡绿 · 日系青春", listOf("#日光", "#日系"), FilmCategory.NEGATIVE, "Lab", Color(0xFF6CC088), Color(0xFF2E9E5B), Color(0xFFF0F4F1)),
    FilmStock(19, "colorplus200", "KODAK", "Kodak ColorPlus 200", "ColorPlus", "COLORPLUS", "200", "暖橙怀旧 · 柔和反差", listOf("#复古", "#室外"), FilmCategory.NEGATIVE, "Lab", Color(0xFFE8A44B), Color(0xFFD99526), Color(0xFF7D2518)),
    FilmStock(20, "ultramax400", "KODAK", "Kodak UltraMax 400", "UltraMax", "ULTRAMAX", "400", "明快蓝天 · 鲜活日常", listOf("#室外", "#风光"), FilmCategory.NEGATIVE, "Lab", Color(0xFFE87E3C), Color(0xFFE5A91A), Color(0xFF1B4D89)),
    FilmStock(11, "portra_classic", "KODAK", "Portra 400 Classic", "Portra 暖调", "PORTRA CL", "400", "经典暖调 · 温柔胶片", listOf("#人像", "#复古"), FilmCategory.NEGATIVE, "M-Film", Color(0xFFDDA15E), Color(0xFFC68A47), Color(0xFF2B2219)),

    // --- Cinema & Editorial (6) ---
    FilmStock(9, "cinestill800t", "CINESTILL", "CineStill 800T", "800T 电影", "800T CINE", "800", "招牌红晕 · 霓虹夜景", listOf("#夜景", "#电影"), FilmCategory.CINEMA, "M-Film", Color(0xFFE0442F), Color(0xFF9E1F1B), Color(0xFF22303C)),
    FilmStock(21, "cinestill400d", "CINESTILL", "CineStill 400D", "400D 日光", "400D CINE", "400", "日光电影 · 柔和红晕", listOf("#日光", "#电影"), FilmCategory.CINEMA, "Lab", Color(0xFFE86A42), Color(0xFFC44926), Color(0xFFE8DFD1)),
    FilmStock(16, "vision3_500t", "KODAK", "Kodak Vision3 500T", "Vision3 500T", "500T V3", "500", "电影负片 · 青绿暗调", listOf("#夜景", "#电影"), FilmCategory.CINEMA, "Lab", Color(0xFF4EA8B8), Color(0xFF1D4F5E), Color(0xFFE5A934)),
    FilmStock(22, "vision3_250d", "KODAK", "Kodak Vision3 250D", "Vision3 250D", "250D V3", "250", "好莱坞日光 · 奶油高光", listOf("#日光", "#电影"), FilmCategory.CINEMA, "Lab", Color(0xFFD99A55), Color(0xFF8C5B28), Color(0xFFF2C94C)),
    FilmStock(15, "classic_chrome", "FUJI", "Fuji Classic Chrome", "Classic Chrome", "CHRO 100", "100", "低饱和纪实 · 深青天空", listOf("#纪实", "#街拍"), FilmCategory.CINEMA, "Lab", Color(0xFF6C92B0), Color(0xFF33495E), Color(0xFFD6CEC2)),
    FilmStock(23, "agfa_vista200", "AGFA", "Agfa Vista 200", "Agfa Vista", "VISTA 200", "200", "传奇德味 · 浓郁红橙", listOf("#复古", "#街拍"), FilmCategory.CINEMA, "Lab", Color(0xFFD64933), Color(0xFFB82921), Color(0xFFF2ECE4)),

    // --- Slide / Reversal (4) ---
    FilmStock(6, "sf_kodachrome64", "KODAK", "Kodak Kodachrome 64", "Kodachrome", "KODA 64", "64", "传奇纪实 · 沉稳厚重", listOf("#纪实", "#反转片"), FilmCategory.SLIDE, "Spektra", Color(0xFFC96A4B), Color(0xFFB52B21), Color(0xFFE8B923)),
    FilmStock(7, "sf_provia100f", "FUJI", "Fujifilm Provia 100F", "Provia 100F", "PROVIA 100", "100", "精准通透 · 日光正片", listOf("#风光", "#室外"), FilmCategory.SLIDE, "Spektra", Color(0xFF5FA8D3), Color(0xFF23648E), Color(0xFFE6EDF2)),
    FilmStock(8, "sf_velvia100", "FUJI", "Fujifilm Velvia 100", "Velvia 100", "VELVIA 100", "100", "浓郁日落 · 瑰丽风光", listOf("#风光", "#反转片"), FilmCategory.SLIDE, "Spektra", Color(0xFF9B6DD9), Color(0xFF583482), Color(0xFFD93860)),
    FilmStock(12, "velvia50", "FUJI", "Fujifilm Velvia 50", "Velvia 50", "VELVIA 50", "50", "极致浓艳 · 经典反转", listOf("#风光", "#反转片"), FilmCategory.SLIDE, "M-Film", Color(0xFF8C5AD9), Color(0xFF4B2878), Color(0xFF2E9E5B)),

    // --- Black & White Silver Halide (4) ---
    FilmStock(13, "trix400", "KODAK", "Kodak Tri-X 400", "Tri-X 400", "TRI-X 400", "400", "硬朗反差 · 粗犷银盐", listOf("#黑白", "#街拍"), FilmCategory.BW, "M-Film", Color(0xFFD6D2C8), Color(0xFF232220), Color(0xFFE5A934), isMono = true),
    FilmStock(14, "hp5", "ILFORD", "Ilford HP5 Plus", "HP5 400", "HP5 PLUS", "400", "高宽容度 · 柔和灰阶", listOf("#黑白", "#人像"), FilmCategory.BW, "M-Film", Color(0xFFA8A39A), Color(0xFF3A3937), Color(0xFFECE8E1), isMono = true),
    FilmStock(24, "acros100", "FUJI", "Fujifilm Acros 100", "Acros 100", "ACROS 100", "100", "极细微粒 · 深邃黑位", listOf("#黑白", "#静物"), FilmCategory.BW, "Lab", Color(0xFFC4C2BC), Color(0xFF1D2421), Color(0xFF53A68A), isMono = true),
    FilmStock(25, "doublex5222", "KODAK", "Kodak Double-X 5222", "Double-X", "5222 B&W", "250", "黑白电影 · 银灰戏剧", listOf("#黑白", "#电影"), FilmCategory.BW, "Lab", Color(0xFFB5B2AA), Color(0xFF2B2B2B), Color(0xFFC7C2B8), isMono = true),
)

data class PhotoAdjustments(
    val brightness: Float = 0f, val brilliance: Float = 0f,
    val contrast: Float = 0f, val saturation: Float = 0f, val vibrance: Float = 0f,
    val highlights: Float = 0f, val shadows: Float = 0f, val sharpness: Float = 0f,
    val smooth: Float = 0f, val slim: Float = 0f, val waist: Float = 0f,
    val waistX: Float = .5f, val waistY: Float = .6f,
    val ratio: Float = 0f, val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f,
    val frameX: Float = 0f, val frameY: Float = 0f, val frameZoom: Float = 1f
)

data class FaceRegion(val x: Float, val y: Float, val eyeSpan: Float,
    val leftJawX: Float, val leftJawY: Float, val rightJawX: Float, val rightJawY: Float)

data class DevelopSettings(
    val adjustments: PhotoAdjustments = PhotoAdjustments(),
    val filmIndex: Int = 0,
    val intensity: Float = 1.0f,
    val exposureEv: Float = 0.0f,
    val warmth: Float = 0.0f,
    val tint: Float = 0.0f,
    val pushStops: Float = 0.0f,
    val bwFilter: BwColorFilter = BwColorFilter.NONE,
    val halationScale: Float = 1.0f,
    val halationThreshold: Float = 0.0f,
    val bloomScale: Float = 0.0f,
    val grainScale: Float = 1.0f,
    val grainSize: Float = 1.0f,
    val vignetteScale: Float = 1.0f,
    val printPaper: PrintPaperProfile = PrintPaperProfile.STANDARD,
    val frameStyle: FilmFrameStyle = FilmFrameStyle.NONE,
    val dateStampEnabled: Boolean = false
) {
    val isModified: Boolean
        get() = adjustments != PhotoAdjustments() || intensity != 1.0f ||
            exposureEv != 0.0f ||
            warmth != 0.0f ||
            tint != 0.0f ||
            pushStops != 0.0f ||
            bwFilter != BwColorFilter.NONE ||
            halationScale != 1.0f ||
            halationThreshold != 0.0f ||
            bloomScale != 0.0f ||
            grainScale != 1.0f ||
            grainSize != 1.0f ||
            vignetteScale != 1.0f ||
            printPaper != PrintPaperProfile.STANDARD ||
            frameStyle != FilmFrameStyle.NONE ||
            dateStampEnabled
}

enum class PhotoSourceType {
    USB_MSC,
    USB_MTP,
    SAF_TREE,
    LOCAL_URI
}

data class CameraPhotoItem(
    val id: String,
    val baseName: String,
    val folderName: String,
    val sourceType: PhotoSourceType,
    val rawPath: String? = null,
    val jpgPath: String? = null,
    val mtpObjectHandle: Int? = null,
    val scanGeneration: Long = 0,
    val localUri: Uri? = null,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L
) {
    val rawExt: String
        get() = rawPath?.substringAfterLast('.', "")?.uppercase()?.ifBlank { "RAW" } ?: "RAW"

    val hasRaw: Boolean
        get() = rawPath != null || (localUri != null && baseName.lowercase().substringAfterLast('.', "") in ALL_RAW_EXTS)
    val hasJpg: Boolean get() = jpgPath != null || (localUri != null && !hasRaw)

    val badgeText: String
        get() = when {
            rawPath != null && jpgPath != null -> "RAW+JPG"
            hasRaw -> rawExt.take(4)
            else -> "JPG"
        }
}

val ALL_RAW_EXTS: Set<String> = setOf(
    "rw2", "raw",
    "cr2", "crw", "cr3",
    "nef", "nrw",
    "arw", "srf", "sr2",
    "raf",
    "orf",
    "dng",
    "pef", "mrw",
    "kdc", "dcr",
    "x3f", "srw", "erf", "3fr", "iiq"
)

sealed class CameraConnectionState {
    data object Disconnected : CameraConnectionState()
    data class RequestingPermission(val deviceName: String) : CameraConnectionState()
    data class Connecting(val deviceName: String) : CameraConnectionState()
    data class ConnectedMsc(val deviceName: String, val volumeLabel: String) : CameraConnectionState()
    data class ConnectedMtp(val deviceName: String) : CameraConnectionState()
    data class Error(val message: String) : CameraConnectionState()
}
