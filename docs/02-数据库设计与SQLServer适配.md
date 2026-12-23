# 02 · 数据库设计与 SQL Server 适配

## 1. 原报告与本工程的表对应

原报告《MyQQ.docx》的数据库截图和正文列出 6 张表：`Users`、`UserState`（正文亦称 UsersState）、`Star`、`BloodType`、`Friends`、`Messages`。本工程沿用 `UserState`（单数，与数据库截图和用户列出的定义一致），全部建表语句见：

- SQLite（程序首次启动自动执行）：[sql/sqlite-schema.sql](../sql/sqlite-schema.sql)
- SQL Server 2012+（需手动执行）：[sql/sqlserver-schema.sql](../sql/sqlserver-schema.sql)

### 1.1 表字段映射

| 表 | 本工程字段 | 对应原报告 / 说明 |
|---|---|---|
| `UserState` | `Id INTEGER PK`, `State TEXT/VARCHAR` | 原报告 Id int，State varchar(50)。种子：1 在线、2 忙碌、3 离线 |
| `Star` | `Id INTEGER PK`, `Star TEXT/VARCHAR` | 原报告 Id int，Star varchar(50)。种子 12 星座 |
| `BloodType` | `Id INTEGER PK`, `BloodType TEXT/VARCHAR` | 原报告 Id int，BloodType varchar(50)。种子 A/B/AB/O 四型 |
| `Users` | `Id` | QQ 号、主键；范围 1000～999999999（原报告搜索代码要求从 1000 开始） |
|  | `LoginPwd` | 原报告 varchar(50) 存密码；**本工程加宽到 255，保存加盐 PBKDF2 哈希，绝不存明文** |
|  | `NickName` | 昵称，非空；1～24 个 Unicode 码点；不能含控制字符 |
|  | `FaceId` | 头像编号 1～8；UI 用颜色 + 首字符生成头像（不是图片文件） |
|  | `Sex` | 男 / 女 / 保密，默认保密（原报告 varchar(50)） |
|  | `Age` | 0～120，未填可用 0（UI 编辑时显示“未填写”） |
|  | `Name` | 真实姓名，可空，最多 24 个字符 |
|  | `StarId` | 可空；外键 `Star.Id`；资料界面有“未选择” |
|  | `BloodTypeId` | 可空；外键 `BloodType.Id` |
|  | `UserState` | 整数外键 `UserState.Id`；新注册默认 3 离线；登录只能选 1 或 2；退出/断线置 3 |
|  | `UserIp` | 最近一次登录的客户端 TCP 来源地址；离线/异常断开清空 |
| `Friends` | `Id` | SQLite `INTEGER PRIMARY KEY AUTOINCREMENT`；SQL Server `INT IDENTITY(1,1)` |
|  | `HostId`, `FriendId` | 两个外键指向 `Users.Id`；`UNIQUE(HostId, FriendId)`；`CHECK(HostId<>FriendId)`；添加好友时在**一个事务**里插入 `(A,B)` 和 `(B,A)` 两行 |
| `Messages` | **`Id`（新增代理键）** | 原报告列只有 FromUserId、ToUserId、Message、MessageTime；本工程加自增 Id 用于稳定排序、分页、按 Id 去重实时推送与历史响应 |
|  | `FromUserId`, `ToUserId` | 外键 `Users.Id`；`CHECK(FromUserId<>ToUserId)` |
|  | `Message` | SQLite `TEXT` / SQL Server `NVARCHAR(2000)`；服务端限制 ≤2000 个 UTF-16 码元、非空白 |
|  | `MessageTime` | SQLite 存 `yyyy-MM-dd HH:mm:ss.SSS` 文本；SQL Server 用 `DATETIME2(3)`，Java 用 `Timestamp` 绑定/读取；由服务端生成，不信任客户端时间 |

### 1.2 索引

- `Friends(FriendId)`：反向查好友；
- `Messages(FromUserId, ToUserId, MessageTime)` 与 `Messages(ToUserId, FromUserId, MessageTime)`：按一对好友查历史；
- `Users(NickName)`：昵称搜索辅助（`LIKE '%关键词%'` 不能完全走索引，但课堂数据量足够；搜索接口限制最多 50 条）。

### 1.3 原报告到本工程的必要修改（答辩主动讲）

| 修改 | 原因 |
|---|---|
| C# WinForms + SQL Server 2008 → Java Swing + SQLite（同时保留 SQL Server DDL） | 用户要求 Java、优先 SQLite 离线单文件；SQL Server 作为老师强制时的适配方案 |
| UDP 9988/9981/9982 → TCP 19091（C/S）和 TCP 19090（P2P） | TCP 可靠有序，能演示连接、并发和粘包边界；UDP 原有报告风格不再需要 |
| `LoginPwd` 明文 varchar(50) → varchar(255) 存 PBKDF2 哈希 | 安全。测试断言数据库列既不等于原密码，也不包含原密码；登录响应、好友列表、日志没有密码哈希 |
| `Messages` 增加 `Id` | 原表无主键，如果同一毫秒连发两条，单靠时间无法稳定排序/去重；自增 Id 解决稳定排序和实时推送/历史合并时按 Id 合并 |
| `Message` varchar(100) → TEXT/NVARCHAR(2000) | 支持正常多行中文；服务端和数据库两层字段长度校验 |
| `Friends` 增加唯一约束 | 防止重复添加产生重复好友行；双向两行是一致性的基础 |
| 不支持原报告里的数据库视图 AllUser/OnlineUser/HideUser | 这些视图是原服务端窗体查询用的；本工程 `ServerFrame` 直接用参数化 JOIN 查 `Users/UserState/Star/BloodType`，更少一层对象，不改变表结构 |
| `Name`、`StarId`、`BloodTypeId` 允许 NULL | 原报告 Users 表这些列允许 NULL；注册只要求基础字段，其余登录后编辑资料填写 |
| `FaceId` 是整数而非真实图片 | 原报告同样存 FaceId；界面用固定 8 色调色板 + 昵称首字符绘制圆形头像，不依赖图片资源，离线可拷贝 |

## 2. 关键数据流与一致性

### 2.1 注册

1. 服务端校验 QQ 范围、密码 6～64、昵称 1～24、性别、年龄、FaceId、真实姓名、星座/血型（可选但必须存在）；
2. `Database.registerUser` 在同步方法里先查重；`PasswordHasher.hash` 生成 16 字节随机盐，PBKDF2 120000 次，派生 256 位哈希，编码为 `pbkdf2-sha1$120000$salt$hash`；
3. INSERT `Users`，`UserState=3`，`UserIp=NULL`；
4. 返回公开资料（不含密码/哈希）。SQL 全部用 `PreparedStatement`，无字符串拼接用户值。

### 2.2 登录、在线状态与离线清理

1. 查询 `LoginPwd`，`PasswordHasher.verify` 用常量时间 `MessageDigest.isEqual` 比较派生哈希；错误返回统一“QQ 号或密码错误”；
2. 登录登记当前连接为这个 QQ 的会话。若已有旧会话，先给旧连接发 `kicked` 事件再关闭它；然后更新数据库 `UserState=1/2`、`UserIp=来源地址`；
3. 登录响应同时返回 `user` 和 `meta`（UserState/Star/BloodType 下拉项），减少一次请求；
4. 向该用户的好友推送 `friendsChanged`，他们的好友表会重新 `getFriends`，看到状态和 IP 更新；
5. 退出/EOF/SocketException 的 `finally cleanup()` 会 `sessions.remove(qq, this)`。**只有移除成功才更新数据库离线并清 IP**；被新会话替换掉的旧连接清理失败，不会覆盖新会话的在线状态。

### 2.3 查找与加好友

- 搜索关键词先 trim、1～50 个字符；按 `Id = 精确QQ` 或 `NickName LIKE` 或 `Name LIKE` 匹配；排除当前用户；最多 50 条。
- LIKE 的 `%`、`_`、`\` 会转义并 `ESCAPE '\'`，所以搜索 `%` 不会把所有人查出来。
- 加好友先检查不是自己、对方存在；然后在一个 JDBC 事务里插入 `(当前用户,目标)` 和 `(目标,当前用户)` 两行；`areFriends` 判断存在即已互为好友；重复添加返回 `already=true`，不重复插行。
- 加好友后分别给两端在线会话推送 `friendsChanged`。

### 2.4 消息

1. 校验发送者已登录、目标不是自己、目标已是好友、消息为字符串、非纯空白、长度 ≤2000；
2. INSERT `Messages(FromUserId, ToUserId, Message, MessageTime)`，用 `Statement.RETURN_GENERATED_KEYS` 拿 `Id`，再 JOIN 出 fromName/toName；SQLite 与 SQL Server 的写法相同；
3. 先用 `sessions.get(toUserId)` 判断接收方是否在线并尝试推送；在线并且写成功 `delivered=true`，否则 `delivered=false`。无论是否在线，消息已经入库，不回滚；
4. 响应携带入库后的 `chat` 对象给发送方；接收方的事件也带同一个对象及 Id；
5. 历史查询按 Id 倒序取最近 limit 条再反转成升序；limit 默认 200、最大 500；客户端和服务端各自再次校验好友关系，非好友返回 `NOT_FRIEND`。

### 2.5 重启后的数据

- 数据文件默认在服务端工作目录的 `data/myqq.db`；从 `dist` 的 bat 启动时就是 `dist/data/myqq.db`，从便携文件夹启动时是便携文件夹的 `data/myqq.db`；
- SQLite 采用单连接、`foreign_keys=ON`、`busy_timeout=5000`，`Database` 的 public 方法全部 `synchronized`，避免多个处理线程同时用一个 JDBC Connection；
- 服务端启动时先 `UPDATE Users SET UserState=3,UserIp=NULL WHERE UserState<>3 OR UserIp IS NOT NULL`，清掉崩溃遗留的在线状态；
- 重启服务端后账号、好友、消息都在；服务端窗体“聊天记录”和客户端聊天窗可读回。

## 3. 直接看 SQLite 数据（答辩演示）

如果机房没装 DB Browser for SQLite，可用任意 SQLite 客户端在服务端停止后打开 `data/myqq.db`，或打开后只读查询。下面 SQL 可直接执行：

```sql
SELECT u.Id, u.NickName, s.State AS OnlineState, u.UserIp
FROM Users u JOIN UserState s ON s.Id = u.UserState
ORDER BY u.Id;

SELECT f.HostId, h.NickName AS HostName, f.FriendId, fr.NickName AS FriendName
FROM Friends f
JOIN Users h ON h.Id = f.HostId
JOIN Users fr ON fr.Id = f.FriendId
ORDER BY f.HostId, f.FriendId;

SELECT m.Id, f.NickName AS Sender, t.NickName AS Receiver, m.Message, m.MessageTime
FROM Messages m
JOIN Users f ON f.Id = m.FromUserId
JOIN Users t ON t.Id = m.ToUserId
ORDER BY m.Id DESC;

-- 只用于确认不是明文，不要把结果当密码使用
SELECT Id, substr(LoginPwd, 1, 27) || '...' AS PasswordHashPrefix
FROM Users ORDER BY Id;
```

SQLite 的 `Messages.MessageTime` 是文本，直接显示可读；重开后顺序由 `Id` 保证稳定。

### 重置演示数据

1. 先停止服务端（让 SQLite 连接正常关闭）；
2. 备份并删除服务端 `data/myqq.db`（如果使用自定义 `--db`，删除该文件）；
3. 再次启动服务端，自动执行 [sqlite-schema.sql](../sql/sqlite-schema.sql) 重建空库和种子数据。

不要在服务端运行时删除数据库文件；不要同时开两个服务端实例写同一个文件。

## 4. 如果老师强制 SQL Server

### 4.1 一次性安装数据库

1. 在 SQL Server（2012 或更新较稳）用 SQL Server Management Studio 以有建库/建表权限的账号打开 [sql/sqlserver-schema.sql](../sql/sqlserver-schema.sql) 并执行；脚本会 `CREATE DATABASE MyQQ`（不存在时）、`USE MyQQ`、建 6 张表、约束/索引、种子数据。脚本可重复执行（表/索引/种子都有 `IF NOT EXISTS` 保护）。
2. 确认 SQL Server 已启用 **SQL Server 和 Windows 身份验证模式**（或使用你的 Windows 账号），启用 TCP/IP 协议、端口 1433；在 SQL Server 配置管理器启动服务；防火墙放行 TCP 1433（只对可信局域网）。
3. Java 机器需要 Microsoft JDBC Driver for SQL Server（`mssql-jdbc.jar`，按你的 SQL Server 版本与 JDK 选兼容版本）。本工程**没有随包附带**该驱动，也没有在本机 SQL Server 上实测这条路径，演示前务必自测。

### 4.2 启动服务端（JDBC 入口）

默认仍走 SQLite。SQL Server 通过环境变量配置；连接 URL 属于本机/局域网配置，不含在源码里。

```powershell
# 在 dist 目录打开 PowerShell；把 IP、实例名、账号密码换成你的
$env:MYQQ_DB_URL = "jdbc:sqlserver://192.168.1.10:1433;databaseName=MyQQ;encrypt=false"
$env:MYQQ_DB_DRIVER = "com.microsoft.sqlserver.jdbc.SQLServerDriver"
$env:MYQQ_DB_USER = "sa"
$env:MYQQ_DB_PASSWORD = "你的强密码"

# driver jar 的路径按实际修改；-cp 方式运行，因为 -jar 会忽略 -cp
java -cp "myqq-server.jar;lib/*;C:\path\to\mssql-jdbc.jar" myqq.cs.server.ServerMain
```

- 新版驱动若强制加密，用 `encrypt=true;trustServerCertificate=true` 进行本地自签证书测试；生产当然应配可信证书。若 JDBC URL 用命名实例，可改 `jdbc:sqlserver://主机\\实例名;databaseName=MyQQ;...`，由驱动解析。
- 环境变量 `MYQQ_DB_AUTO_INIT` 对 SQL Server 仅做表存在性校验，不执行 SQL Server 建库/建表脚本；请先手动跑脚本。
- UI 启动方式：上面的环境变量设置好后运行 `java -cp "myqq-server.jar;lib/*;mssql-jdbc.jar" myqq.cs.server.ServerMain`。不要把密码写进 `.bat`/源码/截图；演示机建议用临时环境变量，用完清除。
- 驱动版本兼容性：请选官方声称支持你的 SQL Server 版本和 JDK 的版本。较老的 SQL Server 2008 只适合作为报告背景，不建议作为现代演示环境。

### 4.3 代码中已为 SQL Server 做的适配点

- 表/列名不依赖 SQLite 方言；分页使用 JDBC `setMaxRows`，没有写 SQLite 的 `LIMIT`；LIKE 用 `ESCAPE '\'` 两边通用；
- `Friends.Id`：SQL Server `IDENTITY(1,1)`，INSERT 时由数据库生成，不显式写 Id；
- `Messages.MessageTime`：SQL Server 表是 `DATETIME2(3)`，`Database.bindTimestamp()` 对 SQL Server 使用 `Timestamp.valueOf(when)`，读取用 `getTimestamp().toLocalDateTime()`；SQLite 存文本；
- `Statement.RETURN_GENERATED_KEYS` 在 SQL Server JDBC 与 sqlite-jdbc 都可用；
- 字符串字段 SQL Server 用 `NVARCHAR`，绑定 `setString` 保留中文；布尔判断在 Java 侧完成，不依赖数据库布尔类型；
- 连接 URL/驱动/用户/密码由环境变量/参数传入，驱动只在服务端 classpath，客户端仍不加载 JDBC；
- 仍保留 `--db`/`--driver` 命令行选项，便于自定义；用 `--help` 可以看说明。

### 4.4 未验证声明

SQL Server DDL 和 JDBC 适配代码是按标准 JDBC/ANSI SQL 写的，但本机没有 SQL Server 实例和教师提供的驱动，**没有实测**。如果老师强制 SQL Server，请把“SQL Server 兼容性验收”作为独立任务，先跑通 [sqlserver-schema.sql](../sql/sqlserver-schema.sql) 并验证注册/登录/加好友/发消息四条路径，再用于演示；不要到答辩现场第一次试。

## 5. 为什么选择 SQLite，什么时候该换

| 维度 | SQLite | SQL Server |
|---|---|---|
| 部署 | 单文件、免安装、随工程拷贝 | 需服务/实例/账号/网络/驱动 |
| 演示可靠性 | 高（已验证） | 取决机房环境，需提前配置 |
| 并发 | 单写者；本工程同步单连接，小班足够 | 多用户/更大并发、账号权限完善 |
| 报告对应 | 字段/表/关系对应，驱动不同 | 与原报告软件更接近 |
| 备份 | 停服务拷一个文件 | 备份数据库/脚本 |

结论：SQLite 作为默认主路径，方便你带 U 盘到教室演示；SQL Server 作为“老师强制时”的适配分支，代码入口和 DDL 已给，但不宣称已实测。
