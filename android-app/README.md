# PySSH Manager Android

桌面版 PySSH-Manager 的安卓移植版，功能已对齐桌面版核心能力。

## 功能

- **主机管理**：增删改查，密码/私钥认证，**多标签分组**、**跳板机**（direct-tcpip 隧道）。
- **凭据加密**：密码、私钥口令、密钥、DeepSeek API Key 全部存在 Android Keystore 保护的 `EncryptedSharedPreferences`，无明文。
- **SSH 终端**：交互式 Shell、ANSI 解析、方向键/Tab/Ctrl+C/Esc、回滚；一键收藏当前命令、打开命令库。
- **主机指纹校验**：首次连接弹窗确认，确认后写入应用内 `known_hosts`，可逐主机开关。
- **SFTP 文件传输**：列目录、进入/返回、新建/重命名/删除、上传下载，走系统文件选择器（SAF）。
- **命令库**：收藏（分组/备注）+ 发送历史（自动去重记录），搜索、再次发送、一键收藏。
- **密钥管理**：生成 Ed25519 / RSA 4096 密钥（可加口令）、复制公钥、**一键部署公钥**到远端 `authorized_keys`（幂等）。
- **端口转发**：本地 `-L` / 远端 `-R` 规则启停（JSch 不支持动态 SOCKS5，仅保存规则）。
- **导入导出 / 配置同步**：OpenSSH `~/.ssh/config` 与 JSON 导入导出，按 id 合并（取较新的连接时间），可用于跨设备同步；密码不写入文件。
- **DeepSeek AI 助手**：提问前自动采集远端发行版/包管理器/是否 root 等环境信息 + 终端尾部输出；SSE 流式回复（含思考过程）；回复里的命令变成卡片，**危险命令二次确认**，点「执行」发到终端、「插入终端」可改；自然语言操作软件（打开 SFTP/转发等）；模型切换（Flash / V4-Pro）、思考强度、本次与累计 token/命中率/花费（按官方峰谷价）。
  - 需在「AI 设置」里填 DeepSeek API Key（加密保存），可测试连接、查用量明细、清零统计。

> 说明：桌面版的「本地终端（Windows ConPTY）」「Windows 剪贴板双向操作」「多标签分屏/两台并排」「同步输入」「会话录制回放」「PuTTY .ppk 导入」在手机上没有对应场景或未移植。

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
