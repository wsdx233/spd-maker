# SPD-Maker 全功能跨平台 Mod API 设计规范（MOD_API_PLAN）

> **定位**：本文档为 `spd-maker` 下一阶段跨平台 Mod API（**Java Core API + Lua Script API**）的完整设计蓝图，面向实现者提供可直接落地的接口契约、底层代理架构、Mixin/ASM 织入点、LuaLS 类型定义与分阶段验收标准。
>
> **核心目标**：
> 1. 提供开箱即用、声明式优先的快捷接口，全面覆盖 **药水、卷轴、神器、武器、护甲、法杖、戒指、投掷物、食物、符石、炼金法术、饰品、附魔/铭文、炼金配方**；
> 2. 完整支持 **快捷添加楼层 / 新章节 / 分支区域 / Boss 层 / 自定义房间 / 陷阱 / 植物 / 气体**；
> 3. 彻底突破单职业槽位与战士复用限制，支持 **无限自定义角色、自定义 4 阶技能树（Talent）、自定义转职（SubClass）、自定义护甲技能（ArmorAbility）**，且支持向原版职业注入/替换天赋；
> 4. 补全常用高频接口：**自定义精灵怪物/Boss、可对话 NPC 与商店、增强型 Buff、完整世界操作句柄、全生命周期事件总线、自定义挑战/徽章/图鉴、游戏内快捷技能栏**；
> 5. 严格遵守 **上游 `shattered-pixel-dungeon/` 零修改**、**PC + Android AOT 双端同构**、**Lua 热重载 + 联机自动下发兼容**、**删 Mod 存档容错** 与 **旧 API 向后兼容**。

---

## 一、架构基石与硬性约束

实现所有新 API 时必须严守以下六条架构铁律：

1. **纯抽象 `spd-api` 契约层**：
   - `spd-api` 继续保持纯 Java 11、**零 libGDX / 零 SPD 原版类依赖**。
   - 所有游戏对象通过稳定句柄接口（`World`、`HeroHandle`、`ActorHandle`、`ItemHandle`、`LevelEditor` 等）和命名空间 ID（`modid:local_id` / `vanilla:xxx`）交互。
2. **固定代理类 + 规格注册表（Fixed Proxy + Spec Table）**：
   - **禁止运行期动态 `defineClass`**（保证 Android ART 只读 DEX 与 Lua 热重载 100% 可用）。
   - 每种游戏内容在 `spd-game-bridge` 中对应一个固定代理类（如 `RegisteredPotion`、`RegisteredScroll`、`RegisteredArtifact`、`RegisteredLevel` 等），通过 `contentId` 实时查 `ModRuntime` 中的 Spec 与回调表。
   - **Lua 热重载边界**：结构声明（注册了哪些 ID/类型/基础属性）需重启或返回主菜单重建；**所有行为回调、数值公式、贴图、文本、音频均支持游戏内 1 秒热重载**。
3. **统一命名空间与原版 ID 映射（`VanillaIds`）**：
   - 跨平台 Mod 不直接引用原版 Java Class，而是通过统一 ID 互操作（例如 `vanilla:potion_healing`、`vanilla:scroll_upgrade`、`vanilla:rat`、`vanilla:burning`、`vanilla:terrain_water`、`vanilla:talent_hearty_meal`、`vanilla:hero_warrior`）。
   - `spd-game-bridge` 维护静态双向映射表 `VanillaIds`，覆盖所有原版物品、怪物、Buff、天赋、职业、转职、地形、陷阱、植物、气体、特效、音效。
4. **统一动态贴图与精灵系统（Unified Visual Registry）**：
   - 将当前仅服务于武器的 `FIRST_MOD_IMAGE = 10000` 升级为统一 `SpriteRegistry`：
     - **物品图标池**（`ItemSpriteMixin`）：所有 Mod 物品（武器/护甲/药水/卷轴/神器/法杖/戒指/食物/符石/饰品/通用道具）统一分配高位 `imageId`，单张 PNG 自动绑定，不改原版 `items.png`。
     - **UI 小图标池**：Buff 图标（`BuffIndicator`）、天赋图标（`TalentIcon`）、技能按钮图标（`ActionIndicator`）、挑战/徽章图标均支持 Mod 独立 PNG。
     - **多帧精灵表（Spritesheet）**：支持怪物、NPC、英雄绑定自定义 PNG + 帧宽高 + 动画帧表（`idle/run/attack/die/zap`）；单张图也可自动降级为静态待机精灵。
     - **楼层图集**：支持为自定义楼层指定独立 `tiles.png` 与 `water.png`（由 `Vfs` 提供并经 `TextureCacheMixin` 拦截）。
5. **全类型存档容错（`ContentBundles`）**：
   - 所有新代理类统一实现 `ContentBundles.Content`，通过 `spd_bridge.kind` + `spd_bridge.content_id` 路由反序列化，缺失 Mod 时降级为安全占位代理并保留 `unbound` 未知 JSON 字段，重装 Mod 后无损恢复。
   - 所有自定义实例均内置 `ContentScriptState`（标量键值表 `Map<String, String>`，最多 64 项），供 Java/Lua 持久化实例私有进度。
6. **向后兼容与联机安全**：
   - 保留现有 `ModContext.meleeWeapon(id, tier, png)`、`mob(...)`、`buff(...)`、`heroArchetype(...)`、`spd.weapon(...)` 等全部旧方法，确保 `example-mods/api-demo`、`hero-demo`、`lua-demo` 零修改通过。
   - 所有回调在权威端（单机主逻辑线程 / 联机 Authority）执行；联机同步通过扩展 `LuaRoomPacks` 下发全部 Mod 纹理，并通过 `MirrorBundles` 传递房间展示字段（名称、描述、图标 ID、层数、充能文本）。

---

## 二、模块与包结构规划

### 2.1 `spd-api` 包组织（建议拆分清晰子包，保留根包兼容）

```text
dev.spdmaker.api
├── ModContext.java              # 注册入口（新增分类快捷入口与 Builder 重载）
├── ModRuntime.java              # 冻结后的全局注册表（支持动态查询所有新类型）
├── ModData.java                 # 增强持久化键值容器（String/Int/Float/Bool/Keys）
├── ModState.java                # 实例级标量状态（Item/Mob/Buff/Level 私有状态）
├── VanillaIds.java              # 常用原版稳定 ID 常量集合（可选便捷常量）
├── world/
│   ├── World.java               # 当前楼层/地牢查询、地形、生成、特效、弹窗、RNG
│   ├── ActorHandle.java         # Char 通用句柄（血量/护盾/位移/伤害/Buff）
│   ├── HeroHandle.java          # Hero 扩展句柄（属性/背包/装备/天赋/金币/饥饿）
│   ├── ItemHandle.java          # Item 实例句柄（数量/等级/充能/鉴定/诅咒/状态）
│   ├── BuffHandle.java          # Buff 实例句柄（剩余时间/层数/状态）
│   ├── LevelEditor.java         # 楼层/房间生成专用地图画笔
│   ├── ActionContext.java       # 回调统一上下文（World + Hero + Actor + RNG + State）
│   └── Targeting.java           # 瞄准模式（NONE / SELF / CELL / ITEM + 过滤器）
├── item/
│   ├── WeaponSpec.java          # 增强近战武器规格 + DuelistAbilitySpec
│   ├── MissileSpec.java         # 投掷/远程武器规格
│   ├── ArmorSpec.java           # 护甲规格
│   ├── PotionSpec.java          # 药水/合剂/药剂规格
│   ├── ScrollSpec.java          # 卷轴规格
│   ├── ArtifactSpec.java        # 神器规格
│   ├── WandSpec.java            # 法杖规格
│   ├── RingSpec.java            # 戒指规格 + StatModifiers
│   ├── FoodSpec.java            # 食物规格
│   ├── RunestoneSpec.java       # 符石规格
│   ├── SpellSpec.java           # 炼金法术规格
│   ├── TrinketSpec.java         # 饰品规格
│   ├── CustomItemSpec.java      # 通用自定义道具规格
│   ├── EnchantmentSpec.java     # 武器附魔/诅咒规格
│   ├── GlyphSpec.java           # 护甲铭文/诅咒规格
│   └── RecipeSpec.java          # 炼金配方规格
├── hero/
│   ├── HeroSpec.java            # 完整职业规格（替代单槽原型，旧 HeroArchetype 兼容桥接）
│   ├── TalentSpec.java          # 天赋/技能树节点规格
│   ├── SubclassSpec.java        # 转职规格
│   ├── ArmorAbilitySpec.java    # T4 护甲技能规格
│   └── TalentPatch.java         # 向原版/其他职业注入或替换天赋
├── level/
│   ├── FloorSpec.java           # 楼层/章节/分支/Boss层规格
│   ├── RoomSpec.java            # 自定义房间（Standard/Special/Secret）规格
│   ├── TrapSpec.java            # 陷阱规格
│   ├── PlantSpec.java           # 植物与种子规格
│   └── BlobSpec.java            # 气体/地表持续效果规格
├── entity/
│   ├── MobSpec.java             # 增强怪物 & Boss 规格 + SpriteSpec
│   ├── NpcSpec.java             # 友善 NPC / 商人 / 任务 NPC 规格
│   └── BuffSpec.java            # 增强 Buff 规格 + StatModifiers
├── meta/
│   ├── LootRule.java            # 掉落池/商店货架/怪物掉落编辑
│   ├── ChallengeSpec.java       # 自定义挑战规格
│   ├── BadgeSpec.java           # 自定义徽章规格
│   └── ActiveSkillSpec.java     # 游戏内 ActionIndicator 快捷主动技能规格
└── event/
    └── Events.java              # 全面扩展的事件总线（约 30 个高频事件）
```

---

## 三、运行时世界与句柄 API（核心交互底座）

所有物品、天赋、Buff、怪物、NPC、楼层和事件的回调都通过统一的 **`ActionContext`**（Java）和 **`ctx`**（Lua 表）与游戏世界交互。

### 3.1 `ActionContext` & `World`

| 能力分类 | Java 方法签名 | Lua 对应写法 | 说明 |
| :--- | :--- | :--- | :--- |
| **世界/楼层信息** | `ctx.world().depth()` / `branch()` / `levelId()` / `width()` / `height()` | `ctx.world.depth()` 等 | 返回当前深度、分支、楼层 ID、地图宽高 |
| **坐标工具** | `world.cell(x, y)` / `world.x(cell)` / `world.y(cell)` / `world.distance(a, b)` / `world.neighbors(cell)` | `w.cell(x, y)` / `w.distance(a, b)` | 格子索引与二维坐标互转、切比雪夫距离、8 邻格 |
| **地形与弹道** | `world.terrain(cell)` / `world.setTerrain(cell, terrainId)` / `world.isPassable(cell)` / `world.inFov(cell)` / `world.ballistica(from, to, flags)` | `w.terrain(c)` / `w.set_terrain(c, "vanilla:water")` / `w.ballistica(a, b, flags)` | 读/改地形（自动刷新贴图与寻路）、计算射线路径与落点 |
| **实体查询** | `world.hero()` / `world.actorAt(cell)` / `world.mobs()` / `world.mobsInRadius(cell, r)` / `world.findActor(actorId)` | `w.hero()` / `w.actor_at(c)` / `w.mobs_in_radius(c, r)` | 联机下 `world.hero()` 返回当前权威上下文英雄 |
| **实体/物品生成** | `world.spawnMob(mobId, cell, opts)` / `world.dropItem(itemId, cell, opts)` / `world.placeTrap(trapId, cell, visible)` / `world.placePlant(plantId, cell)` / `world.seedBlob(blobId, cell, amount)` | `w.spawn_mob("mod:slime", c, {hp=20})` / `w.drop_item(...)` / `w.seed_blob("vanilla:fire", c, 5)` | 支持原版与 Mod ID；`opts` 可指定等级、数量、是否鉴定/诅咒、阵营 |
| **楼层传送** | `world.transitTo(depth, branch, targetCell)` | `w.transit_to(depth, branch, cell)` | 安全切层/进入自定义分支（通过 `InterlevelScene`） |
| **视听反馈** | `world.log(text, style)` / `world.floatingText(cell, text, rgb)` / `world.sound(soundId, pitch, vol)` / `world.vfx(vfxId, fromCell, toCell, rgb)` / `world.shake(intensity, duration)` | `w.log("...", "positive")` / `w.float_text(c, "+5", 0x00ff00)` / `w.vfx("lightning", a, b, 0x88ccff)` | `style`: `info/positive/negative/warning/highlight`；内置 20+ 原版 VFX（爆炸/闪电/射线/闪光/粒子/弹道） |
| **确定性随机** | `ctx.rng().nextInt(min, max)` / `nextFloat()` / `chance(p)` / `normalInt(min, max)` | `ctx.rng.int(a, b)` / `ctx.rng.chance(0.3)` | 委托原版 `Random`，保证种子一致 |
| **持久化数据** | `world.dungeonData()` / `world.levelData()` / `hero.data()` | `w.dungeon_data` / `w.level_data` / `hero.data` | 升级 `ModData`：支持 `get/put/int/float/bool/inc/remove`（按 `modId` 自动隔离命名空间） |
| **挑战与徽章** | `world.isChallengeActive(id)` / `world.unlockBadge(id)` | `w.has_challenge(id)` / `w.unlock_badge(id)` | 查询自定义/原版挑战开关、解锁自定义徽章 |
| **交互弹窗** | `world.showMessage(title, body)` / `world.showOptions(title, body, choices, cb)` / `world.chooseCell(prompt, cb)` / `world.chooseItem(prompt, filter, cb)` / `world.openShop(entries)` | `w.message(...)` / `w.options(...)` / `w.choose_cell(...)` / `w.choose_item(...)` | 复用原生像素 UI，安全回调；NPC 对话与交互核心 |

### 3.2 `ActorHandle`、`HeroHandle`、`ItemHandle`、`BuffHandle`

- **`ActorHandle`**：
  - `id()`, `contentId()`, `isHero()`, `isAlive()`, `alignment()` (`ALLY`/`ENEMY`/`NEUTRAL`), `setAlignment(...)`
  - `cell()`, `hp()`, `maxHp()`, `shield()`, `setHp(v)`, `setMaxHp(v)`, `heal(amount)`, `damage(amount, source, damageType)`, `addShield(amount)`
  - `moveTo(cell)`, `teleport(cell)`, `knockback(fromCell, distance)`, `spend(time)`, `die(source)`
  - `applyBuff(buffId, opts)`（支持 `duration`/`power`/`stacks`/`state`）, `hasBuff(buffId)`, `buff(buffId)`, `removeBuff(buffId)`, `buffs()`
  - `canSee(cellOrActor)`, `state()`（若为 Mod 怪物返回可持久化 `ModState`）
- **`HeroHandle extends ActorHandle`**：
  - 身份与成长：`heroId()`, `subClassId()`, `armorAbilityId()`, `level()`, `exp()`, `gainExp(n)`, `strength()`, `effectiveStrength()`, `bonusStrength(delta)`
  - 资源：`gold()`, `addGold(n)`, `energy()`, `addEnergy(n)`, `hunger()`, `satisfyHunger(amount)`
  - 背包与装备：`weapon()`, `armor()`, `artifact()`, `misc()`, `ring()`, `items()`, `findItem(contentId)`, `giveItem(itemId, opts)`, `removeItem(item, count)`, `identify(item)`
  - 天赋查询：`talentPoints(talentId)`, `hasTalent(talentId)`（支持原版 + 自定义天赋 ID）
  - 快捷操作：`spendAndNext(time)`, `interrupt()`
- **`ItemHandle`**：
  - `id()`, `contentId()`, `kind()`, `name()`, `quantity()`, `setQuantity(n)`, `level()`, `buffedLevel()`, `upgrade(n)`, `degrade(n)`
  - `isIdentified()`, `identify()`, `isCursed()`, `setCursed(b)`, `isEquipped()`
  - `enchantmentId()`, `setEnchantment(id)`, `glyphId()`, `setGlyph(id)`
  - `charge()`, `maxCharge()`, `setCharge(n)`, `cooldown()`, `setCooldown(n)`
  - `state()`（可持久化标量表 `ModState`）
- **`BuffHandle`**：
  - `contentId()`, `duration()`, `setDuration(t)`, `postpone(t)`, `stacks()`, `setStacks(n)`, `detach()`, `state()`

---

## 四、全品类物品、装备与炼金 API

### 4.1 统一注册模式

- **Java 端**：`ModContext` 提供流畅 Builder / Consumer 重载，例如：
  ```java
  context.potion("starlight_elixir", p -> p
      .texture("textures/potions/starlight.png")
      .style(PotionSpec.Style.DRINKABLE)
      .identifiedByDefault(false)
      .dropWeight(35)
      .shopWeight(20)
      .alchemyEnergy(4)
      .onDrink((ctx, hero, item) -> {
          hero.heal(hero.maxHp() / 3);
          hero.applyBuff(ctx.id("starlight_aura"), BuffOptions.duration(15f));
      })
      .onShatter((ctx, cell, item) -> {
          ctx.world().vfx("flare", cell, cell, 0x88ccff);
          for (ActorHandle mob : ctx.world().mobsInRadius(cell, 2)) {
              mob.applyBuff("vanilla:blindness", BuffOptions.duration(6f));
          }
      }));
  ```
- **Lua 端**：统一声明式单表参数，回调直接写在表内或单独绑定（支持热重载）：
  ```lua
  spd.potion("starlight_elixir", {
      texture = "textures/potions/starlight.png",
      style = "drinkable", -- drinkable | throwable | both | brew | elixir
      harmful = false,
      identified = false,
      drop_weight = 35,
      shop_weight = 20,
      alchemy_energy = 4,
      on_drink = function(ctx, hero, item)
          hero:heal(math.floor(hero:max_hp() / 3))
          hero:apply_buff("my_mod:starlight_aura", { duration = 15 })
      end,
      on_shatter = function(ctx, cell, item)
          ctx.world.vfx("flare", cell, cell, 0x88ccff)
          for _, mob in ipairs(ctx.world.mobs_in_radius(cell, 2)) do
              mob:apply_buff("vanilla:blindness", { duration = 6 })
          end
      end
  })
  ```

### 4.2 十二大物品与装备品类详细规格

| 品类 | Java 入口 / Lua 入口 | 桥接代理基类 | 核心配置字段 | 核心回调 |
| :--- | :--- | :--- | :--- | :--- |
| **1. 近战武器** | `context.meleeWeapon(id, spec)`<br>`spd.weapon(id, spec)`（兼容旧 3 参） | `RegisteredWeapon extends MeleeWeapon` | `tier(1..5)`, `texture`, `minDmg/maxDmg/minPerLvl/maxPerLvl`, `accuracy`, `delay`, `reach`, `defenseFactor`, `strReq`, `dropWeight`, `duelistAbility(spec)`, `customActions` | `onAttackRoll`, `onDamage`, `onProc`, `onDefense`, `onEquip`, `onUnequip`, `onUpgrade`, `onAction`, `onDuelistAbility` |
| **2. 投掷/远程武器** | `context.missileWeapon(id, spec)`<br>`spd.missile(id, spec)` | `RegisteredMissile extends MissileWeapon` | `tier(1..5)`, `texture`, `minDmg/maxDmg/perLvl`, `durability`, `quantityRange`, `stickToEnemy`, `dropWeight` | `onThrow`, `onHit`, `onMiss`, `onBreak` |
| **3. 护甲** | `context.armor(id, spec)`<br>`spd.armor(id, spec)` | `RegisteredArmor extends Armor` | `tier(1..5)`, `texture`, `minDr/maxDr/drPerLvl`, `strReq`, `evasionFactor`, `stealthFactor`, `dropWeight`, `customActions` | `onDefenseProc`, `onDamageTaken`, `onTurn`, `onEquip`, `onUnequip`, `onAction` |
| **4. 药水** | `context.potion(id, spec)`<br>`spd.potion(id, spec)` | `RegisteredPotion extends Potion` | `texture`, `style`(`DRINKABLE`/`THROWABLE`/`BOTH`/`BREW`/`ELIXIR`), `harmful`, `identifiedByDefault`, `exoticId`, `alchemyEnergy`, `price`, `dropWeight`, `shopWeight`, `talentFactor` | `onDrink(ctx, hero, item)`<br>`onShatter(ctx, cell, item)` |
| **5. 卷轴** | `context.scroll(id, spec)`<br>`spd.scroll(id, spec)` | `RegisteredScroll extends Scroll` | `texture`, `identifiedByDefault`, `targeting`(`NONE`/`CELL`/`ITEM`), `itemFilter`, `exoticId`, `runestoneId`, `alchemyEnergy`, `price`, `dropWeight`, `shopWeight`, `talentFactor` | `onRead(ctx, hero, item)`<br>`onTargetCell(ctx, hero, cell, item)`<br>`onTargetItem(ctx, hero, target, item)` |
| **6. 神器** | `context.artifact(id, spec)`<br>`spd.artifact(id, spec)` | `RegisteredArtifact extends Artifact` | `texture`, `levelCap(默认10)`, `chargeCap(base, perLvl)`, `chargeRate(base, perLvl)`, `chargeOnExp`, `chargeOnKill`, `cooldown`, `unique(默认true)`, `dropWeight`, `activeAction(key, cost, time)`, `targeting`(`NONE`/`SELF`/`CELL`/`ITEM`), `itemFilter`, `customActions` | `onActivate(ctx, hero, item, target)`<br>`onPassiveTurn(ctx, hero, item)`<br>`onEquip`, `onUnequip`, `onUpgrade`, `onCursedEffect`, `statusText(item)`, `descExtra(item)` |
| **7. 法杖** | `context.wand(id, spec)`<br>`spd.wand(id, spec)` | `RegisteredWand extends Wand` | `texture`, `initialCharges`, `maxCharges`, `minDmg/maxDmg/perLvl`, `zapVfx`, `zapColor`, `collisionFlags`(`PROJECTILE`/`STOP_TARGET`/`STOP_SOLID`/`MAGIC_BOLT`), `dropWeight` | `onZap(ctx, hero, cell, wand)`<br>`onBattlemageHit(ctx, hero, target, dmg, wand)`<br>`onCursedZap` |
| **8. 戒指** | `context.ring(id, spec)`<br>`spd.ring(id, spec)` | `RegisteredRing extends Ring` | `texture`, `identifiedByDefault`, `statModifiers(perLevel)`（速度/闪避/命中/力量/充能/减伤/元素抗性/掉落/奥术等）, `dropWeight` | `onPassiveTurn`, `onMeleeDamage`, `onDamageTaken`, `onEquip`, `onUnequip` |
| **9. 食物** | `context.food(id, spec)`<br>`spd.food(id, spec)` | `RegisteredFood extends Food` | `texture`, `hungerValue`, `eatTime`, `price`, `dropWeight`, `shopWeight` | `onEat(ctx, hero, item)`（自动联动 `Talent.onFoodEaten`） |
| **10. 符石 / 炼金法术** | `context.runestone(id, spec)` / `context.spell(id, spec)`<br>`spd.runestone` / `spd.spell` | `RegisteredRunestone extends Runestone`<br>`RegisteredSpell extends Spell` | `texture`, `targeting`, `itemFilter`, `alchemyEnergy`, `price`, `dropWeight` | `onActivate(ctx, hero, cellOrItem, item)` |
| **11. 饰品（Trinket）** | `context.trinket(id, spec)`<br>`spd.trinket(id, spec)` | `RegisteredTrinket extends Trinket` | `texture`, `levelCap(默认3)`, `upgradeEnergy(base, perLvl)`, `dropWeight`（自动接入 `TrinketCatalyst` 三选一池） | `onPassiveTurn`, `onLootRolled`, `onMobSpawned`, `descExtra(item)` |
| **12. 通用道具** | `context.item(id, spec)`<br>`spd.item(id, spec)` | `RegisteredItem extends Item` | `texture`, `stackable`, `unique`, `upgradable`, `price`, `defaultAction`, `actions(list)`, `targeting` | `onAction(ctx, hero, action, item, target)`, `onPickup`, `onDrop`, `descExtra(item)` |

> **关键桥接细节**：
> - **药水/卷轴鉴定系统**：`RegisteredPotion` / `RegisteredScroll` 不强制篡改原版固定 12 色的 `ItemStatusHandler`，而是由 `ModIdentification`（存于 `Dungeon` 的 `ModDataComponent` 中）按 `contentId` 维护本局已鉴定集合；若 `identifiedByDefault = false`，未鉴定时显示自定义占位名/通用未鉴定说明，使用或用鉴定卷轴后调用 `ModIdentification.identify(id)` 全局同步。
> - **神器唯一性与双持限制**：`RegisteredArtifact.doEquip` 按 `contentId` 检查不能同时装备两个同 ID 神器（覆盖原版 `getClass()` 比较，否则两个不同 ID 的 Mod 神器会被误判为同类！）；`Generator.Category.ARTIFACT` 掉落时通过 `ModDataComponent` 记录已生成过的 Mod 神器 ID，避免重复掉落。
> - **物品初始发放升级**：`HeroStart` / `spd.grant(itemId, opts)` 解除仅限近战武器的限制，支持发放**任意原版或已注册 Mod 物品**（指定数量、等级、鉴定状态、是否放入快捷栏）。

### 4.3 附魔、护甲铭文与炼金配方

1. **附魔 (`enchantment` / `spd.enchantment`)** & **铭文 (`glyph` / `spd.glyph`)**：
   - 代理类：`RegisteredEnchantment extends Weapon.Enchantment`、`RegisteredGlyph extends Armor.Glyph`。
   - 字段：`id`, `rarity`(`COMMON`/`UNCOMMON`/`RARE`/`CURSE`), `glowColor(rgb)`, `procChance(base, perLvl)`, `weight`。
   - 回调：`onProc(ctx, attacker, defender, equipItem, damage) -> newDamage`。
   - 接入 `Weapon.Enchantment.random()` / `Armor.Glyph.random()` 与附魔石/符文笔。
2. **炼金配方 (`recipe` / `spd.recipe`)**：
   - 代理类：`RegisteredRecipe extends Recipe`，注入 `Recipe.findRecipe()` 与炼金指南。
   - **快捷简单配方**：`inputs({id, qty}...)`, `energyCost`, `output(id, qty)`（支持原版 + Mod 物品任意混搭，自动按 `contentId` 匹配而非仅按 `Class`！）。
   - **自定义动态配方**：`test(items) -> bool`, `cost(items) -> int`, `brew(ctx, items) -> itemId/spec`。

---

## 五、完整自定义角色、技能树、转职与护甲技能 API

### 5.1 破解原版枚举限制的底层架构（PC + Android AOT 通用）

为了在不依赖运行期字节码生成的前提下，实现 **无限自定义职业 + 无限自定义 4 阶技能树 + 无限自定义转职 + 无限自定义护甲技能**，底层采用以下四项统一机制：

1. **无限职业（`HeroClass` 哨兵 + ID 驱动）**：
   - 保持 `HeroClassPatch`（PC）与 `loader-android-aot`（Android）中已有的 `HeroClass.SPD_MODDED` 枚举值。
   - 在 `Hero`、`GamesInProgress.Info`、`Rankings.Record` 与 `HeroSelectScene` 挂载 `String customHeroId`。
   - 改造 `HeroSelectScene`：渲染 `[6 原版职业 + ModRuntime.heroes() 全部自定义职业]`；超出宽度时自动支持分页/水平滚动与适配立绘，不再受 7 格宽度限制。
   - `HeroArchetypes` 对外完全按 `customHeroId` 查找 `HeroSpec`；旧 `ModContext.heroArchetype(id, weaponId)` 自动转换为一个战士派生的 `HeroSpec` 保持兼容。
2. **无限自定义技能树（`Talent` 64 槽位池 + 每角色动态绑定）**：
   - 在 `HeroClassPatch`（PC）与 Android AOT 补丁中，一次性为 `Talent` 枚举扩充 **64 个通用复用槽位**：`SPD_MOD_TALENT_0` ~ `SPD_MOD_TALENT_63`（单个英雄 4 阶总共只需约 18~24 个槽位，64 个足以覆盖全树 + 蜕变卷轴 + 扩展阶数）。
   - 每个 `Hero`（及 `WndHeroInfo` 预览态）维护一张 `TalentSlotBindings`：`Map<Talent, String>`（槽位 → `qualifiedTalentId`）与反向索引。
   - **存档安全**：`Talent.storeTalentsInBundle` / `restoreTalentsFromBundle` 经 Mixin 拦截后，自定义天赋的加点**全部按 `qualifiedTalentId` 持久化**，恢复时动态重分配槽位；卸载 Mod 后保留未识别天赋点数至 `unbound`，不崩溃、不串位。
   - Mixin 拦截 `Talent.title()`、`Talent.desc(boolean)`、`Talent.icon()`、`Talent.maxPoints()`、`Talent.onTalentUpgraded()`、`TalentIcon`（支持绑定 Mod 16×16 PNG）、`TalentsPane`、`ScrollOfMetamorphosis`，统一查当前 Hero/预览上下文的 `TalentSlotBindings`。
3. **无限转职（`HeroSubClass` 哨兵 + ID 驱动）**：
   - 在 `HeroClassPatch` / Android AOT 中为 `HeroSubClass` 扩充 1 个哨兵 `SPD_MODDED`。
   - `Hero` 挂载 `String customSubClassId`。Mixin `TengusMask`、`WndUseItem`、`WndInfoSubclass`、`HeroSubClass.title()/desc()/icon()`，当玩家使用天狗面具时展示当前职业对应的自定义转职列表，选定后写入 `customSubClassId` 并自动初始化该转职的 T3 天赋槽位！
4. **无限护甲技能（`RegisteredArmorAbility extends ArmorAbility`）**：
   - 原版 `ArmorAbility` 本身就是普通类而非枚举！只需一个 `RegisteredArmorAbility` 代理类即可支持无限自定义 T4 护甲技能，Mixin `KingsCrown` 与 `ClassArmor` 完成选择界面、充能消耗、瞄准执行与 T4 天赋初始化。

### 5.2 职业 / 天赋 / 转职 / 护甲技能 API 契约

#### 1. 独立天赋注册（`talent` / `spd.talent`）

支持被自定义职业引用，也支持注入到原版职业：

```lua
-- Lua 示例：定义一个带主动触发和被动加成的天赋
spd.talent("star_surge", {
    tier = 1,             -- 1 | 2 | 3 | 4
    max_points = 2,       -- 1..4
    icon = "textures/talents/star_surge.png", -- 16x16 PNG 或原版图标名
    -- 可选动态描述（也可纯靠 lang/*.properties 的 <id>.name / <id>.desc）
    on_upgrade = function(ctx, hero, points)
        hero:add_shield(points * 4)
    end,
    on_food_eaten = function(ctx, hero, points, food)
        hero:apply_buff("my_mod:starlight_aura", { duration = 4 * points })
    end,
    on_melee_attack = function(ctx, hero, target, damage, points)
        if hero:has_buff("my_mod:starlight_aura") then
            return damage + points * 2
        end
    end,
    -- 可选其他钩子：on_potion_used, on_scroll_used, on_item_identified,
    -- on_damage_taken, on_kill, on_turn, on_wand_zap, on_artifact_used
})
```

- **主动技能型天赋**：支持附加 `active_skill = { icon = ..., cooldown = ..., targeting = "cell", on_cast = function(ctx, hero, target, points) ... end }`，点出天赋后自动出现在游戏内右侧 `ActionIndicator` 技能栏！
- **向原版职业注入/替换天赋**：
  - Java: `context.injectTalent("vanilla:warrior", 1, context.id("star_surge"))` / `context.replaceTalent("vanilla:mage", "vanilla:backup_barrier", context.id("star_surge"))`
  - Lua: `spd.inject_talent("vanilla:warrior", 1, "star_surge")` / `spd.replace_talent(...)`

#### 2. 转职注册（`subclass` / `spd.subclass`）

- 字段：`id`, `icon(png)`, `tier3_talents(list of 3 talentIds)`
- 回调：`on_choose(ctx, hero)`, `on_turn`, `on_melee_attack`, `on_damage_taken`, `on_kill`, `active_skill`（可选专属主动技，如刺客暗杀/武僧气功）

#### 3. 护甲技能注册（`armor_ability` / `spd.armor_ability`）

- 字段：`id`, `icon(png)`, `charge_cost(默认35)`, `targeting`(`none`/`self`/`cell`), `tier4_talents(list of 3 talentIds)`
- 回调：`on_activate(ctx, hero, targetCell)`

#### 4. 完整角色注册（`hero` / `spd.hero`）

```lua
-- Lua 示例：定义一个带完整自定义技能树、转职、护甲技能与初始装备的新角色
spd.hero("stargazer", {
    base = "mage", -- 兜底外观/默认对话语音基类（warrior|mage|rogue|huntress|duelist|cleric）
    spritesheet = "textures/heroes/stargazer.png", -- 可选：SPD 英雄精灵图格式
    splash = "textures/heroes/stargazer_splash.png", -- 可选：选人界面立绘
    avatar = "textures/heroes/stargazer_avatar.png", -- 可选：头像
    color = 0x77aaff,
    stats = {
        base_hp = 18, hp_per_level = 5,
        base_str = 10, attack_skill = 10, defense_skill = 5,
        speed = 1.0, view_distance = 8
    },
    kit = {
        weapon = { id = "my_mod:star_staff", identified = true },
        armor = { id = "vanilla:cloth_armor", identified = true },
        artifact = { id = "my_mod:astral_compass", identified = true, quickslot = 0 },
        items = {
            { id = "my_mod:starlight_elixir", quantity = 2, quickslot = 1 },
            { id = "vanilla:food_ration", quantity = 1 }
        },
        identified = { "my_mod:starlight_elixir", "vanilla:scroll_magic_mapping" }
    },
    talents = {
        tier1 = { "star_surge", "astral_intuition", "vanilla:lingering_magic", "star_barrier" },
        tier2 = { "cosmic_meal", "star_step", "celestial_sight", "mana_echo", "gravity_pull" },
        tier3 = { "eclipse_focus", "astral_resonance" }
    },
    subclasses = { "astronomer", "voidwalker" },
    armor_abilities = { "meteor_shower", "starlight_cloak", "astral_warp" },
    on_init = function(ctx, hero) end,
    on_level_up = function(ctx, hero) end,
    on_turn = function(ctx, hero) end
})
```

---

## 六、快捷添加楼层、房间、陷阱、植物与气体 API

### 6.1 楼层 / 新章节 / 分支区域注册（`floor` / `spd.floor`）

支持 **三类核心场景**，全部通过统一 `FloorSpec` / `spd.floor` 完成，底层由固定代理类 `RegisteredLevel extends RegularLevel` + `DungeonMixin`（拦截 `Dungeon.newLevel()`、`Dungeon.bossLevel()`、`Dungeon.seedForDepth()`、`Level.tilesTex()`、`Level.waterTex()`、`Level.playLevelMusic()`）承载：

1. **扩展新主线章节**（例如 `depth = 27..31, branch = 0`）：
   - 自动扩展 `Dungeon.newLevel()` 与深度种子计算（修正原版 `30 * branch` 假设，改为兼容 `depth <= 100`）；
   - 可配置 `connect_after_depth = 26`（自动在 26 层生成通往 27 层的下楼通道，或允许护符后继续深入无尽/隐藏章节）。
2. **新增独立分支区域**（例如 `branch = 2, depth = 6..8` 或 `branch_id = "my_mod:library"` 自动分配稳定分支号）：
   - 通过 `entry_portal` 配置在指定主线层（如第 7 层）自动生成一个特殊房间/传送楼梯进入该分支，支持多层推进和返回原主线层！
3. **覆写/替换原版楼层**（如 `depth = 5, branch = 0, replace = true` 或按概率替换某普通层）。

#### 声明式配置 + 程序化画笔（`LevelEditor`）

```lua
spd.floor("astral_sanctum", {
    -- 路由：主线扩展、独立分支或替换现有层
    branch = "my_mod:astral", -- 字符串分支名自动映射稳定 branch ID（>= 2），也可用 0 表示主线
    depths = { 1, 2, 3 },     -- 分支内 1~3 层；或主线 depths = { 27, 28, 29, 30 }
    entry = { from_depth = 12, from_branch = 0, room = "special" }, -- 在第 12 层自动生成入口房间
    base_theme = "city",      -- 继承视觉/装饰基类：sewer|prison|caves|city|halls|mining|vault
    tiles_texture = "textures/levels/astral_tiles.png", -- 可选自定义地块图集
    water_texture = "textures/levels/astral_water.png", -- 可选自定义水贴图
    music = "audio/astral_theme.ogg",                   -- 可选自定义 BGM
    builder = "loop",         -- loop | line | branches | arena | custom
    size = { standard_rooms = { 6, 9 }, special_rooms = { 2, 3 }, secret_rooms = { 1, 2 } },
    feelings = { none = 60, chasm = 15, water = 15, dark = 10 },
    mob_limit = 10,
    respawn_cooldown = 40,
    mobs = {
        { id = "my_mod:star_wisp", weight = 50 },
        { id = "my_mod:astral_golem", weight = 30 },
        { id = "vanilla:warlock", weight = 20 }
    },
    traps = { { id = "my_mod:gravity_trap", weight = 40 }, { id = "vanilla:flashing_trap", weight = 20 } },
    plants = { { id = "my_mod:moonbloom", weight = 30 } },
    guaranteed_loot = { { id = "my_mod:starlight_elixir", count = 1 } },
    -- 可选：一键 Boss 层支持（例如 depth == 3 时开启）
    boss = {
        enabled_depths = { 3 },
        mob = "my_mod:astral_warden",
        seal_on_enter = true,
        unseal_on_boss_death = true
    },
    -- 可选高阶回调：用 LevelEditor 自由雕琢地形与布置
    on_build_map = function(ctx, editor)
        -- 若返回 true 则跳过默认 RegularLevel 生成；返回 nil/false 则在标准生成后追加修饰
        return false
    end,
    on_populate = function(ctx, editor)
        -- 额外放怪/放宝箱/放 NPC
    end,
    on_enter = function(ctx, hero) end,
    on_exit = function(ctx, hero) end
})
```

#### `LevelEditor` 便捷地形原语（Java & Lua 共用）
- `resize(w, h)`、`fill(terrainId)`、`rect(x, y, w, h, terrainId)`、`border(x, y, w, h, terrainId)`、`circle(cx, cy, r, terrainId)`、`line(x1, y1, x2, y2, terrainId)`
- `setTerrain(cell, terrainId)`、`terrain(cell)`、`randomPassableCell()`、`randomEmptyCell()`
- `setEntrance(cell)`、`setExit(cell)`、`addTransition(cell, targetDepth, targetBranch, transitionType)`
- `spawnMob(mobId, cell, opts)`、`dropItem(itemId, cell, opts)`、`placeChest(cell, itemId, locked)`、`placeTrap(trapId, cell, visible)`、`placePlant(plantId, cell)`、`placeNpc(npcId, cell)`

### 6.2 自定义房间、陷阱、植物与气体

1. **自定义房间 (`room` / `spd.room`)**：
   - `kind`: `STANDARD` / `SPECIAL` / `SECRET`
   - `min_width`, `max_width`, `min_height`, `max_height`, `depths = { first, last }`, `weight`, `unique_per_run`
   - `on_paint(ctx, room)`：`room` 提供局部坐标画笔（`w()`, `h()`, `fill`, `rect`, `set`, `center()`, `doors()`, `drop`, `spawn`, `trap`, `plant`），自动接入原版 `RegularLevel` 房间列表与门连接！
2. **自定义陷阱 (`trap` / `spd.trap`)**：
   - 代理：`RegisteredTrap extends Trap`
   - `color`, `shape`（或自定义 PNG）, `visible`, `searchable`, `depths`, `weight`
   - `on_trigger(ctx, cell, actor)`
3. **自定义植物与种子 (`plant` / `spd.plant`)**：
   - 代理：`RegisteredPlant extends Plant` + `RegisteredSeed extends Plant.Seed`
   - `plant_texture`, `seed_texture`, `drop_weight`, `alchemy_potion`（3 颗同种种子合成该药水）
   - `on_trigger(ctx, cell, actor)`
4. **自定义气体/区域效应 (`blob` / `spd.blob`)**：
   - 代理：`RegisteredBlob extends Blob`（按 `contentId` 分桶共存，避免不同 Mod 气体互相覆盖）
   - `color`, `particle_style`, `decay`, `on_cell_turn(ctx, cell, volume, actor)`

---

## 七、怪物、Boss、NPC、Buff 与系统扩展 API

### 7.1 增强怪物与 Boss（`mob` / `spd.mob`）

在保留旧 `mob(id, hp, acc, def, min, max)` 兼容的基础上，新增完整 Spec：
- **外观**：`sprite = { texture = "textures/mobs/wisp.png", width = 16, height = 16, fps = 8, idle = {0,1,2,1}, run = {3,4,5,6}, attack = {7,8,9}, die = {10,11,12} }`（或 `base_sprite = "vanilla:wraith", tint = 0x88ccff`）
- **数值与特性**：`hp`, `accuracy`, `evasion`, `dr_min`, `dr_max`, `dmg_min`, `dmg_max`, `exp`, `max_lvl`, `attack_delay`, `speed`, `view_distance`, `flying`, `ranged = { range = 6, vfx = "magic_bolt", color = 0x88ccff }`
- **属性标签与抗性**：`properties`（`boss`/`miniboss`/`undead`/`demonic`/`inorganic`/`immovable`/`fiery`/`icy`/`electric`/`acidic`）、`immunities`（Buff/Blob/伤害类型 ID 列表）、`resistances`
- **掉落**：`loot = { { id = "my_mod:starlight_elixir", chance = 0.25 }, ... }`、`guaranteed_loot`
- **行为回调**：`on_spawn`, `on_turn`, `on_attack`, `on_zap`, `on_damage_taken`, `on_death`, `can_attack`
- **Boss 阶段支持**：`boss_phases = { { hp_ratio = 0.5, on_enter = function(ctx, self) ... end } }`，自动接入 `BossHealthBar` 与楼层封锁。

Java 使用 `context.mob(localId, MobSpec.builder(hp, accuracy, evasion, minDamage, maxDamage)...build())`；Lua 使用 `spd.mob(localId, spec)`，两种语言都继续支持旧版的数值构造形式。`SpriteSpec` 是独立类型，由怪物和 NPC 共用；精灵表帧号从 0 开始，按从左到右、从上到下排列。

- `on_spawn(ctx, self)` 在首次行动或伤害处理前至多触发一次；`on_turn(ctx, self)` 每次行动前触发。`on_attack(ctx, self, target)` 和 `on_zap(ctx, self, target)` 分别在近战、远程攻击结算后触发。`can_attack(ctx, self, target)` 返回 `true` 才允许已满足引擎攻击条件的目标。
- `on_damage_taken(ctx, self, hp_lost)` 接收实际损失的生命值，`on_death(ctx, self)` 在死亡结算后触发。Boss 阶段按阈值从高到低触发，仅在 Boss 存活时进入，每阶段只触发一次并随存档保存。
- `guaranteed_loot = { "vanilla:gold", "my_mod:quest_item" }` 不受等级差限制；`loot` 和 `spd.mob_loot` 的条目独立抽取，遵守原版怪物掉落的等级限制。`spd.mob_loot` 同样支持原版怪物 ID。

### 7.2 友善 NPC 与自定义商店（`npc` / `spd.npc`）

- 代理：`RegisteredNpc extends NPC`
- 配置：`sprite`, `spawn = { depth, branch, room_kind }`, `invulnerable(默认true)`, `quest_id`
- 回调：`on_interact(ctx, hero, npc)` —— 可直接调用 `ctx.world.options(...)` / `ctx.world.message(...)` / `ctx.world.open_shop(...)` / `hero:give_item(...)` 实现多步支线任务与特色商人！

### 7.3 增强 Buff（`buff` / `spd.buff`）

在保留旧 `buff(id, duration, protection)` 兼容的基础上，新增完整 Spec：
- `type`: `positive` / `negative` / `neutral`
- `kind`: `timed`（计时） / `persistent`（永久直到手动移除） / `shield`（吸收护盾） / `counter`（叠层）
- `icon`: 自定义 PNG 或原版 `BuffIndicator` 名称；`tint`: RGB 颜色；`icon_text(buff)`（角标数字）
- `stack_mode`: `refresh` / `extend` / `stack` / `max`；`max_stacks`
- **声明式属性修正 (`modifiers`)**：`speed_mult`, `attack_mult`, `defense_mult`, `damage_mult`, `damage_taken_mult`, `flat_protection`, `view_bonus`, `invisible`, `flying`, `paralyzed`, `rooted`
- **回调**：`on_attach`, `on_detach`, `on_turn`, `on_melee_attack`, `on_damage_taken`, `on_death`（返回 `true` 可实现免死/复活效果！）

`spd.buff(id, spec)` 使用单个目标、单个 ID 对应一个效果实例；Java 对应 `context.buff(id, BuffSpec.builder()…build())`。`duration` 用于 `timed`，`power` 是 `shield` 的吸收量（也可在施加时覆盖）；`persistent` 和 `counter` 不计时，护盾耗尽时移除。`refresh` 替换时长，`extend` 累加时长，`stack` 累加层数且保留较长时长，`max` 保留较大的层数和时长。层数受 `max_stacks` 限制；倍率逐层相乘，固定保护和视野加成逐层叠加。旧三参数写法保留取较长时长及每次近战减伤行为。

生命周期回调接收 `(ctx, buff)`；伤害回调接收 `(ctx, buff, other_actor, damage)`，可返回新的非负伤害值；`on_death(ctx, buff, source_actor)` 返回 `true` 时取消死亡，回调可通过 `ctx.actor` 回复生命值。非角色伤害来源的 `other_actor` / `source_actor` 为 `nil`。读档恢复剩余时长、层数、护盾吸收量与状态，不重新调用 `on_attach`。

### 7.4 掉落池、商店、挑战、徽章与游戏内主动技能栏

1. **掉落池与商店编辑**：
   - `context.addLoot(poolCategory, itemId, weight)` / `spd.loot_add(category, itemId, weight)`
     - 支持全部池：`wep_t1..t5`, `armor`, `mis_t1..t5`, `potion`, `scroll`, `wand`, `ring`, `artifact`, `seed`, `stone`, `food`, `trinket`
   - `context.addShopItem(chapter, itemId, chance, price)` / `spd.shop_add(...)`
   - `context.addMobLoot(mobId, itemId, chance)` / `spd.mob_loot(...)`
2. **自定义挑战 (`challenge` / `spd.challenge`)**：
   - 使用 `context.challenge(localId, spec)` / `spd.challenge(localId, {name, desc, icon})` 注册。`icon` 为可选的 Mod 内 PNG 路径。原版挑战窗口合并显示 Mod 条目；设置独立持久化，普通单机开局时将已选条目快照到存档，不占原版 32 位掩码。用 `world.isChallengeActive(id)` 查询本局快照（Lua：`world:has_challenge(id)`）。
3. **自定义徽章 (`badge` / `spd.badge`)**：
   - 使用 `context.badge(localId, spec)` / `spd.badge(localId, {name, desc, icon, tier})` 注册，`tier` 默认为 `1`。`world.unlockBadge(id)`（Lua：`world:unlock_badge(id)`）首次解锁时播放原版徽章提示并记录全局进度；在原版日志的徽章页面中选择「Mod badges」查看，不计入原版徽章统计。
4. **游戏内快捷主动技能 (`activeSkill` / `spd.active_skill`)**：
   - 可独立注册或绑定到天赋/转职/职业，通过 `ActionIndicator` 展示自定义像素图标与冷却/充能数字，支持即时释放或拉起选格/选物瞄准。

---

## 八、完整事件总线（Java & Lua 双端统一）

新增并开放给 **Java (`context.on(Events.Xxx.class, priority, handler)`)** 与 **Lua (`spd.on("event_name", handler, priority)`)**。所有带“可取消/可改值”标记的事件均按高优先级先执行。

| 分组 | 事件名（Java `Events.*` / Lua 字符串） | 关键载荷 | 可取消/改值 |
| :--- | :--- | :--- | :--- |
| **生命周期** | `GameInit` / `"game_init"` | — | 否 |
| | `DungeonReady` / `"dungeon_ready"` | `restored, depth, hero, dungeonData, heroData` | 否 |
| | `LevelReady` / `"level_ready"` | `depth, branch, levelId, restored, levelData` | 否 |
| | `LevelTransition` / `"level_transition"` | `hero, fromDepth, fromBranch, toDepth, toBranch` | 可取消 / 改目的地 |
| | `SceneCreated` / `"scene_created"` | `sceneName` | 否 |
| **回合与成长** | `ActorTurn` / `"actor_turn"` | `kind, time, actor, contentId` | 否 |
| | `HeroMove` / `"hero_move"` | `hero, fromCell, toCell` | 可取消 |
| | `HeroLevelUp` / `"hero_level_up"` | `hero, newLevel` | 否 |
| | `TalentUpgraded` / `"talent_upgraded"` | `hero, talentId, newPoints` | 否 |
| | `SubclassChosen` / `"subclass_chosen"` | `hero, subClassId` | 否 |
| | `ArmorAbilityChosen` / `"armor_ability_chosen"` | `hero, abilityId` | 否 |
| **战斗** | `AttackRoll` / `"attack_roll"` | `attacker, defender, weaponId, accuracy, evasion` | 可改命中率/强制命中或闪避 |
| | `MeleeDamage` / `"melee_damage"` | `attacker, defender, weaponId, damage` | 可改伤害 / 可取消 |
| | `RangedDamage` / `"ranged_damage"` | `attacker, defender, itemId, damage` | 可改伤害 / 可取消 |
| | `MagicDamage` / `"magic_damage"` | `attacker, defender, sourceId, damage` | 可改伤害 / 可取消 |
| | `DamageTaken` / `"damage_taken"` | `target, source, damageType, damage` | 可改最终伤害 / 可取消 |
| | `CharHeal` / `"char_heal"` | `actor, amount` | 可改治疗量 / 可取消 |
| | `CharDeath` / `"char_death"` | `victim, killer, cause` | 可取消（用于免死/复活） |
| | `BuffApplied` / `"buff_applied"` | `actor, buffId, duration` | 可改时长 / 可取消 |
| | `BuffRemoved` / `"buff_removed"` | `actor, buffId` | 否 |
| **物品与交互** | `ItemPickedUp` / `"item_picked_up"` | `hero, item, cell` | 可取消 |
| | `ItemDropped` / `"item_dropped"` | `hero, item, cell` | 否 |
| | `ItemEquipped` / `"item_equipped"` | `hero, item` | 可取消 |
| | `ItemUnequipped` / `"item_unequipped"` | `hero, item` | 可取消 |
| | `ItemUsed` / `"item_used"` | `hero, item, action` | 可取消 |
| | `ItemUpgraded` / `"item_upgraded"` | `hero, item, newLevel` | 否 |
| | `ItemIdentified` / `"item_identified"` | `hero, item` | 否 |
| | `ItemCrafted` / `"item_crafted"` | `hero, inputs, output` | 否 |
| | `ShopBuy` / `"shop_buy"` | `hero, item, price` | 可改价格 / 可取消 |
| **地牢与探索** | `LootRolled` / `"loot_rolled"` | `category, tier, itemId` | 可替换产出 ID |
| | `MobRolled` / `"mob_rolled"` | `depth, branch, mobId` | 可替换生成怪物 ID |
| | `MobSpawned` / `"mob_spawned"` | `mob, cell` | 否 |
| | `TrapTriggered` / `"trap_triggered"` | `trapId, cell, actor` | 可取消 |
| | `PlantTriggered` / `"plant_triggered"` | `plantId, cell, actor` | 可取消 |
| | `SearchUsed` / `"search_used"` | `hero, cell, radius` | 否 |

> **性能保护**：事件分发继续保持现有 `events.hasListeners(type)` 零开销早退机制；未订阅的事件不构造包装对象，不进入 Lua VM。

---

## 九、Lua 运行时与沙箱同步升级要点（`mod-lua` + `devkit/lua/spd.lua`）

1. **Cobalt 沙箱配额微调**：
   - 随着 Mod 规模增大（多物品 + 角色技能树 + 楼层生成），将入口脚本上限调整为 `SOURCE_BYTES = 256 KiB`、`ENTRY_INSTRUCTIONS = 500_000`、`MAX_CALLS = 2048`；地图生成回调（`on_build_map`/`on_populate`）给独立配额 `MAP_INSTRUCTIONS = 200_000`，单次游戏事件回调保持 `CALLBACK_INSTRUCTIONS = 30_000`，仍严禁 `os`/`io`/反射/任意模块加载。
2. **多文件 Lua 模块支持（可选加分项）**：
   - 在沙箱内提供受限 `spd.include("scripts/talents.lua")`（只允许读取本 Mod 包内 `.lua` 文件，防止路径穿越，计入总字节数与指令配额），解决大型内容 Mod 把所有代码塞在单个 `main.lua` 的痛点！
3. **热重载（Hot Reload）增强**：
   - 将 `ScriptRuntime.Program` 中的回调表按 `(kind, localId, hookName)` 统一管理；修改任意 `on_drink`/`on_read`/`on_activate`/`on_turn`/`on_build_map`/事件监听函数后，热重载实时替换函数指针，不破坏已有存档实体。
   - 若仅修改贴图、音频、翻译文本、回调实现，直接就地热生效；若增删内容 ID 声明，保持现有提示需重启（或在主菜单空闲时走 `replaceMods` 立即生效）。
4. **LuaLS 类型提示同步**：
   - 完整更新 `devkit/lua/spd.lua`，为所有新增 `spd.*` 方法、`ctx`、`World`、`HeroHandle`、`ActorHandle`、`ItemHandle`、`LevelEditor`、`Spd*Spec` 表结构补充 `---@class` 与 `---@param` 注释。

---

## 十、关键 Mixin / ASM 织入点清单（供实现者核对）

| 涉及子系统 | 目标原版类 | 织入目的与注意点 |
| :--- | :--- | :--- |
| **动态图集与图标** | `ItemSprite`, `BuffIndicator`, `TalentIcon`, `TextureCache` | 统一查 `SpriteRegistry`；`ItemSprite` 恢复原版纹理切换防污染 |
| **全品类掉落池** | `Generator` | 在 `random(Category)` / `randomUsingDefaults(Category)` 按权重混入 Mod 物品，**每日挑战保持原版 RNG 序列不变** |
| **鉴定与图鉴** | `Item`, `Potion`, `Scroll`, `ScrollOfIdentify`, `StoneOfIntuition`, `WndJournal` | 接入 `ModIdentification` 与 `ModJournal`（扩展物品、药水、卷轴、神器、饰品、怪物图鉴页签） |
| **神器与装备槽** | `Artifact`, `Belongings`, `Hero`, `Armor`, `Ring`, `Wand` | `Artifact.doEquip` 按 `contentId` 判重；统一注入声明式 `StatModifiers` 与装备/回合钩子 |
| **炼金系统** | `Recipe`, `AlchemyScene`, `WndAlchemy` | `Recipe.findRecipe` 优先匹配 `RegisteredRecipe`，按 `contentId` 校验原料 |
| **多职业与技能树** | `HeroClassPatch`(ASM), `HeroClass`, `HeroSubClass`, `Talent`, `Hero`, `HeroSelectScene`, `WndHeroInfo`, `TalentsPane`, `TengusMask`, `KingsCrown`, `ClassArmor`, `GamesInProgress`, `Rankings`, `ScrollOfMetamorphosis` | PC 与 Android AOT 共享同一份 ASM 补丁逻辑；`Talent` 扩充 64 槽位池；存档永远按 `qualifiedId` 读写 |
| **楼层与房间** | `Dungeon`, `RegularLevel`, `Level`, `InterlevelScene`, `Trap`, `Plant`, `Blob`, `BossHealthBar` | 拦截 `Dungeon.newLevel()` / `bossLevel()` / `seedForDepth()`；`RegularLevel.initRooms()` 注入自定义房间；`RegisteredLevel` 支持自定义图集与音乐 |
| **怪物、NPC 与商店** | `Mob`, `Bestiary`, `Shopkeeper`, `WndTradeItem`, `CharSprite` | 支持自定义 `RegisteredCharSprite`（动态帧表）、自定义怪物掉落与商店货架扩展 |
| **战斗与事件** | `Char`, `Hero`, `Actor`, `Heap`, `Food`, `Buff` | 挂载全量 `Events.*` 触发点，未订阅时严格零分配早退 |
| **挑战与徽章** | `WndChallenges`, `Badges`, `Dungeon` | 将自定义挑战集存入 `ModDataComponent`；自定义徽章支持弹窗与持久化 |
| **主动技能栏** | `ActionIndicator` | 接入 `ActiveSkillSpec`，无冲突共存于原版技能按钮 |
| **存档与联机** | `Bundle`, `ContentBundles`, `LuaRoomPacks`, `MirrorBundles` | 所有新代理类注册进 `ContentBundles.proxyType`；联机房间自动下发全部 Mod 纹理与基础描述 |

---

## 十一、分阶段实施路线与验收标准（Milestones）

为保证每一步都能独立编译、通过 Mixin Audit、PC/Android 双端运行且不破坏现有联机与单机功能，建议按 **6 个里程碑** 顺序交付：

### Milestone 1：基础设施、句柄层与全量事件总线
- **内容**：
  - 实现 `VanillaIds` 双向映射表、`SpriteRegistry` 统一动态图标/精灵管理、增强版 `ModData`/`ModState`；
  - 实现 `ActionContext`、`World`、`ActorHandle`、`HeroHandle`、`ItemHandle`、`BuffHandle`、`Targeting`；
  - 实现全量 `Events.*`（约 30 个事件）与 Lua `spd.on` + `spd.include`；
  - 扩展 `HeroStart` / `spd.grant` 支持任意原版/Mod 物品；升级 `ContentBundles` 通用代理路由。
- **验收**：单元测试覆盖句柄读写与事件取消/优先级；旧示例 `api-demo`/`hero-demo`/`lua-demo` 零修改通过；Mixin Audit 与 Android AOT 构建绿灯。

### Milestone 2：消耗品、神器与全品类装备 + 炼金系统
- **内容**：
  - 增强 `meleeWeapon`（含决斗家技能），新增 `missileWeapon`、`armor`、`potion`、`scroll`、`artifact`、`wand`、`ring`、`food`、`runestone`、`spell`、`trinket`、`item`、`enchantment`、`glyph`、`recipe`；
  - 接入 `Generator` 全池、`ModIdentification`、`ModJournal`、`Shopkeeper` 商店货架与 `AlchemyScene`；
  - 同步暴露全部 Lua `spd.*` 注册接口并支持回调热更新。
- **验收**：编写综合验证 Mod（含 1 药水、1 卷轴、1 主动神器、1 法杖、1 戒指、1 护甲、1 炼金配方），验证掉落、鉴定、主动释放、炼金合成、**保存→卸载 Mod→续档重存→重装 Mod 恢复**完整闭环，PC 与 Android 双端通过。

### Milestone 3：完整自定义角色、4 阶技能树、转职与护甲技能
- **内容**：
  - 升级 `HeroClassPatch`（PC）与 Android AOT 补丁：`HeroClass.SPD_MODDED` 多 ID 支持、`HeroSubClass.SPD_MODDED`、`Talent` 64 槽位池；
  - 实现 `HeroSpec`、`TalentSpec`（含主动技能型天赋 + 注入/替换原版职业天赋）、`SubclassSpec`、`ArmorAbilitySpec`；
  - 改造 `HeroSelectScene`（多职业滚动/分页）、`TalentsPane`、`WndHeroInfo`、`TengusMask`、`KingsCrown`、`ScrollOfMetamorphosis`；
  - 同步暴露给 Lua（`spd.hero`/`spd.talent`/`spd.subclass`/`spd.armor_ability`/`spd.inject_talent`）。
- **验收**：同时安装 2 个自定义职业 Mod（一个 Java、一个 Lua），各自拥有完整自定义 T1~T4 技能树、2 个转职、3 个护甲技能与自定义贴图；验收选人、加点、触发天赋、戴面具转职、戴王冠选护甲技能、蜕变卷轴、存档卸载重装恢复。

### Milestone 4：快捷楼层、分支区域、房间、陷阱、植物与气体
- **内容**：
  - 实现 `FloorSpec` / `RegisteredLevel` / `LevelEditor`（支持主线扩展 >26 层、独立分支 `branch >= 2`、楼层替换、一键 Boss 层、自定义地块/水贴图与 BGM）；
  - 实现 `RoomSpec`（Standard/Special/Secret）、`TrapSpec`、`PlantSpec`（含种子与炼金关联）、`BlobSpec`；
  - 同步暴露给 Lua（`spd.floor`/`spd.room`/`spd.trap`/`spd.plant`/`spd.blob`）。
- **验收**：示例 Mod 新增 1 个 2 层独立分支（含自定义房间、自定义陷阱、自定义植物、第 2 层自定义 Boss 封门与解锁）+ 1 个 27 层主线扩展层；验证进入、战斗、离开返回原层与存读档。

### Milestone 5：增强怪物/Boss、友善 NPC、增强 Buff 与挑战/徽章
- **内容**：
  - 增强 `MobSpec`（自定义多帧精灵表、远程攻击、属性标签、抗性、Boss 多阶段与血条）与 `BuffSpec`（自定义图标、叠层、声明式属性修正、免死回调）；
  - 实现 `NpcSpec`（自定义对话、任务与商店）、`ChallengeSpec`、`BadgeSpec`、`ActiveSkillSpec`；
  - 同步暴露给 Lua（`spd.mob`/`spd.npc`/`spd.buff`/`spd.challenge`/`spd.badge`/`spd.active_skill`）。
- **验收**：验证多帧精灵怪物远程施法、Boss 转阶段、NPC 对话发任务与开商店、自定义挑战开关生效、自定义徽章解锁弹出。

### Milestone 6：联机同步适配、Devkit 文档与综合示例
- **内容**：
  - 扩展 `LuaRoomPacks` 与 `MirrorBundles`，使联机房间能正确下发与渲染所有新增 Lua 内容贴图（药水/卷轴/神器/护甲/自定义图标/怪物精灵等）；
  - 完整更新 `devkit/lua/spd.lua`、`devkit/README.md` 与 `schemas/spd.mod.schema.json`；
  - 新增综合示例 Mod `example-mods/content-showcase`（Lua + Java 各一份），覆盖药水、卷轴、神器、新楼层、带技能树的新角色、NPC、炼金配方与自定义挑战；
  - 全量回归：`./gradlew test`、`bash tools/mixin-audit.sh`、`python3 tools/smoke_pc.py`、`:loader-android-aot:assembleKernel`、`bash mod-multiplayer/probe_late_floors.sh`。
