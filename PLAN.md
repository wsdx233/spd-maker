# SPD-Maker 架构设计、技术路线与实施计划（PLAN）

> **项目目标**：为开源游戏 **Shattered Pixel Dungeon (SPD)** 构建一套类似 **Minecraft (Fabric + Launcher)** 的高自由度 Mod 生态，支持 **轻松同步原版更新**、**字节码级 Hook 与全内容扩展**、**Lua 热加载开发**、**多版本实例隔离启动器**，以及 **PC 与 Android 双端运行及跨端多人联机**。

---

## 1. 核心设计原则

1. **上游零侵入（Zero-Patch Upstream）**
   - 原版仓库 `shattered-pixel-dungeon/`（当前基线 `v4.0.2`，Java 11 + libGDX 1.14，完全无混淆）**不直接修改一行源码**。
   - 所有对原版的改造均以 **Mixin 补丁 + Access Widener + ASM 字节码转换** 形式独立维护，确保原版发版时可通过自动化 Mixin 审计快速适配。
2. **核心统一，底座分治（Shared Core, Split Loader）**
   - **PC 端**（Win / Linux / macOS）：基于 JVM 运行时动态织入（Fabric Loader 路线），提供无上限自由度。
   - **Android 端**（ART/DEX）：采用独立架构——**构建期 AOT 织入底座 + 运行时 Lua/纯 API Mod 动态加载**（进阶支持端上离线重织入），规避 Android ART 无法运行时 `defineClass` 及 Android 14+ 动态代码安全限制。
   - **95% 业务代码双端复用**：`Core API`、`Lua Runtime`、`Multiplayer Mod`、所有 Lua Mod 与 API-only Java Mod 在双端共享同一份实现。
3. **联机即 Mod，协议平台无关**
   - 多人联机不魔改内核，而是作为**官方预置 Mod**（基于 Core API + Mixin）实现。
   - 联机采用**权威服务端（Host-Client / Dedicated Server）+ 平台无关二进制状态同步协议**，天然支持 **PC ↔ Android 跨端联机**，并允许服务端独占 Mod（Server-only Mod）让手机免装直接进房。
4. **开源协议合规**
   - SPD 采用 **GPLv3** 协议。本项目整体采用 **GPLv3 兼容协议**开源，避免许可证冲突并利于社区共建。

---

## 2. 总体多端架构

```mermaid
flowchart TB
    subgraph Launchers["多版本启动器层"]
        PCL["PC 启动器 (Tauri v2 + Web UI)<br/>拉取官方 Release JAR / 实例隔离 / Mod管理"]
        ADL["Android 启动器 / 宿主 App (Kotlin + Compose)<br/>多版本内核管理 / 实例隔离 / 扫码联机"]
    end

    subgraph RuntimeSplit["平台运行时加载层（双端分治）"]
        subgraph PCRuntime["PC 端：JIT 运行时织入"]
            FBL["Fabric Loader + SpdGameProvider"]
            KCL["KnotClassLoader + Sponge Mixin + ASM"]
            VJAR["原版未修改 SPD Desktop JAR"]
            FBL --> KCL --> VJAR
        end
        subgraph ADRuntime["Android 端：AOT 底座 + 分级动态加载"]
            AOT["AOT 织入内核 DEX<br/>(构建期将 Core API + MP Mixin 静态织入原版)"]
            DCL["DexClassLoader (只读 DEX)<br/>加载纯 API Mod"]
            AOT --- DCL
        end
    end

    subgraph SharedLayers["双端完全共享层 (Java 11 / libGDX)"]
        API["SPD Core API<br/>事件总线 / 动态注册表 / VFS 资源层 / 动态图集 / Enum扩展 / 存档容错"]
        LUA["Lua Runtime Mod<br/>纯 Java Lua 引擎 (Cobalt) + Proxy 委托 + 热重载"]
        MP["Multiplayer Mod (预置)<br/>权威逻辑 / Hero上下文路由 / 跨端二进制网络协议"]
        API --> LUA
        API --> MP
    end

    subgraph Ecosystem["社区 Mod 生态"]
        JMOD["重度 Java Mod (含 Mixin)<br/>PC 原生 / Android AOT 打包"]
        AMOD["通用 Java/Kotlin Mod (纯 API)<br/>PC 直接跑 / Android D8 转译跑"]
        LMOD["Lua Mod + 资源包<br/>PC & Android 100% 通用 + 热加载 + 联机自动下发"]
    end

    PCL --> FBL
    ADL --> AOT
    KCL --> API
    AOT --> API
    LUA --> LMOD
    API --> AMOD
    KCL --> JMOD
    MP <-->|"TCP / KCP / WebSocket<br/>跨端二进制协议"| MP
```

---

## 3. 建议的 Monorepo 仓库结构

在当前工作区 `/mnt/datas/workspace/spd-maker` 下，建议采用 Gradle 多模块 + 独立启动器目录组织：

```text
spd-maker/
├── PLAN.md                      # 本文档
├── shattered-pixel-dungeon/     # 上游原版仓库 (只读参照 / Git Submodule，严禁直接提交改动)
├── loader-pc/                   # PC 加载器：基于 fabric-loader 的 SpdGameProvider + EnumExtender
├── loader-android-aot/          # Android 构建期 AOT Mixin 织入插件 & Android 宿主模块
├── spd-api/                     # 跨平台 Core API（事件、注册表、VFS、动态图集、Bundle 容错）
├── mod-lua/                     # 官方预置 Mod：Lua 脚本引擎、Proxy 基类、热重载服务
├── mod-multiplayer/             # 官方预置 Mod：跨端网络协议、权威主机/无头服务端、Hero 上下文路由
├── launcher-pc/                 # PC 多版本启动器 (Tauri v2: Rust 后端 + React/Vue 前端)
├── launcher-android/            # Android 启动器外壳 & 实例/Mod 管理器
├── example-mods/                # 示例 Mod 集合（Java Mixin 示例、API 示例、Lua 热加载示例）
└── tools/                       # 自动化工具：Mixin 版本审计脚本、Android DEX 打包器、资源检查器
```

---

## 4. 六大核心子系统技术方案

### 4.1 PC 端加载器：复用 Fabric Loader (`GameProvider` SPI)

`net.fabricmc:fabric-loader` 是游戏无关的通用 Java 加载器，PC 端无需重复造轮子：

1. **自定义 `SpdGameProvider`**：
   - 自动扫描原版 `spd-<ver>.jar`（由官方 `desktop:release` 产物直接提供），从 JAR Manifest 读取 `Specification-Version` / `Implementation-Version`。
   - 将游戏主入口指向 `com.shatteredpixel.shatteredpixeldungeon.desktop.DesktopLauncher#main`。
   - 注册 Mixin 环境、MixinExtras 及 Access Widener。
2. **存档与配置实例隔离**：
   - 原版 `DesktopLauncher.java` 将存档写死在系统目录（`AppData/Roaming/.shatteredpixel/` 或 `~/.local/share/.shatteredpixel/`）。
   - Loader 注入极轻量级 Mixin，读取 JVM 参数 `-Dspd.gamedir=<path>`，重定向 `FileUtils.setDefaultFileProperties(...)` 与 `SPDSettings` 路径，确保每个 Mod 实例的存档、按键设置、日志彻底隔离。
3. **上游更新极速适配机制**：
   - 建立 CI 任务：每当 `shattered-pixel-dungeon` 拉取新 tag，自动执行 **Mixin Audit**（`MixinEnvironment.getCurrentEnvironment().audit()`），离线验证所有 `@Inject`/`@Redirect`/`@Accessor` 目标方法签名，秒级输出破坏性变更报告。

---

### 4.2 Android 端独立架构（兼顾低维护与高兼容）

Android 运行在 ART/DEX 上，且官方 Release APK 开启了 R8 混淆压缩（`android/build.gradle` 中 `minifyEnabled true`），无法直接运行 JVM `KnotClassLoader`。为此设计 **AOT 底座 + 三级 Mod 加载体系**：

1. **AOT 织入底座（同样零修改原版源码）**：
   - 在 Gradle 构建 Android 产物时，直接依赖未修改的 `shattered-pixel-dungeon` 的 `:SPD-classes`、`:core`、`:android` 模块。
   - **关键步骤**：关闭针对 SPD 公共类与包名的 R8 混淆（保留完整类名与方法签名以匹配 PC 端），并在 `javac` 之后、`D8` 打包 `.dex` 之前插入 **AOT Mixin 织入任务**，将 `spd-api`、`mod-lua`、`mod-multiplayer` 的 Mixin 字节码静态织入 `.class` 中，随后由 D8 编译为标准 Android APK/内核。
   - 同步原版更新时，仅需 `git pull` 上游并触发一次 Android CI 构建即可产出新版底座。
2. **Android 三级 Mod 兼容策略**：
   - **Tier 1（主力，双端 100% 通用）：Lua Mod + 资源包**
     - 纯脚本与 PNG／OGG／Properties 存于应用私有的 `files/instances/<name>/mods/`，无需编译即可加载；修改行为与资源可通过授权开发热推生效。
   - **Tier 2（通用逻辑 Mod）：纯 API Java/Kotlin Mod**
     - Mod 仅走 API，不使用 Mixin。用 PC 工具预先将 `.jar` 转为包含 `classes.dex` 的 JAR；Android 导入后以只读方式存放于应用私有目录，再通过 `DexClassLoader` 加载。
   - **Tier 3（可信本地 Mixin Mod）**：专用内核（API 28+）附带与内核版本绑定的游戏 class 文件及 ASM、Mixin、D8。首次启动时离线织入，按内核和已启用包的摘要缓存只读 DEX，随后启动独立游戏进程。仅支持专用 `.mixin.jar` 格式的单机运行，不接受任意 Fabric JAR 或联机下发；PC 整合包导出限 Tier 1／2。
3. **Android 实例隔离**：
   - 拦截 `AndroidLauncher.java` 中的 `FileUtils.setDefaultFileProperties(Files.FileType.Local, "")` 与 `SPDSettings.set(...)`，按当前选中的实例名称切分独立子目录和 Preferences 文件名。

---

### 4.3 跨平台 Core API（攻克 SPD 四大源码硬骨头）

通过对 SPD v4.0.2 源码的逐一排查，Core API 必须解决以下四个核心障碍：

| 源码痛点 | 原版现状 | Core API 破解方案 |
| :--- | :--- | :--- |
| **1. 硬编码 `enum`** | `HeroClass`、`HeroSubClass`、`Talent`、`Badges.Badge`、`LimitedDrops` 均为 `enum`，含大量 `switch(this)` 且存档靠 `Enum.valueOf()`。 | **ASM `EnumExtender` + 委托注册表**：类加载期（PC）或 AOT 构建期（Android）动态扩展 `$VALUES`；Mixin 在 `initHero()`、`spritesheet()` 等方法头部优先查 `HeroClassRegistry` 并早返回，避开 `$SwitchMap` 越界；改造 `HeroSelectScene` 支持动态翻页/滚动选人。 |
| **2. 固定贴图图集与资源路径** | `ItemSpriteSheet` 为固定 `256×512` 整图靠 `int` 索引；`ItemSprite` 写死 `Assets.Sprites.ITEMS`；`TextureCache` 直读 `Gdx.files.internal`；`Messages` 写死 9 个 `.properties`。 | **虚拟文件系统 (VFS) + 动态图集 (Dynamic Atlas)**：拦截 `TextureCache`/`Sample`/`Music`/`Messages.setup`，按 Mod 优先级叠加资源并支持 `modid:path` 命名空间；为新物品分配高位图集 ID（如 `10000+`），启动时用 `Pixmap` 动态拼图或按 ID 切换绑定纹理，彻底消除多 Mod 贴图冲突。 |
| **3. 存档反射与删 Mod 炸档** | `Bundle.get()` 依赖 `__className` + `Reflection.forName()`，缺失类返回 `null` 易崩；Lua 物品无独立 Java 类。 | **Bundle 序列化拦截与工厂层**：支持按 `modid:type_id` 路由到工厂（供 Lua Proxy 使用）；找不到类时反序列化为保留原始 JSON 数据的 **MissingPlaceholder 占位对象**（防止卸 Mod 炸档）；为 `Dungeon`/`Level`/`Hero` 挂载独立 `ModDataComponent`。 |
| **4. 掉落池与图鉴写死数组** | `Generator.Category` 使用定长 `Class<?>[]` 和 `float[]` 权重数组；`Catalog`/`Bestiary` 静态初始化。 | 提供线程安全的 **动态注册表 (`Registries.ITEMS` / `MOBS` / `BUFFS` / `PLANTS` / `TRAPS` / `ROOMS` / `HERO_CLASSES`)**，生命周期冻结阶段自动回填并扩容 `Generator` 权重表与图鉴。 |

**核心事件总线（Event Bus）设计**：
- 采用优先级 + 可取消（`Cancellable`）+ 返回值修改（`EventResult`）机制，覆盖高频扩展点：
  - **生命周期**：`GameInitEvent`、`AssetsReloadEvent`、`DungeonInitEvent`、`SaveLoadEvent`
  - **回合与行动**：`TurnTickEvent`、`HeroActEvent`、`MobActEvent`、`BuffTickEvent`
  - **战斗与交互**：`AttackRollEvent`、`DamageCalcEvent`、`DefenseProcEvent`、`CharDeathEvent`、`ItemUseEvent`、`ItemPickupEvent`
  - **地牢生成**：`LevelCreateEvent`、`RoomGenEvent`、`MobSpawnEvent`、`LootDropEvent`
  - **UI 与渲染**：`SceneCreateEvent`、`HudRenderEvent`、`WindowOpenEvent`、`KeyInputEvent`

---

### 4.4 Lua 脚本引擎与热加载系统

为了降低 Mod 开发门槛并实现“改代码 1 秒游戏内生效”的调试体验：

1. **引擎选型**：
   - 默认内嵌纯 Java 的 **Cobalt**（Lua 5.2，比停止维护的 LuaJ 维护更好，且零原生依赖，**PC 与 Android 开箱即用**）。
   - 抽象统一接口 `IScriptRuntime`，未来 PC 端可按需提供 Lua 5.4 / LuaJIT（JNI / Java FFM）可选加速后端。
2. **热加载核心设计：Proxy + Behavior Table（绝不动态生成临时 Class）**：
   - Java 侧提供固定代理基类：`LuaItem`、`LuaMeleeWeapon`、`LuaArmor`、`LuaWand`、`LuaPotion`、`LuaScroll`、`LuaMob`、`LuaBuff`、`LuaHeroArchetype`。
   - 实例仅持有 `String scriptId` 与 `Map<String, Object> state`（无缝持久化到 `Bundle`）。
   - 所有行为调用实时查表 `LuaBehaviorRegistry.get(scriptId)` 执行 Lua 函数。
   - **热重载流程**：
     1. `WatchService`（PC）或内置 HTTP/WebSocket 开发热推服务（**支持 PC 编辑器保存后一键无线热推到手机端 SPD 实时生效！**）触发重载。
     2. 切回 libGDX 主线程（`Gdx.app.postRunnable`）保证 OpenGL 安全。
     3. 注销该 Mod 全部事件监听器 → 重新求值 Lua 文件 → 原子替换 `BehaviorTable` → `TextureCache.remove(...)` 清除变更贴图 → 刷新 `Messages` 缓存。
     4. 场景内已有实体、背包物品无需重新开档，**立即应用新逻辑与新贴图**。
3. **Lua 自由度延伸（事件 + 声明式动态 Hook）**：
   - 常规扩展直接订阅 Core API 事件。
   - 若 Lua 需要 Hook 未预埋事件的原版方法，可在 `mod.json` 声明 `lua_hooks`（目标类与方法签名）；PC 启动时由 Loader 动态生成通用 Trampoline 桩代码转发到 `LuaHookDispatcher`，桩代码固定而 Lua 处理函数依然 100% 可热加载。

---

### 4.5 跨端多人联机架构（预置 `mod-multiplayer`）

SPD 源码存在三大联机难题：**全代码库上千处 `Dungeon.hero` 静态单例**、`Actor` 线程直接 `synchronized(sprite) { sprite.wait(); }` 耦合渲染、`Random.Float(false)` 非确定性随机且 Mod 生态极易导致帧同步漂移。因此**放弃帧同步，采用权威服务端 + 状态同步架构**：

#### 1. 网络拓扑与角色分工
- **Host-Client（房主即服务端，类似 MC 局域网/联机）**：PC 或 Android 均可一键开房，也可部署独立的 **Linux/Java Headless Dedicated Server**（无头服务端，通过 Mixin 空实现渲染与音频并跳过 `sprite.wait()`）。
- **传输层**：基于 **Netty**，支持 **TCP**（局域网/直连）+ **WebSocket / 中继打洞（Relay/STUN）**（解决手机 4G/5G NAT 穿透问题）。
- **协议层（严禁 Java 序列化与平台差异 JSON）**：独立模块 `mp-protocol`，使用紧凑二进制编解码（VarInt + 类型标签 / Protobuf 风格），规避 Android 与桌面端 `org.json` API 不一致的隐患。

#### 2. 破解 `Dungeon.hero` 单例：上下文切换与访问路由
- 维护 `Map<UUID, PlayerSession>`，每个玩家拥有独立 `Hero` 实例（含独立 `Belongings`、FOV 视野数组、`QuickSlot`）。
- **PC & Android 统一路由**：通过 Mixin/ASM 将核心逻辑路径中的 `Dungeon.hero` 读写桥接到 `MultiplayerContext.currentHero()`（使用 `ThreadLocal` + 逻辑栈帧切换）：
  - 处理玩家 A 的动作包、计算玩家 A 视野或物品归属时，`pushHero(heroA)`；
  - 怪物索敌（Mixin `Mob.chooseEnemy()`）遍历所有存活玩家并按距离/仇恨选择目标；
  - 客户端以自己的角色为镜头焦点，从权威快照绘制原版地块、迷雾、英雄、怪物和掉落，不在本地运行另一份 `Dungeon` 模拟。同层队友可见时显示头顶状态，不在视野内时用箭头标出方向；不同楼层只显示在队伍栏。

#### 3. 回合制同步模型（分两阶段演进）
- **Phase A（同层协作 MVP — 强烈推荐先落地）**：
  - 全队共享同一张 `Dungeon.level`，上下楼梯需全员就位或投票传送。
  - **同步行动窗（WEGO）**：同层存活在线玩家共用回合；战斗立即开始 5 秒倒计时，平时由第一条动作或 Wait Me 启动。队友尚未全部决定时可重选动作，不重置时限；全员提交或超时后，由主机按 `Actor.time` 推进，未提交者自动等待。分层时各层独立结算。
  - 点击右下角 **Wait Me** 图标会通知队友，并将自己的本回合总时限延至 30 秒（从本回合开始算）；不延长其他玩家的时限。长按让本回合及接下来四次决策自动获得 30 秒。重复点击不会重置倒计时，断线清除锁定。
- **Phase B（自由分头跨层 — 进阶）**：
  - 将 `Dungeon.level`、`Actor.all`、`Actor.ids`、`Actor.now` 打包为 `LevelWorldContext`，服务端按 `(depth, branch)` 同时维护多个活跃楼层上下文并独立调度。

#### 4. 跨端联机专属体验优化
- **移动端切后台断线重连**：服务端为断线玩家保留可配置宽限时间（如 5 分钟，角色进入免伤/暂停或托管状态），手机切回前台后自动重连并接收 `FullLevelSnapshot` 恢复现场。
- **Mod 联机握手与自动同步**：
  - 连接握手比对：`ProtocolVersion` + `SpdVersion` + `RequiredMods`。
  - **服务端独占 Mod（Server-only）**：手机/PC 客户端免装直接进房。
  - **Lua Mod & 资源包**：房主可将房间所需 Lua Mod 与资源包通过分片流自动下发至客户端临时沙箱，热加载后直接进入游戏（**极大降低手机玩家加入 Mod 房的门槛**）。

---

### 4.6 多版本启动器设计

#### 1. PC 启动器（`launcher-pc`：Tauri v2 + React/Vue）
- **目录规范**（仿 Prism Launcher / Modrinth App）：
  ```text
  .spd-maker/
  ├── runtimes/      # 自动拉取管理 Temurin JRE 17/21
  ├── versions/      # 自动从 SPD GitHub Releases 拉取官方 vanilla jar + SHA256 校验
  ├── loaders/       # SPD Fabric Loader & Core API 版本元数据
  ├── libraries/     # Maven 坐标共享依赖池
  └── instances/     # 每个实例完全独立：instance.json / mods/ / saves/ / config/ / logs/
  ```
- **核心能力**：多版本原版一键下载、实例克隆/导出整合包（`.spdpack`）、Mod 启停与依赖冲突提示、实时崩溃日志高亮分析、**一键局域网推送 Lua Mod 到手机调试**、一键导出 Android 整合包。

#### 2. Android 启动器（`launcher-android`：Kotlin + Jetpack Compose）
- **核心能力**：
  - 内置实例管理器（切换不同 Mod 组合与独立存档槽，避免污染单机存档）。
  - 可视化 Mod 管理（一键导入 `.zip` Lua Mod / 资源包 / Tier 2 API Mod）。
  - 联机大厅 & 扫码/邀请码快速加入 PC 或手机房间。
  - 开发调试开关（开启后可接收局域网 PC 推送的 Lua 热重载包并在屏幕悬浮窗查看 Lua 日志/报错堆栈）。

---

## 5. 分阶段实施路线图（Roadmap）

为控制工程复杂度、确保每个阶段都有可运行的交付物，按 **6 个里程碑（Phase 0 ~ Phase 5）** 推进：

### Phase 0：工程基建与原版只读联调（1~2 周）
- [x] 建立 Monorepo Gradle 构建体系，配置 `shattered-pixel-dungeon` 只读引用与版本常量读取。
- [x] 搭建 CI 流水线（编译验证、Mixin Audit 占位脚本）。
- [x] 定义统一的 `spd.mod.json` 元数据规范（见 `schemas/spd.mod.schema.json`；最小示例在 `example-mods/metadata-example/`）。
- **验收标准（DoD）**：能从本仓库一条命令构建出未改动的原版 Desktop JAR 与 Android Debug APK。

**本地复现**：配置完整 JDK（17 或 21）及 `ANDROID_HOME`（Android SDK Platform 36、Build Tools 36.0.0）。如无上游检出，先运行 `git clone --depth 1 --branch v4.0.2 https://github.com/00-Evan/shattered-pixel-dungeon.git shattered-pixel-dungeon`。随后在根目录执行：

```sh
./gradlew vanillaArtifacts
```

`:vanilla` 从 `gradle.properties` 锁定的提交导出源码至 `vanilla/build/upstream/`，不切换或写入上游工作树。构建调用原版 `:desktop:release`、`:android:assembleDebug`，产物为 `build/vanilla/spd-4.0.2.jar` 与 `build/vanilla/spd-4.0.2-debug.apk`。CI 校验两个包的内容；最初的审计占位脚本已在 Phase 1 替换。

**本地验收通过**（JDK 21、Android SDK 36）：`vanillaArtifacts` 构建成功。`tools/verify_vanilla.py` 已核对 DesktopLauncher 字节码、JAR 清单版本 `4.0.2` / `922`、APK 的 DEX 和 libGDX 原生库；`aapt dump badging` 确认 APK 包名为 `com.shatteredpixel.shatteredpixeldungeon.indev`、版本为 `4.0.2-INDEV` 且可调试。本项仅验收构建产物，不代表已启动游戏。

### Phase 1：PC Loader MVP（2~3 周）
- [x] 实现 `loader-pc`：接入 `fabric-loader`，编写 `SpdGameProvider` 启动官方未修改 `spd-4.0.2.jar`。
- [x] 集成 `SpongePowered Mixin` + `MixinExtras` + `Access Widener`。
- [x] 实现 `-Dspd.gamedir` 存档与配置目录隔离。
- [x] 编写第一个验证用 Java Mixin Mod（修改标题画面版本号水印 + 简单数值 Hook）。
- **验收标准（DoD）**：不修改原版仓库，通过 Loader 成功启动 SPD v4.0.2，存档写入指定隔离目录且 Mixin 生效。

**本地运行**（JDK 17+，需图形环境）：先准备 Phase 0 的 JAR，再运行：

```sh
./gradlew :loader-pc:installDist :example-mods:pc-demo:jar
mkdir -p build/instances/demo/mods
cp example-mods/pc-demo/build/libs/pc-demo.jar build/instances/demo/mods/
JAVA_OPTS="-Dspd.gameJar=build/vanilla/spd-4.0.2.jar -Dspd.gamedir=build/instances/demo" \
  loader-pc/build/install/spd-pc/bin/spd-pc
```

Windows 使用同目录下的 `spd-pc.bat` 和 `JAVA_OPTS` 环境变量。不指定 `spd.gameJar` 时从工作目录选择唯一的 `spd-*.jar`；也可用 `-PspdGameJar=<path>` 指定 Mod 编译基线。必需的实例 Mod 随加载器分发，`mods/` 只放可选 Mod。`saves/`（含按键绑定）、`config/` 与 `logs/` 位于实例目录下。Phase 1 Java Mod 提供 `fabric.mod.json` 给 Fabric 使用，并附上统一的 `spd.mod.json`；此阶段不执行仅含 `spd.mod.json` 的脚本包。

`bash tools/mixin-audit.sh` 在全新临时实例中对实例 Mod 与示例 Mod 执行审计，不需要显示器。Linux 图形验收另执行 `./gradlew :loader-pc:smoke-mod:jar` 和 `xvfb-run -a python3 tools/smoke_pc.py`；验收探针不随发行包安装。

**本地验收通过**（Linux / Xvfb / JDK 21）：两个实例均经 Knot 运行原版 `DesktopLauncher` 到标题场景。不装示例时版本标签为 `v4.0.2`、初始有效力量为 10；装入后为 `v4.0.2 [spd_demo]`、11，存储的基础力量和 `Game.version` 均未改变。探针确认只有启用示例时版本控件字段才被 Access Widener 公开；两个实例分别写入并读回 Bundle，保留各自的设置和日志。独立无显示器的 Mixin Audit 也通过。Windows/macOS 尚未实机验收。

### Phase 2：跨平台 Core API 与 Android AOT 底座（4~6 周）
- [x] 完成 `spd-api` 核心模块：
  - VFS：按 Mod ID 确定覆盖优先级，支持命名空间、PNG、音频及 `.properties`。显式刷新会更新现有同尺寸纹理、文本查找和已缓存的 Mod 音频；文件监听属于 Phase 3。
  - 动态物品图集：从 `10000` 分配运行时贴图 ID，在 `ItemSprite` 按 ID 切换纹理，不改原版图集尺寸或存档格式。
  - 可注册近战武器、怪物、限时 Buff、掉落和怪物池；图鉴按稳定 ID 记录发现，事件总线支持优先级、取消和伤害修改。
  - `EnumExtender` 原型：实例可注册一个第七职业；Wayfarer／旅人可选、可玩，有自己的初始武器，复用战士的美术及进阶树。
  - `Bundle` 按 ID 和内容类型恢复武器、怪物和 Buff；缺失时使用同类型降级代理并保留未知字段。`Dungeon`、`Hero`、`Level` 各自保存 Mod 数据。
- [x] 完成 `loader-android-aot`：构建期自动将共享桥接 Mixin 静态织入 Android Debug 内核，支持实例目录隔离与 Tier 2（`DexClassLoader`）纯 API Mod 加载。
- **验收标准（DoD）**：同一份纯 API 示例 Mod（含新武器、新贴图、新多语言文本、新事件）在 **PC 与 Android 双端均可正常运行且正常存读档**。

**纯 API 示例**：`lantern_demo` 注册提灯刃、余烬鼠和灯辉 Buff，包含自定义贴图、中英文文本、开局赠送和近战事件；`hero_demo` 注册可玩职业 Wayfarer／旅人。两包均从同一个 Java 源版本生成 PC JAR 与 Android D8 JAR。

```sh
# 先准备 Phase 0 的 Desktop JAR，并保持相同 JDK。
./gradlew :loader-pc:installDist :example-mods:api-demo:jar :example-mods:hero-demo:jar :loader-android-aot:assembleKernel
python3 tools/package_api_mod.py example-mods/api-demo/build/libs/api-demo.jar build/phase2/lantern-dex.jar
python3 tools/package_api_mod.py example-mods/hero-demo/build/libs/hero-demo.jar build/phase2/wayfarer-dex.jar
```

- **PC**：将 `example-mods/api-demo/build/libs/api-demo.jar` 放入实例 `mods/`；另装 `example-mods/hero-demo/build/libs/hero-demo.jar` 可选择旅人。按 Phase 1 命令启动，无需安装 `spd_demo`。Fabric 的 `non-fabric mod` 提示不影响共享加载器识别纯 API 包。
- **Android Debug**：安装 `build/phase2/spd-kernel-debug.apk`（包名 `dev.spdmaker.kernel.debug`），点桌面图标直接进入 SPD 标题。打开「模组 → 实例」创建并切换到测试实例，再从「模组」导入上面生成的 `lantern-dex.jar`、`wayfarer-dex.jar`。仅确认可信的本地 Java Mod：它们不在脚本沙箱内。确认重启后自动回到当前实例的标题。

Knot 审计输出与原版对应 `.class` 匹配后，才在独立的构建快照中织入。标准 `spd-kernel-debug.apk` 不携带 Fabric 或 Mixin；离线编译器仅随单独构建的 Tier 3 APK 分发。

**示例验收通过**：
- **PC（Linux / Xvfb / JDK 21）**：`tools/smoke_pc.py` 验证开局事件、中英文名称、精灵原位刷新和武器反序列化。另用游戏内探针验证掉落池、生成怪物、伤害回调／Buff、图鉴发现、音频替换，以及创建 → 卸除、重存 → 重装的完整存档周期；武器、怪物、Buff、职业和 Mod 数据均按稳定 ID 恢复。Mixin Audit 通过。
- **Android（API 33 模拟器，APK target SDK 36）**：两份只读 D8 包加载成功；实玩旅人并继续第一层存档，核对存档中的旅人、两把自定义武器和余烬鼠。卸除两包后仍可继续并重存，重装后恢复旅人和武器。另一实例的存档与 Preferences 独立；可写 DEX 包被拒绝。Android 14+ 尚未实机验证。

容错范围限于共享桥维护的注册类型（以及职业标记）；不承诺恢复任意缺失的 Java 类。不装旅人 Mod 时存档按战士继续；卸载中的 Buff 会按正常回合到期。

### Phase 3：Lua 引擎、热重载与开发者体验（3~4 周）
- [x] `mod-lua`：Cobalt 沙箱与跨端武器／怪物／Buff 代理；可持久化标量状态由各实例持有，不依赖 Lua VM。
- [x] PC `WatchService`、双端本地轮询与渲染线程提交；脚本、同尺寸 PNG、文本和音频可热更新，语法错误保留上一有效版本。`Lua Dev` 控制台可重载和查看错误。
- [x] PC 开发模式启动期安装 `lua_hooks`，热更新回调实现；不匹配的方法签名或目标不织入，修改 Hook 描述需重启。Android 不支持这些字节码 Hook。
- [x] PC → Android 已安装 Lua Mod 的认证推送；监听默认关闭，只接受显式配置的私网或回环地址，拒绝结构变更和无效版本。
- **验收标准（DoD）**：用纯 Lua 写一个包含新武器、自定义贴图和自定义战斗机制的 Mod，修改 Lua 伤害公式和 PNG 贴图后，PC 与 Android 端均在 1 秒内热更新生效且不丢档。

将 `example-mods/lua-demo/` 复制到 PC 实例的 `mods/lua-demo/`，并用 `-Dspd.lua.dev=true` 启动。Android 上将示例目录的内容打成 ZIP，从标题「模组」导入，然后在「开发」页启用 Lua 开发模式和热推，设置私网或回环地址、端口（默认 `8765`）和密钥（`openssl rand -hex 32` 生成的 64 位十六进制字符）。保存后无需重启；运行 `python3 tools/push_lua.py <设备地址> <改好的 Lua Mod 目录>`，按提示输入密钥。回环模式可用 `adb forward tcp:8765 tcp:8765`。推送使用 HMAC 认证和完整性校验，**不加密**，仅用于可信开发网络。

**本地验收通过**（Linux/Xvfb、Android API 33）：`lua_demo` 的伤害公式、同一个精灵的 PNG 像素和存档状态均在 1 秒内更新；Android 推送确认耗时 0.177 秒。双端重启读回存档；无效脚本与错误密钥均未发布版本。

### Phase 4：跨端多人联机 MVP（5~8 周）
- [x] `mod-multiplayer` 底层：跨端二进制协议、Netty TCP/WebSocket 传输、无头服务端支持（不等待精灵动画）。独立进程实测 TCP 与 WebSocket 的版本拒绝、Lua 归档下发和双人首层回合。
- [x] 多 `Hero` 上下文按动作、结算及视野切换；怪物可选择多个玩家作为目标。联机使用原版地块、精灵和迷雾；队伍栏与头顶浮层显示血量、等级、Buff 和决策状态。保留聊天和 Ping。
- [x] **1～4 人协作**：Group 模式共同使用楼梯，Split 模式可独立使用普通楼梯。当前联机协议为 **v24**，PC 客户端／房主、独立服务端和 Android 客户端需一起更新。
- 同层地图以固定队伍色显示意图、目标格和已知路线；左上角队伍栏显示职业、血量、Buff 和决策状态。和平时各席独立提交；战斗、Wait Me 和集体换层仍按共享决策结算。长距离移动在战斗中也逐格继续，每一步仍参加当轮决策；已看见的敌人不会强制停步，发现新敌人、受击触发原版中断等情况才会打断。全体在线存活成员都失去操作能力时，服务端继续推进原版 Actor/Buff；只要还有成员可操作，保留其决策权。选格／选物的 30 秒期限从提示创建起算。
- 地牢内可折叠队伍栏；准星按钮标记同层可见地块 3 秒，不占回合。单击右侧房间按钮打开聊天，长按进入联机设置；队伍栏旁也有设置和「等等我」快捷入口。地图交互走 `NATIVE_CELL`，背包和快捷栏的物品动作走 `ITEM_ACTION`。
- 自愿跳崖需确认，跳崖及使用归返秘卷（Scroll of Passage）前须召集同层存活队友相邻；强制坠落则带走该层所有存活队友。客户端播放原版过场，目的层与落点由服务端提供，不加载或写入单机存档。
- [x] 联机握手校验与 **Lua Mod / 资源包自动下发沙箱**。客户端确认连接后校验归档，在内存中准备 Lua 和资源，不写入本地 Mod 目录。
- **验收标准（DoD）**：PC 开房加载 1 个 Lua 武器 Mod，Android 手机零手动配置直接扫码/输 IP 进房（自动拉取该 Lua Mod），双方流畅通关第一大关并击败 Goo Boss。

**联机入口**：在 PC 实例的 `mods/` 中放入声明 `environment: "both"` 的 Lua 武器 Mod，启动游戏后选择 **Multiplayer → Host room**。跨设备使用受信局域网时选 **LAN** 并分享房间地址；Android 启动器选 **Join by address or invite**，输入地址或邀请码，进入游戏后确认 **Allow and join**。Android 无需预先安装该 Mod。双方就绪后由房主点 **Start**。

**v14 操作规则**：点击地图或使用原版动作控件提交本轮决定；结算前，已提交的玩家可以直接点击新目标或选择新动作覆盖原决定，不用先取消，也不会重置倒计时。和平楼层空闲时不推进；首个动作开始 5 秒决策窗，战斗则在回合开始即计时。未提交者超时视为等待；和平时长距离移动逐格提交，每格仍参与同层同步结算。队伍栏的颜色与地图路线、目标格一致；路线只显示本席已知区域。

**v4 图形验证**（Linux/Xvfb ＋ Android API 33 模拟器，隔离 TCP 回环）：PC 开房、Android 输入地址加入，双端渲染同一层的原版地块、角色、迷雾和队友状态。桌面点击地块后，Android 收到结算后的新位置；桌面角色离开 Android 角色的视野后，Android 显示指向他的箭头。Android 长按 Wait Me 后，PC 收到队友通知，两端显示各自独立的计时和锁定次数。

**原版联机界面（v9）**：使用原版选人界面和 `GameScene`，保留地图、迷雾、状态栏、背包和快捷栏；`Party` 按钮提供联机控制。地图动作、通用物品和已适配的窗口由权威端校验及结算。客户端回放经过视野过滤的动作、投掷与施法特效、飘字、日志、音效、Boss 血条和楼层音乐；重连只应用当前状态，不重播旧特效。自定义职业须由客户端和服务器各自安装同一职业 ID；房间不会下发 Java Mod。未适配的窗口或物品行动仍可能被拒绝，不等于完整单机功能。

**队友检视与任务奖励（v15）**：原版放大镜和桌面右键菜单可检视当前可见的队友，只显示队伍公开信息，不发送行动。幽灵和老法师的奖励以原版物品按钮和说明窗口展示；预览和返回不消耗物品，确认后由权威端核对席位、楼层、NPC 与奖励状态。

**转职与护甲技能（v10）**：面具、王冠与装备中的职业护甲可打开原版选择器及说明、确认窗口；服务端核对物品和席位，随机选择也仅由服务端结算。取消、超时或断线不消耗物品。固定种子无头夹具覆盖取消、过期响应、跨席位响应及有效选择。

**刺客联机修复**：暗影斗篷开启时，客户端恢复道具内嵌的隐身状态和服务端提供的「准备一击」；隐身结束后，镜像清除相应状态和技能按钮。准备一击的选格、瞬移和攻击仍由服务端结算。

**v5 实测**（Linux/Xvfb ＋ Android API 33 模拟器，隔离 TCP 回环）：PC 游戏内开房，无本地武器 Mod 的 Android 客户端确认下载后加入；双端显示原版场景与队友。Android 从原版背包投掷石头，双方显示同一落点；Android 的数量从 3 变 2，PC 仍为 3，房间保持在线。

再打开选格时主动断开 Android 连接：客户端用同一席位自动重连，选格取消，投掷石数量仍为 2。

**历史通关验收（旧版联机界面和回合规则）**（Linux/Xvfb ＋ Android API 33 模拟器，隔离 TCP 回环）：PC 在游戏内开房，Android 从未安装 Mod 的实例输入地址、确认并自动接收 `starter_blade`。双方通过图形界面装备 Lua 武器并协作推进第 1 至第 5 层；种子 `1` 的回归在第 357 回合击败 Goo，PC 和 Android 角色分别剩 20、25 HP。测试用 Lua 武器提高了伤害；本次验证的是跨端流程，不是原版难度或实体手机的局域网表现。

**v20 通关复验**：PC 与 Android 模拟器在 Group 独立服从开局推进至第 5 层，击败 Goo、开启出口并共同进入第 6 层。详见下方「v20 双端 Group 续测」。该次通关不代替实体手机局域网或 PC 游戏内房主验收。

**独立服务端回归**：v4 双席实测普通决策超时、完整 30 秒延时、五次锁定、提前结算、断线和拒绝旧协议。旧版固定种子 `1` 的双席 TCP 回归从第 1 层推进到第 5 层，双方装备 `starter_blade:blade`，在第 273 回合击败 Goo 且均存活；四席各自拥有英雄和背包、共用回合，并拒绝第五席。

### Phase 5：多版本启动器与生态完善（4~6 周）
- [x] 完成 `launcher-pc`（Tauri v2）：官方 Release 拉取、托管 Java、多版本实例管理、Fabric 依赖校验、整合包导入导出及 Android 包导出。
- [x] 完成 `launcher-android`（Compose）：实例、存档和设置隔离，导入 `.spdpack`、Lua ZIP 和只读 D8 JAR，管理 Mod 启停，通过地址或邀请码进入联机大厅。
- [x] 支持独立 Headless Server 部署（下方命令）。
- [x] 联机自由跨层：按 `(depth, branch)` 隔离楼层状态和动作窗口，支持普通楼梯往返及在原楼层重连。
- [x] Android Tier 3：端上离线织入可信本地 Mixin，按实例缓存只读 DEX；仅支持专用内核上的单机运行。
- [x] Mod 开发指南、LuaLS 类型声明与可复制模板（[`devkit/README.md`](devkit/README.md)）；纯 API 与 Mixin 项目仍从 `example-mods/` 起步。

**PC 启动器验收**（Linux x64/Xvfb）：同一启动器下，从官方 Release 启动原版 4.0.1（Temurin 17）和 Mod 版 4.0.2（Temurin 21）。Fabric 拒绝缺失依赖，禁用问题 Mod 后审计通过。克隆实例后另改存档、设置、Mod 启用状态，均不影响原实例。通过 UI 往返导入导出 PC 整合包，并导出可由 Android 内核导入的 Lua + D8 整合包；不包含存档或私有设置，Android 导出不接受 Fabric Mod。

**Android 启动器验收**（API 33 模拟器，target SDK 36）：`./gradlew :loader-android-aot:assembleKernel` 生成 `build/phase2/spd-kernel-debug.apk`。通过系统文件选择器导入 PC 导出的 Lua + D8 整合包；取消信任未安装，确认后可启动并存档。实例间的存档和设置独立。通过启动器进入联机大厅；显式开启 Lua 开发接收后，PC 启动器热推到运行中的 Android 实例，日志确认新脚本版本生效。

**Android Tier 3 验收**（API 33 模拟器）：执行 `./gradlew :loader-android-aot:assembleTier3Kernel :loader-android-aot:tier3Fixture`，安装 `build/phase2/spd-tier3-debug.apk`，通过启动器导入 `build/phase2/tier3_fixture.mixin.jar` 并确认信任。设备断网时首次启动完成 Mixin 织入和 D8 编译，标题出现测试标记；再次启动使用缓存，停用 Mod 后回到无标记的原内核。该包不是通用 Fabric Mod：支持匹配内核版本的本地 Java 11 及以下 class 文件和受限 Mixin 配置，不接受联机下发，也不走 PC 启动器的 Android 整合包导出。

**独立服务端**（JDK 17+，不需要桌面会话）：

```sh
./gradlew :loader-pc:installServerDist
loader-pc/build/install/spd-server/bin/spd-server \
  --game build/vanilla/spd-4.0.2.jar --instance build/instances/server \
  --bind 127.0.0.1 --port 8766 --transport tcp
```

Windows 对应 `bin/spd-server.bat`。部署时可用 `:loader-pc:serverDistZip` 或 `:loader-pc:serverDistTar` 生成发行包，另提供对应的原版 JAR。服务端 Mod 放在该实例的 `mods/` 下。首个就绪玩家可单人开始，也可等待其他玩家；使用 `--transport ws` 时客户端地址为 `ws://<主机>:8766/spd`。默认仅绑定回环地址；对受信 LAN 才显式指定网卡地址，协议不提供玩家认证或加密。`--seed` 可固定种子，`--port 0` 可以让系统分配端口；启动日志打印实际地址。房间在内存运行，重启进程不会恢复联机存档。

**公共服务器列表**：在联机大厅打开「公共服务器列表」查看缓存和逐步发现的房间。建房时选择「公开」会启用 P2P，并可在高级网络设置中填房间名、监听端口、公网端口和 FRP 地址。TCP/WS 公网端口需要独立转发；自动 UPnP 仅映射 P2P 使用的 UDP。双方均处于严格 NAT 且没有可用 IPv6 时，改用 FRP、公网端口映射或双方配置同一个兼容 SPDR 的自建 UDP 中继（项目只提供中继客户端）。Android 房主应让游戏保持前台。

**独立服公开设置**：以下均为 `spd.server.*` JVM 属性，可通过 `JAVA_TOOL_OPTIONS` 传给 `spd-server`。

- `public=true` 启用上榜；若没有显式 `--bind`，监听所有接口。`name` 设置公开房间名，`p2p=true` 另外开启 UDP/KCP。
- `publicHost` 接收不带协议、端口的公网 IP 或 FRP 域名，`publicPort` 接收外部映射端口（默认实际监听端口；公共直连列表只接受 1024–65535）。若 `publicHost` 不是确认的本机出口，房主通过 Nostr 上榜，不从本机发布 BT 公告。`btAnnounce=false` 可主动禁用 BT 公告。
- `nostrRelays`、`btTrackers`、`stunServers` 用逗号分隔覆盖默认池，填 `-` 禁用对应服务。`udpRelay` 是可选的 `host:port`。公开房间不提供玩家身份认证或游戏流量加密；公开 Nostr 信令也不是保密通道。

**FRP VPS 独立 BT 通告**：在映射端口所在的公网 VPS 上，从 `spd-server` 安装目录执行（不需要原版游戏 JAR，也不启动游戏循环）：

```sh
java -Dspd.server.publicPort=18766 -Dspd.server.transport=tcp \
  -cp builtin/mod-multiplayer.jar dev.spdmaker.mp.server.AnnounceOnly
```

如果使用已有的独立服启动流程，也可设 `spd.server.announceOnly=true` 切换为仅 BT 公告。通告的端口和 TCP/WS 类型需与对外的 FRP 转发一致。

**公共发现与 P2P 本地验收**：`mp-protocol`、`mp-transport`、`mod-multiplayer` 共 87 个本地单测通过；PC 安装包及 `build/phase2/spd-kernel-debug.apk` 构建通过。APK 签名及合并后的 `INTERNET`、`ACCESS_NETWORK_STATE` 权限已验证。未运行模拟器；真实公网、跨 NAT、真机横竖屏和后台切换仍需实测。

**v14 本地验收**：PC 客户端、独立服务端和 Android Debug APK 构建通过，Android 构建中的 Mixin 审计通过。双席 TCP 回归通过和平回合、改选、路线预览、分层推进、Wait Me 锁定及重连；无头夹具通过跳崖确认、强制坠落、归返秘卷、暗影斗篷和准备一击，以及投掷、魔杖的效果数据回归。

Linux/Xvfb 桌面客户端和 Android 模拟器实测入房、队伍栏和逐格移动。固定种子夹具将玩家放到楼梯处，两端分别通过原版地图点击下楼：PC 播放原版过场进入第 2 层时 Android 仍在第 1 层；Android 随后也播放过场并在第 2 层会合。以画面和权威快照交叉核对。本次未重跑实体手机局域网或完整图形 Goo 战。

**跨层协议回归（v10）**：以 `--mode split --seed 1` 启动无本地 Mod 的独立服务端，对实际端口执行 `python3 mod-multiplayer/smoke_split_floors.py --port 18782`，通过。双席独立推进第一、二层；覆盖原版 Bundle/FOV 增量、短效反馈、逐席快捷栏、Wait Me 锁定、断线恢复和上楼会合。只有普通楼梯支持独立跨层。

**双图形客户端验收（v10，Linux/Xvfb ＋ Android API 33 模拟器）**：PC 在游戏内开房，Android 从未安装 `starter_blade` 的实例确认连接并自动接收 Lua 武器包。Android 在原版背包中装备武器；强制断开测试转发连接后，客户端凭原令牌恢复同一席位，装备保持不变。此次回归覆盖了恢复背包时误触发单机徽章逻辑而退出房间的问题。

用 `spd-server --game build/vanilla/spd-4.0.2.jar --instance <测试实例> --bind 127.0.0.1 --port 18781 --transport tcp --mode split --seed 1` 启动独立服务端。两端均从图形界面入房并自动接收 Lua 包；Android 在原版背包中装备武器、打开投掷选格并投出一颗石头（3→2）。PC 通过原版楼梯从第 1 层进入第 6 层，Android 仍在第 1 层；以客户端画面和权威快照交叉核对。测试夹具将 PC 放到楼梯附近并清除 Goo、解锁出口；本项验证图形交互和分层同步，不是一次完整的 v10 双人 Boss 战，也未覆盖实体手机局域网。

**深层与原版动作回归（v10）**：`./gradlew --offline test :loader-pc:installServerDist :loader-pc:installDist`、`./gradlew --offline :loader-android-aot:assembleKernel`、`bash tools/mixin-audit.sh` 和 `bash mod-multiplayer/probe_late_floors.sh` 均通过。固定种子无头夹具验证 Group/Split 从第 1 层到第 26 层、五个 Boss 的楼梯门禁、矿洞往返、护符结局和单人升天。另覆盖投掷、魔杖、牧师法典、纹章、炼金、商店、转职与护甲技能，以及 Boss 血条的视野过滤和音乐切换。夹具直接设置位置、血量与部分 Boss 阶段，不是图形通关实测。

**PC 单机存读档（v10）**：用 Fabric 桌面启动器及独立无 Mod 实例，在 Xvfb 中从原版选人界面开始，进入第 1 层。通过暂停菜单回主菜单，生成 `saves/game1/game.dat` 和 `depth1.dat`；选同一档位继续，原版 `GameScene` 显示「You return to floor 1 of the dungeon.」。

**v15 双端验收（Linux/Xvfb ＋ Android API 33 模拟器）**：`./gradlew --offline test :loader-pc:installDist :loader-pc:installServerDist :loader-android-aot:assembleKernel`、`bash tools/mixin-audit.sh`、`python3 tools/smoke_pc.py`、`bash mod-multiplayer/probe_late_floors.sh` 均通过；对固定种子 `1` 的 Split 独立服务端运行 `python3 mod-multiplayer/smoke_split_floors.py --port 28933`，覆盖改选、路线、锁定、跨层和同席恢复。PC 与 Android 通过图形大厅加入独立服务端，并同时进入第 1 层的原版 `GameScene`；PC 右键可见队友后出现原版检视菜单，Android 原版背包显示房间下发的 `Starter Blade` 及自定义图。独立进程超时退出后两端进入重连状态；这不是可恢复的临时掉线测试。PC 单机重新实测开局、保存与读取。

**联机实现边界**：`RoomScene` 只负责大厅，已移除独立地牢渲染组件 `DungeonViewport`、`ViewportTerrain`、`ViewportSprites` 和 `RoomHud`。`NativeRoom` 把 `NativeMirror` 从按席位裁剪的原版 Bundle 和 FOV 还原出的对象交给原版 `GameScene`；`NativeEffects` 仅回放可见视听反馈。联机叠加层负责队伍、意图和房间控制。`NativePromptView` 用原版窗口或窗口组件显示选项，权威端按席位、楼层、提示令牌和稳定物品 ID 校验，客户端不执行原版玩法回调。`Authority` 在 PC/Android 房主的渲染线程短暂挂载房间状态，按动作绑定英雄与快捷栏，退出时恢复前台静态状态；`LevelWorldContext` 按 `(depth, branch)` 保存关卡、调度器和随机流。独立服使用同一套权威逻辑，不占用客户端进程。任意 Java Mod 的窗口、后台线程或渲染回调不自动同步；未适配的原版动作不等同于单机兼容。

**v16 回归命令**（JDK 21、Android SDK 36；PC 图形测试使用 Linux/Xvfb，Android 使用 API 33 模拟器）：

```sh
./gradlew --offline test :loader-pc:installDist :loader-pc:installServerDist :loader-android-aot:assembleKernel
bash tools/mixin-audit.sh
python3 tools/smoke_pc.py  # 在 Xvfb 的 DISPLAY 内执行，预先构建 :loader-pc:smoke-mod:jar
bash mod-multiplayer/probe_late_floors.sh
# 先按上面的独立服务端命令启动空实例，并追加 --mode split --seed 1，端口改用 29004
python3 mod-multiplayer/smoke_split_floors.py --port 29004
```

| 验收项 | 结果与证据 |
| --- | --- |
| 构建与单机 | Gradle 构建、独立 Mixin Audit、PC 冒烟通过；生成 PC 客户端、独立服以及 `build/phase2/spd-kernel-debug.apk`。原版工作树无改动。PC 单机从原版选人开局，返回主菜单后写入 `game.dat` 和 `depth1.dat`，继续时回到第 1 层。 |
| PC Listen Server ＋ Android | PC 在游戏内开 TCP 房；Android 未预装 `starter_blade`，确认后收到清单和归档分片。两端进入原版第 1 层；Android 可在原版背包查看自定义图与说明并装备，权威快照确认装备状态更新；随后通过地图移动 `258 → 222`，房主显示同一位置。 |
| 独立服 ＋ PC ＋ Android | Split 固定种子 `1`，测试端口 `29003`。双方图形客户端在第 1 层收包并显示 `Starter Blade`。夹具发放附魔卷轴后，PC 通过原版背包选择目标、查看附魔说明、返回并确认；客户端显示附魔反馈，权威快照确认卷轴消耗。Android 保持独立席位。 |
| 回合、分层与隔离 | 双席网络脚本通过改选、路径预览、分层、原版效果数据、锁定与同席恢复。另一次 Android 图形房主压力测试连续运行 20 轮，四席的 Actor ID、位置和背包独立。无头夹具验证跨线程挂载被拒、异常后恢复前台，以及两次深层回归均不改写前台英雄、快捷栏和日志状态。 |
| 原版操作与深层 | 固定种子无头夹具通过拾取／等待／休息、投掷、魔杖、刺客／武斗家／牧师技能、转职和护甲技能、战士纹章、升级／附魔、幽灵／老法师奖励、商店买卖、炼金、跳崖／归返和矿洞交互。验证相关取消、过期／跨席位拒绝及扣费；Group／Split 到达第 26 层、验证五处 Boss 门禁和矿洞往返，以及护符结束与单席升天。 |
| Lua 与 API | PC API 冒烟验证原版启动、注册武器、贴图／文本覆盖刷新及卸载／重装后的存档往返。双端 Lua 探针验证修改后脚本、现有精灵和存读档；PC 本次观测 0.634 秒，Android 推送 ACK 0.512 秒，错误密钥和无效版本被拒。房间 Lua 包未写入 Android 实例的 `mods/`。 |

**验收边界**：上表的深层与原版操作主要由权威端夹具覆盖；夹具会设置位置、血量、任务前置状态和部分 Boss 阶段。它不是从开局到结局的双端图形通关，也不代表每种动画、窗口或未适配 Mod 都已覆盖。本轮未重跑实体手机 LAN 或双端图形 Goo 通关；旧版图形通关记录见 Phase 4。运行日志、协议记录和截图保存在本机临时验收目录 `spd-native-full`，不属于发行包。

**v18–v19 图形回归（Linux/Xvfb ＋ Android API 33）**：独立 Split 房间下发 `starter_blade`；两端使用原版背包装备。桌面实际点击攻击后，权威端鼠怪 HP 从 100 降至 62，发出 38 点伤害飘字，Lua 武器命中计数变为 1。桌面通过原版楼梯逐层到达第 6 层，Android 始终在第 1 层；切断 Android 转发后恢复原席位、地块及武器，未重放旧效果。另以夹具准备物品、天赋点、炼金锅与商店，复验原版拾取、背包与升级选物、投掷、天赋、炼金合成、商店购买。夹具放置角色并解除 Goo 门禁，不是双人图形 Boss 通关。

**v20 回归**：`./gradlew --offline test :loader-pc:installDist :loader-pc:installServerDist :loader-pc:smoke-mod:jar`、`./gradlew --offline :loader-android-aot:assembleKernel`、`bash tools/mixin-audit.sh`、`python3 tools/smoke_pc.py`、`bash mod-multiplayer/probe_late_floors.sh` 均通过。协议探针确认旧物品操作码被拒绝，地图标点往返保留席位、层数、分支与格号。空 Split 房间（`--seed 1 --port 29056`）上的 `python3 mod-multiplayer/smoke_split_floors.py --port 29056` 另覆盖过期楼层、不可见格、标点限速及分层隔离。PC 和 Android 模拟器通过 v20 独立服进入原版场景，双端折叠和展开队伍栏，并用原版选格互发地图标点；接收方画面与协议记录均已核对，双方标点前后仍在同一回合。上游工作树干净；Android APK 路径为 `build/phase2/spd-kernel-debug.apk`。

**恶魔商人金库**：接受任务后，Group 在入口集结、由发起席位确认入场；Split 同一时间只允许一席进入。服务端分别保管各席装备、背包和快捷栏，镜像只下发逃脱水晶而不下发寄存内容。使用水晶确认离开后各席取回原装备，只有选择奖励的一席可带走一件；金库货币不并入城堡余额。`bash mod-multiplayer/probe_late_floors.sh` 在固定种子的 Group／Split 夹具中通过：覆盖确认与取消、跨席与重放拒绝、寄存恢复、Group 的元素首领形态、反击和闪电结算、解除宝库门禁、原版雕像拾取，以及 Split 提前逃脱。Android AOT 构建通过；未做双端金库图形通关，联机不展示首领的门锁粒子与完整闪电弧。

**v20 双端 Group 续测**：PC 和 Android 模拟器均通过原版界面装备下发的 Lua 武器；从第 338 回合续玩至第 368 回合，两席仍在第 1 层且均为 20/20 HP。独立服运行中读到无效 JAR ZIP 条目，权威线程退出，双方停在重连画面；没有联机存档可恢复，未击败 Goo。重跑图形验收应让进程使用独立复制的发行目录，避免重新构建时覆盖存活 JVM 的 JAR。

使用独立复制的发行目录重新开服（种子 `1`，Linux/Xvfb ＋ Android API 33 模拟器）：两端均自动收到 Lua 包并从原版装备界面装备武器。第一局桌面点按攻击后，权威数据记录了 39 点伤害和怪物死亡；第 45 回合因测试脚本反复绕开下水道巨蛇，Android 席位阵亡。独立服仍继续结算，未复现 JAR 读取错误。

第二局从开局通过原版地图操作推进，第 50 回合双席一起下到第 2 层，双端画面与独立服快照均确认了共同下楼。Android 和 PC 分别于第 259、280 回合通过原版物品窗口吃掉口粮，下一回合各自的权威背包不再含该物品。桌面随后用本层铁钥匙打开锁门；权威快照确认门格可通行、钥匙已消耗。

通过原版地图点击继续推进，两席在第 485、575、645 回合分别共同进入第 3、4、5 层。第 4 层中，Android 通过原版背包喝下治疗药剂，权威快照确认数量从 2 变为 1。两席以 30/30 HP 一起进入 Goo 所在层。测试脚本参考同种子独立副本的路线，不修改实测房间的位置、血量或掉落。

桌面使用下发的 Lua 武器击败 Goo。第 662 回合的权威快照确认 Boss 消失、楼层解除封锁并生成原版掉落；两端画面和协议均出现 `Goo has been defeated!`。PC 剩 21/30 HP，Android 剩 30/30 HP；两席均仍装备 `starter_blade:blade`。桌面拾取磨损钥匙并打开出口后，两席于第 694 回合共同进入监狱第 6 层（PC 24/30 HP，Android 30/30 HP）。截图、协议及操作日志保存在本机临时验收目录 `spd-vault-pygCyc/gui/continuation`，不属于发行包。

**v22 联机操作**：同层队友共享可见区域，不共享跨层视野。点击相邻可通行格上的在线队友可互换位置；普通近战和投掷武器不会直接伤害队友，环境伤害仍按原版结算。和平时长按 Rest 开始连续休息，遇敌、原版中断条件或提交新动作会停止。常规连走按服务端回合顺序回放，重连不重播旧动作。拾取与陷阱提供原版风格反馈，未知格点击仅显示红色淡出标记，不提交移动。

Android Debug APK 已通过 AOT Mixin 审计、打包和签名校验。精简无头夹具通过远距离拾取、连续休息、手动中断、同层视野、相邻换位及双方动作事件检查；本版未跑图形或模拟器回归。

**v23 原版手感**：快捷栏仅在匹配的权威选格提示中启用原版辅助瞄准；提交前复核槽位绑定与目标身份。镜像 Actor 索引供选格和攻击指示器查询，不进入原版调度器。客户端按捕获顺序回放，同一步的投射物抵达后才显示后续命中状态，移动逐格回放；状态增量按脏格刷新，保留同身份、同类型的特殊精灵。音效保留左右增益、音高和延时并按楼层与可听范围发送；Mod 音效需要客户端已经有对应 VFS 资源，不随联机 Lua 包挂载。

**v23 回归**（Linux/Xvfb ＋ Android API 33 模拟器）：两端加入同一固定种子 Split 独立服。PC 逐格走到首个战斗区域；邻近鼠怪时原版攻击指示器显示，击败后消失。PC 连按同一投石快捷键，协议只发布一次选格提示并只消耗一枚投石；两端均收到同一投射、命中和死亡事件，顺序一致。双席 TCP 冒烟覆盖独立和平推进、Wait Me、跨层和恢复原席位。无头夹具覆盖睡眠、混合和全员麻痹的回合资格、音效参数与可听范围，以及魔杖投射先于命中。图形回归不包含实体手机、实听音效、攻击指示器点击或新版全程通关。

最终 APK 通过 `./gradlew --offline test :loader-pc:installDist :loader-pc:installServerDist :loader-android-aot:assembleKernel` 和 `apksigner verify`。`bash mod-multiplayer/probe_late_floors.sh` 另验证了刺客伏击的伤口事件，以及水晶尖塔受损与水晶守卫倒下、恢复时保留同一个原版精灵实例。产物：`build/phase2/spd-kernel-debug.apk`。

**v23 连续行动回归**：双席无头夹具验证已知敌人和不会触发原版中断的持续伤害不打断路线；自动步仍等待同层队友决策。新敌人在自动步排队后出现，或受击触发原版中断（即使未掉血），都会停止路线。协议版本不变，需更新房主或独立服才能生效。

**v24 移动与物品表现**：本地位移不受 FOV 裁剪，其他角色可在可见边界进出；回放按当前与待提交帧的视野并集判断。英雄起步时刷新地形和迷雾，受击、飘字与死亡仍按投射物时间线结算。HERO 增量保留未变化的持续特效。注册武器的拾取与投掷按内容 ID 使用联机房间分发的贴图；缺少贴图时回退到原版占位图。

**联机地图路线箭头（图形冒烟步骤）**：使用同一版本启动固定种子 `1` 的空 Split 独立服（见上面的 `spd-server` 命令，追加 `--mode split --seed 1`），用两个独立 PC 实例加入同一房间；可用 Linux/Xvfb，每端分别录屏。让两席同时留在第 1 层，先走出一段可见且有转弯的已知走廊。和平时让 A 点击走廊另一端，再单独走一步，B 不操作；慢放两端录屏，确认路线起点紧随正在插值的角色，连续移动没有闪断，最后一步到达后消失。观察直线、斜线和弯角：轮廓不断开，颜色不在接缝处变深，末端只有一个旋转的描边三角，尖端在目标，线杆齐平接在三角底边中央。随后在有怪物时让 A 提交移动、B 暂不提交，检查预览；在同一轮改选目标，再由 B 提交，检查预览切换及实际回放。最后让 A 离开 B 的视野、进入未知区域或单独下楼，再试断线重连及重开房间：未授权路径不显示，旧标记不跨楼层、房间或新一局残留。该步骤需实测图形客户端；TCP 探针不能验证像素接缝或补间画面。

**v24 验证**：无头探针驱动原版 `CharSprite` 的移动／跳跃补间，检查开门、踩草及迷雾在迈步时刷新，验证怪物进出视野及投射物抵达后才更新受击 HP；另覆盖持续 Buff 切换与 Java/Lua 武器的联机贴图绑定。Gradle `test`、Mixin Audit、PC Xvfb 冒烟和 Android Debug APK 签名校验均通过；未运行真机或模拟器。

**Host 单人联机节拍**：同层已就绪的下一步在上一帧镜像提交后立即起步；轻微 tick 延迟不重置自动步的 100 ms 节拍，长暂停不积攒补步。和平空闲不重发快照，有倒计时仍更新快照。权威结算保留逐行动的视野边界，在移动扩大视野时捕获 Reveal，在离开视野时保存独立静态记录。协议版本不变。

**v28 Host 回放与地图**：不同角色的移动可同时起步；同角色的下一次位移、后续战斗效果和最终提交仍遵守回放屏障。本机房主经内存 Peer 收发同样的 Wire 帧，其他席位仍走 TCP。地图格网独立于元数据传输，每格两个字节；房主、独立服及所有客户端需一起升级。

**v29 Host 交互与增量镜像**：单人房主同样显示自己的路线和被拒格反馈。踩草的落叶和水面波纹不阻塞独立角色起步，打击和死亡仍等待因果屏障。独立传输物品堆、植物／陷阱、背包与鉴定／日志段；未变段复用已校验记录，仍计入整帧预算。普通拾取保留未变的物品和 Buff；地形、迷雾与植物／陷阱按变更格批量更新。v29 的完整镜像段布局不兼容 v28，房主、独立服和客户端需一起升级。

**快速回归**：构建 `:loader-pc:installServerDist` 后，运行 `SPD_SERVER_OPTS=-Dspd.probe.motionOnly=true bash mod-multiplayer/probe_late_floors.sh`。固定种子单席夹具用 25 个背包条目、31 处陷阱／物品堆模拟 60 Hz 下的 40 步，分别量测平路、踩草扩大视野及远处拾取，并检查纯陷阱变化只更新一格、三秒和平空闲不发快照、倒计时仍更新。原生精灵夹具另检查连续点击无空帧、并发移动与环境效果、灰雾记忆和受击顺序。`bash mod-multiplayer/bench_mirror_grid.sh` 对比旧 JSON 格网和二进制格网的处理时间、大小与分配量。这些数字不是手机帧时间。

**v29 验收**：协议与联机单测、完整无头楼层 Probe、Mixin Audit、Android AOT 构建、APK 签名与对齐校验均通过。测试包为 `build/phase2/spd-kernel-debug.apk`，尚未做 Android 真机帧时间测试。

**v29 兼容的房主平滑续修**：没有队友决策屏障时，本地自动行走由已播放完的镜像步进驱动；独立服和需等待决策的窗口仍使用墙钟，按起步时的移速定节拍。本机连接的快照和未压缩镜像走同一个有界收包队列，保留镜像预算、基线与客户端内容校验；远端仍使用原 Wire/GZIP。路线的动态起点与箭头通过着色器参数调整，不在步间逐帧更新 VBO。法杖／神器充能与常见持续伤害 Buff 就地更新；隐藏小数充能不重刷物品栏。

`motionOnly` 另驱动真实房主进出七格走廊，检查 90/120 Hz、±1.7 ms 渲染间隔抖动及 1.5× 移速下，每次落地即衔接、不改变播放倍率。记录 GL 调用验证路线中间帧不上传顶点；不替代真机 GPU 性能验证。

**Host 60 Hz 真机追踪**：在 2,022 帧的录制中，61 个迷雾纹理更新帧均紧跟房主结算；纹理更新 P99 为 1.35 ms。结算帧之后的帧间隔 P50/P95 为 21.85/33.16 ms，其余为 16.71/18.91 ms。录制期间 ART GC 总数未增加，仍有与结算无关的 GL 等待尖刺。小图上，权威端在几何、起点和视距完全相同的情况下复用原始射线结果，保留视野扩张、灰雾记忆及迷雾回放时序；特殊遮挡与超过 4,096 格的楼层仍走原版。

重测包用 `./gradlew --offline :loader-android-aot:assembleKernel -PspdFrameTrace=true` 构建，产物为 `build/phase2/spd-host-frame-trace-debug.apk`。新版报告增加 `host_actor_sim_us`、`host_shadowcast_us`、`shadow_casts` 与 `shadow_cache_hits`，计时为包含子阶段的墙钟耗时。这些字段用于比较结算和射线成本；本地缓存基准不代表真机帧时间。

第二份真机报告中，结算与上一格镜像提交同帧的 25 次，下一帧间隔 P50/P95 为 33.89/45.51 ms；只有结算的 37 次为 18.22/33.67 ms。本机已播完且无待处理效果的镜像改在 `GameScene.update()` 帧末提交；下一步仍在原来的帧首起跑。带后续效果或楼层切换的帧保留原顺序。`motionOnly` 在 90/120 Hz 下验证了落地提交与下一步结算分帧、步间无空帧。诊断包的 `room_landing_commit_us` 包含该次 `mirror_commit_us`，两列不能相加；比较时将本帧工作与下一行的 `period_us` 对齐。

**联机帧预算**：本机房主在行动、地图和席位投影的工作边界让出渲染线程；跨帧保留结算进度，但每帧结束前归还原版全局状态，结算完成后才发布新镜像。软预算不能中断一次昂贵的原版操作。远端镜像的编码与解码不占渲染线程；客机每帧最多提交一次同层回放镜像，无关角色的运动不挡住本地下一步。不改 Wire 格式。

`motionOnly` 用已过期的帧预算验证同一次等待分 7 片完成，不外泄半成品快照；90/120 Hz 房主步进、TCP 同层重连及客机落地后衔接下一步均通过。加载了物品与陷阱的 240 帧无头夹具中，CPU 帧耗时 P50/P99 为 0.080/6.212 ms，踩草、拾取峰值为 13.102/14.827 ms；不含真机 GPU 和显示同步。

**联机开局与恢复**：默认房间在每次开局或团灭重开时选择新种子，独立服显式指定 `--seed` 时仍固定；重连延续原来的冒险。重连收到完整镜像后重建当前画面，同层可见的队友不必换层就会恢复精灵。怪物的原版警觉图标遵守视野限制，即使显示和隐藏事件合并到同一帧，也不会在绘制前消失。这些修复不改协议；`motionOnly` 覆盖警觉与双席重连，`revivalOnly` 覆盖随机和固定种子的重开。

**v30 联机节拍与原版视觉**：相机指数跟随与本地步进共用受限的视觉时间步，缓冲点击在同帧唯一一次权威 tick 前处理。客机可在无后续因果事件时提交落地；无关角色的长动画不挡下一步，投射物命中和受击结算仍保持事件顺序。本机镜像省去 UTF-8 往返，远端通过有界 FIFO 异步编码和压缩；权威结算仍在原线程，客户端保留原有内容校验。

物品掉落重放原版弹跳和一次着地反馈，深渊丢弃使用原版坠落精灵。拾取按事件时刻更新堆顶与发光，自身显示拾取 UI，可见队友显示世界中的拾取动画。怪物死亡播放原版死亡帧后淡出三秒；掉入深渊播放独立坠落动画。效果段升级至 v4，房主、独立服和客户端需一起升级到 Wire v30。

无头回归覆盖 90／120 Hz 抖动下的房主连走、客机落地与攻击顺序、灰雾记忆、物品动画、死亡补间清理及重连。40 步的 60 Hz 无头夹具测得 P50 0.058 ms、P99 5.414 ms，和平空闲三秒发包快照数为零；不含实际设备的渲染与 GPU 时间。

**v21 多人升天与赠送**：第 25 层由护符持有者确认升天；Group 为同行者施加诅咒，Split 仅影响实际开始挑战的英雄。持有护符且正在升天的英雄到达地表后结束房间。玩家可检视同层相邻、彼此可见的在线队友，选择 **Give item**，在背包选择物品，堆叠物品可指定数量；确认后直接转移，无需接收者同意。金库内不能赠送，背包容器及无法卸下的装备也不能赠送；队友断线或离开后无法完成转移。队友背包无法容纳或合并时，向发送者报错，双方物品不变。不支持定价或易货。

**当前联机交互**：双击搜索键执行一次搜索后，地图恢复普通点击。背包或快捷栏发起投掷、法杖瞄准、切换目标物品和取消瞄准均不扣回合；有效出手才结算。轻量回归 `:mod-multiplayer:roomLuaTest` 在 FLOW 和 SYNC 双席房间检查消耗，并覆盖牧师增益、指引之光、回忆符石，以及英雄踩入或物品投入觉察之井的原版效果。
`ClericAndAwarenessRoomTest` 另验证生命之井：投入未祝福的重生十字架会祝福它；英雄踩入则回满生命、解除中毒和装备诅咒、恢复饱食。
`NativeProjectionRoomTest` 通过 TCP 验证传送陷阱清除探索后，遗忘格不再携带旧地形或旧陷阱记录；远端的视野校验仍生效。`MobAbilitiesRoomTest` 覆盖矮人王护盾门槛的队伍缩放，以及封门后同层存活队员各自落在竞技场内的空格。

`ChasmPromptRoomTest` 在双席房间中通过远端 TCP 点击深渊：队友的移动尚未播完时，客机仍能打开确认窗并提交选择。拒绝留在原层，确认按原有组队规则进入下一层；联机协议未改变。

**四客户端无头战役**：`:mod-multiplayer:campaignProbe` 在本地 TCP 上连接四个真实 `RoomClient`（战士、盗贼、法师、牧师），由原版权威端结算。机器人只读取各席收到的地图、实体、背包与提示，通过路径搜索探索、战斗、拾取钥匙和集结上下楼；不会直接改图、强制移动角色、跳过 Boss，或发放钥匙与护符。默认 `supplied` 只在开局发放测试装备、火把与消耗品，不进正式包；用 `--loadout vanilla` 按原版装备开局。

```sh
./gradlew --offline :mod-multiplayer:campaignProbe \
  --args='--seeds 2,1 --combat flow --loadout supplied --ending amulet --seconds 120 --max-actions 17500'
```

产出 `build/reports/campaign/batch-*/summary.jsonl` 和各种子的 `actions.jsonl`，记录楼层、输入、拒绝、倒地与终点。`--combat sync` 切换回合模式；默认 `--ending amulet` 在取得护符后选择普通结局，`--ending surface` 尝试升天结局。默认批量收集各局结果，协议或权威结算错误仍返回非零；加 `--require-win` 可要求每局都触发胜利。测试不验证客户端图形或真机帧率。

上述 FLOW 补给批次中，种子 2 从第 1 层出发，法师在 11,227 条输入后触发护符胜利（`WON_AMULET`）；种子 1 在第 25 层 Bright Fist 阶段触发 `POLICY_STALLED`。两局均未出现协议或权威端异常；此结果不覆盖原版初始装备或升天结局。

**v21 回归命令**（JDK 21、Android SDK 36；Linux/Xvfb、Android API 33 模拟器）：

```sh
./gradlew --offline test :loader-pc:installDist :loader-pc:installServerDist :loader-pc:smoke-mod:jar :loader-android-aot:assembleKernel
bash tools/mixin-audit.sh
python3 tools/smoke_pc.py                         # 在 Xvfb 内执行
bash mod-multiplayer/probe_late_floors.sh
# 按上面的独立服命令启动空实例，使用 --mode split --seed 1 --port 29121
python3 mod-multiplayer/smoke_split_floors.py --port 29121
```

- **构建**：Gradle `test`、PC 客户端与独立服发行目录、PC 冒烟、Mixin Audit 和 Android AOT 构建均通过。最终 `build/phase2/spd-kernel-debug.apk` 已在 API 33 模拟器覆盖安装，从启动器打开游戏。
- **PC Listen Server**：在游戏内开房；Android 无本地武器 Mod，确认后收到归档并进入原版第 1 层，通过原版背包装备 `starter_blade:blade`，权威快照确认。房间包未写入 Android 实例的 `mods/`。
- **Android Listen Server**：PC 加入 Android 房主，在原版队友检视菜单打开赠送和选物窗口；Android 确认后，权威快照中桌面背包的 3 枚投石移除，Android 背包显示两组各 3 枚。无头夹具另验收拒绝、超时、背包满及快捷栏隔离。
- **独立服**：双席 TCP 脚本通过分层推进、锁定、同席恢复和原楼层返回；固定种子无头夹具通过 Group／Split 深层门禁、矿洞往返和升天至地表。v21 双图形客户端使用 Split 独立服（`--seed 1 --port 29151`）：夹具仅把 PC 放到第 1 层出口，PC 在原版场景点击楼梯后进入第 2 层，Android 留在第 1 层。终止 Android 的测试转发连接后，协议确认其使用原席位和令牌自动恢复，楼层、位置、血量和背包均不变。双端自然推进、击败 Goo 并共同进入第 6 层的完整流程见前述 v20 图形回归，未在 v21 重跑完整战斗。
- **单机与联机切换**：桌面新档进入第 1 层，通过原版菜单离开生成 `game.dat` 和 `depth1.dat`；继续同一档位时回到第 1 层。修复原版 Actor 线程仍在等待导致联机拒绝挂载的问题：大厅在连接前结束并等待该线程，权威端仍检查线程隔离。实测继续单机存档、返回标题，再在同一进程加入 Split 房间并使用楼梯；联机前后两份存档的 SHA-256 不变。原版工作树无改动。

本地 v21 验收记录：`spd-v21.VCaz5k`（日志、协议与截图，不属于发行包）。

**仍未覆盖**：未知 Java Mod 的自定义窗口和回调不会自动同步；未适配的原版窗口仍会拒绝。未做双端金库图形通关，也未在实体手机局域网复验。

---

## 6. 关键风险与缓解策略

| 风险项 | 影响 | 缓解策略 |
| :--- | :--- | :--- |
| **SPD 原版大版本重构导致 Mixin 失效** | API 层适配工作量激增 | Core API 严守最小侵入原则（优先 `@Inject`/`@WrapOperation`，慎用 `@Overwrite`）；接入 GitHub Actions 定期对上游 `master`/beta 分支跑 Mixin Audit 提前预警。 |
| **`Dungeon.hero` 遗漏上下文切换导致联机串号** | 物品发错人、Buff 加错人或崩溃 | 编写自动化静态字节码扫描工具，在构建期检出所有直接访问 `Dungeon.hero` 的热点路径并分类白名单/代理路由；结合双人自动化集成测试回归。 |
| **Android 14+ 动态代码加载限制与性能瓶颈** | Tier 2/3 Mod 加载失败或 Lua 卡顿 | 所有动态加载的 `.dex` 严格只读存放于私有目录；高频渲染循环（如 `update()` 每帧回调）避免进入 Lua，只暴露回合级/事件级回调给 Lua。 |
| **恶意 Mod 安全隐患** | Java/Lua Mod 读写用户敏感文件或发起恶意网络请求 | Lua 运行时默认启用沙箱（禁用 `os`/`io`/`luajava` 任意反射，仅暴露白名单游戏 API）；服务端下发的联机 Mod 强制走纯 Lua/资源包沙箱，禁止自动下发可执行 Java 字节码。 |
