# CCD-Film Desktop MCP 使用说明

> 面向 AI 批量操控与修图审美的完整实战手册见：[AI_MCP_批量修图与审美操作手册.md](./AI_MCP_批量修图与审美操作手册.md)。

CCD-Film 电脑版内置了标准 **MCP（Model Context Protocol）stdio 服务**，让任何支持 MCP 的 AI 客户端（如 Claude Desktop、Cursor、T3 Code、Antigravity、Windsurf 等）直接理解项目显影逻辑，并批量操控大量照片与配方。

## 1. 快速接入

解压便携包后，程序根目录会附带：
- `ccd-film-mcp.cmd`：独立无窗口 stdio 启动脚本（推荐，避免 GUI 子系统吞掉管道输出）
- `mcp-config.example.json`：可直接复制的 MCP 客户端配置模板

在桌面软件「我的 → AI MCP 批量接口」中也可以一键复制配置 JSON。示例：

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

## 2. AI 自动读取的项目资源与内置 Prompts（已写进 MCP 协议）

### 内置 Prompts（AI 一键获取操作指南与闭环反馈 SOP）
- `ccd_film_quickstart`：项目架构、工具决策树、安全红线与最小闭环步骤
- `batch_develop_workflow`：扫盘 → 抽样预览 → 看图反馈微调 → 保存配方 → 异步批量导出 SOP（支持 `sourceDir`、`styleGoal` 参数）
- `portrait_retouch_guide`：人像磨皮 / GPUPixel 瘦脸 / 收下颌安全阈值与对比验收指南

### 内置 Resources
- `ccd-film://docs/architecture`：渲染管线顺序、坐标与参数范围、安全只读策略、推荐工作流
- `ccd-film://docs/playbook`：**AI 操作与反馈闭环手册**（画面问题→参数反馈速查表、常见报错自愈方案、中断续跑与汇报规范）
- `ccd-film://catalog/films`：32 款内置胶片的 index、key、品牌、分类、标签与黑白标记
- `ccd-film://catalog/papers`：10 款暗房印放相纸
- `ccd-film://catalog/frames`：13 款边框及 DIY 背景/画幅选项
- `ccd-film://state/recipes`：与桌面 GUI 实时共享的已保存配方列表
- `ccd-film://state/preferences`：导出质量、RAW 优先策略、数据与输出目录

## 3. 可用工具（Tools，共 16 个）

| 工具名 | 作用 |
|---|---|
| `get_project_guide` | 获取完整架构、参数范围、支持扩展名与工作流指南 |
| `list_catalog` | 筛选并列出内置胶片、相纸、边框与黑白滤镜 |
| `list_photos` | 只读扫描相机盘符/DCIM/本地目录，自动合并 RAW+JPG，支持分页与过滤 |
| `inspect_photo` | 读取 EXIF、尺寸、配对文件，可选运行本地 MediaPipe 人脸检测 |
| `import_lut` | 校验并导入 `.cube` 3D-LUT，返回 SHA-256 `cubeHash` |
| `list_recipes` | 读取所有已保存配方 |
| `save_recipe` | 新建/覆盖命名配方（支持继承 `baseRecipe` 和全部基础调节/胶片/边框/人像参数） |
| `rename_recipe` | 重命名配方 |
| `delete_recipe` | 删除配方 |
| `render_preview` | 快速渲染单张预览 JPEG，支持 `includeImageBase64: true` 让多模态 AI 直接看图调参 |
| `batch_import_copy` | 从只读源目录批量拷入本地目录，保留 RAW+JPG 配对 |
| `batch_export` | 同步批量套用配方/参数并全尺寸显影导出（支持 `format: "jpg" \| "png"` 无损 PNG） |
| `batch_job_start` | 启动后台异步大批量导出任务，返回 `jobId`（支持 `format: "jpg" \| "png"`） |
| `batch_job_status` | 查询异步任务进度、当前文件与统计结果 |
| `batch_job_cancel` | 取消异步任务 |
| `export_video` | 对视频套用胶片/配方并导出 MP4（调用 FFmpeg + 动态银盐颗粒） |

## 4. 新增基础调节参数

`adjustments` 现已完整包含（并在桌面 GUI「调节 → 基础」直接呈现）：
- `exposureEv`（-4..+4）、`warmth`（-1..1）、`tint`（-1..1）
- `highlights`（高光，负值可回收 RAW 过曝余量）、`shadows`（阴影）
- `whites`（白色色阶）、`blacks`（黑色色阶）
- `contrast`（对比度）、`brightness`（亮度）、`brilliance`（光感）
- `clarity`（清晰度，中频局部反差）、`fade`（胶片褪色抬黑）
- `vibrance`（自然饱和度）、`saturation`（饱和度）

## 5. 安全说明

- 相机与存储卡源目录严格只读，不会写入或删除任何原片。
- `batch_export` 默认拒绝直接向 `DCIM` 目录写入输出文件。
- 所有配方与偏好文件与桌面 GUI 共用同一份 `Data/settings`，修改立即可见。
