# PySSH Manager

一个用 Python + PySide6 写的 SSH 连接管理器，目标是对齐 [Termius](https://termius.com/) 的核心体验：
真终端仿真、多标签会话、主机列表与加密凭据、密钥认证、主机指纹校验。

界面由三部分组成：左侧主机列表（按标签分组、显示已开会话数）、中间多标签终端
（可左右/上下分屏、同主机多会话）、以及工具标签页（SFTP 双栏、端口转发、本地终端、命令库）。

## 下载与安装（Windows）

不需要装 Python，直接下载打包好的程序：

1. 打开仓库的 **Releases** 页面，下载 `PySSH-Manager-<版本>-windows-x64.zip`
   （想免解压就用 `PySSH-Manager.exe` 单文件版）
2. 解压后双击 `PySSH-Manager.exe` 即可
   - 目录版启动更快（推荐），单文件版只有一个 exe（首次启动会解包，稍慢）
   - 首次连接新主机会提示服务器指纹，确认无误后点「信任」
   - 数据（主机列表 / 加密凭据 / 命令库）保存在 `%APPDATA%\PySSH-Manager\`

> **未做代码签名，Windows SmartScreen 可能提示"未知发布者"，点「更多信息 → 仍要运行」即可。**

没有现成 Release 时，可以在 **Actions** 页面选最新的 `build-windows` 运行，
在 Artifacts 里下载 `PySSH-Manager-windows-x64`（同一份产物）。

## 当前状态

已经可用的功能：

- **真终端仿真**：基于 `pyte` 解析 ANSI/SGR/光标/OSC，`vim`、`top` 这类全屏程序可用
- **字符网格渲染**：自绘终端控件，支持 16 色 + 亮色、加粗/斜体/下划线/反显、块状光标
- **回滚历史**：向上滚动可回看历史输出（鼠标滚轮 / 滚动条）
- **多标签会话**：一个主机一个标签，标签标题跟随远端 OSC 设置
- **主机列表**：JSON 持久化，按最近连接排序
- **凭据加密**：Windows 用系统 DPAPI 加密（`CryptProtectData`），不落明文；其他平台回退 Fernet
- **认证方式**：密码、私钥文件（含 passphrase）
- **主机指纹校验**：使用应用自己的 `known_hosts`，未知主机给出带指纹的明确提示，可一键信任
- **跳板机**：通过另一台主机建立 direct-tcpip 隧道
- **本地终端**：应用内嵌 Windows ConPTY 伪终端（PowerShell / cmd），标签里直接跑本机命令
- **终端里直接双向操作（Windows ↔ Linux）**：不用额外的输入框——
  **Windows→Linux**：直接在终端里打字（支持中文），或 `Ctrl+Shift+V` 把 Windows
  剪贴板内容（含多行脚本）粘进远端；
  **Linux→Windows**：鼠标选中即复制（可在「编辑」菜单关掉）、`Ctrl+Shift+C` 复制、
  `Ctrl+Shift+X` 剪切（复制并清空选区）、`Ctrl+Alt+C` 复制全部输出
- **命令库（收藏 + 历史）**：常用命令按主机或全局收藏，可分组、加备注、记录使用次数；
  历史自动记录发送过的命令（连续重复只留一条），可搜索、再次发送、一键收藏；
  条目本身支持**复制 / 剪切 / 粘贴到别的分组 / 撤销**（`Ctrl+C/X/V/Z`，删除也能撤销）；
  终端里选中一段可直接收藏（`Ctrl+Shift+S`）
- **↑/↓ 历史命令回放（Kali/bash 风格）**：终端里直接敲的命令回车后自动记进本机历史；
  按 `↑` 把当前行换成上一条命令、按 `↓` 往前翻并回到按 `↑` 前输入的草稿，
  不受远端 shell 是否带 readline 历史影响。进入 `vim`/`less` 等全屏程序时自动让给远端；
  可在「编辑 → ↑/↓ 历史命令回放」里关闭（偏好会记住）
- **输出导出**：把终端全部输出（含回滚区）复制到剪贴板或另存为 UTF-8 文本文件
  （`Ctrl+Alt+S`）
- **分屏**：左右 / 上下分屏，**最多两个面板**（每个面板是独立连接；已到上限后点另一种
  方向只是旋转布局，不会再加面板），分隔条可拖动调整
- **两台虚拟机并排对比**：一个标签里放**两台不同主机**——左侧选中两台主机 →
  `Ctrl+Alt+E` 左右并排 / `Ctrl+Alt+O` 上下并排（右键菜单里也有），
  或者右键某一台选「并排到当前分屏」，把它加到当前会话旁边；
  标签标题显示 `主机A ⇄ 主机B`，每个面板的状态栏各自显示自己的主机，
  再配合下面的「同步输入」就能一条命令同时配两台机器
- **同步输入（批量配环境）**：`Ctrl+Shift+B` 开启后，在当前终端输入的命令会**同时发送到
  其它已打开的 SSH 会话**——开两台机器，敲一次命令两边一起执行；
  开启时工具栏按钮与每个会话的状态栏都会显示 `⇄ 同步输入`，避免误操作
- **DeepSeek AI 助手**：右侧面板（`Ctrl+Shift+A`），提问前先采集当前机器的发行版 /
  包管理器 / 是否 root 等信息，再连着终端尾部输出一起问，所以给的是**这台机器能用的**
  命令；回复里的代码块变成卡片，可「执行 / 插入终端 / 复制」，危险命令二次确认；
  执行完自动把终端输出回传给 AI 分析；还能按一句话操作软件本身（打开 SFTP、
  左右/上下分屏、开同步输入…）。
  **模型可切**（DeepSeek-V4.1-Flash / V4-Pro）**、思考强度可调**（低/高/极高/关闭），
  面板上直接显示**本次与累计的 token、缓存命中率、估算花费（按官方峰谷价）**，
  「用量」对话框可按模型看明细、查账户余额。详见 [AI 助手（DeepSeek）](#ai-助手deepseek)
- **同一主机多会话**：`Ctrl+Shift+N`（或右键「新会话」）可给一台主机开多条并行会话，
  标签按 `(1)(2)(3)` 编号，侧边栏主机条目显示 `×N`（开着的会话数）；
  「连接」在已有会话时只切到该标签，不会重复连接
- **SFTP 文件管理**：双栏（本地 / 远端）浏览，上传、下载、新建目录、重命名、删除；
  **本地栏可浏览全部盘符**（C: / D: …：盘符下拉 + 路径框 + 上级/主目录按钮，
  双击文件用系统默认程序打开）；
  **远端过滤框**（多关键字，空格分隔）与**大目录截断**（表格最多 3000 行，超出会提示
  用过滤缩小范围），几千个文件的目录也不会卡；
  **支持拖拽**（本地文件/目录拖到远端即上传，远端条目拖到本地即下载）与**目录递归传输**，
  传输带进度条与取消；**断点续传**（下载写 `.part` 临时文件，成功后原子替换；
  重试只补缺失字节）；递归遍历带**软链防环**（深度与文件数上限，避免远端软链成环时卡死）
- **传输进度带百分比**：进度条直接显示 `25%`，旁边是明细
  `上传 payload.bin · 25%（2.0 MB/8.0 MB） · 13.4 MB/s · 剩 5 秒`；
  标签标题与状态栏也同步显示百分比，目录/多项传输再显示「第 i/n 项 · 总 xx%」
- **会话录制与回放**：录制为 asciicast v2 格式（可直接用 `asciinema play` 播放），
  应用内回放器支持播放 / 暂停 / 倍速 / 时间轴拖动
- **SSH 密钥管理**：生成 Ed25519 / RSA 密钥（私钥可用口令加密）、查看/复制公钥、
  一键把公钥部署到远端 `~/.ssh/authorized_keys`（幂等）、打开密钥目录
- **PuTTY 密钥导入**：解析 `.ppk`（v2/v3、`ssh-rsa`/`ssh-ed25519`），转成应用密钥；
  加密 ppk 需提供 passphrase（v3 的 Argon2 需要 `argon2-cffi`）
- **主机分组与标签**：主机可打多个标签，侧边栏按第一个标签分组显示；支持多选批量连接/断开/删除
- **配置同步**：把主机清单导出/合并到一个共享目录（网盘/共享盘），
  可选带上加密凭据；合并时按最近连接时间取较新版本，并保留本地 id 以免凭据失联
- **端口转发（三类）**：
  - 本地转发 `ssh -L`：本机端口 → 服务器可达的目标
  - 远端转发 `ssh -R`：服务器监听端口 → 本机服务
  - 动态转发 `ssh -D`：本机 SOCKS5 代理
  规则随主机持久化，可启停并显示状态
- **主机导入导出**：OpenSSH `~/.ssh/config` 与 JSON 两种格式（JSON 可选带上加密凭据）；
  导入时解析 `ProxyJump` 并自动关联跳板机，别名里的 `-` 前缀会作为分组标签
- **快捷键**：`Ctrl+N` 新建、`Ctrl+Enter` 连接、`Ctrl+Shift+N` 新会话、`Ctrl+R` 重连、
  `Ctrl+W` 关标签、
  `Ctrl+Shift+F` SFTP、`Ctrl+Shift+P` 端口转发、`Ctrl+Shift+T` 本地终端、
  `Ctrl+Shift+K` 密钥管理、`Ctrl+Shift+R` 开始/停止录制、
  `Ctrl+Shift+E` 左右分屏、`Ctrl+Shift+O` 上下分屏、
  `Ctrl+Alt+E` / `Ctrl+Alt+O` 两台主机并排（左右 / 上下）、
  `Ctrl+Shift+W` 切换分屏焦点、`Ctrl+Shift+C/V` 复制/粘贴、`Ctrl+Shift+X` 剪切、
  `Ctrl+Shift+B` 同步输入（多主机一起执行）、
  `Ctrl+Shift+L` 命令库、`Ctrl+Shift+S` 收藏选中内容、
  `Ctrl+Alt+C` 复制全部输出、`Ctrl+Alt+S` 保存输出、
  `Ctrl+Shift+A` AI 面板、`Ctrl+Shift+Alt+A` 让 AI 解释当前终端输出、
  `Ctrl+ +/-/0` 字体缩放、`Ctrl+鼠标滚轮` 缩放

命令行参数：`--host/--port/--username/--password`、`--no-autoconnect`、`--local`（附带打开本地终端）、
`--selftest <报告路径>`（打包后的自检，见下文）。

## AI 助手（DeepSeek）

右侧的 AI 面板（`Ctrl+Shift+A` 开关）接 DeepSeek 官方 API，用来帮你配机器和操作这个软件。
它**不猜**：提问前先在当前会话里采集机器信息（发行版、内核、shell、包管理器、是否 root、
是否容器/虚拟机），并把终端最后几十行输出一起带上，所以给出来的命令是贴着这台机器的
（CentOS 用 `yum`、Ubuntu 用 `apt`、Alpine 用 `apk`）。

### 配置 Key

1. 菜单 `AI → AI 设置`（或面板右上角齿轮）。
2. 填 API Key（在 <https://platform.deepseek.com/api_keys> 申请），点「测试连接」验证。
3. 点「保存」。Key 存进应用的**加密凭据库**（Windows 下 DPAPI），不写进配置文件、
   不进 git；地址/模型/温度/最大 token/超时等参数存
   `%APPDATA%\PySSH-Manager\ai_config.json`。
   也支持环境变量 `PYSSH_AI_API_KEY` / `DEEPSEEK_API_KEY`（界面里保存的 Key 优先）。
4. 默认地址 `https://api.deepseek.com`；也能填中转/代理地址（填 `https://host/v1`
   会自动补成 `/v1/chat/completions`）。模型下拉默认 `deepseek-flash`
   （DeepSeek-V4.1-Flash，1M 上下文），可切 `deepseek-v4-pro`（更强也更贵）；
   点「刷新官方列表」会用 `GET /models` 拉当前真实的模型清单。

### 选模型、看花费

DeepSeek 从 2026-07 起把模型换成了 V4.1：`deepseek-flash`（V4.1-Flash，便宜快）
和 `deepseek-v4-pro`（更强更贵），旧的 `deepseek-chat` / `deepseek-reasoner`
已停用（仍可调用，会被自动路由到 Flash，界面上按 Flash 计价）。

- **模型**：面板顶部下拉直接切，切换即保存进配置；也可以手动输入别的模型 id。
- **思考强度**：`关闭 / 低 / 高 / 极高`。思考模式默认开启（effort=high），会先把
  推理过程用灰色小字流式显示再给答案；关闭更快、复杂问题略差。
- **本次用量**：面板顶部一行 `本次 1.5k tok · 命中 75% · ¥0.00168 ｜ 累计 ¥0.0731`，
  悬停有明细；状态栏的回复提示后面也会带上这次的花费。
- **用量明细**：点「用量」打开对话框，按模型列出次数、输入、缓存命中、命中率、输出、
  花费，合计行置顶；还能「查余额」（`GET /user/balance`，显示余额/赠金/充值）、
  「刷新模型列表」「清零统计」。
- **花费怎么算**：按官方价目表（元 / 百万 tokens）乘以峰谷系数——北京时间工作日
  9:00–12:00、14:00–18:00 为高峰，其余时间（含周末与法定节假日）为空闲，空闲价是
  高峰的一半。命中缓存的输入按「缓存命中价」算，会便宜很多。
  价格的默认值写在 `sshmanager/ai/pricing.py`；官方调价后可以在
  `AI 设置 → 价格表` 里直接改（7 列：空闲/高峰 × 命中/未命中/输出），
  「恢复默认价」可以还原。
- 用量账本落在 `%APPDATA%\PySSH-Manager\ai_usage.json`（只有 token 数与金额估算，
  不含对话内容）；「本次」是内存里的会话计数，关掉应用即清零。

### 能做什么

- **给命令**：回复里每个 ```` ```bash ```` 代码块变成一张卡片，标出风险等级
  （安全 / 需谨慎 / 危险），可「执行」（直接发到当前会话）、「插入终端」（放到命令行
  不回车，自己改完再执行）、「复制」。危险命令（`rm -rf /`、`mkfs`、`dd of=/dev/` 等）
  执行前再确认一次。
- **自动分析结果**：执行后应用盯着终端，等命令安静下来把输出回传给 AI，它指出报错原因
  并给下一步（面板底部的「自动分析」可关）。
- **操作软件本身**：说一句「打开 SFTP」「上下分屏」，AI 返回应用操作并显示成 ⚙ 卡片，
  点一下执行——打开 SFTP、端口转发、左右/上下分屏、新会话、重连、同步输入开关、
  复制全部输出、保存输出。
- **快捷按钮**：诊断机器（磁盘/内存/负载/失败的服务）、装环境（按发行版给整套步骤）、
  磁盘排查；选中终端输出可以让它「解释输出」。
- **流式输出**：边生成边显示，可「停止」中断；思考模式的推理过程以灰色小字显示，
  回复结束把这次的 token / 命中率 / 花费写进面板顶部的用量标签。

### 注意

- 请求直连 `api.deepseek.com`（只发你问的问题 + 机器信息 + 终端尾部输出），不经过第三方。
- 命令要你点「执行」才会发到会话里，AI 自己不能偷偷执行。
- 不想带机器信息/终端输出时，把面板底部的「环境」「终端输出」两个勾去掉。

## 打包成 Windows 程序（exe）

已经配好 PyInstaller，一条命令搞定（**必须在 Windows 上打包**）：

```powershell
# 装打包工具
.venv\Scripts\python.exe -m pip install pyinstaller pillow

# 目录版（推荐分发，启动快）+ 打完后自动用 exe 跑一次自检
.venv\Scripts\python.exe packaging\build_windows.py

# 单文件版 + 两个 zip（可直接上传 Release）
.venv\Scripts\python.exe packaging\build_windows.py --onefile --zip

# 顺带验证真机连通性（会连 SSH / SFTP）
.venv\Scripts\python.exe packaging\build_windows.py --host <你的服务器> --username root --password 你的密码
```

产物：

| 路径 | 说明 |
| --- | --- |
| `dist/PySSH-Manager/PySSH-Manager.exe` | 目录版，连同 `_internal/` 一起分发 |
| `dist/PySSH-Manager.exe` | 单文件版（`--onefile`），约 53 MB |
| `dist/PySSH-Manager-<版本>-windows-x64.zip` | 目录版压缩包（`--zip`） |
| `dist/selftest-*.json` | 打包后自检报告 |

打好的 exe 会自动跑一遍自检（GUI 构建 / ConPTY 本地终端 / SSH / SFTP），
结果写进 JSON，全部通过才算打包成功。也可以手动跑：

```powershell
dist\PySSH-Manager\PySSH-Manager.exe --selftest report.json --host <你的服务器> --username root --password 密码
```

自检做的事：导入 PySide6/paramiko/pyte/cryptography/argon2/winpty、检查随包资源
（Qt 平台插件、ConPTY 的 dll 与 exe）、建出主窗口并核对菜单动作、用 ConPTY 起本地
shell 跑 `echo`、连一次 SSH 执行命令并列 SFTP 目录。

图标可以重新生成：`packaging\make_icon.py`（纯代码画图，输出 `packaging/icon.ico`）。

## 持续集成 / 自动发布

`.github/workflows/build-windows.yml` 会在 push 时跑单元测试并打包，
在 Actions 页面以 Artifact 形式提供产物；**打 `v*` 标签**（例如 `v0.2.0`）时会自动
创建 Release 并把 zip 与单文件 exe 传上去：

```powershell
git tag v0.2.0
git push origin v0.2.0
```

## 快速开始

```powershell
# 依赖（虚拟环境已就绪时跳过）
.venv\Scripts\python.exe -m pip install -r requirements.txt

# 打开界面（默认连 <你的服务器>）
.venv\Scripts\python.exe main.py

# 指定主机，并顺手把密码加密保存
.venv\Scripts\python.exe main.py --host 10.0.0.5 --username root --password secret

# 只打开主机列表，不自动连接
.venv\Scripts\python.exe main.py --no-autoconnect
```

在 PyCharm 里直接运行 `main.py` 即可，工作目录设为项目根目录。

数据文件位置：`%APPDATA%\PySSH-Manager\`

- `hosts.json`：主机列表（不含密码）
- `credentials.json`：DPAPI 加密后的密码/口令
- `known_hosts`：本应用记录的主机公钥

## 项目结构

```
main.py                     启动入口（命令行参数、Fusion 样式）
sshmanager/
  settings.py               路径与常量
  credentials.py            凭据加密存储（DPAPI / Fernet）
  hosts.py                  Host 数据模型 + HostStore 持久化
  hostio.py                 主机导入导出（OpenSSH config / JSON / ProxyJump / 标签）
  keygen.py                 SSH 密钥生成与管理（Ed25519 / RSA、加密、部署公钥）
  ppk.py                    PuTTY .ppk 导入（v2/v3、RSA/Ed25519、Argon2）
  sync.py                   配置同步（共享目录合并 + 可选加密凭据）
  recording.py              会话录制与读取（asciicast v2）
  sshclient.py              paramiko 封装：socket+Transport 自管、认证、指纹校验、SFTP
  session.py                SSHSession（QThread）：连接、读取、断开
  localsession.py           本地终端会话（ConPTY / pywinpty）
  sftpcore.py               SFTP 操作（列目录/收发/增删改，不依赖 Qt）
  sftpworker.py             SFTP 后台线程（任务队列）
  fileops.py                文件剪贴板与撤销栈（复制/剪切/粘贴/撤销，四个方向）
  fileworker.py             本地文件操作后台线程（复制/移动/回收站/删除）
  commands.py               命令库：收藏、历史、条目剪贴板与撤销
  ai/
    __init__.py              AI 包对外导出
    config.py                AI 配置（地址/模型/思考强度/价格表…）与 Key 读取
    pricing.py               官方价目表、峰谷时段判断、费用估算与金额格式化
    usage.py                 用量账本（token / 缓存命中 / 花费，落盘 ai_usage.json）
    client.py                DeepSeek 客户端（SSE 流式、模型列表、余额、错误映射）
    prompts.py               系统提示词（发行版手册 + 输出规范 + 软件操作清单）
    commands.py              从回复里抽命令、风险分级、去重
    actions.py               从回复里抽「操作软件」指令
    context.py               采集机器环境（发行版/包管理器/root/容器/虚拟机）
    worker.py                AI 聊天、测试连接、环境采集、模型列表、余额的后台线程
  selftest.py               打包后自检（依赖/资源/界面/本地终端/AI/SSH/SFTP）
  forwarding.py             三类端口转发（-L / -R / SOCKS5 -D）
  terminal/
    core.py                 pyte 封装 + 键盘序列编码
    history.py              当前命令行跟踪 + ↑/↓ 本地历史回放
    view.py                 终端控件：网格渲染、选区、滚动、快捷键、输出导出
  ui/
    main_window.py          主窗口：主机侧边栏 + 多标签（终端 / 分屏 / SFTP / 本地终端）
    host_dialog.py          新建/编辑主机（含「信任并记住指纹」）
    session_tab.py          会话标签（TerminalTab / SessionTab / LocalTerminalTab）
    split_tab.py            分屏容器
    sftp_panel.py           SFTP 双栏面板（含拖拽、递归传输、复制/剪切/粘贴/撤销）
    command_library.py      命令库对话框（收藏 / 历史 / 条目操作）
    ai_panel.py             AI 面板（聊天、命令卡片、操作卡片、模型/用量、自动分析结果）
    ai_settings.py          AI 设置对话框（Key、模型、思考强度、价格表、测试连接）
    ai_usage.py             AI 用量对话框（按模型明细、查余额、清零）
    forward_dialog.py       端口转发管理对话框（三种类型）
    key_dialog.py           密钥管理对话框
    replay_dialog.py        录制回放对话框
packaging/
  make_icon.py              生成应用图标（纯代码画图）
  PySSH-Manager.spec        PyInstaller 配置（精简 Qt 模块、打包 ConPTY 组件）
  build_windows.py          一键打包 + 自检 + 打 zip
.github/workflows/
  build-windows.yml         CI：单元测试 + 打包 + 打 tag 自动发 Release
tests/
  test_terminal.py          终端仿真核心单测
  test_terminal_view.py     滚动与排版回归测试
  test_storage.py           主机存储与凭据加密单测
  test_sftp_forward.py      SFTP 辅助函数与转发规则单测
  test_forwarding.py        桥接、SOCKS5、转发规则单测
  test_hostio.py            主机导入导出单测
  test_keygen.py            密钥生成与 ProxyJump / 标签解析单测
  test_recording_sync_ppk.py 录制、配置同步、PPK 导入单测
  test_commands.py          命令库（收藏/历史/条目复制粘贴撤销）单测
  test_terminal_history.py  ↑/↓ 历史命令回放与键盘序列单测
  test_fileops.py           文件剪贴板与撤销栈单测
  test_transfer_progress.py 传输百分比与 ETA 单测
  test_sync_and_ui.py       同步输入、分屏上限、SFTP 过滤/截断单测
  test_ai.py                AI 单测（命令抽取/风险分级/提示词/配置/SSE/计费/用量账本/模型与余额接口）
  gui_smoke.py              离屏 GUI 冒烟（不需要联网）
  ai_e2e.py                 AI 面板端到端（本地 mock SSE 服务器 + 截图）
  multi_host_sync_e2e.py    两台主机同步输入端到端
  two_host_split_e2e.py     两台主机左右/上下并排端到端
  heavy_output_e2e.py       重输出渲染（刷屏 + 进度条，验证不黑屏）
  close_clean_check.py      关闭窗口清理检查（线程/连接正常退出）
  ssh_smoke.py              真实 SSH 冒烟（需要可达的服务器）
  gui_e2e.py                真实 GUI 端到端 + 截图
  gui_features_e2e.py       本地终端 / 分屏 / 三类转发 / 导入导出 GUI 验证
  sftp_forward_smoke.py     SFTP + 三种转发真实链路验证
  sftp_gui_e2e.py           SFTP 面板与转发对话框 GUI 验证
  key_auth_smoke.py         密钥认证验证（本地起 paramiko 服务器，不出网）
  keygen_smoke.py           密钥生成/加载验证（Ed25519/RSA/加密）
  gui_extras_e2e.py         密钥管理 / 标签分组 / 拖拽递归传输 GUI 验证
  recording_resume_e2e.py   会话录制/回放 + SFTP 断点续传验证
  forward_smoke.py          三种转发真实链路验证（单独跑）
  standalone_remote_forward.py  仅依赖 paramiko 的 -R 最小复现
```

## 测试

```powershell
# 单元测试（离屏，不需要网络）
$env:QT_QPA_PLATFORM='offscreen'
.venv\Scripts\python.exe -m pytest tests -q

# 离屏 GUI 冒烟
.venv\Scripts\python.exe tests\gui_smoke.py

# 真实 SSH 冒烟（连测试机执行命令并校验 ANSI 解析）
.venv\Scripts\python.exe tests\ssh_smoke.py --host <你的服务器> --trust

# 真实 GUI 端到端（会短暂弹窗，并把截图写到 build/，被 .gitignore 忽略）
.venv\Scripts\python.exe tests\gui_e2e.py --host <你的服务器> --password <密码>

# SFTP + 端口转发真实链路（上传/下载/重命名/删除 + ssh -L 回传校验）
.venv\Scripts\python.exe tests\sftp_forward_smoke.py --host <你的服务器> --password <密码>

# SFTP 面板与端口转发对话框的 GUI 验证
.venv\Scripts\python.exe tests\sftp_gui_e2e.py --host <你的服务器> --password <密码>

# 密钥认证（本地 paramiko 服务器，不需要外网）
.venv\Scripts\python.exe tests\key_auth_smoke.py

# 新功能 GUI 验证：本地终端 / 分屏 / 三类转发 / 导入导出
.venv\Scripts\python.exe tests\gui_features_e2e.py --host <你的服务器> --password <密码>

# 密钥管理 / 标签分组 / 拖拽递归传输
.venv\Scripts\python.exe tests\gui_extras_e2e.py --host <你的服务器> --password <密码>

# 密钥生成（不需要联网）
.venv\Scripts\python.exe tests\keygen_smoke.py

# 会话录制/回放 + SFTP 断点续传
.venv\Scripts\python.exe tests\recording_resume_e2e.py --host <你的服务器> --password <密码>

# 命令功能：直接输入/粘贴、命令库、输出回拷、终端剪切
.venv\Scripts\python.exe tests\command_features_e2e.py --host <你的服务器> --password <密码>

# SFTP 复制/剪切/粘贴/撤销（四个方向 + 回收站）
.venv\Scripts\python.exe tests\copy_paste_e2e.py --host <你的服务器> --password <密码>

# 重输出渲染（模拟 yum/docker 刷屏 + \r 进度条，验证终端不黑屏）
.venv\Scripts\python.exe tests\heavy_output_e2e.py --host <你的服务器> --password <密码>

# SFTP 传输百分比（单文件上传/下载 + 目录批次进度）
.venv\Scripts\python.exe tests\sftp_progress_e2e.py --host <你的服务器> --password <密码>

# AI 助手（本地 mock 服务器，不需要真 Key、不出网）
.venv\Scripts\python.exe tests\ai_e2e.py

# 两台主机同步输入 / 左右上下并排（需要两台主机）
.venv\Scripts\python.exe tests\multi_host_sync_e2e.py --host <服务器A> --host2 <服务器B> --password <密码>
.venv\Scripts\python.exe tests\two_host_split_e2e.py --host <服务器A> --host2 <服务器B> --password <密码>
```

## 十四个已踩过的坑（改动时注意）

1. **必须使用 Fusion 样式**：Qt 6.11 在 Windows 上默认用 `windows11` 原生样式，
   该样式会忽略自定义 `QPainter` 的画笔颜色，终端文字会被画成系统默认文字色，
   在深色背景上几乎不可见（表现为"终端一片空白"）。所以在 `main.py` 里显式
   `app.setStyle("Fusion")`。
2. **回滚历史交给 pyte**：不要自己逐行比对去推断"滚了几行"。早期实现这样猜，
   每次输出都会误判并累加 `_offset`，最终把整个画面推出视口。现在直接用
   `HistoryScreen.history.top`，`_offset` 只由滚动条驱动。
3. **不要对 paramiko 的 `Channel` 用 `select()`**：Channel 的数据可能已经在其内部
   缓冲区里，此时 select 不一定报可读，表现为「单方向不通」（本机→远端能过、
   远端→本机丢数据）。统一用阻塞读 + 超时（`forwarding._pump`）。
4. **本地转发不能直接用 `request_port_forward`**：paramiko 的
   `Transport.request_port_forward()` 是**远端转发**（`ssh -R`）。`ssh -L` 必须
   本进程监听 socket，收到连接后再用 `direct-tcpip` 桥接。
5. **自己持有 socket + Transport，不要用 `SSHClient.connect()`**：paramiko 的
   `SSHClient.close()` 在传输层尚未创建时会直接返回，用户在「正在连接/认证」阶段
   关窗时线程会卡在 `Transport.start_client()`/认证等待里，进程退出阶段崩溃
   （实测 access violation，栈在 paramiko/packet.py 的 recv）。现在
   `SSHClient` 自己建 socket 与 Transport，任何阶段都能可靠打断；
   另外 `paramiko.PKey.from_path()` 传 str 类型 passphrase 会抛
   `TypeError: password must be bytes`，要用 `load_private_key()` 按类型加载。
6. **先 `socket.shutdown()` 再 `close()`**：Windows 上只关 socket 并不能唤醒另一个
   线程里阻塞的 `recv`，paramiko 传输层线程会一直挂着。必须先 `shutdown(SHUT_RDWR)`
   再关闭，最后 `transport.join()` 确认线程退出。
7. **退出收尾不要只靠 `closeEvent`**：事件循环停止后再 `window.close()` 不会再派发
   关闭事件，收尾会被整段跳过。因此 `MainWindow.shutdown()` 由代码显式调用
   （`closeEvent` 与 `main.py` 的退出路径都会走），`main.py` 在 `app.exec()` 之后
   还会 `close_all_clients()` + `drain_sessions()` 兜底；无法及时 join 的会话线程
   会登记到模块级列表，避免 QThread 在运行时被回收。测试脚本用 `os._exit()` 报告结论，
   跳过解释器退出阶段——PySide6 6.11 + Python 3.14 下退出时可能因一个 C 层残留线程
   触发访问违例，把已经正确的结论变成非零退出码。
8. **终端标签只从 `tabs_widget` 现算，不要再维护登记表**：早期用
   `self.tabs: 主机id → 标签列表` 做登记，而 `_tabs_for_host()` 是从控件现算的，
   `connect_host` 对它 `.append()` 等于往临时列表里加——登记表一直是空的，
   退出时遍历登记表就漏关了会话。现在统一用 `_all_host_tabs()` /
   `_tabs_for_host()`（都从 `tabs_widget` 现算），新增标签无需再登记。
   另：Qt 里用 `focusWidget()` 判断"当前是哪一栏"在窗口未激活时拿不到焦点，
   需要额外记录最后一次交互的栏（见 SFTP 面板的 `_active_side`）。
9. **QAction 先 `setChecked()` 再 `connect()`**：菜单是在 `tabs_widget` 等控件创建
   **之前**构建的，若先连接 `toggled`，`setChecked(True)` 会立刻触发槽函数去访问
   还不存在的控件，启动即崩（`AttributeError: 'MainWindow' object has no attribute
   'tabs_widget'`）。同理，从控件现算的辅助函数要对"控件尚未创建"做保护。
10. **终端渲染必须走"虚拟行轴"，不能给屏幕行加历史偏移**：旧实现用
    `row_y(row) = (row + 历史行数 - offset) * 行高` 且只绘制「屏幕行」——
    一旦历史行数超过视口高度（下载大文件时输出滚得快，最容易触发），
    当前屏幕就被推到视口下方，**终端整屏黑**（实测 296 行历史时首行 y=5624px，
    而视口只有 98px）。正确做法：把 `history.top + 当前屏幕 + history.bottom`
    当成一条虚拟轴，视口只是轴上的一个窗口
    `first = max(0, 总数 - offset - 视口行数)`，第 `i` 行画在 `i * 行高`；
    内容不足一屏时从**顶部**开始画（空白留在下方），不要为了"贴底"把内容顶下去。
    选区也改成记虚拟行号，滚动时不会错位。
    回归测试见 `tests/test_terminal_view.py::test_rendering_not_black_*`（直接抓取
    渲染结果统计非背景像素），真实链路验证见 `tests/heavy_output_e2e.py`。
11. **不要用 pyte 的 `HistoryScreen`**：它重写 `__getattribute__`，给**每个流事件**
    现造一个闭包，还会在 `after_event` 里做额外处理；实测解析 1.42 MB 文本需要
    **34 秒**（普通 `Screen` 只要 7 秒）。现在用 `FastScreen`（普通 Screen + 在整屏
    上滚时把离开屏幕的行收进有界 deque），回滚功能不变、吞吐快 4.7 倍。
12. **终端渲染与刷屏的三个性能点**（都是实测出来的）：
    - 不要每格新建 `QColor`/`QFont`（一次重绘几千个对象）；要按样式键缓存，
      并把**同一样式的连续单元格合并成一次 `drawText`**，只遍历"写入过的单元格"。
    - `history.top` 是 `deque`，**按下标取值是 O(n)**；必须缓存成 list
      （长度变化才重建），否则历史几千行时每帧都在做 O(n) 取值。
    - 输出要**按帧合并**：每个网络分片都触发一次 pyte 解析 + 整屏重绘会把界面线程
      占满（实测最差卡顿 3.4 秒，表现为"点什么都没反应"）。现在攒到 16ms 处理一次、
      每次最多 32 KB，刷屏时界面依然可响应。
    本地大目录另有两点：`QFileSystemModel` 自身已按名称排序，**视图再开排序**会让
    System32（3000 项）填充慢一倍；远端表格要**一次性 `setRowCount` + 关更新 + 固定列宽**
    （`ResizeToContents` 每插一行都重算全表）。
13. **不要在 GBK 控制台里 print `✔` / `⇄` 这类符号**：`pwsh` 默认代码页可能是 936，
    打印会抛 `UnicodeEncodeError`；如果它发生在 Qt 槽函数里，异常被 `sys.excepthook`
    吞掉、`app.exec()` 永不返回——表现为**测试脚本"卡死"几分钟没有任何输出**
    （`tests/ai_e2e.py` 曾因此挂住）。测试脚本开头统一
    `sys.stdout.reconfigure(encoding="utf-8", errors="replace")`（stderr 同样处理），
    运行时再加 `PYTHONUTF8=1`、`PYTHONIOENCODING=utf-8`。
14. **流式请求不传 `stream_options={"include_usage": true}` 就没有用量**：DeepSeek（以及
    大部分 OpenAI 兼容网关）在 `stream=true` 时默认**不返回** `usage`，必须在请求体里
    显式要求；返回时它出现在最后一块「`choices` 为空、只有 `usage`」的数据里，
    所以 SSE 解析不能"看到没有 choices 就 continue"。另外 DeepSeek V4.1 的
    **思考模式默认开启**，此时 `temperature`/`frequency_penalty` 等参数**不生效也不报错**
    （传了只是白传）；要降温得先 `thinking={"type": "disabled"}` 或把 effort 设为 `off`。
    模型名也会变：缓存键、价格表、`/models` 列表都要归一化旧名
    （`deepseek-chat` → `deepseek-flash`），否则用量会按旧模型分账、查不到价。
