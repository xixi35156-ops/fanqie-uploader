# 手机端云端构建 APK 与安装教程

由于手机本地 Ubuntu（proot `aarch64`）环境缺少 JDK/Android SDK 且 Android 官方便携构建工具链（aapt2 等）主要针对 x86_64，本机无法直接编译出 APK。本项目已内置完整的 **GitHub Actions 云端构建配置**（`.github/workflows/build-apk.yml`），**全程只需一部安卓手机浏览器**即可免费编译并下载可安装的 APK。

---

## 一、用手机在 GitHub 云端一键生成 APK（免费）

1. **准备仓库**
   - 在手机浏览器打开 [GitHub](https://github.com/) 并登录账号。
   - 点击右上角 `+` → `New repository`，新建一个仓库（例如 `fanqie-uploader`），可设为 **Private（私有）**。

2. **上传源代码**
   - **方法 A（推荐，使用 Termux/本机 git）**：在终端把 `/root/workspace/fanqie-uploader` 推送到刚建的仓库 `main` 分支：
     ```bash
     cd /root/workspace/fanqie-uploader
     git init -b main
     git add .
     git commit -m "init fanqie uploader v1.0.0"
     git remote add origin https://github.com/<你的用户名>/fanqie-uploader.git
     git push -u origin main
     ```
   - **方法 B（纯手机浏览器）**：将源码压缩包解压后，在仓库页面点击 `Add file` → `Upload files` 上传所有文件（注意确保 `.github/workflows/build-apk.yml` 一并上传）。

3. **自动编译**
   - 推送或上传完成后，切换到仓库的 **Actions** 标签页。
   - 找到 **`Build Android APK`** 工作流，点击查看进度（如未自动触发，点击右侧 **`Run workflow`** 手动启动）。
   - 云端会自动执行：
     1. 安装 JDK 17 与 Gradle 8.11.1；
     2. 运行 JVM 单元测试 `gradle testDebugUnitTest`；
     3. 编译 `FanqieUploader-debug.apk` 与 `FanqieUploader-release.apk`（release 使用 debug 签名以便直接安装）。
   - 等待约 3～5 分钟变成绿色对勾 ✅。

4. **下载安装 APK**
   - 点进该次成功的构建记录，滑动到底部 **Artifacts**。
   - 点击下载 **`FanqieUploader-APK`** 压缩包。
   - 在手机文件管理器中解压，得到：
     - `FanqieUploader-debug.apk`（调试版，推荐首次测试使用）
     - `FanqieUploader-release.apk`（精简压缩版）
   - 点击 APK 安装；若系统提示「未知来源应用」，允许当前文件管理器安装即可。

> 若想同时生成正式 Release 页面下载链接，只需打一个 `v1.0.0` 标签并推送：`git tag v1.0.0 && git push origin v1.0.0`。

---

## 二、Android 16 安装与权限注意事项

1. **安装未知来源 APK**：系统设置 → 安全与隐私 → 安装未知应用 → 允许浏览器/文件管理器。
2. **受限制的设置（无障碍服务）**：Android 13～16 对侧载 APK 默认限制直接开启无障碍服务。如果使用「作家助手无障碍」模式时开关为灰色：
   - 打开 **系统设置 → 应用 → 番茄上传助手 → 右上角 ⋮ → 允许受限制的设置**；
   - 再回到 **系统设置 → 无障碍 → 已下载的应用 → 番茄小说批量上传助手 - 界面辅助** 开启。
3. **悬浮窗权限**：如需在切换到番茄作家助手时显示悬浮控制胶囊（暂停/继续/停止），在 App 内「设置 → 悬浮窗权限」中授权。
4. **通知权限**：Android 13+ 需允许通知，以便任务完成或遇验证码暂停时及时提醒。
5. **后台保活建议**：上传几十上百章期间，建议将「番茄上传助手」的电池优化设为**无限制**，避免息屏被系统杀后台。
