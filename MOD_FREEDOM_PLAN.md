# SPD-Maker Mod 系统去过度防御与高自由度改造终极方案（MOD_FREEDOM_PLAN）

> **背景与目标**：当前 Mod 系统（Lua 沙箱、包校验、Android Tier 3 编译器、无线热推）存在大量“和空气搏斗”的过度防御设计——不仅把 Lua 语言本身阉割得残缺不全、用逐指令字节码 Hook 严重拖慢性能、以极低配额锁死 Mod 数量/体积/资源/状态，还把远程热推做成“64 位盲打十六进制小键盘 + 吞掉全部报错 + 禁止绑定 0.0.0.0 + 不能装新 Mod + 不能 REPL/看日志”的反人类形态。
>
> **新安全哲学**：
> 1. **本地自主信任**：玩家主动安装的 Mod 属于用户自主代码。只保留防路径穿越（`..`）与防崩溃的最小工程卫生检查，彻底取消以“安全”为名阉割语言能力、限制配额、禁止 symlink、屏蔽错误信息的过度防御。
> 2. **局域网强密码远程调试**：远程调试明确提醒用户**“仅限安全可信局域网内使用，严禁向公网暴露”**，采用**高强度难以爆破的字符串密码 + Challenge-Response 认证 + 失败退避限流**，在保证局域网不裸奔的同时，把开发调试体验拉满。
> 3. **工程约束**：保持上游 `shattered-pixel-dungeon/` 零修改；保持 PC + Android 双端同构与既有 `example-mods` 兼容；遵守 `AGENTS.md`（只跑编译和低开销本地单测，不跑模拟器/Docker，完成后编译 APK 供实测）。

---

## 一、过度防御问题彻底排查清单

### 1.1 Lua VM 与沙箱（严重阉割 + 性能核弹）
| 问题 | 精确位置 | 现状与危害 |
| :--- | :--- | :--- |
| **标准库极度残缺** | `mod-lua/.../LuaSandbox.java:47-64` | `string` 仅手写 `len`/`sub`（无 `format`/`find`/`match`/`gsub`/`lower`/`upper`/`byte`/`char`）；完全缺失 `table`、`bit32`、`utf8`、`coroutine`、`debug.traceback`、`os.clock`/`time`；`BaseLib` 砍掉 `pcall`/`xpcall`/`setmetatable`/`getmetatable`/`print`/`load`；`math` 仅留 15 个函数。连最基本的 OOP、错误处理、字符串格式化、数组操作和计时都写不了。 |
| **逐指令 DebugHook 拖垮性能** | `LuaSandbox.java:104-106, 148-205` | `debug.setHook(activeBudget, true, false, false, 1)` 每执行 **1 条**字节码就进一次 Java Hook 并做 opcode `switch` 计费，Lua 运行速度暴跌 10~50 倍。 |
| **极低硬预算上限** | `LuaSandbox.java:34-41`, `ScriptRuntime.java:61-70` | `CALLBACK_INSTRUCTIONS = 30_000`、`ENTRY_INSTRUCTIONS = 500_000`、`SOURCE_BYTES = 256 KiB`（跨 `include` 总和且重复 include 重复扣费）、`MAX_STRING_BYTES = 64 KiB`、`MAX_CALLS = 2048`、`MAX_LIST = 64`。 |
| **禁止可重入回调** | `LuaSandbox.java:103` | `if (activeBudget != null) throw new LuaError("reentrant Lua callback is not allowed")` —— Lua 回调调用 `hero:damage()`/`give_item()` 间接触发另一事件或 Buff/武器回调时直接崩溃。 |
| **死板的校验与吞日志** | `LuaItemFields.java:137,177`, `LuaTitleMenu.java:35-39`, `LuaMods.java:28,156,385` | 拒绝未知字段（阻断自定义元数据）、拒绝可调用 table（`__call`）；`LuaMods.hook` 锁死 `!development || !pc`；诊断日志最多留 **8 条**且强行截断至 **300 字符**，丢弃完整 traceback。 |

### 1.2 Mod 数量、体积、资源、依赖与加载限制
| 问题 | 精确位置 | 现状与危害 |
| :--- | :--- | :--- |
| **人为低配额** | `LuaMods.java:27`, `Imports.java:37,87`, `Tier3Archive.java:27-28`, `LuaPack.java:36-40`, `mods.rs:68,80,210` | Lua Mod 最多 **16 个**；Tier 3 Mixin 最多 **4 个**；Lua 包上限 **8 MiB** / **256 文件** / 深度 **8** / 单文本 **64 KiB** / 全包 PNG 像素上限 **4M 像素**（仅约两张 1400×1400 贴图）。 |
| **资源后缀白名单过窄** | `LuaPack.java:162-165`, `Imports.java:367`, `mods.rs:56`, `Vfs.java:68` | 仅放行 `.lua/.png/.properties/.ogg/.mp3/.wav`，禁止 `.json`/`.txt`/`.ttf`/`.fnt`/`.glsl`/`.jpg`/`.webp` 等常见 Mod 数据与视觉资源。 |
| **ModState 存储空间极小** | `spd-api/.../ModState.java:5-7`, `ContentScriptState.java` | 单对象最多 64 项、key ≤ 64B、value ≤ 256B，难以存放结构化 JSON 状态。 |
| **一刀切禁止符号链接** | `LuaPack.java:136,153`, `LuaMods.java:72`, `AndroidHost.java:169`, `InstanceStore.java:115,159,367`, `push_lua.py:90,106`, `files.rs:77` | 开发者在 PC 本地用 symlink 链接开发目录进 `mods/` 会直接被静默忽略或报错。 |
| **禁止 Mod 间依赖与混合 Mod** | `ApiArchive.java:43,51`, `LuaPack.java:347,356`, `mods.rs:47,64,119` | `depends` 锁死只能写 `spd_api`/`spd_lua` 且版本仅限 `1.0.0`/`*`；禁止单个 Mod 包同时使用 Java API + Lua + Mixin。 |
| **Tier 3 Mixin 过度阉割** | `Tier3Archive.java:44-100`, `Compiler.java:138-146,199-224`, `GameActivity.java:66` | 禁止 `@Accessor`/`@Invoker`（强求每个 Mixin 必含 `@MixinMerged`）；禁止 `require = 0` 可选注入与 `@Pseudo`；禁止 `.mixin.jar` 带非 class 资源；禁止 target `dev/spdmaker/`；任意 Tier 3 Mod（哪怕纯客户端 HUD/FPS 显示）直接封禁联机！ |
| **Android 导出/加载过度偏执** | `Imports.java:244-276,436-464`, `AndroidHost.java:167-196`, `mods.rs:141-147` | 强迫安装 JAR 必须 `0444` 只读并手工解析 ZIP 中央目录拒 ZIP64；PC 导出 Android 时用字节串搜索 `.class` 常量池误杀可选兼容代码。 |
| **热重载限制过死** | `LuaMods.java:119,317,329-333`, `LuaPack.java:207-209` | 远程推送拒绝“尚未安装的新 Mod”；改贴图尺寸或新增声明就强迫杀进程重启；`rescan` 强迫必须停留在主菜单。 |

### 1.3 远程调试与热推系统（重灾区）
| 问题 | 精确位置 | 现状与危害 |
| :--- | :--- | :--- |
| **反人类 64 位盲打十六进制密钥** | `PushDialog.java:121-202`, `InstanceStore.java:238`, `LuaPushReceiver.java:154`, `push_lua.py:45` | 强制 64 位 hex 密钥，手搓 16 键盲打小键盘，不显示、不可复制、不能输人类可管理的强字符串密码。 |
| **禁止绑定 `0.0.0.0`** | `LuaPushReceiver.java:123-151`, `InstanceStore.java:268-289` | 每次换 Wi-Fi 必须手动查手机 IP 再填入，极其繁琐。 |
| **静默吞掉所有错误** | `LuaPushReceiver.java:176-178,212-214`, `AndroidHost.java:83-86`, `ModsScene.java:544-547` | 注释直言“不向对端泄露任何运行时详情”，推送失败只回 1 字节 `REJECTED`，远程排错完全抓瞎。 |
| **功能极度单一且仅限 Android** | `LuaPushReceiver.java`, `ModsScene.java:370`, `tools/push_lua.py` | 仅支持推 ≤8 MiB 未压缩 Lua ZIP 覆盖已装 Mod；PC 无监听端；无远程安装/启禁用/删除、无 Java/Mixin 推送、无日志拉取、无 Lua REPL/Eval、无性能/状态查询。 |

### 1.4 Mod 能力短板（以 HUD/FPS 指示器为例）
- 当前 `spd-api` 与 `mod-lua` **没有帧级更新回调、没有高精度计时/FPS/内存接口、没有 HUD/Overlay 绘制原语**，导致连“高级 FPS 波动图指示器”都无法用轻量 API/Lua Mod 实现，被迫硬上 Tier 3 Mixin 并撞上上面的所有枷锁。

---

## 二、终极改造方案（五大核心模块）

### 模块 A：彻底解放 Lua 运行时（`mod-lua`）
1. **挂载完整 Cobalt 0.9.10 标准库**（`LuaSandbox.java`）：
   - 直接启用 `BaseLib`（完整包含 `pcall`/`xpcall`/`setmetatable`/`getmetatable`/`load`/`print` 等，`print` 输出重定向到 Mod 诊断日志缓冲 + stdout）、`TableLib`、`StringLib`（含 `string.format`/`find`/`match`/`gmatch`/`gsub`/`pack`/`unpack` 与完整 `stringMetatable`）、`MathLib`、`Bit32Lib`、`Utf8Lib`、`CoroutineLib`、`DebugLib`（至少暴露 `debug.traceback` / `debug.getinfo`）。
   - 提供只读时间/性能库 `spd.time`（`clock()`, `millis()`, `nanos()`）与 `spd.json`（基于已有 `org.json` 提供 `encode`/`decode`）。
   - `load(chunk, chunkname, "t", env)` 默认在当前 Mod 环境执行，支持运行时动态编译脚本与远程 REPL。
2. **移除逐指令 Hook 性能核弹，改用低开销看门狗**：
   - 彻底删除 `debug.setHook(..., 1)` 及逐条 opcode 的字符串/表槽位/变参微操计费。
   - 改为每 `20_000` 条指令检查一次 `System.nanoTime()`（开销 <1%）：默认单次回调墙钟超时 `5000 ms`、入口脚本 `30_000 ms`，并支持通过开发设置调整或关闭（`timeout_ms = 0` 为不限时），防止死循环卡死主线程的同时不伤正常性能。
3. **支持可重入回调**：
   - 将 `if (activeBudget != null) throw ...` 改为嵌套深度计数器（如 `MAX_REENTRANCY = 16`），每层保存/恢复看门狗状态，支持回调触发游戏动作再触发事件/Buff/武器回调。
4. **放宽脚本与回调限制**：
   - 取消 `256 KiB` 源码总上限（提高至 `16 MiB`），取消 `MAX_CALLS = 2048`（提高至 `65_536`）、`MAX_LIST = 64`（提高至 `4096`）、`LuaTitleMenu` 过小文本与按钮上限。
   - 实现标准缓存式 `require(name)`（兼保留 `spd.include` 兼容，同一模块不重复加载扣费，支持返回模块表）。
   - 允许带 `__call` 元表的 table 作为回调；`LuaItemFields` 遇到未知字段时记录 `Warning`（允许扩展元数据共存）而非直接阻断加载（或仅在显式严格模式报错）。
   - `LuaMods.hook` 解除 `!development` 限制：只要安装了声明 `lua_hooks` 的 Mod，PC 正常游玩也允许生效。
   - 诊断日志缓冲区扩容：`MAX_NOTICES = 8` 提升至 `256` 条环形缓冲，错误消息保留完整堆栈（上限放宽至 `4096` 字符而非 `300` 字符）。

### 模块 B：全面破除包体、配额、资源、依赖与 Tier 3 Mixin 限制
1. **配额全面解绑**：
   - Lua Mod 数量上限：`16` → 取消硬上限（或软上限 `256`）。
   - Tier 3 Mixin Mod 数量上限：`4` → 取消硬上限（或软上限 `64`）。
   - Lua 包限制（`LuaPack` / `Imports` / `mods.rs`）：单包 `8 MiB` → `128 MiB`，文件数 `256` → `4096`，目录深度 `8` → `32`，单文本/脚本 `64 KiB` → `8 MiB`，PNG 像素总预算 `4M` → `64M`（单图上限 `4096x4096`）。
   - `ModState`（`ModState.java` & `ContentScriptState.java`）：`MAX_ENTRIES: 64 → 1024`，`MAX_KEY_BYTES: 64 → 256`，`MAX_VALUE_BYTES: 256 → 16384`。
   - 联机 `LuaRoomPacks`：`MAX_PACKS: 8 → 64`，`MAX_TRANSFER_BYTES: 16 MiB → 64 MiB`，`MAX_TEXTURES: 256 → 2048`，支持 `ZIP_DEFLATED` 压缩传输大幅减小联机流量。
2. **开放通用资源与 VFS 读取**：
   - 放行 `.json`, `.txt`, `.md`, `.ttf`, `.fnt`, `.glsl`, `.vert`, `.frag`, `.jpg`, `.webp`, `.xml`, `.cfg`, `.bin`（仅禁止路径穿越 `..` 与 NUL 字符，过滤 `.git` 等隐藏目录）。
   - 向 Lua 与 Java 开放 `spd.resource.read_text(path)` / `read_bytes` / `exists(path)` / `list(dir)`，方便数据驱动 Mod 读取自带 JSON/配置/着色器。
3. **支持符号链接、Mod 间依赖与混合 Mod**：
   - PC 端开发与打包工具（`LuaPack`、`LuaMods`、`PcLuaWatch`、`launcher-pc`、`tools`）允许 `mods/` 下使用目录/文件符号链接（仅做环路检测防无限递归）。
   - `depends` 支持声明依赖其他任意已安装 Mod ID（如 `"my_lib": "*"`），并在 `ApiModHost`/`AndroidHost`/`LuaMods` 按依赖拓扑排序加载。
   - 允许混合 Mod：一个 `.jar` 可同时包含 `spd.mod.json`（`entrypoints.api` + `lua_entry`）与可选 `spd.mixin.json`，各自加载器识别自己负责的部分，不再互相排斥。
4. **解放 Android Tier 3 Mixin 编译器与联机策略**：
   - `Compiler.java` & `Tier3Archive.java`：
     - 允许 `@Accessor` / `@Invoker`（不再强制要求合并 `@MixinMerged` 方法）；
     - 允许 `require = 0` 可选注入与 `@Pseudo`；
     - 允许 Mixin 包内的辅助/内部类以及 `.mixin.jar` 内的普通资源文件（打包时原样保留进输出 JAR/VFS）；
     - 放宽 `minVersion`（允许 `0.8`+）与 `compatibilityLevel`（支持 `JAVA_8`~`JAVA_17`）；
     - `spd.mixin.json` 支持 `version: "*"` 或前缀兼容匹配，不再每次微升级都报废所有 Mixin Mod；
     - 允许 target 指向 `dev/spdmaker/`（除编译器自身外），支持 Mod 扩展桥接层本身；
     - **解除纯客户端 Mixin 的联机封禁**：在 `spd.mixin.json` 中支持 `"multiplayer_safe": true`（或 `"client_only": true`）声明，若全部已启用的 Tier 3 Mod 均标记为 `multiplayer_safe`，`GameActivity.multiplayerBlocked()` 返回 `false`（允许带着 FPS 指示器、UI 美化等客户端 Mixin 正常联机！）。
   - `AndroidHost.pin` & `Imports.validateDex`：移除非必要的只读报错拦截（如需要满足 Android 14+ DCL 安全策略，直接由运行时在私有拷贝目录自动 `setReadOnly()` 即可），允许正常 ZIP64 与压缩归档。

### 模块 C：补齐高自由度运行期与 HUD/性能 API（Java + Lua 双端通用）
为解决“做 HUD / FPS 指示器 / 调试面板 / 自定义交互必须硬写 Mixin”的痛点，在 `spd-api` + `spd-game-bridge` + `mod-lua` 中开放：
1. **HUD / Overlay 绘制扩展点（单人 + 联机全场景通用）**：
   - Java `ModContext.hudOverlay(id, HudOverlay)` / Lua `spd.hud(id, { layer, on_frame, on_draw, ... })`。
   - 在 `GameScene`（含单机与联机 `RoomScene`/`NativeRoom`）及全局 `Scene` 顶层挂载统一的 `ModHudLayer`，按帧分发：
     - `ctx.dt`（帧间隔秒）、`ctx.fps`（实时/平滑 FPS）、`ctx.frame_ms`、`ctx.scene`（当前场景名）、`ctx.is_multiplayer`、`ctx.screen_w` / `ctx.screen_h`、`ctx.mem_used_mb` / `ctx.mem_max_mb`。
   - 提供轻量像素绘图原语（直接基于 libGDX/Noosa `ColorBlock` / `BitmapText` / `RenderedTextBlock` / `ShapeRenderer` 或纹理绘制，无上游修改）：
     - `draw.panel(x, y, w, h, argb)`、`draw.rect(x, y, w, h, argb)`、`draw.line(x1, y1, x2, y2, argb)`、`draw.polyline(points, argb)`（原生支持 FPS 波动折线图！）、`draw.text(x, y, text, size, rgb)`。
2. **帧事件与性能查询**：
   - `Events.FrameTick` / Lua `"frame_tick"`（仅当存在订阅者时构造并分发，零空转成本）。
   - `spd.perf`: `fps()`, `frame_ms()`, `memory_used()`, `memory_max()`, `uptime_ms()`。
3. **热重载增强**：
   - 当 Lua Mod 的内容声明或贴图尺寸发生变化时，支持**全量安全重建（软重载）**：在主菜单立即执行 `ModRuntime.replaceMods` 刷新，在局内自动排队并提示“返回主菜单或一键重载”，无需杀进程重启。
   - 远程推送支持**首次热安装新 Mod**（若目标 ID 尚未安装，直接写入实例 `mods/` 并触发加载/rescan）。
4. **可选“开发者完全自由模式（反射桥接）”**（Opt-in 开关，在开发模式开启）：
   - 在 `mod-lua` 提供轻量受控 `spd.java` 桥接（`find_class`, `get_field`, `set_field`, `call`, `new_instance`），允许高级 Lua Mod 和远程 REPL 直接读取/调试任意游戏类字段与方法，彻底打破固定 API 封顶问题。

### 模块 D：统一局域网远程调试与热推系统（`SPDDBG2`，PC + Android 双端通用）
彻底替换掉残废的 `LuaPushReceiver` + `PushDialog` 盲打十六进制小键盘，建立 **PC 与 Android 共用一套实现的远程调试服务（`RemoteDebugServer`）**：

1. **安全模型与用户体验（严格按要求设计）**：
   - **醒目安全提醒**：在游戏内配置界面、启用弹窗与 CLI 帮助中明确提示：
     > **⚠️ 仅限在安全可信的局域网内启用，切勿映射到公网或暴露在不可信网络！**
   - **高强度字符串密码**（取代 64 位十六进制盲打）：
     - 允许任意可打印 ASCII 字符串密码，**强制长度 ≥ 16 字符且包含至少 2 类字符（大小写/数字/符号）或熵估算 ≥ 72 bit**（防止 `123456` 这类弱口令，也兼容原有 64 位 hex）。
     - **废除 `PushDialog.KeyDialog` 16 键盲打键盘**！改用普通文本输入 + **「一键随机生成强密码」**按钮（生成如 24 字符分组高熵密码 `K9mP-4xQv-8nRt-2wZb-6jYc-3hDf`，抗暴力破解 > 120 bit 熵）+ **「显示/隐藏密码」**开关 + **「一键复制连接信息（IP:Port + 密码）」**按钮！
   - **认证与防爆破**：
     - 协议采用 **Challenge-Response HMAC-SHA256**（客户端先请求随机 `nonce`，再用 `HMAC-SHA256(SHA256("SPDDBG2:" + password), nonce + method + path + sha256(body))` 签名），密码永不以明文在网络传输。
     - 服务端内置**连续认证失败退避限流**（例如连续失败 5 次后该来源 IP 冷却 10s→30s→60s），彻底封堵局域网暴力爆破。
   - **灵活监听地址**：
     - 默认允许绑定 **`0.0.0.0`**（并可切回 `127.0.0.1` 或自定义 IP），UI 自动枚举本机所有活跃局域网 IPv4 地址（如 `192.168.1.23:8765`）直接展示给用户，换 Wi-Fi 零折腾！
2. **协议与完整远程调试 API（轻量自实现 HTTP/1.1 + JSON/二进制，零额外重依赖，兼容 PC JVM & Android API 21+）**：
   - `GET /api/v1/challenge`：下发短期有效随机 Challenge Nonce（免鉴权，仅限速）。
   - `GET /api/v1/status`：返回平台、内核版本、当前实例、当前场景、FPS、帧耗时、内存、所有已装 Mod（Lua/Java/Mixin 状态与版本）。
   - `GET /api/v1/logs?since=<seq>`：增量拉取完整 Mod/Lua 诊断日志与异常堆栈（支持轮询/长轮询实时看日志）。
   - `POST /api/v1/mods/push`：上传 Mod 包（支持压缩 `.zip` Lua Mod、`.jar` Java API Mod、`.mixin.jar` Tier 3 Mixin Mod），**支持新 Mod 直接安装或已装 Mod 热更新**；返回 JSON `{ ok, mod_id, kind, action: "reloaded"|"installed"|"restart_required", warnings, error, stacktrace }` —— **绝不吞错**！
   - `POST /api/v1/mods/reload`：触发全量或指定 Mod 热重载 / `rescan`，返回详细结果与错误堆栈。
   - `POST /api/v1/mods/toggle` / `DELETE /api/v1/mods/<id>`：远程启禁用或卸载 Mod。
   - `POST /api/v1/eval`：在指定 Mod 环境或全局调试 Lua VM 中即时执行 Lua 代码片段（支持访问 `spd.perf`、`world`、`hero`、以及开启自由模式时的 `spd.java`），返回 `{ ok, result, prints, error, traceback }`！
   - `POST /api/v1/restart`：远程触发安全重启（如推送了 Java/Mixin Mod 后一键重启生效）。
   - **向后兼容**：如需兼容旧脚本，可保留 `tools/push_lua.py` 入口并自动升级调用新协议，同时新增全功能 CLI `tools/spd_debug.py`：
     - `spd_debug.py status`
     - `spd_debug.py push <mod_dir_or_jar>`
     - `spd_debug.py watch <mod_dir>`（监听本地变动自动热推并实时打印远端日志！）
     - `spd_debug.py eval "return spd.perf.fps()"`
     - `spd_debug.py repl`（交互式远程 Lua 控制台！）
     - `spd_debug.py logs -f`
     - `spd_debug.py reload` / `restart`
   - **PC 端同样开放**：在 `loader-pc/api-host` 接入同一个 `RemoteDebugServer`，可通过启动参数或游戏内「Mod 中心 → 远程调试」开关启停。

---

## 三、分阶段实施路线与验收标准

### Phase 1：Lua 运行时彻底松绑与标准库全开（最高优先级）
- 改造 `LuaSandbox.java`、`ScriptRuntime.java`、`LuaHandles.java`、`LuaItemFields.java`、`LuaMods.java`、`LuaPack.java`、`LuaTitleMenu.java`。
- 完整接入 Cobalt `BaseLib`/`TableLib`/`StringLib`/`MathLib`/`Bit32Lib`/`Utf8Lib`/`CoroutineLib`/`DebugLib` + `spd.time` + `spd.json` + 缓存式 `require`。
- 删除逐指令 `count=1` 钩子，换低开销定时看门狗，支持可重入回调（深度 16），扩容日志与报错堆栈，取消 `16` 个 Mod / `8 MiB` / `256 KiB` / 狭隘后缀白名单等限制。
- 更新 `mod-lua` 本地单元测试（保留真正有用的安全/稳定性测试，替换掉测试过度限制的旧断言，补充标准库、重入、大包、性能基准与错误堆栈单测）。

### Phase 2：破除加载器、ModState、依赖、混合 Mod 与 Tier 3 Mixin 限制
- 放宽 `ModState`、`ContentScriptState`、`LuaRoomPacks`、`ApiArchive`、`Imports`、`AndroidHost`、`InstanceStore`、`launcher-pc/src-tauri/src/mods.rs` & `files.rs`。
- 改造 `Tier3Archive.java`、`Compiler.java`、`Tier3Runtime.java`、`GameActivity.java`：取消 4 个上限、支持 `@Accessor`/`@Invoker`/`require=0`/资源文件/混合 Mod/Mod 间依赖/纯客户端 Mixin 允许联机（`multiplayer_safe`）。
- 补齐对应 `spd-api`、`spd-game-bridge`、`loader-android-aot`、`launcher-pc` 编译与本地单测。

### Phase 3：开放 HUD/Overlay 绘制、帧回调与可选反射自由模式
- 在 `spd-api`、`spd-game-bridge`、`mod-lua` 接入 `HudOverlay` / `spd.hud`、`Events.FrameTick`、`spd.perf`、`spd.resource` 以及开发模式可选 `spd.java` 桥接。
- 验证一个纯 Lua 或纯 Java API 的高级 HUD/FPS 指示器（含折线波动图）能在单人/联机下零 Mixin 顺畅运行。

### Phase 4：统一远程调试服务（`SPDDBG2`）+ 新版 UI + CLI 工具 + 编译 APK
- 实现双端共用的 `RemoteDebugServer`（`0.0.0.0` 默认可选、强字符串密码、一键生成高熵密码、显隐/复制、局域网安全提醒、HMAC Challenge-Response + 防爆破限流、完整错误回传、push 新/旧 Lua/Java/Mixin Mod、eval/REPL、logs、status、reload、restart）。
- 彻底重构 `PushDialog.java`（移除盲打十六进制小键盘）、`ModsScene.java`、`mods_scene*.properties`、`InstanceStore.java`、`AndroidHost.java`、`PcPlatformHost.java`。
- 实现 `tools/spd_debug.py` 并更新 `tools/push_lua.py` 兼容。
- 跑全量低开销本地编译与单元测试，最后编译输出 Android APK 供用户实测。
