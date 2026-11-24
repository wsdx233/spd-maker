# 主菜单编辑 API、统一游戏内像素 UI 与视觉美化改造计划（UI_MENU_PLAN）

> **目标**：
> 1. 为 Java / Lua Mod 提供正式的 **主菜单项目编辑 API**，彻底替代各模块硬编码坐标贴按钮的做法；
> 2. **废弃 Android 独立 `LauncherActivity`（Material3 原生界面）**，将实例管理、Mod 管理、整合包导入、Lua 开发控制台、多人联机全部统一收敛进 **SPD 原生游戏像素 UI**，打开 App 直接进入游戏主菜单；
> 3. **全面美化主菜单、联机大厅、模组管理及游戏内联机 HUD**，100% 契合 Shattered Pixel Dungeon 原版像素美学，**彻底消除突兀且遮挡视野的红色悬浮按钮**；
> 4. 严格保持上游 `shattered-pixel-dungeon/` 零修改，PC 与 Android 双端保持统一交互与构建绿灯。

---

## 一、现状问题诊断

1. **主菜单杂乱“贴膏药”**：
   - `LuaDevelopment.java` 在左上角硬塞 `RedButton("Lua Dev")`；
   - `RoomScene.java` 在顶部中间硬塞 `RedButton("Multiplayer")`；
   - `GameActivity.java` 在右上角硬塞 `RedButton("Launcher")`；
   - 三个按钮脱离原版 `TitleScene` 布局体系，风格为生硬红块而非原版 `Chrome.Type.GREY_BUTTON_TR`，不参与原版 `TitleScene.updateFade()` 淡出动画，也无法让社区 Mod 安全扩展主菜单。
2. **Android 端体验割裂**：
   - 启动 APK 先进入原生 Material3 `LauncherActivity.kt`，点击 Play 才切到 `:game` 进程的 `GameActivity`，进主菜单又要靠右上角 `"Launcher"` 杀进程退回原生界面，割裂感极强且引入了多余的 Compose / Material3 依赖。
3. **游戏内多人操作 UI 突兀且遮挡视野**：
   - `NativeRoom.java`（L112-148）在屏幕右侧中部悬浮了 3 个刺眼的 `RedButton`（`Room` / `Wait Me` / `Mark`），直接挡住地牢视野；
   - `NativePartyOverlay.java`（L79-145）使用突兀的 `RedButton("- Party")` 和死黑纯色 `ColorBlock`，与原版 `Tag`、`StatusPane`、`Chrome.Type.TOAST_TR` 质感完全不搭。
4. **联机设置/大厅与 Lua 控制台视觉简陋**：
   - `RoomScene.java` 使用纯色死灰底板 `ColorBlock(0xff1b1c22)` + 满屏等宽小红条按钮，缺少原版 `Archs` 动态砖墙背景、`NinePatch` 卡片容器、职业像素头像、分区排版与中英文多语言适配；
   - `LuaDevelopment.java` 仅有简陋的三按钮 `WndOptions`，缺乏可滚动日志区与现代模组管理视图。

---

## 二、核心设计方案

### 1. 主菜单项目编辑 API（`spd-api` + `mod-lua` + `spd-game-bridge`）

#### 1.1 API 能力规范
在 `spd-api` 中新增 `TitleMenu` / `TitleMenuItemSpec` / `TitleMenuEdit` 契约，并同步暴露给 Java `ModContext` 与 Lua `spd.title_menu`：

- **原版菜单项稳定 ID**：
  - `vanilla:play`、`vanilla:support`、`vanilla:rankings`、`vanilla:journal`、`vanilla:news`、`vanilla:changes`、`vanilla:settings`、`vanilla:about`
- **支持的编辑操作**（在 `ModContext` 注册阶段或动态刷新钩子中声明）：
  1. **新增项目 (`add`)**：
     - `id`（命名空间 ID，如 `spdmaker:multiplayer`、`spdmaker:mods`、`mymod:wiki`）
     - `label`（支持多语言 Key 或文本，自动跟随当前 `Messages.lang()` 切换）
     - `icon`（支持原版 `Icons` 名称、物品图集或 Mod 自定义 PNG 图标路径）
     - `slot` / `section`：
       - `PRIMARY`：顶部主操作行（如「开始游戏」「多人联机」）
       - `GRID`：中部主菜单网格区（如「模组」「排行榜」「图鉴」及社区 Mod 入口）
       - `CORNER`：轻量角标图标按钮（仅允许无红底的 `IconButton`，避免破坏构图）
     - `priority` / `before(targetId)` / `after(targetId)`：确定性排序
     - `badge`（可选动态文本/颜色角标，如启用 Mod 数、Lua 错误红点、房间状态）
     - `visibleWhen` / `enabledWhen`：按条件显隐或灰化
     - `onClick` / `onLongClick`：回调（Lua Mod 可直接调用内置弹窗辅助接口，如打开原版 `WndTitledMessage` / `WndOptions`）
  2. **修改/重排/替换/隐藏既有项目 (`modify` / `move` / `replace` / `hide`)**：
     - 允许 Mod 修改标签、图标、点击行为、排序或隐藏非核心原版项；
     - **安全兜底**：保护至少一个可进入游戏的入口（防止错误 Mod 把主菜单清空导致无法游玩），并为官方内置入口保留防冲突规则。

#### 1.2 原生风格自适应布局引擎（`TitleSceneMixin`）
- **100% 原版视觉语言**：主菜单所有按钮统一使用原版 `StyledButton(Chrome.Type.GREY_BUTTON_TR, ...)`，与原版 8 个按钮共用同一套边框纹理、字体大小、图标对齐、点击音效与高亮质感。
- **完整接入 `TitleScene.updateFade()`**：点击底部的隐藏/淡出按钮欣赏标题壁纸时，所有新增及 Mod 菜单项与原版按钮同步平滑淡出/禁用。
- **横竖屏自适应与防溢出**：
  - **横屏**：`PRIMARY` 区域 2~3 列（默认「开始游戏」「多人联机」「支持/或移入网格」等均衡分布），`GRID` 区域按 3~4 列自动等宽对齐，与原版 `buttonAreaWidth` 对齐居中；
  - **竖屏**：`PRIMARY` 区域采用醒目双列或紧凑堆叠，`GRID` 区域 2~3 列紧凑排布，自动计算 `BTN_HEIGHT`（18~20）与 `GAP`，确保**绝不遮挡标题 Logo 与火球、绝不超出屏幕底部版本号与折叠按钮**；
  - **超量自动收纳**：若社区 Mod 新增的主菜单项目过多（例如 `GRID` 总项超出当前屏幕舒适行数上限），自动将多余的低优先级 Mod 项收纳进一个原生风格的 **「更多 / Extra」** 入口弹窗（带 `ScrollPane` 列表），保证主菜单永远整洁美观。

---

### 2. 废弃 Android 独立 `LauncherActivity`，全功能迁入游戏内像素 UI

#### 2.1 单入口架构改造（`launcher-android`）
- **移除 `LauncherActivity.kt` 作为主界面**，并移除多余的 Jetpack Compose / Material3 UI 依赖（缩减 APK 体积、加快编译）。
- 修改 `launcher-android/src/main/AndroidManifest.xml`：
  - App 启动图标（`MAIN` / `LAUNCHER`）直接指向游戏主 `GameActivity`（继承原版 `AndroidLauncher`），**点击手机桌面图标直接进入 SPD 像素标题画面**，彻底消灭“先开原生列表再跳游戏”的割裂感。
  - 彻底删除 `GameActivity.java` 中往 `TitleScene` 右上角贴的 `RedButton("Launcher")`。
- **原 `LauncherActivity` 全功能无损迁入游戏内像素 UI**：
  通过一个干净的跨层桥接接口 `PlatformHostBridge`（Android 由 `GameActivity` 实现，PC 由 `loader-pc` / 桥接层提供对应只读或本地实现），把所有原生能力接入游戏内 UI：
  1. **系统文件选择器（SAF `OpenDocument`）**：由 `GameActivity` 承载 `ActivityResultLauncher`，游戏内点击「导入 Mod (ZIP/JAR)」或「导入 `.spdpack` 整合包」时平滑拉起系统文件选择器，回调返回后切回 libGDX 渲染线程，在游戏内弹出**原版像素风格的加载提示与安全信任确认弹窗**。
  2. **实例管理（Instances）**：完整支持查看实例列表（含存档数、当前激活标识）、创建新实例、导入 `.spdpack`、切换实例。
  3. **Mod 管理（Mods）**：完整支持查看已安装 Mod（Lua / Java D8 / Tier 3 Mixin 分类徽章）、启用/禁用、删除、导入。
  4. **安全信任确认像素化**：原 Compose 中针对可执行 Java D8 / Tier 3 Mixin Mod 的安全风险提示，完整改写为 SPD 原版像素 `WndOptions` / `WndTitledMessage`（带警告色标题与明确风险说明），**不降低任何安全要求**。
  5. **Lua 无线热推（Push）与开发调试**：原 `PushSettings` 配置（启用 Lua Dev 控制台、接受 HMAC 热推、Bind IP、Port、64 位 hex Key）完整迁入游戏内「模组 → 开发」页签。
  6. **无痛生效与重启策略**：
     - **Lua Mod 启停/导入/重载**：支持在游戏内**直接热重载生效，无需重启 App**；
     - **切换实例或更改 Java D8 / Tier 3 Mixin Mod**：准备完成后提示重启。确认时先打开非导出的前台交接 Activity，等旧游戏进程释放实例锁，再启动唯一的桌面入口 `GameActivity`。无需闹钟或后台启动权限。
     - **Tier 3 联机提示**：当实例启用了 Tier 3 Mixin Mod 时，主菜单「多人联机」点击时用友好的原版像素弹窗提示需先在「模组」中关闭 Tier 3 Mixin，而不是隐藏得莫名其妙。

---

### 3. 主菜单收口方案（所有新增功能统一走 API）

彻底删除所有直接往 `TitleScene` 贴红按钮的旧代码，所有官方新增功能均通过新的 **主菜单编辑 API** 注册：

1. **「多人联机 / Multiplayer」**：注册在主菜单 `PRIMARY`（或网格首位），原生 `GREY_BUTTON_TR` 质感 + 清晰图标，点击进入美化后的联机大厅 `RoomScene`（PC & Android 双端一致）。
2. **「模组 / Mods」**：注册在主菜单 `GRID` 区，原生 `GREY_BUTTON_TR` 质感 + 图标 + 动态角标（如已启用 Mod 数量；若有 Lua 报错则显示醒目小黄/红点），点击进入美化后的统一管理界面 `ModsScene`（含「模组」「实例」「开发/Lua」三大页签）。
3. **游戏内暂停菜单 (`WndGame`) 统一化**：
   - 将旧 `LuaDevelopment.button` 的粗红按钮与 `NativeRoom.addPauseControls` 中的按钮统一改为符合 `WndGame` 视觉规范的原生图标按钮排版（`StyledButton` + `Icons` + 合理分组间距）。

---

### 4. 全方位游戏 UI 美化规范（核心：与原版 100% 融为一体，零突兀红按钮、零挡视野）

#### 4.1 游戏内多人操作 HUD（`NativeRoom` & `NativePartyOverlay` 彻底重构）
> **铁律**：游戏内 `GameScene` 的常驻 HUD **严禁使用 `RedButton`**，**严禁在屏幕中部左右悬浮遮挡地牢视野的按钮块**！

1. **右侧联机操作控件 → 融入原版 `Tag` 书签体系（`Chrome.Type.TAG`）**：
   - 借鉴 SPD 原版右侧的 `AttackIndicator`、`LootIndicator`、`ActionIndicator`、`ResumeIndicator` 设计：
   - **贴右边缘紧凑书签（低饱和深石板/暗青/暗金配色，绝非刺眼亮红）**：
     - **主联机书签（`RoomTag`）**：贴右侧边缘（智能排布在原版 `MenuPane` 下方、且绝不与 `AttackIndicator` / `ActionIndicator` / `ResumeIndicator` 重叠，留足间距）：
       - 仅展示紧凑图标 + 简短状态（如空闲时仅小图标、战斗倒计时显示 `5s`、已提交显示绿色对勾 `✓`、重连中显示脉冲提示）；
       - **点击**：展开紧凑的原版风格快捷菜单弹窗（`WndRoomQuickMenu`，采用 `Chrome.Type.WINDOW` + 原版 `StyledButton(GREY_BUTTON)` 网格：队伍详情、房间聊天、地图标记 Ping、等待我 Wait Me、复制邀请码）；
       - **长按**：直达房间聊天（或快捷切换行动）；
       - 仅在已提交动作且可撤销/修改时显示柔和提示，不拉长按钮宽度侵占屏幕中间！
     - **条件式 `Wait Me` 书签**：**平时不显示、零占屏！** 仅当处于战斗同步回合（`combat && deciding`）且多人同层时，按需在右侧书签轨平滑滑出一个紧凑的 `Tag` 沙漏书签（单击延长 30s，长按锁定 5 回合，激活态泛柔和暖金色微光），非战斗或单人房完全隐藏。
     - **地图标记（Map Ping）**：不再常驻飘在地图中间！可通过联机快捷菜单触发、PC 端快捷键触发，或在多人房中集成到原版检查/长按交互或贴边迷你 `IconButton`（无红底、半透明）中。

2. **左上角队友状态条（`NativePartyOverlay.Roster`）全面像素化美化**：
   - **单人房间自动完全隐藏**，零多余元素。
   - **弃用 `RedButton("- Party")` 和生硬 `ColorBlock`**：
     - 每个队友卡片改用原版 **`Chrome.Type.TOAST_TR`（半透明九宫格像素面板）**，内边距精致、圆角与原版 `Toast` 完全一致；
     - 卡片内容紧凑排布（总宽度控制在紧凑范围、绝不遮挡画面中央）：
       - 左侧：带装备护甲外观的 `HeroSprite.avatar`（适当缩放对齐像素网格）+ 2px 柔和玩家主题色竖条；
       - 右侧上行：队友名 + 若在不同层显示小徽章 `F3`；
       - 右侧中行：原版风格细血条（深底槽 + 柔和血条色，低血量自动转暖橙/红警示）；
       - 右侧下行：极简状态图标/文字（如选择中、已就绪、行动意图、离线灰态、倒地骷髅图标）；
     - **折叠/展开按钮**：改为无红底的极简像素小标题条（`Chrome.Type.TOAST_TR` + 小号 `Icons.CHEVRON` 旋转图标 + 人数如 `Party (2)`），点击平滑折叠/展开队友卡片；
     - **卡片可点击交互**：点击任意队友卡片直接弹出原版 `Chrome.Type.WINDOW` 风格的队友详情卡（头像、职业、等级、血量、Buff 图标列表、楼层位置、赠送物品入口）。

3. **全屏幕分辨率安全区校验**：
   - 严格区分 **PC 横屏宽屏**（原版 `StatusPane` 在底部、`MenuPane` 在右上）与 **手机竖屏 / 横屏**（原版 `StatusPane` 在顶部、`Toolbar` 在底部），动态计算安全锚点与避让区域，确保在任何分辨率和缩放比例下均不与原版 HUD、`BossHealthBar`、`GameLog` 发生重叠。

#### 4.2 联机大厅与配置界面美化（`RoomScene` 重构）
- **背景与框架**：
  - 废除纯色 `ColorBlock(0xff1b1c22)`，改用原版动态滚动地牢砖墙 **`Archs`** + 顶部标题栏（金色像素大字 `Title`）+ 原版右上角 `ExitButton`（与 `RankingsScene` / `StartScene` / `JournalScene` 保持 100% 家族感）。
- **配置界面（Setup）**：
  - 顶部精致的 **「冒险者身份卡」**（`Chrome.Type.TOAST_TR` / `WINDOW` 卡片）：左侧展示当前所选职业的真实 `HeroSprite.avatar` 像素立绘，右侧显示玩家名（点击可改）与职业名（点击进入原版 `HeroSelectScene` 选择，含 Mod 职业）；
  - 中部采用原版 **双页签卡片（`加入房间` / `创建房间`）**（横屏空间充足时也可左右双卡并排，竖屏标签页切换），告别 8 个红条挤成一团：
    - **加入房间卡**：地址/邀请码展示框（支持剪贴板一键粘贴）+ 状态反馈条 + 主强调按钮「加入房间」；
    - **创建房间卡**：紧凑的选项切换按钮（范围：仅本机 / 局域网 LAN；协议：TCP / WebSocket；楼层规则：同层协作 / 自由跨层），带清晰简短说明文字 + 主强调按钮「创建房间」；
  - 全部辅助按钮改用 `StyledButton(Chrome.Type.GREY_BUTTON_TR)` + 原版 `Icons`，视觉层次清晰柔和。
- **等候大厅（Lobby）**：
  - 顶部信息栏（`Chrome.Type.TOAST_TR`）：房间状态、模式标签（Group / Split）、延迟/地址摘要、已共享 Lua Mod 数量；
  - 中部 **4 格队友卡片区**（`Chrome.Type.TOAST_TR` 九宫格卡片）：每个已加入玩家展示真实 `HeroSprite.avatar`、玩家色徽章、名字、职业、房主标识；空槽位以柔和虚化卡片显示“等待玩家加入...”；
  - 下部紧凑聊天动态区（支持打开完整聊天窗口发送消息）；
  - 底部操作栏：优雅排列「开始冒险」（房主可用，醒目高亮）、「复制/分享邀请码」、「聊天」、「离开房间」。

#### 4.3 统一游戏内「模组与实例中心」（`ModsScene`）与 Lua 开发台美化
- 使用原版 `Archs` 动态砖墙背景 + `ExitButton` + 原版 `WndTabbed` / 顶部 Tab 切换条，最多 3 个清晰页签：
  1. **模组（Mods）**：
     - `ScrollPane` 滚动卡片列表，每个 Mod 一张 `Chrome.Type.TOAST_TR` 像素卡片：左侧类型/自定义图标、标题+版本、类型胶囊标签（`Lua` / `Java API` / `Mixin`）、状态说明、右侧原版 `CheckBox` 开关与删除图标按钮；
     - 底部操作栏：「导入 Mod」（Android 调系统文件选择器，PC 提示或打开 mods 目录）、「热重载 Lua」（带成功/失败反馈）。
  2. **实例（Instances）**：
     - 展示当前实例卡片与全部实例列表（实例名、ID、存档数、当前运行状态标签）；
     - Android 端支持：创建实例、导入 `.spdpack` 整合包、切换实例（带像素确认弹窗与平滑重启）；
     - PC 端支持：展示当前实例路径与已挂载 Mod 摘要。
  3. **开发 / Lua 控制台（Dev）**：
     - 顶部状态摘要卡片（已加载 Lua 数量、最近热重载时间、无线推送监听地址与状态）；
     - 可滚动的彩色诊断日志面板（`ScrollPane`，错误用柔和红、警告用金黄、正常用浅绿）；
     - 操作按钮：「重载全部脚本」「清空日志」以及 Android 无线热推配置（原版 `CheckBox` + 像素输入弹窗，支持绑定 IP / 端口 / 64 位密钥，密钥同样严守不持久化明文到不安全状态）。

#### 4.4 双语（中/英）本地化与微交互统一
- 所有新增的主菜单按钮、联机配置与大厅、游戏内联机 HUD、模组与实例中心、错误与信任提示，全部接入 `Messages` 多语言资源体系，提供完整 **English + 简体中文（`zh_CN`）** 文案，随游戏设置语言实时切换。
- 统一按钮点击音效（`Sample.INSTANCE.play(Assets.Sounds.CLICK)`）、禁用半透明态、PC Hover Tooltip 与返回/ESC 逻辑。

---

## 三、分阶段实施步骤

1. **阶段 1：主菜单项目编辑 API 与自适应 `TitleScene` 排版引擎**
   - 在 `spd-api` 新增主菜单 API（Java）并在 `mod-lua` 暴露对应 Lua 绑定及示例；
   - 实现 `TitleSceneMixin` 与自适应网格排版（横/竖屏 + `updateFade()` 联调 + 超量折叠）；
   - 将「多人联机」「模组」通过新 API 接入主菜单，彻底删除所有旧顶部红按钮贴片代码。
2. **阶段 2：废弃 Android 独立 `LauncherActivity`，迁入游戏内像素 UI**
   - 实现 `PlatformHostBridge` 抽象层与 Android `GameActivity` 单入口承载（含 SAF 文件选择器、实例切换重启、Tier 3 编译准备、安全信任像素弹窗、Lua 热推配置）；
   - 清理 `LauncherActivity.kt` 入口与多余 Compose/Material3 依赖，更新 `AndroidManifest.xml` 与 `build.gradle`。
3. **阶段 3：全面美化 `ModsScene`、`RoomScene` 与游戏内 `GameScene` 联机 HUD**
   - 重绘 `ModsScene`（模组 / 实例 / 开发三页签 + `Archs` + `ScrollPane` 卡片）；
   - 重绘 `RoomScene`（`Archs` + 玩家头像身份卡 + 加入/创建分区 + 4 格大厅卡片）；
   - 重构 `NativeRoom` 与 `NativePartyOverlay` 游戏内 HUD：**彻底消除所有常驻 `RedButton` 和屏幕中部悬浮遮挡**，改用原版 `Chrome.Type.TAG` 贴边书签 + `Chrome.Type.TOAST_TR` 精致队友卡片 + 紧凑快捷弹窗；
   - 补齐英文与简体中文双语文案与点击音效/Hover 提示。
4. **阶段 4：全量构建、自动化测试与可视化截图自检**
   - 编写并运行主菜单编辑 API（含 Java Mod + Lua Mod 注册/修改/隐藏/超量折叠）、Android 单入口桥接、联机 HUD 布局防重叠自动化测试；
   - 在 Xvfb 环境下同时以 **PC 横屏（如 1280×720）** 与 **手机竖屏（如 540×960）** 实际启动游戏并截取关键画面进行目视检查（主菜单、淡出效果、模组与实例界面、联机设置与大厅、游戏内双人 `GameScene` 战斗与探索 HUD），确认无红块违和感、无遮挡视野、无文字溢出或按钮重叠；
   - 跑通 `./gradlew test`、Mixin Audit、PC 冒烟与最新 Android APK 打包（验证无 `LauncherActivity` 入口且体积/签名正常）。

---

## 四、强制验收标准（DoD）

- [x] `shattered-pixel-dungeon/` 保持 `git status` 完全干净（零修改）。
- [x] Java Mod 与 Lua Mod 均可通过公开 API 新增、修改、排序、隐藏主菜单按钮，按钮外观为原版 `GREY_BUTTON_TR` 风格并随 `TitleScene.updateFade()` 淡出。横竖屏布局测试覆盖 60 个附加条目的折叠，开始游戏和模组入口仍然可达。
- [x] Android APK 仅由 `GameActivity` 对桌面提供入口；API 33 模拟器验证了实例创建与前台重启、Mod 导入及 Lua 启停/删除、`.spdpack` 信任确认，以及推送在原进程内生效。重启探针：`tools/smoke_android_restart.sh`。
- [x] 联机常驻 HUD 使用贴边书签与半透明队友卡；单人房隐藏队友栏。布局测试覆盖横竖屏、展开的原版 HUD 及空间不足时的折叠。
- [x] 以 Xvfb 横屏和竖屏、Android API 33 模拟器核验标题、模组、Lua 控制台、联机设置、大厅与双人 HUD；截图位于 `build/ui-qa/`。
- [x] `./gradlew --offline test`、Mixin Audit、PC 冒烟和两份 APK 的 v2 签名验证通过。产物：`build/phase2/spd-kernel-debug.apk`、`build/phase2/spd-tier3-debug.apk`。

Android API 33 模拟器也验证了 Tier 3 测试 Mod 的信任导入、端上编译、前台重启、联机限制提示，以及停用后重启回到未织入的标题画面。标准版与 Tier 3 版使用同一个应用 ID，为二选一的安装包。


---

## 五、多人联机平衡性优化与棱椎守卫者闪退修复（人数为 `n` 时）

> 当多人房间开局参与人数为 `n`（`n = seats.size()`，且单人 `n = 1` 或原版单机模式完全保持原版数值零变动）时，同步落地以下 3 项核心平衡调整与 1 项必现闪退修复：

### 1. 掉落物概率、限量核心资源与解密房间奖励按人数 `n` 扩展
- **怪物/常规掉落物（装备/道具）概率提升 `n` 倍**：
  - 在 `Authority` 多人上下文中，对怪物常规掉落概率（`Mob.lootChance` 等）按人数 `n` 提升（合理处理 `n` 倍概率：如 `Math.min(1f, baseChance * n)`，或在原概率超过 `1/n` 时按期望 `n` 倍支持额外掉落判定，确保不破坏任务唯一掉落和限额掉落逻辑，单机与 `n = 1` 完全不变）。
- **固定数量核心资源提升 `n` 倍**：
  - 力量药剂（`PotionOfStrength`）、升级卷轴（`ScrollOfUpgrade`）、奥术铁笔（`ArcaneStylus`）、附魔符石（`StoneOfEnchantment`）、直觉符石（`StoneOfIntuition`）、饰品催化剂（`TrinketCatalyst`）、基础口粮（`Food`）等按大关/楼层定量分配的核心物资（见 `Dungeon.LimitedDrops` 与 `RegularLevel.createItems()` / `Level.addItemToSpawn()`），在 `n` 人局中总供给与每层分配数量提升为原版的 **`n` 倍**（含每层普通地面物品生成数量合理适配，保证 `n` 名玩家都能正常成长而不互相抢光力量药和升级卷轴）。
- **解密/特殊房间奖励翻 `n` 倍**：
  - 所有解密/特殊房间与隐藏奖励房（`SpecialRoom` / `SecretRoom`，例如棱椎房 `SentryRoom`、食人鱼房 `PoolRoom`、陷阱房 `TrapsRoom`、毒气房 `ToxicGasRoom`、火焰路障房 `BarricadeRoom`、魔力井/宝箱房 `TreasuryRoom` / `CryptRoom` / `VaultRoom` / `ArmoryRoom` / `LibraryRoom` / `StatueRoom` / `CrystalVaultRoom` / `CrystalChoiceRoom` 等）产出的奖励物品（装备/道具/金币堆/箱子奖励）按人数 **`n` 倍生成**（如宝箱/奖励堆落出 `n` 份独立生成的奖励或叠放/邻格分布，且绝不复制唯一钥匙或破坏房间解法所需的单份机关道具如单一解谜药水若需多份则按需给 `n` 份）。

### 2. 修复解密房间棱椎守卫者（`SentryRoom.Sentry`）遇到必闪退 Bug
已定位到两处 100% 必现根因（必须一并根治，且补齐自动化回归测试）：
- **服务端 `ClassCastException`**：`SentryRoom.Sentry.act()`（L260、L272）中存在 `((SentrySprite) sprite).charge()`，JVM 字节码会先执行 `CHECKCAST SentrySprite` 再调用 `charge()`；而服务端 `Authority.bind(mob)` 绑定的是基础 `CharSprite`，导致还没走到 `AuthoritySentryMixin` 的 `@Redirect` 就直接抛出 `ClassCastException` 崩溃！
  - 修复：在服务端安全处理 `Sentry` 的 `act()` 蓄力/发射流程（不再对非 `SentrySprite` 执行强转，或为 `Sentry` 提供无头 `SentrySprite` 兼容/拦截 `act()` 中的 `sprite` 获取与强转），并修复多人模式下 `Sentry` 只检查单个路由英雄的问题（应正确扫描站在房间 `EMPTY_SP` 危险地砖上的存活玩家并对其蓄力/发射射线）。
- **客户端 `NativeMirror` 反序列化崩溃**：`SentryRoom.Sentry.storeInBundle()`（L351）写入了 `EmptyRoom`（`room` 字段），而 `NativeMirror.allowedObject()`（L1381-1392）白名单未允许 `EmptyRoom.class`（`Room`），导致玩家打开棱椎房门看到守卫者瞬间客户端抛 `IOException("unsupported native record type")` 炸房闪退！
  - 修复：在 `NativeMirror` 中安全支持 `EmptyRoom`（或 `WorldMirror` / `NativeMirror` 正确校验 `Sentry` 及其 `room` 边界），并在客户端同步还原 `SentrySprite` 的蓄力动画（`charge()` 粒子）与死亡射线特效 + 音效。

### 3. 怪物生命值提升至 `n` 倍（`n` 人联机平衡）
- 当多人房间人数 `n > 1` 时，所有敌对怪物（含普通怪物、楼层刷新怪、特殊房守卫怪、陷阱/事件召唤敌怪、以及 5 大关 Boss 与分支 Boss）的初始最大生命值 `HT` 与当前生命值 `HP` 统一提升至原版的 **`n` 倍**（仅生效一次，绝不在读档/重连/切层时重复乘算；无敌/不可伤害 NPC 如 `Sentry`、`Shopkeeper`、任务 NPC 等不受异常影响）。
- 重点核验 Boss 阶段机制与血量比例联动（Goo 踩水回血、Tengu 半血转阶段、DM-300 护盾与狂暴血线、矮人国王阶段转换、Yog-Dzewa 拳头召唤与无敌阈值），确保均基于 `HT` 比例正常工作、不会卡阶段。

### 4. 平衡性与棱椎房强制验收项
- [x] 已运行 `bash mod-multiplayer/probe_party_balance.sh` 和 `bash mod-multiplayer/probe_late_floors.sh`（Linux / JDK 21）：
  1. `n = 1`（单人房 & 原版单机）怪物血量、限量道具、掉落概率与原版完全一致；
  2. `n = 3` 时普通怪与 Boss 初始 `HT`/`HP` 精确为原版 3 倍（且刷新怪生效、无重复乘算、Boss 阶段触发正常）；
  3. `n = 3` 时第一大关（1~5 层）生成的升级卷轴、力量药剂等固定限量物资总数为原版 3 倍，常规怪物掉落概率按 3 倍提升，解密房间（含 `SentryRoom` 等）产出 3 份奖励；
  4. **棱椎守卫者专项端到端测试**：生成含 `SentryRoom` 的楼层，玩家推门看到棱椎守卫者、走上危险地砖触发蓄力并吃射线攻击，服务端与客户端 `GameScene` 零崩溃、零断连，射线特效与扣血正常播放。

## 六、近战修复

- 右下角攻击按钮按怪物 ID 提交联机攻击；目标死亡或离开攻击范围后，不退化为点击原地格或继续追击。手动点击地图不变。
- 联机宝箱怪的伏击在服务端完成显形及回合结算，显形后的隐蔽种也会同步到客户端并可被近战选中。
- 无头专项回归：`JAVA_TOOL_OPTIONS=-Dspd.probe.meleeOnly=true bash mod-multiplayer/probe_late_floors.sh`（先构建 `:loader-pc:installServerDist`）。

## 七、联机全灭与墓碑复活（协议 v25）

- 同层可见的倒地队友留下原版墓碑，显示名字和职业头像。点击墓碑并确认后，救援者连续花费 10 个游戏回合；行动被打断则停止，已经花掉的回合不退还。队友在墓碑附近的空格满血复活，保留装备及物品。
- 全队阵亡后停止推进。当前房主可重开或带全队回到原大厅；两种操作都保留房间连接和席位。客户端与房主或独立服须同步升级。
- 无头专项回归：`JAVA_TOOL_OPTIONS=-Dspd.probe.revivalOnly=true bash mod-multiplayer/probe_late_floors.sh`（先构建 `:loader-pc:installServerDist`）。
- PC 图形回归（Xvfb）：已验证墓碑、头像和名字显示，点击后打开原版确认窗口，复活同步到两个席位；全灭后在原版场景操作重开及返回原大厅。
- 标准与 Tier 3 Android Debug APK 均已重新构建并通过 v2 签名校验；本次未运行 Android 模拟器或真机。

## 八、联机操作与视觉细修（协议 v26）

- 点击同层可见墓碑会沿已探索地形走到相邻格，再打开复活确认。直接远程提交 `REVIVE` 无效；受伤、位置被改变或原版中断会停止靠近或仪式，已消耗的回合不退还。
- 路线箭头按可公开的路径绘制，起点跟随实际精灵补间，已走过的线段逐步收起。房间和 Wait Me 书签提亮，联机入口使用手柄图标，大厅席位卡增加高度。
- 未探索格在镜像中编码为 `255`、按纯黑渲染，并非真实墙体。迈步揭开的门、草和可见物件从移动开始显示；灰雾保留最后看见的地形、容器、草木和已揭示陷阱，不同步暗处变化。生物和动态效果不保留在灰雾中。PC、Android、房主和独立服须同步升级。
- 多人奖励额外的非堆叠份数按楼层种子、最终落点和份数序号独立抽取，保留类别、装备档位、强化等级和诅咒状态；可堆叠奖励直接乘人数。独立抽取可能同款，普通护甲每档原版也只有一种。额外神器会占用本局原版神器牌池；不会推进原版 RNG，但会改变后续可抽到的神器，牌池用尽时改发同级戒指。原版单机和单人房不应用这些增加规则。
- 深层回归还覆盖了邪眼：权威端无须 `EyeSprite` 即可蓄力和结算原版射线，客户端播放射线与音效。
- PC 验收：Gradle `test`、Mixin Audit、Xvfb 冒烟、双席 TCP、`probe_party_balance.sh`（48 个首大关种子）和 `probe_late_floors.sh`（含队友起步揭雾）均通过。Xvfb 截图位于 `build/reports/polish/`，涵盖标题、大厅、路线预览和回放、开门前后。
- Android 验收：标准与 Tier 3 Debug APK 均已重新构建，通过 `apksigner verify` 的 v2 签名校验。本次未在真机或模拟器运行 v26。
