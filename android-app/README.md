# PySSH Manager Android

桌面版 PySSH-Manager 的安卓移植版：SSH 终端 + SFTP 文件传输。

## 功能

- **主机管理**：新增 / 编辑 / 删除 SSH 主机，支持密码和私钥两种认证方式。
- **凭据加密**：密码与私钥口令存在 Android Keystore 保护的 `EncryptedSharedPreferences` 中，不保存明文。
- **SSH 终端**：交互式 Shell，基本 ANSI 转义色解析，方向键 / Tab / Ctrl+C / Esc 快捷键，上屏可滚动。
- **主机指纹校验**：首次连接弹窗显示服务器指纹，用户确认后写入应用内 `known_hosts`；可对每个主机单独开关校验。
- **SFTP 文件传输**：列出目录、进入/返回上级、新建目录、重命名、删除、上传、下载，走系统文件选择器（SAF）。
- **自动重连配置**：与桌面版一致，主机列表本地持久化。

## 在本机编译

环境：Android Studio 2026.2.1 / JDK 21 / Android SDK（API 35）/ Gradle 8.9 / AGP 8.6.1 / Kotlin 2.0.20 / JSch 0.2.24。

```powershell
$env:JAVA_HOME = "D:\programs\Java\JDK21"
.\gradlew.bat assembleDebug --no-daemon
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

项目根目录的 `PySSH-Manager-android.apk` 是已编译好的 Debug 包，可直接安装。

## 在 Android Studio 中打开

用 Android Studio 打开 `android-app` 目录，等待 Gradle 同步完成后，点运行按钮选择连接的设备或模拟器即可。`local.properties` 里的 `sdk.dir` 已指向本机 SDK：`D:\programs\Android\AndroidSDK`。

## 安装到手机

```powershell
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r "D:\programs\PyCharm 2026.2.1\PySSH-Manager\PySSH-Manager-android.apk"
```

Debug 包使用 Android 默认调试签名，无需额外配置。

## 首次连接这台服务器

新增主机填写：`panel.lxi.be` / 端口 `2222` / 用户 `lzlvlog1` / 认证方式选密码。首次连接会弹出主机指纹确认，点「信任」后即可。密码不会同步自桌面版，需在手机上重新输入一次（两端存储相互独立）。

## 技术栈

- Kotlin + AndroidX AppCompat / RecyclerView / Material Components
- JSch (com.github.mwiede:jsch 0.2.24) 提供 SSH/SFTP
- 协程处理网络与文件 IO，全部在 Dispatchers.IO 后台线程
- minSdk 26 / targetSdk 35
