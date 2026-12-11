<div align="center">

# ● CCD-Film

### 把老式 CCD 与数码相机，变成揣在兜里的随身胶片暗房

**插上读卡器直读相机照片 · 真实光线物理模拟 · 26 卷经典胶片 × 10 款暗房相纸 · 完全开源离线**

[English](README.md) · [简体中文](README_CN.md) · [第三方开源致谢](THIRD_PARTY_NOTICES.md)

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![Engine: C++17 + LibRaw](https://img.shields.io/badge/光学引擎-C%2B%2B17%20%2B%20LibRaw%200.21.3-ECA834?style=flat-square)
![26 Films x 10 Papers](https://img.shields.io/badge/胶片库-26%20卷胶片%20%C3%97%2010%20款相纸-E0442F?style=flat-square)
![License: GPL-3.0-or-later](https://img.shields.io/badge/License-GPL--3.0--or--later-4A4843?style=flat-square)

<br/>

<img src="docs/images/hero_showcase.png" alt="CCD-Film 产品界面总览" width="100%" />

</div>

---

## 为什么做 CCD-Film？

每一个爱玩老式 CCD 或复古数码相机的人，几乎都会遇到同样的四个痛点：

1. **导片折腾，分享滞后**：拍完照要拔卡、找电脑、导进 Lightroom 调色再传回手机，等修完早已没了发朋友圈的兴致。
2. **不敢刷机，担心变砖**：老相机固件老旧、停产多年，为了追求机内色彩去冒险刷写第三方固件，代价太高。
3. **普通手机滤镜“塑料感”重**：市面上绝大多数胶片 App 只是在已经高光裁切的 8-bit JPG 上盖一层死板色片——高光死白、暗部发闷、颗粒像廉价的电子雪花噪点。
4. **缺少湿暗房的“相纸灵魂”**：真正决定一张胶片成片质感的，从来不只是胶卷本身，还有放大机里**不同相纸的纸基反差与影调分离**。

**CCD-Film 就是为了解决这四个痛点而生的。**

它不需要改动你的相机固件。只要一根普通的 **USB-C 读卡器或相机 OTG 数据线**，插上安卓手机就能直接读取存储卡里的 16-bit RAW 与 JPG，几秒钟内通过**真实光线物理模拟引擎**把 CCD 照片显影成有空气感、有高光红晕、有细腻银盐颗粒的胶片成片。

---

## 它是怎么工作的？四步完成一次掌上暗房显影

```mermaid
flowchart LR
    A["1. 插线直读\n读卡器 / 相机 OTG\n免 Root 识别 RAW+JPG"] --> B["2. 拨卷选片\n转动 35mm 实物胶卷\n实时预览 26 种色彩性格"]
    B --> C["3. 暗房印放\n真实光线光晕 · 迫冲\n10 款湿暗房相纸定调"]
    C --> D["4. 装裱归档\n宝丽来 / 拍立得 / 反转片\n一键新建文件夹批量导出"]
```

- **直连相机与读卡器，不挑品牌**：完整支持 SD / microSD / CF / xD / 记忆棒读卡器以及松下、佳能、尼康、索尼、富士、奥林巴斯、理光、卡西欧、柯达、徕卡、宾得等主流复古 CCD 与微单，原生解码 **22+ 种相机 RAW 格式**与 JPG。
- **真实手感，单手就能挑片修图**：像翻看相机底片一样左右滑动切图，向右滑是上一张、向左滑是下一张；底部转动大尺寸 35mm 实物胶卷，每拨过一卷都伴随细腻的机械过片震动，顶部大图同步呈现显影效果；按住右下角半透明「对比」按钮，随时一眼对照原图。
- **整卷高效出片**：出门扫街拍了五六十张？点「一键导出全部」，随机抽样实时确认色调，直接新建一个专属相册文件夹（如 `周末扫街`、`京都胶片`），整卷全分辨率自动归档到手机相册。

---

## 为什么 CCD-Film 看起来不像“假滤镜”？

普通滤镜是在“成品图上涂颜色”，而 **CCD-Film 模拟的是光线穿过镜头、击中胶片乳剂层、再经放大机投射到相纸上的完整光学过程**：

- **场景线性光物理模拟**：所有高光红晕（Halation）、光学柔光（Bloom）、镜头暗角与化学迫冲（Push/Pull），全部在**线性光阶段（进入胶片特征曲线之前）**真实运算。夜晚霓虹灯与车灯周围会自然晕染出电影胶片独有的琥珀红光，而不是生硬的后期光斑。
- **保留有生命力的银盐颗粒**：颗粒大小与强弱随胶卷感光度与迫冲档位动态联动，在暗部、中间调与高光区域呈现真实银盐簇的有机分布，彻底告别数码感。
- **真实湿暗房相纸印放**：同一卷胶片，印在「柯达 Portra 暖纸」「富士天鹅绒哑光纸」「柯达 2383 电影印片」或「伊尔福巴里塔暖纸」上，会呈现截然不同的黑位深度、纸基柔度与高光滚落。

---

## 四大经典题材实拍前后对比

以下全部样张均取自公开无版权摄影图库（Pexels），**100% 由 CCD-Film 内置 C++17 光学引擎直接渲染输出**，无任何第三方后期修饰：

<p align="center">
  <img src="docs/images/before_after_showcase.png" alt="人像、人文夜景、风光、静物四大题材前后对比" width="100%" />
</p>

- **人像（Kodak Portra 400 × Portra Endura 暖纸）**：柔化数码直出偏冷生硬的肤色，赋予皮肤温润通透的奶油质感与平滑高光过渡。
- **人文夜景（CineStill 800T × Vision 2383 电影印片）**：暗部沉入浓郁的钨丝灯青绿影调，招牌与潮湿路面反射的高光自然泛起标志性电影红晕。
- **自然风光（Fujifilm Velvia 100 × 富士水晶相纸）**：激活反转片独有的色彩浓度与深邃立体感，让雪山日照金山与湖泊青绿层次饱满通透。
- **静物光影（Kodak Tri-X 400 × 伊尔福巴里塔暖纸）**：把日常咖啡拉花转化为美术馆级的暖调银盐黑白作品，保留细腻的颗粒层次与沉稳黑位。

---

## 一卷胶片 × 四种暗房相纸：纸基决定成片气质

同样是一张使用 `Kodak Portra 400` 显影的人像底片，在暗房中换用不同相纸印放，呈现出的氛围截然不同：

<p align="center">
  <img src="docs/images/print_papers_comparison.png" alt="同一卷胶片在四种暗房相纸上的不同印放效果" width="100%" />
</p>

| 暗房相纸 | 视觉性格与适用场景 |
| :--- | :--- |
| **标准扫描 Standard** | 忠实保留底片原卷色彩，作为纯净基准 |
| **Kodak Portra Endura** | 奶油暖高光与柔和肤色过渡，人像首选 |
| **Kodak Supra Endura** | 商业明快反差，色彩利落鲜活，适合晴日街拍 |
| **Kodak Endura Metallic** | 冷锐珍珠金属光泽与深邃黑位，适合建筑与夜景 |
| **Fuji Crystal Archive** | 纯净通透高光，暗部带一丝清冷青绿，风光绝配 |
| **Fuji Deep Matte** | 天鹅绒哑光质感，微抬黑位、柔和低反差，高级氛围感 |
| **Kodak Vision 2383** | 经典好莱坞影院印片，青绿暗部碰撞暖金高光 |
| **Kodak Vision 2393** | 高反差戏剧影院印片，情绪张力更强 |
| **Fuji Eterna 3513DI** | 日系电影发行片，温柔肩部过渡与清雅青调 |
| **Ilford Warmtone FB** | 经典米白暖纸基，温润棕黑银盐影调，黑白静物与人像灵魂 |

---

## 26 卷物理胶片图鉴（外加无限 `.cube` LUT 扩展）

<p align="center">
  <img src="docs/images/canisters_gallery.png" alt="CCD-Film 实物胶卷画廊" width="100%" />
</p>

每一卷胶片都按真实拍摄场景打上了直观标签（`#人像` `#日光` `#夜景` `#街拍` `#风光` `#黑白`），支持星标收藏：

- **彩色负片（12 卷）—— 日常、人像与温柔回忆**
  - `Kodak Portra 400 / 160 / 800 / Classic`：人像王者，极佳的肤色包容度与高光宽容度，晴天室内皆宜。
  - `Kodak Gold 200 / ColorPlus 200 / UltraMax 400`：暖金怀旧与明快蓝天，一秒拉回千禧年阳光午后。
  - `Kodak Ektar 100`：细腻微粒与饱满色彩，适合风光与高反差室外建筑。
  - `Fujifilm Pro 400H / Fuji C200 / Superia 400 / Classic Neg`：标志性日系空气青绿与硬朗复古街拍色。
- **电影与纪实（6 卷）—— 故事感与霓虹夜色**
  - `CineStill 800T / 400D`：去除防光晕层的电影卷，夜晚车灯与霓虹灯下的招牌红晕极具电影张力。
  - `Kodak Vision3 500T / 250D`：好莱坞电影工业底片，青绿暗部与奶油高光兼具。
  - `Fuji Classic Chrome / Agfa Vista 200`：低饱和杂志纪实感与经典浓郁德味红橙。
- **经典反转片（4 卷）—— 浓烈通透的正片色彩**
  - `Kodak Kodachrome 64`：传奇纪实色彩，沉稳厚重。
  - `Fujifilm Provia 100F / Velvia 100 / Velvia 50`：从精准日光正片到瑰丽浓郁的日落风光利器。
- **黑白银盐（4 卷）—— 配合黄/橙/红/绿光学滤镜**
  - `Kodak Tri-X 400 / Ilford HP5 Plus / Fuji Acros 100 / Kodak Double-X 5222`：覆盖粗犷街拍、柔和人像灰阶、极细微粒静物与黑白电影质感；选中黑白卷后自动解锁**物理黑白光学滤镜（黄/橙/红/绿镜）**，压暗蓝天、提亮肤色一步到位。
- **自定义 `.cube` 3D-LUT**：支持在「我的」页面导入任意外部电影级 `.cube` 调色查找表，无限扩展你的胶片库。

---

## 真实扫描装裱相框 & 贴心工作流细节

- **真实平板扫描相框**：内置 **宝丽来 600**（真实菱格化学药包纹理）、**拍立得相纸**、**2×2 复古 E-6 反转片幻灯框**、**35mm 实拍齿孔底片** 与 **画廊 EXIF 白边**。
- **框内自由构图 + 一键去水印**：直接在相框内单指拖拽、双指缩放调整画面重心，导出时 1:1 精准还原；随时一键关闭「印字」，留下 100% 纯净无字的复古纸基留白。
- **暗房细节与隐私守护**：
  - 滑块经过默认值自动轻震吸附，双击参数名称一键归零；
  - 导出完成后顶部悬浮提示自带「查看」按钮，一键跳转系统相册看成片；
  - 「我的」页面可自由开关**保留原始 EXIF（隐私脱敏）**、胶卷标记、优先读取 RAW、复古石英日期印格式与 JPEG 画质。

---

## 架构概览与本地构建

```text
CCD-Film/
├── app/src/main/assets/
│   ├── canisters/         # 27 款影棚级 35mm 实物胶卷筒资源
│   ├── frames/            # 真实平板扫描透明镂空相框与窗口坐标配置
│   └── luts/              # 物理光谱查找表与 Cineon LUT
├── app/src/main/cpp/      # C++17 多线程场景线性光引擎 + LibRaw 0.21.3
└── app/src/main/java/com/lx3/mfilm/
    ├── usb/               # SAF + libaums + MTP 三通道读卡器/相机管理
    ├── export/            # 高分辨率相框合成器 & MediaStore EXIF 隐私导出
    └── ui/                # Jetpack Compose 暗房三栏界面、开屏光圈动画与胶卷拨轮
```

### 从源码编译
环境要求：**JDK 21** · **Android SDK (API 35)** · **NDK 28.x** · **CMake 3.22.1+** · **Gradle 8.9**

```powershell
# Windows (PowerShell 7)
.\gradlew.bat assembleDebug

# macOS / Linux
./gradlew assembleDebug
```
编译完成的安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。

---

## 开源协议与致谢

本项目采用 **`GPL-3.0-or-later`** 协议开源，欢迎所有热爱复古相机与胶片色彩的摄影师和开发者参与共建。完整第三方依赖及色彩科学项目致谢（LibRaw、SpektraFilm、M-Film、libaums 等）请见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。展示样张均来自 [Pexels](https://www.pexels.com) 免费开源摄影图库。
