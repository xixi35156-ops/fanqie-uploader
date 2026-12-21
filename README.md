# 番茄小说批量上传助手（FanqieUploader）

面向 Android 手机（兼容 Android 8.0 ~ Android 16，`minSdk = 26`，`targetSdk = 35`）的独立原生 Kotlin + Jetpack Compose 应用。**无需 Root、无需长期连接电脑、无需付费服务器**，帮助作者在手机上将整本小说批量保存至番茄作家后台的**草稿箱**。

## 立即下载 APK（v1.0.0）

- **[前往 v1.0.0 发布页](https://github.com/xixi35156-ops/fanqie-uploader/releases/tag/v1.0.0)**
- **[下载 Debug 版 APK（约 16.2 MB，推荐首次安装测试）](https://github.com/xixi35156-ops/fanqie-uploader/releases/download/v1.0.0/FanqieUploader-debug.apk)**
- **[下载 Release 版 APK（约 1.3 MB，精简压缩版，debug 签名可直接安装）](https://github.com/xixi35156-ops/fanqie-uploader/releases/download/v1.0.0/FanqieUploader-release.apk)**

> **说明**：发布页直链公开可下载，无需登录 GitHub。首次安装及 Android 16 受限制设置授权请查看 [云端构建与安装教程](docs/BUILD_AND_INSTALL.md)，隐私与合规说明请查看 [使用说明与安全声明](docs/USER_GUIDE.md)。

## 1. 功能清单与验证状态

| 模块 | 状态 | 说明 |
| --- | --- | --- |
| 原生 Kotlin + Material 3 界面 | 已实现 | 白色 / 淡紫色 / 浅蓝色主色调，支持浅色 / 深色 / 跟随系统 |
| 8 个完整页面 | 已实现 | 首页、文件导入、章节管理、上传任务、历史记录、运行日志、设置、使用教程 |
| 多格式导入 | 已实现 | TXT、Markdown（`.md`）、DOCX（纯原生 ZIP + XML 解析）、多章散装文件批量导入 |
| 编码自动识别 | 已实现 | UTF-8、UTF-8 BOM、UTF-16LE/BE、GB18030、GBK、Big5；支持手动指定 |
| 智能分章与分卷 | 已实现 | 兼容第一章/第1章/第001章/第12回、分卷、序章/楔子/番外/终章、英文 Chapter、Markdown 标题、自定义正则 |
| 标题与编号分离 | 已实现 | 可开关是否在提交标题中保留「第X章」前缀，避免与平台自动编号重复 |
| 原文保留与百万字优化 | 已实现 | 保留原文段落、标点与换行；正文按单章分片存盘（`bodies/<id>.txt`），避免大 JSON OOM |
| 质量检测 | 已实现 | 重复章节（哈希/编号）、缺号、空章、字数过少/过多、疑似乱码、重复标题 |
| 章节管理 | 已实现 | 搜索、筛选、全选/清空、指定范围勾选、预览编辑、上下移动、按编号排序、删除 |
| 自动上传状态机 | 已实现 | 逐章确认保存成功后才进入下一章；暂停、继续、停止、失败重试、断点续传、异常恢复 |
| 双模式上传驱动 | 已实现（待真机验证） | ① 官方网页辅助（`WebView` + `fanqienovel.com/main/writer/`）；② 番茄作家助手无障碍（`com.bytedance.writer_assistant_flutter`） |
| 安全护栏 | 已实现 | 仅保存草稿、硬拦截发布/审核按钮、遇登录/验证码/未知弹窗暂停、AI 创作声明由用户如实选择 |
| 悬浮控制面板 | 已实现（待真机验证） | 前台服务 + 可拖动悬浮胶囊（暂停/继续/停止）+ Android 13+ 通知提醒 |
| 原始文件保护与备份 | 已实现 | 导入时只读备份原文件至私有 `backups/` 目录；支持日志导出与无障碍节点快照导出 |
| JVM 单元测试 | 已通过（CI） | `app/src/test/java/com/fanqie/uploader/ChapterParserTest.kt` 已在 GitHub Actions 云端执行通过 |
| 静态代码与模拟小说验证 | 已通过 | 见 `tests/verify_project.py` 运行结果 |
| APK 真机安装与实测 | **已云端编译（待真机验证）** | GitHub Actions 已成功产出 `debug` 与 `release` APK 并发布至 [v1.0.0 Release](https://github.com/xixi35156-ops/fanqie-uploader/releases/tag/v1.0.0) |

## 2. 为什么提供「官方网页辅助 + 无障碍辅助」双模式？

1. **当前环境实测确认**：手机上已安装的番茄作家助手包名为 `com.bytedance.writer_assistant_flutter`（Flutter 架构）。
2. Flutter 应用在 Android 上部分界面控件可能不暴露标准 View ID 或完整 `AccessibilityNodeInfo` 文本，因此纯粹依赖无障碍点击在 App 版本更新时容易失效。
3. 本项目**默认推荐使用「官方网页辅助」模式**：用户在应用内 `WebView` 亲自登录番茄作家官方网页（`https://fanqienovel.com/main/writer/`），脚本仅操作可见 DOM 元素填写标题/正文并点击「保存草稿」，**不收集密码/Cookie/Token，不调用私有接口，不绕过风控**。
4. 同时保留「作家助手无障碍」模式，并内置**导出当前界面节点快照**工具，方便真机适配真实控件。

## 3. 目录结构

```text
fanqie-uploader/
├── .github/workflows/build-apk.yml   # GitHub Actions 云端一键编译 APK
├── settings.gradle.kts / build.gradle.kts / gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
├── app/
│   ├── build.gradle.kts / proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── res/ (values, values-night, xml, drawable, mipmap)
│       │   └── java/com/fanqie/uploader/
│       │       ├── data/ (model, store, repository)
│       │       ├── parser/ (ChapterParser, QualityChecker)
│       │       ├── upload/ (UploadController, FanqieWebBridge, FanqieAccessibilityService, FloatingControlService)
│       │       ├── ui/ (theme, components, navigation, screens)
│       │       └── util/ (ChineseNumberParser, EncodingDetector, DocxParser, HashUtils)
│       └── test/java/com/fanqie/uploader/ChapterParserTest.kt
├── tests/verify_project.py           # 静态检查 + 模拟小说逻辑验证
└── docs/ (README.md, BUILD_AND_INSTALL.md, USER_GUIDE.md)
```
