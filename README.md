# MyQQ 局域网聊天工具（Java Swing · P2P + C/S 双版本）

这是根据原《MyQQ.docx》实训报告重做的 Java 课程设计工程。原报告是 C# WinForms + SQL Server 2008 + UDP；本工程保留它的功能主线和表结构，改成两个可以离线演示的 Java 版本：

- **P2P 版**：两台电脑直连，一条 TCP 全双工连接，不经过中心服务器。
- **C/S 版**：Swing 服务端 + SQLite 数据库 + 多台 Swing 客户端，按原报告实现注册、登录、资料、找好友/加好友、好友列表、聊天和聊天记录入库。

> 先说明验证边界：目前已经在本机用**真实 TCP Socket、独立客户端连接、独立 SQLite 文件**跑通全部核心流程，并用真实 JDK 8 运行时和打包后的 jar 复测；**还没有在你的台式机 + 轻薄本、同学笔记本和手机热点上做物理双机联调**。真实双机验收步骤见 [03-P2P双机联调](docs/03-P2P双机联调与排错.md) 和 [04-CS双机联调](docs/04-CS双机联调与排错.md)。

## 1. 现在就能运行

### 方案 A：最省事，完全不用装 Java（Windows 10/11 x64）

把 [MyQQ-win-x64-portable.zip](release/MyQQ-win-x64-portable.zip) 整体拷到 U 盘，解压后双击：

| 要做什么 | 双击 |
|---|---|
| 当 C/S 服务端 | `run-server.bat` |
| 当 C/S 客户端（每台电脑运行一个或多个） | `run-client.bat` |
| 进行两台一对一聊天 | 两台都运行 `run-p2p.bat` |

便携版内含约 50 MB 的 Java 运行时，**不需要预装 Java，也不需要联网**。校验码在 [MyQQ-win-x64-portable.zip.sha256](release/MyQQ-win-x64-portable.zip.sha256)。

### 方案 B：电脑已有 Java 8 或更高版本

直接拷 `dist` 整个文件夹（约 10 MB 依赖，不含运行时），双击：

- `dist\run-server.bat`
- `dist\run-client.bat`
- `dist\run-p2p.bat`

快捷说明在 [dist/README-DEMO.txt](dist/README-DEMO.txt)。

### 方案 C：重新编译 / 改代码

在工程根目录（`README.md` 所在目录）双击 [build.bat](build.bat)，或在终端：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build.ps1
```

脚本会：

1. 找当前 JDK（支持 JDK 8，或 JDK 11/17/21/24 等更新 JDK）；
2. 用 Java 8 API/字节码目标编译两版源码；
3. 运行 12 项离线自动化测试（JSON 边界、密码、P2P 真实 Socket、C/S 全流程）；
4. 重新生成 `dist` 下三个可执行 jar。

其他入口：[test.bat](test.bat) 只编译并测试；[package-portable.bat](package-portable.bat) 构建并重打便携 zip。
构建不依赖 Maven/Gradle，两个第三方 jar 已放在 `dist/lib`，删除后脚本也会从 Maven Central 下载并校验 SHA-256。

**JDK 怎么选：** 编译/改代码推荐 **JDK 17 LTS**；只运行则 Java 8 足够。源码以 `--release 8` 构建，未使用 `var`、record、HTTP Client 等新 API，所以 Java 8 运行时也能跑（已实测，见 [验证报告](docs/07-本机验证报告.md)）。原报告中的 JDK 版本很老；现代课程环境用 JDK 17 最省心。

## 2. 两分钟理解两版

| 维度 | P2P 点对点版 | C/S 版（完整 MyQQ） |
|---|---|---|
| 中心服务器 | 不需要 | 一台电脑运行服务端 + SQLite |
| 谁保存账号/好友/消息 | 不保存；只适合两台电脑一对一当前会话 | 服务端保存，客户端不直接访问数据库 |
| 自动分角色 | 双方填真实本机 IP + 对方 IP，比较 IPv4 数值：小者监听、大者连接；连接方失败每 1 秒重试 | 不需要；服务端监听 19091 |
| 消息边界 | 一行一份 JSON（换行分隔，UTF-8，单帧 ≤64 KiB） | 4 字节大端长度 + UTF-8 JSON |
| 并发模型 | 一个接收线程 + 发送锁写；Swing EDT 不阻塞 | 每客户端一个处理线程；异步事件推送；Swing 网络请求在后台线程 |
| 适合 | 两台电脑快速互发文字；断网/无服务器；演示 TCP 全双工和自动重连 | 课程完整功能、多账号、好友、离线留言、持久化聊天记录、答辩主项目 |
| 主要边界 | 无注册/登录/好友/数据库；双方必须同时在线；窗口关闭即无会话记录（可手动保存当前记录 txt） | 仅小规模局域网；明文局域网 TCP；加好友立即互加，无“请求—同意”；无群聊/图片/文件/语音/撤回/已读回执 |

### 已实现的界面

| 界面 | 截图 |
|---|---|
| 登录 | ![登录](docs/screenshots/01-login.png) |
| 注册 | ![注册](docs/screenshots/02-register.png) |
| 好友列表主窗体 | ![好友列表](docs/screenshots/04-main.png) |
| 聊天窗口（真实历史记录） | ![聊天](docs/screenshots/05-chat.png) |
| 服务端（在线用户/聊天记录/日志） | ![服务端](docs/screenshots/03-server.png) |
| 查找/添加好友、资料编辑 | [07-search-friend.png](docs/screenshots/07-search-friend.png) · [08-profile.png](docs/screenshots/08-profile.png) |
| P2P 窗口 | ![P2P](docs/screenshots/06-p2p.png) |

截图是程序用**真实 Swing 窗体 + 真实本地服务端和 SQLite 数据**渲染出来的，不是设计稿；生成工具在 `tests/src/myqq/tests/UiSnapshotTool.java`。

## 3. 先跑哪一个、怎么验证

### 3.1 同一台电脑快速试 C/S（约 1 分钟）

1. 运行 `dist\run-server.bat`，点“启动服务”。窗口应显示“● 正在监听”，并提示客户端应填的 IP；本机试填 `127.0.0.1`，端口 `19091`。
2. 开两个 `run-client.bat` 窗口（或在两台电脑各开一个）。
3. 两个窗口各点“立即注册”，注册两个不同 QQ（例如 `1001`、`1002`）。密码 6～64 位。
4. 分别登录（可选在线/忙碌；忙碌仍可聊天）。
5. Alice 点“查找 / 添加好友”，搜索 `1002` 或对方昵称，选中结果后“添加所选为好友”。
6. Alice 和 Bob 的好友列表会自动刷新。双击好友打开聊天，互发消息。
7. 停掉或退出 Bob，Alice 再发一条：提示“对方离线，消息已保存”。Bob 重新登录并打开与 Alice 的聊天，离线留言会在历史里。
8. 服务端切到“聊天记录”标签可看到所有入库消息；双击某行看全文。

**真实两台电脑：** 服务端电脑运行 `run-server.bat` 并启动服务；另一台只运行 `run-client.bat`，浏览器外的登录窗口“服务端地址”填服务端窗口提示的局域网 IPv4（不是 127.0.0.1），端口相同。详细步骤、防火墙、热点兜底见 [04-CS双机联调](docs/04-CS双机联调与排错.md)。

### 3.2 同一台电脑快速试 P2P

1. 启动两个 `run-p2p.bat` 窗口。
2. 两边昵称不同，本机 IP 和对方 IP 都填 `127.0.0.1`，端口 `19090`。
3. 因为同一台电脑 IP 相同，自动比较会打平：一个角色选“本机监听”，另一个选“主动连接”。先点监听方“开始连接”，再点连接方“开始连接”。
4. 显示“● 已连接”后互发中文、多行、表情消息；“保存记录”可保存当前窗口文字。

**真实两台电脑：** 两边各自填自己的局域网 IP 和对方的局域网 IP，端口都填 `19090`，角色用“自动判断（比较 IP）”。本机 IP 小者监听，本机 IP 大者连接。连接方先启动也没关系，会每秒重试。详细步骤见 [03-P2P双机联调](docs/03-P2P双机联调与排错.md)。

## 4. 默认端口与网络

| 版本 | 协议 | 默认端口 | 说明 |
|---|---|---|---|
| P2P | TCP | 19090 | 双方端口必须相同；只在选中的本机 IPv4 网卡上监听 |
| C/S 服务端 | TCP | 19091 | 服务端默认绑定 `0.0.0.0` 所有 IPv4 网卡；客户端填服务端 IP |

不需要云服务器、公网 IP、域名或互联网。两台设备必须能直接访问；同一个路由器/WiFi、手机热点或网线直连均可。若现场 WiFi 开了 AP 隔离、或校园网禁止互访，兜底是手机热点或网线直连静态 IP，步骤见联调文档。

## 5. 工程结构

```text
MyQQ/
├─ README.md                     ← 当前文件
├─ build.bat / test.bat / package-portable.bat
├─ common/src/myqq/common/       ← 共享零依赖 JSON 编解码器
├─ p2p/src/myqq/p2p/             ← P2P 引擎、IP 工具、Swing 窗口
├─ cs/
│  ├─ src/myqq/cs/shared/        ← 长度前缀 JSON 协议、模型、常量
│  ├─ src/myqq/cs/server/        ← 数据库、密码、ChatServer、ClientHandler、Swing 服务端窗体
│  └─ src/myqq/cs/client/        ← CsClient、登录/注册/主窗体/资料/查找/聊天等 Swing 类
├─ sql/
│  ├─ sqlite-schema.sql          ← 自动初始化用的 SQLite 建表/种子数据
│  └─ sqlserver-schema.sql       ← SQL Server 适配 DDL（未在本机 SQL Server 实测）
├─ tests/src/myqq/tests/         ← 无 JUnit 依赖的自动化测试 + 截图/界面冒烟工具
├─ scripts/                      ← 构建、打包、JDK 发现、Windows 启动 bat 模板
├─ dist/                         ← 可直接拷贝运行的 jar、lib、bat、SQL、校验
├─ release/                      ← 便携 zip（含精简 Java 运行时）及其 SHA-256
└─ docs/                         ← 方案、数据库、双机联调、排错、答辩、验证记录、截图
```

### 关键源码入口

| 内容 | 位置 |
|---|---|
| P2P 自动角色/重试/收发 | [p2p/src/myqq/p2p/P2PEngine.java](p2p/src/myqq/p2p/P2PEngine.java) |
| P2P 窗口 | [p2p/src/myqq/p2p/P2PChatFrame.java](p2p/src/myqq/p2p/P2PChatFrame.java) |
| C/S 服务端业务分发 | [cs/src/myqq/cs/server/ClientHandler.java](cs/src/myqq/cs/server/ClientHandler.java) |
| C/S 服务端监听/会话表 | [cs/src/myqq/cs/server/ChatServer.java](cs/src/myqq/cs/server/ChatServer.java) |
| SQLite/SQL Server 数据访问 | [cs/src/myqq/cs/server/Database.java](cs/src/myqq/cs/server/Database.java) |
| 报文防粘包边界 | [cs/src/myqq/cs/shared/LengthFramedIO.java](cs/src/myqq/cs/shared/LengthFramedIO.java) |
| 客户端请求/推送读线程 | [cs/src/myqq/cs/client/CsClient.java](cs/src/myqq/cs/client/CsClient.java) |
| 客户端登录入口 | [cs/src/myqq/cs/client/LoginFrame.java](cs/src/myqq/cs/client/LoginFrame.java) |
| 好友列表/资料/聊天窗口 | `cs/src/myqq/cs/client/MainFrame.java`、`ProfileDialog.java`、`SearchFriendDialog.java`、`ChatFrame.java` |

## 6. 文档索引（建议按顺序看）

1. [01-架构对比与方案确认](docs/01-架构对比与方案确认.md)：两版各自为什么这样设计、优缺点、答辩讲法、功能边界。
2. [02-数据库设计与SQLServer适配](docs/02-数据库设计与SQLServer适配.md)：原报告表到本工程的映射、差异解释、SQLite/SQL Server 用法。
3. [03-P2P双机联调与排错](docs/03-P2P双机联调与排错.md)：查 IP、ping、防火墙、双机/单机、自动重试、失败兜底。
4. [04-CS双机联调与排错](docs/04-CS双机联调与排错.md)：服务端/客户端启动顺序、双机验证、离线留言、防火墙、无头参数。
5. [05-线下演示检查清单与常见报错](docs/05-线下演示检查清单与常见报错.md)：出发前、到场后、演示中、翻车兜底；报错排查表。
6. [06-课程报告与答辩要点](docs/06-课程报告与答辩要点.md)：报告章节、数据流、老师可能追问、8 分钟演示脚本。
7. [07-本机验证报告](docs/07-本机验证报告.md)：实际运行环境、测试项、JDK 8 与便携包结果、尚未做的真实双机验收。

## 7. 安全、隐私与已知限制

- **密码不存明文**：注册/改密逻辑用 16 字节随机盐 + PBKDF2-HMAC-SHA1 120,000 次迭代派生 256 位哈希；`LoginPwd` 列加宽到 255。原报告的 `LoginPwd varchar(50)` 直存明文是教学改造点，答辩要主动说明。登录响应、好友列表、日志都不含密码哈希。
- **传输没有 TLS**：这是局域网离线教学项目，JSON 明文传输，不能当作公网安全聊天软件；密码只在登录请求中出现一次。若继续做，可加 SSLSocket 或 TLS 隧道。
- **客户端不加载数据库驱动**：`myqq-client.jar` 的 manifest/classpath 中没有 sqlite-jdbc；客户端只发请求收响应。数据权限由服务端校验（非好友不能读历史、不能发消息）。
- **聊天记录**：服务端 Messages 表保存全部记录；客户端打开聊天一次加载最近 200 条，服务端界面显示最近 200 条。离线消息保留在数据库，对方上线后打开聊天即可看到（没有未读红点和主动弹窗）。
- **加好友**：为了课堂演示，添加即双向生效，没有申请/同意流程；也不支持删除好友、拉黑、改密码/找回密码。可自然作为“改进方向”。
- **P2P 仅一对一文字会话**：不做账号、好友、离线消息、群聊、文件、图片、历史数据库；可以手动保存当前会话文本。自动比较只在两边 IP 不同时有效；本机双开要手动指定角色。
- **单服务端、单 SQLite 文件**：适合一个班/一个教室小组演示；不要同时开多个服务端写同一数据库。支持同时多个客户端（线程/连接），不是高并发分布式系统。
- **SQL Server 适配**：提供 DDL 与 JDBC 环境变量入口；本机未安装 SQL Server，未实测 SQL Server 路径。SQLite 是已验证主路径。

## 8. 第三方组件

| 组件 | 版本 | 用途 | 许可 |
|---|---|---|---|
| sqlite-jdbc | 3.36.0.3 | 服务端 SQLite JDBC 驱动 | Apache 2.0（SQLite 本身 Public Domain） |
| FlatLaf | 3.4.1 | Swing 现代外观主题 | Apache 2.0 |

jar 保留原始文件在 `dist/lib`，未改动/重打包其许可证文件。`dist/SHA256SUMS.txt` 给出三个产物 jar 的 SHA-256；原始依赖校验值写在 `scripts/build.ps1` 中。
