# SPD-Maker Mod 开发指南

## 选用哪种入口

| 入口 | PC | Android | 起点 |
| --- | --- | --- | --- |
| Lua 与资源 | 目录；支持开发模式热更新 | 启动器导入 ZIP；支持开发模式热更新 | [`templates/lua-mod`](templates/lua-mod) |
| 纯 Core API Java | JAR | 用 D8 打包后导入 | [`api-demo`](../example-mods/api-demo)、[`hero-demo`](../example-mods/hero-demo) |
| Fabric / Mixin | JAR，可织入原版类 | 不接受运行期注入 | [`pc-demo`](../example-mods/pc-demo) |

本指南以 SPD **4.0.2** 为目标。使用完整 JDK 17 或 21；Android 构建 / D8 打包还需 SDK Platform 36 与 Build Tools 36.0.0。上游目录只读，构建和审计方法见 [PLAN.md](../PLAN.md)。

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

入口脚本声明内容、资源和回调；执行中的回调不再注册新内容。`*_damage` 收到基础伤害和该实例的状态表，可返回 `nil` 保持原值。状态只持久化标量，恢复后用 `tonumber` 转换数字；不要把对象进度放在 Lua 全局变量里。沙箱没有文件、网络、反射或进程接口，也不执行本地模块。长循环会超出指令配额。不要依赖回调执行次数等同于成功命中。

- **资源**：提供单个武器 PNG，不要编辑原版大图集。已实例化的纹理要求 PNG 尺寸不变才会就地刷新；路径大小写必须一致。`spd.messages("zh", …)` 加载 UTF-8 `.properties`，局部键如 `blade.name` 和 `blade.desc`；未翻译条目回退到英语。`spd.overlay` 按精确路径覆盖 PNG、文本和音频，不能改变资源类型。
- **热更新**：脚本、PNG、文本、音频可热重载。语法、校验错误保留上一次生效的版本；在标题界面「模组 → 开发」查看错误。修改元数据或增加 `lua_hooks` 目标后重启。常规客户端 Mod 不应依赖 hook；PC 开发专用 hook 只接受完整 JVM 签名和标量往返，见 `schemas/spd.mod.schema.json`。
- **Android 热推**：先安装同一个 Lua Mod，从标题「模组 → 开发」启用接收，使用其地址和密钥。命令为 `python3 tools/push_lua.py <地址> <Mod 目录> [--port 8765]`，密钥从终端或 `SPD_LUA_PUSH_KEY` 读取。已安装 ID、版本、平台、依赖及 hook 声明必须一致。仅在可信网络使用；传输经过 HMAC 认证但不加密。
- **联机**：房主在开房前安装 `universal`、无 `lua_hooks` 的纯 Lua Mod。加入者确认后接收临时资源，不在本机安装 Java/DEX 或写入本地 Mod 目录。房间使用开房时固定的版本；改动后重新开房。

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
