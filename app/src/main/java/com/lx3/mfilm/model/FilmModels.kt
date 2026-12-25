package com.lx3.mfilm.model

import com.lx3.mfilm.platform.*
import androidx.compose.ui.graphics.Color

enum class MainTab(val label: String) {
    CAMERA("相机"),
    VIDEO("实况"),
    CHAT("AI暗房"),
    FRAMES("边框"),
    PROFILE("我的")
}

enum class LookMedium(val label: String) {
    FILM("胶片"),
    CCD("CCD")
}

enum class FilmCategory(val label: String) {
    FAVORITES("收藏"),
    ALL("全部"),
    NEGATIVE("负片"),
    CINEMA("电影"),
    SLIDE("反转片"),
    BW("黑白"),
    CCD("CCD")
}

enum class LightLeakStyle(val label: String, val desc: String) {
    NONE("无漏光", "关闭物理漏光"),
    WARM_EDGE("暖橙边漏", "经典 135 右侧琥珀暖红漏光"),
    AMBER_BOTTOM("琥珀底漏", "底片暗盒底部透出暖金余光"),
    SUNSET_FLARE("夕阳斜光", "对角线暖橙复古斜射光晕"),
    MAGENTA_BURN("洋红片头", "片头曝光边缘红紫烧灼漏光"),
    SOFT_HAZE("柔雾微光", "双侧轻柔复古暖光雾气")
}

enum class HslBand(val label: String, val swatch: Color) {
    RED("红", Color(0xFFE05246)),
    ORANGE("橙·肤", Color(0xFFEB9852)),
    YELLOW("黄", Color(0xFFE6C84C)),
    GREEN("绿", Color(0xFF54B07A)),
    BLUE("蓝", Color(0xFF4A90D9)),
    PURPLE("紫", Color(0xFFA06EE0))
}

data class HslChannel(
    val hue: Float = 0f,
    val sat: Float = 0f,
    val lum: Float = 0f
) {
    fun isNeutral(): Boolean =
        kotlin.math.abs(hue) < 1e-3f && kotlin.math.abs(sat) < 1e-3f && kotlin.math.abs(lum) < 1e-3f
}

data class HslAdjustments(
    val red: HslChannel = HslChannel(),
    val orange: HslChannel = HslChannel(),
    val yellow: HslChannel = HslChannel(),
    val green: HslChannel = HslChannel(),
    val blue: HslChannel = HslChannel(),
    val purple: HslChannel = HslChannel()
) {
    fun channel(band: HslBand): HslChannel = when (band) {
        HslBand.RED -> red ?: HslChannel()
        HslBand.ORANGE -> orange ?: HslChannel()
        HslBand.YELLOW -> yellow ?: HslChannel()
        HslBand.GREEN -> green ?: HslChannel()
        HslBand.BLUE -> blue ?: HslChannel()
        HslBand.PURPLE -> purple ?: HslChannel()
    }

    fun withChannel(band: HslBand, ch: HslChannel): HslAdjustments = when (band) {
        HslBand.RED -> copy(red = ch)
        HslBand.ORANGE -> copy(orange = ch)
        HslBand.YELLOW -> copy(yellow = ch)
        HslBand.GREEN -> copy(green = ch)
        HslBand.BLUE -> copy(blue = ch)
        HslBand.PURPLE -> copy(purple = ch)
    }

    fun isNeutral(): Boolean = HslBand.entries.all { channel(it).isNeutral() }

    fun toFloatArray18(): FloatArray {
        val out = FloatArray(18)
        HslBand.entries.forEachIndexed { idx, b ->
            val ch = channel(b)
            out[idx * 3 + 0] = ch.hue
            out[idx * 3 + 1] = ch.sat
            out[idx * 3 + 2] = ch.lum
        }
        return out
    }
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
    INSTAX_WIDE("宽幅拍立得", "宽幅拍立得", "宽屏横幅留白 · 风景与合照神器"),
    POLAROID_600("宝丽来 600", "宝丽来", "复古方幅纸质纹理 · 支持纯白留白"),
    POLAROID_BLACK("宝丽来黑框", "黑框宝丽来", "暗房炭黑方幅 · 高对比复古质感"),
    FILM_35MM("35mm 底片", "35mm底片", "黑色齿孔胶片边 · 暖橙边码"),
    FILM_120_6X6("120 中画幅", "120中画幅", "哈苏/禄来 6×6 黑边与暖黄片号"),
    DARKROOM_FILED("暗房手锉边", "手锉黑边", "放大机手工锉大底片夹 · 自然毛刺黑框"),
    ALBUMEN_CARD("蛋白印相纸托", "名片纸托", "十九世纪馆藏扫描 · 竖幅署名纸托"),
    SLIDE_MOUNT("反转片幻灯框", "反转片", "经典 2×2 复古纸夹幻灯片框"),
    BLUR_GLASS("毛玻璃悬浮", "毛玻璃框", "原图柔焦垫底 · 居中微阴影展陈"),
    DIY_CUSTOM("DIY 边框", "DIY自定义", "自由调画幅、留白、底色、EXIF 或导入透明 PNG")
}

enum class DiyFrameBackdrop(val label: String) {
    WARM_PAPER("暖棉纸"),
    PURE_WHITE("纯白"),
    CHARCOAL("炭黑"),
    DOMINANT_TINT("吸取主色"),
    BLUR_PHOTO("原图柔焦")
}

enum class DiyFrameAspect(val label: String, val ratio: Float) {
    ORIGINAL("原幅", 0f),
    SQUARE_1_1("1:1", 1f),
    PORTRAIT_4_5("4:5", 0.8f),
    PORTRAIT_3_4("3:4", 0.75f),
    STORY_9_16("9:16", 9f / 16f),
    XPAN_65_24("65:24", 65f / 24f)
}

data class DiyFrameConfig(
    val backdrop: DiyFrameBackdrop = DiyFrameBackdrop.WARM_PAPER,
    val aspect: DiyFrameAspect = DiyFrameAspect.ORIGINAL,
    val paddingFraction: Float = 0.06f,
    val bottomBoost: Float = 0.09f,
    val cornerRadiusFraction: Float = 0.0f,
    val showShadow: Boolean = true,
    val showCamera: Boolean = true,
    val showExif: Boolean = true,
    val showFilm: Boolean = true,
    val showDate: Boolean = true,
    val customPngPath: String? = null
)

enum class DateStampFormat(val label: String) {
    CLASSIC_SHORT("'YY MM DD"),
    FULL_DOT("YYYY.MM.DD")
}

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    JPEG("JPEG", "jpg", "image/jpeg"),
    PNG("PNG 无损", "png", "image/png")
}

data class AppPreferences(
    val exportExif: Boolean = true,
    val writeFilmTag: Boolean = true,
    val exportFormat: ExportFormat = ExportFormat.JPEG,
    val jpegQuality: Int = 95,
    val preferRaw: Boolean = true,
    val defaultDateStamp: Boolean = false,
    val dateStampFormat: DateStampFormat = DateStampFormat.CLASSIC_SHORT,
    val favoriteFilmKeys: Set<String> = setOf("sf_portra400", "classic_neg", "cinestill800t", "trix400"),
    val favoritePaperNames: Set<String> = setOf("KODAK_PORTRA_ENDURA", "FUJI_DEEP_MATTE", "CINE_2383"),
    val lastSafTreeUri: String? = null,
    val autoAdvanceOnRate: Boolean = false,
    val volumeKeyNavigate: Boolean = true
)

data class FilmStock(
    val index: Int,              // 0..31 film, 32..41 CCD, -1 custom .cube
    val key: String,
    val brand: String,           // "KODAK", "FUJI", "CANON", "SONY", "PANASONIC", "RICOH", "NIKON", "OLYMPUS", "CASIO", ...
    val displayName: String,
    val shortName: String,
    val codeLabel: String,
    val isoLabel: String,
    val subtitle: String,
    val tags: List<String>,      // e.g. listOf("#人像", "#日光")
    val category: FilmCategory,
    val engineBadge: String,
    val accentColor: Color,
    val canisterBg: Color,       // Film canister or CCD camera body finish
    val canisterStripe: Color,   // Secondary brand stripe / lens ring accent
    val isMono: Boolean = false,
    val isCustom: Boolean = false,
    val secondaryCategories: Set<FilmCategory> = emptySet(),
    val isCcd: Boolean = false
) {
    fun matchesCategory(cat: FilmCategory, favorites: Set<String>): Boolean = when (cat) {
        FilmCategory.FAVORITES -> key in favorites
        FilmCategory.ALL -> !isCcd
        FilmCategory.CCD -> isCcd
        else -> !isCcd && (category == cat || cat in secondaryCategories)
    }
}

val CcdBrandFilters: List<Pair<String, String>> = listOf(
    "ALL" to "全部机型",
    "LEICA" to "徕卡",
    "CANON" to "佳能",
    "SONY" to "索尼",
    "FUJI" to "富士",
    "PANASONIC" to "松下",
    "RICOH" to "理光",
    "KODAK" to "柯达",
    "NIKON" to "尼康",
    "OLYMPUS" to "奥林巴斯",
    "CASIO" to "卡西欧"
)

val FilmSceneTags: List<String> = listOf(
    "#人像", "#日系", "#复古", "#街拍", "#夜景", "#风光", "#纪实", "#静物", "#创意"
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
    FilmStock(11, "portra_classic", "KODAK", "Portra 400 Overexposed", "Portra 过曝", "PORTRA +1.5", "400", "奶油高光 · 过曝柔肤", listOf("#人像", "#日系"), FilmCategory.NEGATIVE, "M-Film", Color(0xFFF0C68A), Color(0xFFE6BC7A), Color(0xFF3A2E22)),
    FilmStock(23, "agfa_vista200", "AGFA", "Agfa Vista 200", "Agfa Vista", "VISTA 200", "200", "传奇德味 · 浓郁红橙", listOf("#复古", "#街拍"), FilmCategory.NEGATIVE, "Lab", Color(0xFFD64933), Color(0xFFB82921), Color(0xFFF2ECE4)),
    FilmStock(26, "lomo800", "LOMO", "Lomography 800", "Lomo 800", "LOMO 800", "800", "霓虹青蓝 · 浓郁夜街", listOf("#夜景", "#街拍"), FilmCategory.NEGATIVE, "Lab", Color(0xFF4BA3E3), Color(0xFF1D4F7A), Color(0xFFE86C42)),
    FilmStock(28, "natura1600", "FUJI", "Fuji Natura 1600", "Natura 1600", "NATURA 1600", "1600", "室内微光 · 日系柔肤", listOf("#人像", "#日系", "#夜景"), FilmCategory.NEGATIVE, "Lab", Color(0xFFE6A4B4), Color(0xFF2D6A56), Color(0xFFF5E6E8)),
    FilmStock(30, "polaroid_sx70", "POLAROID", "Polaroid SX-70", "SX-70 拍立得", "SX-70", "160", "复古淡青 · 奶白暗房", listOf("#复古", "#人像"), FilmCategory.NEGATIVE, "Lab", Color(0xFF6FB3B8), Color(0xFFEAE3D2), Color(0xFFC85A32)),
    FilmStock(31, "lomochrome_purple", "LOMO", "LomoChrome Purple", "紫调实验卷", "PURPLE XR", "400", "绿转紫红 · 迷幻创意", listOf("#创意", "#风光", "#复古"), FilmCategory.NEGATIVE, "Lab", Color(0xFFA66CFF), Color(0xFF4D247A), Color(0xFFD86CE0)),

    // --- Cinema & Editorial (5 + Double-X cross-listed) ---
    FilmStock(9, "cinestill800t", "CINESTILL", "CineStill 800T", "800T 电影", "800T CINE", "800", "招牌红晕 · 霓虹夜景", listOf("#夜景", "#电影"), FilmCategory.CINEMA, "M-Film", Color(0xFFE0442F), Color(0xFF9E1F1B), Color(0xFF22303C)),
    FilmStock(21, "cinestill400d", "CINESTILL", "CineStill 400D", "400D 日光", "400D CINE", "400", "日光暖橙 · 柔和红晕", listOf("#日光", "#电影"), FilmCategory.CINEMA, "Lab", Color(0xFFE86A42), Color(0xFFC44926), Color(0xFFE8DFD1)),
    FilmStock(16, "vision3_500t", "KODAK", "Kodak Vision3 500T", "Vision3 500T", "500T V3", "500", "电影负片 · 深邃青调", listOf("#夜景", "#电影"), FilmCategory.CINEMA, "Lab", Color(0xFF4EA8B8), Color(0xFF1D4F5E), Color(0xFFE5A934)),
    FilmStock(22, "vision3_250d", "KODAK", "Kodak Vision3 250D", "Vision3 250D", "250D V3", "250", "好莱坞日光 · 奶油高光", listOf("#日光", "#电影"), FilmCategory.CINEMA, "Lab", Color(0xFFD99A55), Color(0xFF8C5B28), Color(0xFFF2C94C)),
    FilmStock(15, "classic_chrome", "FUJI", "Fuji Classic Chrome", "Classic Chrome", "CHRO 100", "100", "低饱和纪实 · 深青天空", listOf("#纪实", "#街拍"), FilmCategory.CINEMA, "Lab", Color(0xFF6C92B0), Color(0xFF33495E), Color(0xFFD6CEC2)),

    // --- Slide / Reversal (5) ---
    FilmStock(6, "sf_kodachrome64", "KODAK", "Kodak Kodachrome 64", "Kodachrome", "KODA 64", "64", "传奇纪实 · 沉稳厚重", listOf("#纪实", "#反转片"), FilmCategory.SLIDE, "Spektra", Color(0xFFC96A4B), Color(0xFFB52B21), Color(0xFFE8B923)),
    FilmStock(7, "sf_provia100f", "FUJI", "Fujifilm Provia 100F", "Provia 100F", "PROVIA 100", "100", "精准通透 · 日光正片", listOf("#风光", "#室外"), FilmCategory.SLIDE, "Spektra", Color(0xFF5FA8D3), Color(0xFF23648E), Color(0xFFE6EDF2)),
    FilmStock(8, "sf_velvia100", "FUJI", "Fujifilm Velvia 100", "Velvia 100", "VELVIA 100", "100", "浓郁日落 · 瑰丽风光", listOf("#风光", "#反转片"), FilmCategory.SLIDE, "Spektra", Color(0xFF9B6DD9), Color(0xFF583482), Color(0xFFD93860)),
    FilmStock(12, "velvia50", "FUJI", "Fujifilm Velvia 50", "Velvia 50", "VELVIA 50", "50", "极致浓艳 · 经典反转", listOf("#风光", "#反转片"), FilmCategory.SLIDE, "M-Film", Color(0xFF8C5AD9), Color(0xFF4B2878), Color(0xFF2E9E5B)),
    FilmStock(27, "ektachrome_e100", "KODAK", "Kodak Ektachrome E100", "Ektachrome", "E100 SLIDE", "100", "清透冷蓝 · 现代正片", listOf("#风光", "#反转片"), FilmCategory.SLIDE, "Lab", Color(0xFF57B8FF), Color(0xFF1F5D99), Color(0xFFE8B923)),

    // --- Black & White Silver Halide (5) ---
    FilmStock(13, "trix400", "KODAK", "Kodak Tri-X 400", "Tri-X 400", "TRI-X 400", "400", "硬朗反差 · 粗犷银盐", listOf("#黑白", "#街拍"), FilmCategory.BW, "M-Film", Color(0xFFD6D2C8), Color(0xFF232220), Color(0xFFE5A934), isMono = true),
    FilmStock(14, "hp5", "ILFORD", "Ilford HP5 Plus", "HP5 400", "HP5 PLUS", "400", "高宽容度 · 柔和灰阶", listOf("#黑白", "#人像"), FilmCategory.BW, "M-Film", Color(0xFFA8A39A), Color(0xFF3A3937), Color(0xFFECE8E1), isMono = true),
    FilmStock(24, "acros100", "FUJI", "Fujifilm Acros 100", "Acros 100", "ACROS 100", "100", "极细微粒 · 深邃黑位", listOf("#黑白", "#静物"), FilmCategory.BW, "Lab", Color(0xFFC4C2BC), Color(0xFF1D2421), Color(0xFF53A68A), isMono = true),
    FilmStock(25, "doublex5222", "KODAK", "Kodak Double-X 5222", "Double-X", "5222 B&W", "250", "黑白电影 · 银灰戏剧", listOf("#黑白", "#电影", "#纪实"), FilmCategory.BW, "Lab", Color(0xFFB5B2AA), Color(0xFF2B2B2B), Color(0xFFC7C2B8), isMono = true, secondaryCategories = setOf(FilmCategory.CINEMA)),
    FilmStock(29, "delta3200", "ILFORD", "Ilford Delta 3200", "Delta 3200", "DELTA 3200", "3200", "超高感粗粒 · 暗光纪实", listOf("#黑白", "#夜景", "#纪实"), FilmCategory.BW, "Lab", Color(0xFF9C9891), Color(0xFF1B1A19), Color(0xFFD6D2C8), isMono = true),

    // --- Physical Digital CCD Sensor + ISP Simulations (10 iconic vintage cameras) ---
    FilmStock(32, "ccd_canon_ixus", "CANON", "Canon IXUS 70 / 80 IS", "佳能 IXUS 70", "IXUS 70", "CCD", "DIGIC III 粉暖肤色 · 奶油高光溢出", listOf("#人像", "#复古", "#日系"), FilmCategory.CCD, "CCD", Color(0xFFE89CA8), Color(0xFFC9C4BC), Color(0xFF2B2927), isCcd = true),
    FilmStock(33, "ccd_canon_g9", "CANON", "Canon PowerShot G9 / G10", "佳能 G9", "G9 CCD", "CCD", "1/1.7\" 大底 CCD · 浓郁厚重红润", listOf("#街拍", "#复古", "#人像"), FilmCategory.CCD, "CCD", Color(0xFFD96459), Color(0xFF282725), Color(0xFFB52B21), isCcd = true),
    FilmStock(34, "ccd_sony_cybershot", "SONY", "Sony Cyber-shot T70 / W80", "索尼 T70", "T70 HAD", "CCD", "Super HAD 清冷通透 · 蔡司冷蓝", listOf("#风光", "#街拍", "#日系"), FilmCategory.CCD, "CCD", Color(0xFF5FA8D3), Color(0xFFB8C2CC), Color(0xFF224C73), isCcd = true),
    FilmStock(35, "ccd_fuji_f30", "FUJI", "Fujifilm FinePix F30 / F31fd", "富士 F30", "F30 CCD", "CCD", "Super CCD HR 高宽容 · 暗光油润", listOf("#人像", "#夜景", "#日系"), FilmCategory.CCD, "CCD", Color(0xFF63B995), Color(0xFFB5B9B7), Color(0xFF236B4E), isCcd = true),
    FilmStock(36, "ccd_panasonic_lx3", "PANASONIC", "Panasonic LUMIX DMC-LX3", "松下 LX3", "LX3 CCD", "CCD", "徕卡镜头锐利反差 · 微青深邃暗部", listOf("#街拍", "#纪实", "#复古"), FilmCategory.CCD, "CCD", Color(0xFFD6A84E), Color(0xFF232220), Color(0xFFCE9E3E), isCcd = true),
    FilmStock(37, "ccd_ricoh_grd", "RICOH", "Ricoh GR Digital (GRD)", "理光 GRD", "GRD CCD", "CCD", "街头硬朗数码粗粒 · 冷峻工业风", listOf("#街拍", "#纪实", "#夜景"), FilmCategory.CCD, "CCD", Color(0xFF9EA5AD), Color(0xFF1F2022), Color(0xFF666B73), isCcd = true),
    FilmStock(38, "ccd_kodak_easyshare", "KODAK", "Kodak EasyShare V570", "柯达 V570", "V570 CCD", "CCD", "柯达 TruColor 暖金红橙 · 阳光复古", listOf("#复古", "#风光", "#人像"), FilmCategory.CCD, "CCD", Color(0xFFF2B84B), Color(0xFF34312D), Color(0xFFE5A91A), isCcd = true),
    FilmStock(39, "ccd_nikon_coolpix", "NIKON", "Nikon COOLPIX S500", "尼康 S500", "S500 CCD", "CCD", "自然写实大地色 · 复古荧光灯偏移", listOf("#纪实", "#复古", "#静物"), FilmCategory.CCD, "CCD", Color(0xFFC8B84E), Color(0xFFAEB0A8), Color(0xFF454742), isCcd = true),
    FilmStock(40, "ccd_olympus_mju", "OLYMPUS", "Olympus μ700 / C-5050", "奥林巴斯 μ700", "μ700 CCD", "CCD", "传奇奥林巴斯蓝 · TruePic 饱满通透", listOf("#风光", "#复古", "#街拍"), FilmCategory.CCD, "CCD", Color(0xFF4B89DC), Color(0xFF8C97A8), Color(0xFF1D4D8F), isCcd = true),
    FilmStock(41, "ccd_casio_exilim", "CASIO", "Casio EXILIM EX-Z750", "卡西欧 Z750", "Z750 CCD", "CCD", "冷粉白提亮 · 甜美 Y2K 校园柔光", listOf("#人像", "#日系", "#复古"), FilmCategory.CCD, "CCD", Color(0xFFE69AC4), Color(0xFFD6CED4), Color(0xFF9C547A), isCcd = true),
    FilmStock(42, "ccd_leica_m9", "LEICA", "Leica M9 (Kodak KAF-18500)", "徕卡 M9", "M9 CCD", "CCD", "全画幅 CCD 机皇 · 德味红蓝与厚重暗部", listOf("#街拍", "#纪实", "#人像"), FilmCategory.CCD, "CCD", Color(0xFFD93838), Color(0xFF1E1D1C), Color(0xFFC92626), isCcd = true),
)

data class LiquifyStroke(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val radius: Float = 0.12f,
    val strength: Float = 0.60f
)

data class PhotoAdjustments(
    val brightness: Float = 0f, val brilliance: Float = 0f,
    val contrast: Float = 0f, val saturation: Float = 0f, val vibrance: Float = 0f,
    val highlights: Float = 0f, val shadows: Float = 0f,
    val whites: Float = 0f, val blacks: Float = 0f,
    val clarity: Float = 0f, val fade: Float = 0f,
    val sharpness: Float = 0f,
    val smooth: Float = 0f, val slim: Float = 0f, val waist: Float = 0f,
    val waistX: Float = .5f, val waistY: Float = .6f,
    val chromaNoise: Float = 0f, val jawTrim: Float = 0f,
    val ratio: Float = 0f, val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f,
    val frameX: Float = 0f, val frameY: Float = 0f, val frameZoom: Float = 1f,
    val liquifyStrokes: List<LiquifyStroke> = emptyList(),
    val skippedFaceIndices: Set<Int> = emptySet(),
    val hsl: HslAdjustments = HslAdjustments()
) {
    /** Gson-safe accessors (legacy saved JSON omits newer fields and deserializes null). */
    val safeLiquifyStrokes: List<LiquifyStroke>
        get() = @Suppress("USELESS_ELVIS") (liquifyStrokes ?: emptyList())
    val safeSkippedFaceIndices: Set<Int>
        get() = @Suppress("USELESS_ELVIS") (skippedFaceIndices ?: emptySet())
    val safeHsl: HslAdjustments
        get() = @Suppress("USELESS_ELVIS") (hsl ?: HslAdjustments())
}

data class FaceRegion(val x: Float, val y: Float, val eyeSpan: Float,
    val leftJawX: Float, val leftJawY: Float, val rightJawX: Float, val rightJawY: Float,
    val additionalFaces: List<FaceRegion> = emptyList(),
    // Normalized xy pairs: outer eyes, nose, mouth corners, then six contour pairs.
    val contour: List<Float> = emptyList()) {
    fun allFaces(): List<FaceRegion> = (listOf(this) + additionalFaces).take(16)
    fun activeFaces(skippedIndices: Set<Int>): List<FaceRegion> =
        allFaces().filterIndexed { idx, _ -> idx !in skippedIndices }
}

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
    val diyFrame: DiyFrameConfig = DiyFrameConfig(),
    val dateStampEnabled: Boolean = false,
    val lightLeakStyle: LightLeakStyle = LightLeakStyle.NONE,
    val lightLeakStrength: Float = 0.0f
) {
    val safeLightLeakStyle: LightLeakStyle
        get() = @Suppress("USELESS_ELVIS") (lightLeakStyle ?: LightLeakStyle.NONE)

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
            dateStampEnabled ||
            (safeLightLeakStyle != LightLeakStyle.NONE && lightLeakStrength > 0.005f)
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

    private val rasterLabel get() = jpgPath?.substringAfterLast('.', "JPG")?.uppercase()?.let {
        if (it in setOf("JPEG", "JPE", "JFIF")) "JPG" else it.take(4)
    } ?: "JPG"
    val badgeText: String
        get() = when {
            rawPath != null && jpgPath != null -> "RAW+" + rasterLabel
            hasRaw -> rawExt.take(4)
            else -> rasterLabel
        }
}

// Candidates only. LibRaw checks the file contents, model and compression.
val ALL_RAW_EXTS = setOf(
    "arw", "srf", "sr2", "crw", "cr2", "cr3", "nef", "nrw", "nefx",
    "rw2", "rwl", "raw", "dng", "raf", "orf", "ori", "pef", "ptx", "mrw",
    "kdc", "dcr", "k25", "dcs", "drf", "erf", "srw", "x3f", "3fr", "fff",
    "iiq", "mos", "mef", "mdc", "bay", "cap", "gpr",
    "iw", "aw2"
)
val RASTER_EXTS = setOf("jpg","jpeg","jpe","jfif","heic","heif","hif","avif","png","webp","bmp","tif","tiff")

sealed class CameraConnectionState {
    data object Disconnected : CameraConnectionState()
    data class RequestingPermission(val deviceName: String) : CameraConnectionState()
    data class Connecting(val deviceName: String) : CameraConnectionState()
    data class ConnectedMsc(val deviceName: String, val volumeLabel: String) : CameraConnectionState()
    data class ConnectedMtp(val deviceName: String) : CameraConnectionState()
    data class Error(val message: String) : CameraConnectionState()
}
