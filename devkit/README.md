# SPD-Maker Mod 开发指南

## 选用哪种入口

| 入口 | PC | Android | 起点 |
| --- | --- | --- | --- |
| Lua 与资源 | 目录；支持开发模式热更新 | 启动器导入 ZIP；支持开发模式热更新 | [`templates/lua-mod`](templates/lua-mod) |
| 纯 Core API Java | JAR | 用 D8 打包后导入 | [`api-demo`](../example-mods/api-demo)、[`hero-demo`](../example-mods/hero-demo) |
| Fabric / Mixin | Fabric JAR，可织入原版类 | Tier 3 APK 支持离线织入 `.mixin.jar` | [`pc-demo`](../example-mods/pc-demo) |

本指南以 SPD **4.0.2** 为目标。使用完整 JDK 17 或 21；Android 构建 / D8 打包还需 SDK Platform 36 与 Build Tools 36.0.0。上游目录只读，构建和审计方法见 [PLAN.md](../PLAN.md)。

[`schemas/spd.mod.schema.json`](../schemas/spd.mod.schema.json) 描述包元数据。JAR 可同时声明 `lua_entry` 和 `entrypoints.api`，并携带当前平台的 Mixin 清单。Lua 和 Core API 的 `environment` 支持 `client`、`both`；`depends` 可依赖任意已安装 Mod ID，支持 `*`、精确版本（如 `=1.0.0`）或版本前缀（如 `1.2.*`）。依赖先加载；缺少、版本不符或形成循环会报告具体原因。

综合示例：[content-showcase 指南](../example-mods/content-showcase/README.md)、[Lua 入口](../example-mods/content-showcase/lua/main.lua)、[Java 入口](../example-mods/content-showcase/java/src/main/java/dev/spdmaker/example/showcase/ContentShowcase.java)（Gradle：`:example-mods:content-showcase:java:jar`）。两份示例展示消耗品、神器、配方、自定义楼层、职业、NPC 和挑战。

## 第一件 Lua 武器

1. 复制 `devkit/templates/lua-mod/`，把 `spd.mod.json` 的 `id` 改成自己的唯一 ASCII ID，例如 `my_blade`。`main.lua` 中的 `blade` 是局部 ID；存档和全局注册使用 `my_blade:blade`。发布后不要重命名已经使用的 ID。
2. 将该目录（包含 `spd.mod.json`）放入 PC 实例的 `mods/`。对 Android，把 `spd.mod.json`、`main.lua`、`lang/` 和 `textures/` 压在 **ZIP 根目录**，不要加一层外部文件夹。切换到目标实例，再从标题「模组」导入。
3. 新建角色，在背包找到练习短剑并装备。`spd.grant` 只作用于新角色；若已有存档，不会补发物品。修改 `weapon_damage` 回调后，用同一把武器继续战斗。

在 LuaLS 的 `workspace.library` 中加入仓库的 `devkit/lua` 绝对路径；[`spd.lua`](lua/spd.lua) 只供编辑器补全，不能作为入口脚本或打进 Mod。需要调试 Lua 时添加 `-Dspd.lua.dev=true`，例如：

```sh
./gradlew :loader-pc:installDist
JAVA_OPTS="-Dspd.gameJar=$PWD/build/vanilla/spd-4.0.2.jar -Dspd.gamedir=$PWD/build/instances/dev -Dspd.lua.dev=true" \
  loader-pc/build/install/spd-pc/bin/spd-pc
```

入口脚本声明内容和回调。`require("scripts.items")` 加载包内 `scripts/items.lua`，每个版本的 Lua VM 独立缓存，回调中也可调用；旧的 `spd.include("scripts/items.lua")` 仍限入口，每次执行。Lua 提供标准字符串、表、数学、UTF-8、位运算、协程库和文本 `load`；默认环境不提供宿主文件、网络和进程接口。默认看门狗超时为入口 30 秒、回调 5 秒。`spd.time` 提供时钟，`spd.json` 支持结构化数据；LuaLS 签名在 [`spd.lua`](lua/spd.lua)。

- **资源**：提供单个武器 PNG，不要编辑原版大图集。已实例化的纹理要求 PNG 尺寸不变才会就地刷新；路径大小写必须一致。`spd.messages("zh", …)` 加载 UTF-8 `.properties`，局部键如 `blade.name` 和 `blade.desc`；未翻译条目回退到英语。`spd.overlay` 按精确路径覆盖 PNG、文本和音频，不能改变资源类型。
  通用资源（JSON、字体、着色器等）可用 `spd.resource.read_text/read_bytes/exists/list` 读取自己 Mod 的内容；Java 对应 `context.resources()`。`list` 接收目录路径（`""` 表示根），返回完整的包内相对路径。PC 的 `mods/` 和包内资源可以使用符号链接；循环会报错，打包保存目标内容而不是链接。
- **热更新**：开发模式下同结构的 Lua 回调、相同尺寸的 PNG、文本和音频可就地更新。新增 ID、改变注册或贴图尺寸时在标题菜单软重载；局内排队，返回标题后应用。Java、Mixin 及 `lua_hooks` 的织入点变更仍需重启。失败保留上次有效版本；错误和堆栈可在「模组 → 开发」或调试日志查看。
- **联机**：房主是唯一的玩法权威。纯 Lua Mod 可在 `spd.mod.json` 声明 `multiplayer`：`client_only` 仅本地生效（可声明 `spd.messages` / `spd.overlay` 与本地 UI/HUD）；`host_only` 仅权威执行，队友无需安装（可使用正式 `spd.*` 静态注册并自动向队友同步展示贴图，也可配合 `spd.hook_method` / `spd.java`）；`both_required` 要求双方装有内容完全相同的包；`unsupported` 必须先禁用。`client_only` 不得注册共享玩法；会进入镜像的 `spd.class`（`Window` 除外）需使用 `both_required`。旧的 `multiplayer_safe: true` 等同于 `client_only`，仍要求 `environment: client`。
  未声明的正式 API Mod 沿用房主运行、同步展示资源的规则；未声明的底层 Lua 默认阻止建房和入房。匹配模式的客户端只执行本地 Proxy 展示方法，`class_state` 在镜像只读；回合动作仍由房主验证和执行。参与握手的 SHA-256 覆盖 LuaPack 中的原始 manifest、脚本和资源，不受 ZIP 时间戳、压缩或成员顺序影响。房间不发送可执行 Lua；对局/重连期间冻结活跃版本。
  联机协议 v32 要求 PC、Android 内核与独立房服同步升级。Android Tier 3 仍要求全部启用的 Mixin 明确声明 `multiplayer_safe: true`（或 `client_only: true`），该声明不是代码沙箱。

## 局域网远程调试

PC 和 Android 均可在标题「模组 → 开发」启用远程调试。设置至少 16 个可打印 ASCII 字符、包含两类字符的密码，或点「生成密码」。监听 `0.0.0.0` 时可从列表复制实际设备地址；本机调试可选 `127.0.0.1`。**仅限可信局域网，不要映射到公网。** 请求和响应经过 HMAC 验证，但不加密。

```sh
python3 tools/spd_debug.py --host 192.168.1.23 status
python3 tools/spd_debug.py --host 192.168.1.23 push mods/fps-indicator
python3 tools/spd_debug.py --host 192.168.1.23 logs -f
python3 tools/spd_debug.py --host 192.168.1.23 eval 'return spd.perf.fps()'
```

CLI 从隐藏输入或 `SPD_DEBUG_PASSWORD` 读取密码；游戏生成的密码由五组四位字母或数字组成，以连字符分隔。`watch` 可监视 Mod 目录并热推，`repl` 可交互执行 Lua；`reload`、`toggle`、`delete` 管理已装 Mod。`push` 支持首次安装，目录会按原路径跟随符号链接、拒绝环路并打包为压缩 ZIP；Java/Mixin 包必须适用目标平台。旧 `tools/push_lua.py` 调用同一协议。

`restart` 默认要求返回标题或模组菜单。`python3 tools/spd_debug.py --host 192.168.1.23 restart --force` 可在局内重启来加载新包，可能丢失未保存的进度。

开发模式可额外开启 `spd.java`，用 `find_class`、`get_field`、`set_field`、`call`、`new_instance` 访问游戏类加载器可见的 Java 类型及非公开成员；集合等对象以 userdata 返回，可继续传给反射函数。JVM 和 Android 自身的访问限制仍有效。该开关默认关闭，联机时不生效；开启后 Lua 能以游戏权限调用 Java，只对信任的脚本开启。

启用开发模式时，可在实例的 `config/lua-push.properties` 中设 `timeout_ms`（正值覆盖入口和回调的默认时间，`0` 关闭看门狗，省略恢复默认）。PC 也可用 `-Dspd.lua.timeout_ms=…`。仅对信任的脚本关闭看门狗；死循环可能卡住游戏。

## 持久化和卸载容错

存档用 `mod_id:local_id` 关联内容，不依赖 Lua 函数、Java 实现类、运行期句柄 ID 或精灵索引。实例数据写入 `ctx.state` 或句柄的 `state()`；跨实例的进度写入 `ctx.world.dungeon_data`、`ctx.world.level_data` 或 `hero.data`，这些数据按 Mod 隔离。使用 `data:put` / `data:int` 等方法，值以字符串持久化；旧式伤害回调的状态表则用 `tonumber` 恢复数字。不要把进度存入 Lua 全局变量，也不要跨回调保存句柄；延迟选择会收到新上下文。

缺失声明时，存档以宿主代理和安全默认值读取，而不是尝试运行缺失的回调。未绑定内容可保留原 ID 和适用的存档数据；重新安装 ID 和类型匹配的 Mod 后，仍存在的对象可以重新绑定。自定义天赋按 ID 保存，不会把点数挪给占用同一槽位的天赋。这是读取容错，不保证卸载后仍能走完整个自定义楼层或完成剧情，也无法找回已经丢弃的对象。更换 Mod 组合前请备份；发布后应保持 ID 和类型稳定。

## 声明消耗品和通用道具

用 `spd.potion`、`spd.scroll`、`spd.food`、`spd.runestone`、`spd.spell` 或 `spd.item` 声明物品；Java 对应 `ModContext` 的同名 Builder 接口。共用字段包括 `texture`、`price`、`alchemy_energy`、`drop_weight`、`shop_weight`。药水和卷轴的 `identified = false` 按完整 ID 记录本局鉴定；同类代理不会互相鉴定。`exotic_id` 指定炼金的异化产物，卷轴的 `runestone_id` 指定分解产出的符石。物品叠放要求完整 ID 和实例状态相同。

```lua
spd.food("trail_mix", {
    hunger_value = 120,
    eat_time = 2,
    on_eat = function(ctx, hero, item)
        hero:apply_buff("vanilla:haste", { duration = 3 })
    end,
})
spd.grant("trail_mix", { quantity = 2 })
```

`targeting` 取 `none`、`self`、`cell` 或 `item`；需要时用 `item_filter(item)` 过滤背包选择。取消选择不会消耗道具或鉴定卷轴。`on_activate(ctx, hero, target, item)` 的 `target` 分别为 `nil`、英雄句柄、格子编号或物品句柄。`on_read` 在确定目标并使用卷轴后调用，随后调用相应的 `on_target_cell` 或 `on_target_item`。`spd.item` 的 `on_action(ctx, hero, action, item, target)` 只处理声明的自定义操作，不自动消耗道具；丢弃和投掷仍使用原版操作。结构声明改变需重启或重建注册表，回调可热更新。

装备使用 `spd.weapon`（兼容旧三参数）、`spd.missile`、`spd.armor`、`spd.artifact`、`spd.wand`、`spd.ring`、`spd.trinket`。神器的回调为 `on_activate(ctx, hero, item, target)`，与消耗品的最后两个参数顺序相反。附魔、铭文和炼金配方分别由 `spd.enchantment`、`spd.glyph`、`spd.recipe` 声明；`spd.loot_add`、`spd.shop_add` 和 `spd.mob_loot` 向已有池添加内容。

## 楼层、职业和世界回调

- `spd.floor` 的 `depths` 是离散深度列表；`spd.room` 和 `spd.trap` 的 `depths` 则是包含两端的范围。`on_build_map(ctx, editor)` 返回 `true` 接受自定义地图；用 `on_populate` 添加内容，用 `on_enter` 和 `on_exit` 处理进出。`spd.room` 的 `on_paint` 收到房间上下文和局部坐标编辑器；`spd.trap`、`spd.plant` 和 `spd.blob` 使用格子编号。Lua 数组与选项序号从 1 开始，地图格子/坐标与精灵帧从 0 开始。
- `spd.hero` 配合 `spd.talent`、`spd.subclass`、`spd.armor_ability` 建职业；`spd.inject_talent` / `spd.replace_talent` 修改已有职业的天赋配置。职业天赋表省略某阶表示继承，空数组表示禁用该阶。天赋和转职可声明不支持物品目标的内嵌技能；独立主动技能见下节。
- `spd.mob` 和 `spd.buff` 同时兼容旧参数式和新表式声明；怪物可声明远程攻击、掉落和按生命比例触发的阶段，Buff 可设持续时间、叠加方式和修正量。`spd.npc` 的交互回调可通过 `ctx.world` 打开消息、选项或商店；`spd.challenge` 与 `spd.badge` 分别配合 `world:has_challenge` 和 `world:unlock_badge` 使用。
- `spd.on(name, handler, priority)` 仅在入口注册，同步调用 `handler(event, ctx)`，高优先级先运行。仅可修改接口中标明可写的字段；可取消事件用 `event:cancel()`。错误或无效字段修改不会提交事件更改，但不会撤销已产生的世界副作用。不要假设每个事件都有英雄或楼层；选格、选物和选项回调使用新上下文，用户取消时不调用。

## 客户端 HUD 和帧率

可选示例 [`mods/fps-indicator`](../mods/fps-indicator) 是纯 Lua Mod。PC 将目录复制到实例的 `mods/`；Android 将清单和两个 Lua 脚本压在 ZIP 根目录，从标题「模组」导入。单人及原生联机都使用实际的状态栏位置；联机时仅在本地显示，不随房间分发。折线显示最近 3 秒的逐帧耗时，低帧率用黄、红色标出；1% low 以最慢 1% 帧的平均耗时换算。

`spd.hud(id, {layer, on_frame, on_draw})` 在入口注册，`layer` 默认为 `global`；`gameplay` 只在地牢画面运行。Java 对应 `context.hudOverlay(id, new HudOverlay(layer, onFrame, onDraw))`。`on_draw(frame, draw)` 的 `draw` 只可在本次绘制调用中使用，坐标为 UI 逻辑像素，不接受输入；`panel`、`rect`、`line` 和 `polyline({x1,y1,x2,y2,...}, argb)` 使用 ARGB，`text(x,y,text,size,rgb)` 使用不透明 RGB。状态栏可见时提供 `frame.status_left/top/right/bottom`；不可见时这些字段为 `nil`。

Lua `frame_tick` 事件、Java `Events.FrameTick` 均为渲染回调，不提供世界操作句柄。`frame.dt` 为秒、`frame.frame_ms` 为毫秒，均取两次实际绘制开始之间的单调时钟间隔，不受游戏时间缩放或逻辑步长上限影响。初次绘制及恢复后的第一帧没有有效间隔，FPS 与耗时为 0。`spd.perf` 提供 `fps()`、`frame_ms()`、`memory_used()`、`memory_max()`、`uptime_ms()`；内存查询返回 Java 堆字节数，快照中的 `mem_used_mb`、`mem_max_mb` 则为 MiB。


## 声明游戏内主动技能

Java 使用 `context.activeSkill(id, spec)`，其中 `spec` 由 `dev.spdmaker.api.meta.ActiveSkillSpec.Builder` 构建；Lua 使用 `spd.active_skill`。技能按钮与原版行动按钮并存，多项技能可从按钮打开的列表选择。

```lua
spd.active_skill("ward", {
    icon = "icons/ward.png",
    hero = "vanilla:warrior",
    cooldown = 8,
    charges = 2,
    targeting = "self",
    on_cast = function(ctx, hero, target, points)
        target:add_shield(4)
    end,
})
```

可省略 `hero`、`subclass`、`talent` 以对所有职业开放；若指定多项，则必须全部满足。裸 ID 引用当前 Mod，原版内容使用 `vanilla:` 前缀。`<id>.name` 可通过 `spd.messages` 翻译。`targeting` 取 `none`（默认）、`self`、`cell` 或 `item`；`on_cast` 的 `target` 相应为 `nil`、英雄、格子编号或物品，`points` 是绑定天赋的等级（无天赋绑定时为 1）。`item_filter(item)` 可限制背包目标。

技能初始满充能（默认 1 次）。每 `cooldown` 回合恢复一次充能；冷却为 0 时无需等待。成功施放消耗一次充能和一个回合，取消瞄准不消耗；冷却与充能会随英雄存档保存。

## 编辑标题菜单

`spd.title_menu.add("notes", { label = "Notes", icon = "INFO", on_click = function() spd.title_menu.message("Notes", "Hello!") end })` 在网格中添加按钮。菜单编辑只允许在入口脚本中声明。`modify`、`replace`、`hide` 和 `move` 接受局部 ID 或完整 ID（如 `vanilla:journal`），不会破坏受保护的「开始游戏」入口。

标题、弹窗内容和选项可以写成 `{key = "notes.title", fallback = "Notes"}`，由 `spd.messages` 提供翻译。可使用 `label`、`badge`、`visible_when` 和 `enabled_when` 回调动态更新外观；它们可以多次运行，不能打开弹窗。只有点击、长按和选项回调能调用 `message` 或 `options`，每次最多打开一个弹窗。`options` 的回调收到从 **1** 开始的选项编号；取消不会触发回调。热更新后，旧菜单按钮和旧弹窗的回调不再执行。

详见 [Lua 示例](../example-mods/lua-demo/main.lua)和 [LuaLS 接口](lua/spd.lua)。

## 从纯 API Java 示例开始

将 `example-mods/api-demo/` 复制为自己的模块，在根 `settings.gradle` 中加入该模块。修改 `spd.mod.json` 的 `id` 和 `entrypoints.api`，使其指向实现 `dev.spdmaker.api.SpdMod` 的唯一入口类。资源放在 `src/main/resources`；只 `compileOnly project(':spd-api')`，不要把宿主 API 或原版类打包到自己的 JAR。

```sh
./gradlew :example-mods:api-demo:jar :spd-api:jar
# PC：把 example-mods/api-demo/build/libs/api-demo.jar 放入实例 mods/
# Android：转换为可以由启动器导入的 DEX 容器
python3 tools/package_api_mod.py example-mods/api-demo/build/libs/api-demo.jar build/lantern-mod.jar
```

`register(ModContext)` 只在注册期调用。可注册近战武器、怪物、限时 Buff、掉落和怪物池，也可订阅 `Events.ActorTurn`、`Events.MeleeDamage`、`Events.ItemPickedUp` 等同步游戏事件。更大优先级先执行；不要在回调保留当前 `Actor` 到其他线程。将需持久化的数据写入 `DungeonReady` 或 `LevelReady` 提供的相应命名空间。原版不知道这些扩展 ID，备份存档后再更改 Mod 组合。

约束以 [`spd-api` 源码](../spd-api/src/main/java/dev/spdmaker/api) 为准。纯 API Java 入口不是安全沙箱；只安装信任的代码。使用原版类、Fabric 或 Mixin 的 Mod 应从 `pc-demo` 开始，保持 `fabric.mod.json` 与 `spd.mod.json` 的 ID、版本和分端声明一致。修改织入点以后，用 `bash tools/mixin-audit.sh` 和对应 SPD 版本验证；不要修改上游源码。
