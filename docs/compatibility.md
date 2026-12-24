# 相机读取和人像调节实测

2026-12-15 · Android 调试包与 Windows x64 便携测试版

## 先判断是哪一步读不到

- **看不到相机**。先确认 USB 线可传数据，相机选择 PC、存储或 PTP 模式。Android 的 USB 存储直读使用 libaums，适用于 FAT32。exFAT 需要手机系统能挂载卡，再用「打开读卡器 / 相机存储」选择 DCIM 并授权。系统不支持该文件系统时，可改用相机 PTP 或电脑。无需格式化原卡。
- **能看到相机，列表没有 RAW**。检查相机 USB 模式是否公开 RAW，并试试用读卡器打开 DCIM。RAW 和同目录同名 JPEG 会合并为一项，可在「我的」选优先读取 RAW。
- **看得到文件，编辑时打不开**。软件会尝试配对的另一份原图。若只能提取内嵌 JPEG，需手动确认，编辑页显示该来源。内嵌图可能较小。为避免误把预览当原图，批量导出不会自动降级到缩略图。

## 检查范围

Android x86_64 模拟器实测 11 个 RAW 的缩略图、预览、全尺寸渲染与 JPEG 编码。Windows x64 实测 10 个 RAW 的缩略图和全尺寸渲染。测试文件的输出尺寸取决于其相机模式和有效区域。桌面独立程序从 ZIP 解压后，已检查照片列表、人像编辑以及点击保存 Canon EOS 40D sRAW 得到的 1944 × 1296 JPEG。

| 品牌与机型 | 文件 | Android | Windows |
| --- | --- | --- | --- |
| Sony ILCE-7S | ARW | 通过 | 通过 |
| Canon EOS 40D / EOS R6 | CR2 sRAW / CR3 | 通过 | 通过 |
| Nikon D2H | NEF | 通过 | 通过 |
| Panasonic DMC-LX7 | RW2 | 通过 | 通过 |
| Leica M8 | DNG | 通过 | 通过 |
| Olympus E-10 | ORF | 通过 | 通过 |
| Fujifilm FinePix S5000 | RAF | 通过 | 通过 |
| Pentax K10D | PEF | 通过 | 通过 |
| 项目已有 LX3-CC0.RW2 / SAMPLE.CR2 | RW2 / CR2 | 通过 | 未单测 |
| Nikon COOLSCAN IV ED | NEF | 未单测 | 通过 |

Windows 还检查了 JPEG 导出、损坏 RW2 配对 JPEG 的回退、各款边框，以及合成的 HEIF、AVIF、WebP、PNG、BMP、TIFF 预览与全尺寸读取。Android 普通图片解码依赖系统版本和厂商，不能据扩展名保证某个编码可用。Android 额外在模拟器中使用系统目录选择器授权 DCIM，并分别打开 ARW、RW2，两张均进入 RAW 流程。

两个平台都收录了 CRW、NRW、RWL、SR2、SRF、RAW、MRW、KDC、DCR、ERF、SRW、X3F 等扫描候选。实际可读性取决于传感器、压缩模式和编译时编解码器。详见 [LibRaw 支持清单](https://www.libraw.org/supported-cameras)。Android 使用 LibRaw 0.22.3、IJG 10 和 zlib，未启用 Jasper 或 LCMS。IW 和 AW2 做了文件内容探测，已测的是改名后的 ARW 和 RW2。仍需要真实文件才能确定这两个后缀的原始编码。

Windows 从一张已挂载的 exFAT 卡只读索引 4,065 份 CR2、3,961 份 JPEG，合并得到 4,065 项。一次计时 77 ms，仅包含目录遍历和分组。没有读取该卡照片内容做测试或打包。Windows 的 PTP/MTP 适配依赖 WPD，未在相机实机上验证。Android 真机 USB、厂商文件管理器、不同 ARM 芯片和第三方压缩模式也需要实测。

## 人像

两端用 MediaPipe Face Landmarker 获取人脸网格，抽取 17 个定位点。两侧轮廓各有 6 个点，另有两个眼角、鼻尖和两侧嘴角。根据脸部倾斜调整移动方向，侧脸较窄一侧会减弱收缩。每张最多检测 16 人，力度共用。Android 无法加载模型时尝试系统检测，轮廓由眼部位置估算，变形强度降低。遮挡、极小人脸和大侧脸可能漏检。配方仅保存力度。

公开单人人像的三档对照从左到右为原图、瘦脸 65 加收下颌 30、两项均为 100。桌面测试断言最大力度下两眼外角、鼻尖、嘴角五处采样点的颜色与原图一致，并检查调节产生实际像素变化。Android 还验证了默认值、调节、框内拖动与缩放、配方和批量导出。单张对照无法代表所有脸型。

## 公开 RAW 样片

样片用于本地测试，安装包未附带。项目自带的两张样片保留在原位置。下表记录 raw.pixls.us 样本及文件校验值。

| 文件 | SHA-256 |
| --- | --- |
| [Nikon - Nikon COOLSCAN IV ED - uncompressed (4:3).nef](https://raw.pixls.us/getfile.php/4282/nice/Nikon%20-%20Nikon%20COOLSCAN%20IV%20ED%20-%20uncompressed%20%284:3%29.nef) | `268d9a98920a9f3ea3ebf6a2b9ff68b956df74ac0e46b980bee69e7ef3ebc172` |
| [Sony - ILCE-7S - 14bit 14bit compressed (3:2).ARW](https://raw.pixls.us/getfile.php/1582/nice/Sony%20-%20ILCE-7S%20-%2014bit%2014bit%20compressed%20%283:2%29.ARW) | `a35ebb2fbec929daa5beb20d1ce5c15a8aac7b1a7a231455387f3df8a7442e07` |
| [Panasonic - DMC-LX7 - 1:1.RW2](https://raw.pixls.us/getfile.php/7008/nice/Panasonic%20-%20DMC-LX7%20-%201:1.RW2) | `d142a23aca836053ed53e9ce3cb3ed2d434541d734d71a94a6eefadcd08bd31b` |
| [Leica - M8 - 8bit 8bit uncompressed (3:2).DNG](https://raw.pixls.us/getfile.php/2988/nice/Leica%20-%20M8%20-%208bit%208bit%20uncompressed%20%283:2%29.DNG) | `7fdcca2371bb07fbf9483fcb08e3b5ab093eca1ca3924cbc86d6863736c31153` |
| [Canon - EOS R6 - 3:2.CR3](https://raw.pixls.us/getfile.php/4659/nice/Canon%20-%20EOS%20R6%20-%203:2.CR3) | `74abb0a113d075ad9887a058082f40dd2a938c4813a08474d82356f11a027778` |
| [Olympus - E-10 - 16bit (4:3).ORF](https://raw.pixls.us/getfile.php/5424/nice/Olympus%20-%20E-10%20-%2016bit%20%284:3%29.ORF) | `2bfdade72439017a60a47aad1e5bbcb1aca36f2be7a21e94a4257a678fb6f4da` |
| [Fujifilm - FinePix S5000 - 4:3.RAF](https://raw.pixls.us/getfile.php/2726/nice/Fujifilm%20-%20FinePix%20S5000%20-%204:3.RAF) | `dabd5e74521a6980156be9fd4b88d0c37b0fe4d0e0e6f5c12db8cffff1b76297` |
| [Pentax - K10D - 12bit 12bit compressed (3:2).PEF](https://raw.pixls.us/getfile.php/2239/nice/Pentax%20-%20K10D%20-%2012bit%2012bit%20compressed%20%283:2%29.PEF) | `e35ae4154a468be3154f5f462e884ba5941f010d3e8f23d347fbec14809f44d3` |
| [Canon - EOS 40D - sRAW2 (sRAW) (3:2).CR2](https://raw.pixls.us/getfile.php/2102/nice/Canon%20-%20EOS%2040D%20-%20sRAW2%20%28sRAW%29%20%283:2%29.CR2) | `ba644e7dd2abe74eca260e67f0206ff113bf0f62e710f8130611e964d6be5bf1` |
| [Nikon - D2H - 12bit 12bit compressed (Lossy (type 1)) (3:2).NEF](https://raw.pixls.us/getfile.php/5227/nice/Nikon%20-%20D2H%20-%2012bit%2012bit%20compressed%20%28Lossy%20%28type%201%29%29%20%283:2%29.NEF) | `155edb938f884ea7372ce98d4ff5f965c3e413b43b95bc9923da6e92082cf914` |
