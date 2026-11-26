---@meta

---State local to a weapon, monster or buff. Values load as strings. A callback
---may write strings, finite numbers or booleans; the host persists them as
---strings. Assign nil to remove a key. Use tonumber to recover a number.
---@alias SpdState table<string, string|number|boolean|nil>
---Return an integer from 0 to 1000000, or nil (keep base damage).
---@alias SpdDamageCallback fun(base: integer, state: SpdState): integer|nil
---Unsupported Java arguments appear as nil. Return nil or an incompatible
---value to keep the original. Objects and arrays are never passed to Lua.
---@alias SpdScalar boolean|number|string
---@alias SpdReturnHook fun(original: SpdScalar|nil, ...: SpdScalar|nil): SpdScalar|nil

---Declarations may only be called during entry-script execution.
---This file is for LuaLS only; do not install or execute it as a mod.
spd = {}

---Declare a melee weapon with a spec or the legacy tier/PNG arguments.
---@overload fun(id: string, spec: SpdWeaponSpec)
---@param id string
---@param tier integer
---@param png string
function spd.weapon(id, tier, png) end

---Declare an enemy with a spec or legacy stats. Damage range is inclusive.
---@overload fun(id: string, spec: SpdMobSpec)
---@param id string
---@param health integer
---@param accuracy integer
---@param defense integer
---@param min_damage integer
---@param max_damage integer
function spd.mob(id, health, accuracy, defense, min_damage, max_damage) end

---Declare a buff with a spec or legacy duration and flat melee protection.
---@overload fun(id: string, spec: SpdBuffSpec)
---@param id string
---@param duration number  Positive finite duration in actor time.
---@param protection integer
function spd.buff(id, duration, protection) end

---Add a declared weapon to its tier's loot pool. Vanilla weight is 100.
---@param id string
---@param weight integer
function spd.weapon_drop(id, weight) end

---Add a declared enemy to the normal spawn pool at inclusive depths 1–26.
---@param id string
---@param first_depth integer
---@param last_depth integer
---@param weight integer
function spd.mob_spawn(id, first_depth, last_depth, weight) end

---Give an item to each new hero; it is not automatically equipped.
---@param id string Local or qualified, including vanilla items.
---@param opts? SpdItemOptions
function spd.grant(id, opts) end

---Add UTF-8 translations; keys are local, e.g. "blade.name" and "blade.desc".
---@param language string
---@param properties_path string
function spd.messages(language, properties_path) end

---Replace a vanilla PNG, properties file, OGG, MP3 or WAV with the same type.
---@param game_path string
---@param mod_path string
function spd.overlay(game_path, mod_path) end

---@param id string
---@param handler SpdDamageCallback
function spd.weapon_damage(id, handler) end

---@param id string
---@param handler SpdDamageCallback
function spd.mob_damage(id, handler) end

---@param id string
---@param handler SpdDamageCallback
function spd.buff_damage(id, handler) end

---Bind a legacy PC startup return hook from `lua_hooks` in spd.mod.json. Use hook_method for portable live hooks.
---@param id string
---@param handler SpdReturnHook
function spd.hook(id, handler) end

---@class SpdHookContext Valid only inside its `before` callback. Arguments are indexed from 1, not including self.
---@field cancel fun(self: SpdHookContext, value?: any) Skip the Java body and after callbacks. Match the Java return type.
---@field get fun(self: SpdHookContext, index: integer):any Read the current argument, including earlier edits.
---@field set fun(self: SpdHookContext, index: integer, value: any) Replace one argument with a compatible Java value.

---@alias SpdMethodBefore fun(self: SpdJavaRef|nil, ctx: SpdHookContext, ...: any)
---@alias SpdMethodAfter fun(self: SpdJavaRef|nil, original: any, ...: any):any

---@class SpdHookCallbacks
---@field before? SpdMethodBefore
---@field after? SpdMethodAfter

---@class SpdMethodHook
---@field id integer Build-local method ID. Do not persist it.
---@field close fun(self?: SpdMethodHook) Unbind this listener; idempotent. Reload/unload also unbinds it.

---Intercept an indexed Java method on PC and Android. Omit the descriptor only for an unambiguous name
---on the declaring class. Static methods pass nil as self. `after` sees the effective arguments and runs
---on normal return only. No Lua return values keep the current result; `return nil` replaces a reference
---result with null. Room authority runs only hooks from host_only and both_required mods; client_only
---hooks run locally, never on the authority or during mirror restore. See SpdLuaMultiplayer.
---@overload fun(class_name: string, method_name: string, callbacks: SpdHookCallbacks):SpdMethodHook
---@overload fun(class_name: string, method_name: string, descriptor: string|nil, callbacks: SpdHookCallbacks):SpdMethodHook
---@overload fun(class_name: string, method_name: string, before: SpdMethodBefore):SpdMethodHook
---@overload fun(class_name: string, method_name: string, before: SpdMethodBefore, after: SpdMethodAfter):SpdMethodHook
---@param class_name string Java binary name or JVM internal name.
---@param method_name string Method declared on class_name.
---@param descriptor string|nil JVM descriptor, e.g. '(I)Z'.
---@param before SpdMethodBefore|nil
---@param after? SpdMethodAfter
---@return SpdMethodHook
function spd.hook_method(class_name, method_name, descriptor, before, after) end

---@class SpdLuaClass
---@field id string Qualified ID, e.g. 'shadow_knife:knife'. Item classes can be used with spd.grant, loot and other item factories accepting an ID.
---@field new fun(...: any):SpdJavaRef Pass Java constructor arguments. Only callable after the revision is active.

---@alias SpdLuaBase 'Item'|'MeleeWeapon'|'MissileWeapon'|'Wand'|'Artifact'|'Armor'|'Ring'|'Buff'|'FlavourBuff'|'Mob'|'Trap'|'Plant'|'Blob'|'Window'
---@alias SpdSuper fun(...: any):any Call the superclass implementation; no arguments reuses the original ones. Only valid within the override.
---@alias SpdClassMethod fun(self: SpdJavaRef, super: SpdSuper, ...: any):any

---Declare a subclass of a prebuilt base by short or binary name. Method keys are names or
---`name` + JVM descriptor if overloaded (e.g. `upgrade()Lcom/.../Item;`, with the full internal name).
---Abstract methods need an implementation. Unimplemented concrete methods call the Java parent.
---`methods.__init(self)` runs on new instances, not on restore. Keep the ID and base unchanged when
---reloading to apply new methods to existing instances and saves. `super()` is not required for replacements.
---`Armor.new()` defaults to tier 1; `Armor.new(tier)` sets a tier that survives Bundle round trips.
---Matched room mirrors run only presentation methods. Item actions invoke execute on the authority,
---not on the mirror. Do not use presentation method calls to advance charges or other gameplay state.
---@param id string Mod-local class ID.
---@param super_name SpdLuaBase|string
---@param methods table<string, SpdClassMethod|fun(self: SpdJavaRef)>
---@return SpdLuaClass
function spd.class(id, super_name, methods) end

---@class SpdLuaClassState
---@field get fun(self: SpdLuaClassState, key: string):string|nil
---@field put fun(self: SpdLuaClassState, key: string, value: SpdScalar|nil) Pass nil to delete.

---Per-instance scalar state for named Lua subclasses owned by this Mod. Games save it in Bundle
---alongside the class ID for Bundlable bases (Window is not Bundlable). Values read as strings.
---In `multiplayer: both_required`, clients receive the state of visible instances, read-only,
---for presentation. Keep authority-only logic in `execute`, gameplay callbacks, and hooks.
---@param instance SpdJavaRef
---@return SpdLuaClassState
function spd.class_state(instance) end

---@alias SpdLuaMultiplayer 'client_only'|'host_only'|'both_required'|'unsupported'
-- The optional `multiplayer` field in spd.mod.json is independent of `environment`.
-- client_only: executes only on the local client, never in the authority or mirror decoder.
--   May register spd.messages/spd.overlay and local UI/HUD, but not shared gameplay definitions.
-- host_only: executes only on the authority; guests do not install it, and their local copy is silent.
--   May declare formal spd.* registrations (presentation PNGs share via LuaRoomPacks) plus authority
--   hooks/Java, but synchronized non-Window spd.class bases still require both_required.
-- `multiplayer_safe: true` remains an alias for client_only with environment=client.
-- both_required: all peers install the same LuaPack (SHA-256 of manifest, scripts and resources).
-- Hooks and gameplay run only on the authority; matched proxies run presentation methods such as
-- name, desc, image, status, actions, actionName and defaultAction on the mirror. Actions are sent
-- to the authority, which verifies inventory ownership and available actions before executing.
-- unsupported: disable the mod before joining or hosting. Undeclared mods using Java, hooks or
-- spd.class default to unsupported. Undeclared formal-API mods retain their presentation asset sharing.
-- No room sends executable Lua. Active Lua revisions are pinned through the room and reconnects.
-- Hook targets and method bodies can be changed on reload without restarting. Registry changes
-- or installing/removing a Mod apply on the title menu; legacy manifest return hooks still need restart.


---@class SpdTitleTranslation
---@field key string Mod-local key from spd.messages, selected in the current game language.
---@field fallback string Literal fallback when the key is unavailable.

---@alias SpdTitleText string|SpdTitleTranslation
---@alias SpdTitleSection 'primary'|'grid'|'corner'

---@class SpdTitleIcon Supply exactly one field, or pass a vanilla icon name as a string.
---@field vanilla? string An upstream Icons name, e.g. 'INFO'.
---@field item? integer Sprite index in the item atlas.
---@field png? string Mod-relative PNG path.

---@class SpdTitleBadge
---@field text string At most 128 UTF-8 bytes.
---@field color integer RGB (0x000000–0xffffff).

---@class SpdTitlePosition
---@field section SpdTitleSection
---@field priority? integer Higher priorities sort first; default 0.
---@field before? string Local or qualified ID in the same section.
---@field after? string Local or qualified ID in the same section.

---@class SpdTitlePatch Omitted fields are unchanged when modifying an item.
---@field label? SpdTitleText|fun():string At most 1024 UTF-8 bytes.
---@field icon? string|SpdTitleIcon|false false removes the icon.
---@field section? SpdTitleSection
---@field priority? integer
---@field before? string|false false clears the constraint.
---@field after? string|false false clears the constraint.
---@field badge? SpdTitleBadge|(fun():(SpdTitleBadge|nil))|false false clears the badge; a supplier can return nil to show no badge.
---@field visible_when? boolean|fun():boolean
---@field enabled_when? boolean|fun():boolean
---@field on_click? fun()
---@field on_long_click? (fun())|false false clears the action.

---@class SpdTitleItem: SpdTitlePatch
---@field label SpdTitleText|fun():string
---@field on_click fun()

spd.title_menu = {}

---Add an item in this mod's namespace. Only available while the entry script runs.
---@param id string
---@param item SpdTitleItem
function spd.title_menu.add(id, item) end

---Patch a local or qualified item, e.g. 'vanilla:journal'. Only during entry.
---@param id string
---@param patch SpdTitlePatch
function spd.title_menu.modify(id, patch) end

---Replace an item without changing its ID. Only during entry.
---@param id string
---@param item SpdTitleItem
function spd.title_menu.replace(id, item) end

---Hide an item, subject to built-in entry protection. Only during entry.
---@param id string
function spd.title_menu.hide(id) end

---Set an item's position. Omitted anchors are cleared. Only during entry.
---@param id string
---@param position SpdTitlePosition
function spd.title_menu.move(id, position) end

---Show a native message. Only from a menu action (not a supplier), one dialog per callback.
---@param title SpdTitleText At most 1024 UTF-8 bytes.
---@param body SpdTitleText At most 16 KiB in UTF-8; may contain newlines.
function spd.title_menu.message(title, body) end

---Show native choices. Cancellation does not call select; selections from a retired revision are ignored.
---@param title SpdTitleText
---@param body SpdTitleText
---@param choices SpdTitleText[] Dense array of 1–128 labels, each at most 1024 UTF-8 bytes.
---@param select fun(index: integer) Lua indices are one-based. May open a follow-on dialog.
function spd.title_menu.options(title, body, choices, select) end

-- Gameplay contracts. Handles, data accessors and editors are scoped to a
-- callback. Do not retain them; persist qualified content IDs and scalar data.
---@alias SpdTargeting 'none'|'self'|'cell'|'item'
---@alias SpdTarget SpdHeroHandle|SpdItemHandle|integer|nil
---@alias SpdAlignment 'ally'|'enemy'|'neutral'
---@alias SpdLogStyle 'info'|'positive'|'negative'|'warning'|'highlight'
---@alias SpdRoomKind 'standard'|'special'|'secret'
---@alias SpdItemKind 'weapon'|'missile'|'armor'|'potion'|'scroll'|'artifact'|'wand'|'ring'|'food'|'runestone'|'spell'|'trinket'|'item'
---@alias SpdItemFilter fun(item: SpdItemHandle):boolean

---@class SpdItemOptions
---@field quantity? integer Positive, default 1.
---@field level? integer Default 0.
---@field identified? boolean
---@field cursed? boolean
---@field quickslot? integer|boolean Zero-based slot, -1/false for none, true for slot 0.

---@class SpdMobOptions
---@field hp? integer
---@field alignment? SpdAlignment

---@class SpdBuffOptions
---@field duration? number
---@field power? number
---@field stacks? integer
---@field state? SpdState

---@class SpdData Scalars persist as strings. Namespaced for dungeon, level and hero data.
---@field get fun(self: SpdData, key: string, fallback?: SpdScalar):SpdScalar|nil
---@field put fun(self: SpdData, key: string, value: SpdScalar)
---@field remove fun(self: SpdData, key: string):boolean
---@field int fun(self: SpdData, key: string, fallback?: integer):integer
---@field float fun(self: SpdData, key: string, fallback?: number):number
---@field bool fun(self: SpdData, key: string, fallback?: boolean):boolean
---@field inc fun(self: SpdData, key: string, delta?: integer):integer
---@field keys fun(self: SpdData):string[]

---@class SpdRandom Host RNG. Integer bounds are inclusive.
---@field int fun(self: SpdRandom, min: integer, max: integer):integer
---@field normal_int fun(self: SpdRandom, min: integer, max: integer):integer
---@field float fun(self: SpdRandom):number
---@field chance fun(self: SpdRandom, probability: number):boolean

---@class SpdActionContext World/subjects depend on the callback. RNG and instance state require a gameplay context.
---@field world? SpdWorld
---@field actor? SpdActorView
---@field hero? SpdHeroHandle
---@field rng? SpdRandom
---@field state? SpdData
---@field id fun(self: SpdActionContext, local_id: string):string

---@class SpdActorView Event actor view. Often backed by a full actor handle.
---@field id fun(self: SpdActorView):integer
---@field cell fun(self: SpdActorView):integer
---@field content_id fun(self: SpdActorView):string|nil
---@field is_hero fun(self: SpdActorView):boolean
---@field hp fun(self: SpdActorView):integer
---@field max_hp fun(self: SpdActorView):integer
---@field apply_buff fun(self: SpdActorView, id: string):boolean|SpdBuffHandle|nil A bare event view returns a boolean; a full handle returns the buff or nil.

---@class SpdActorHandle: SpdActorView
---@field is_alive fun(self: SpdActorHandle):boolean
---@field alignment fun(self: SpdActorHandle):SpdAlignment
---@field set_alignment fun(self: SpdActorHandle, alignment: SpdAlignment)
---@field shield fun(self: SpdActorHandle):integer
---@field set_hp fun(self: SpdActorHandle, hp: integer)
---@field set_max_hp fun(self: SpdActorHandle, hp: integer)
---@field heal fun(self: SpdActorHandle, amount: integer)
---@field damage fun(self: SpdActorHandle, amount: integer, source?: SpdActorHandle, damage_type?: string)
---@field add_shield fun(self: SpdActorHandle, amount: integer)
---@field move_to fun(self: SpdActorHandle, cell: integer):boolean
---@field teleport fun(self: SpdActorHandle, cell: integer):boolean
---@field knockback fun(self: SpdActorHandle, from_cell: integer, distance: integer):boolean
---@field spend fun(self: SpdActorHandle, time: number)
---@field die fun(self: SpdActorHandle, source?: SpdActorHandle)
---@field apply_buff fun(self: SpdActorHandle, id: string, opts?: SpdBuffOptions):SpdBuffHandle|nil
---@field has_buff fun(self: SpdActorHandle, id: string):boolean
---@field buff fun(self: SpdActorHandle, id: string):SpdBuffHandle|nil
---@field remove_buff fun(self: SpdActorHandle, id: string):boolean
---@field buffs fun(self: SpdActorHandle):SpdBuffHandle[]
---@field can_see fun(self: SpdActorHandle, target: integer|SpdActorHandle):boolean
---@field state fun(self: SpdActorHandle):SpdData|nil

---@class SpdHeroHandle: SpdActorHandle
---@field data SpdData
---@field hero_id fun(self: SpdHeroHandle):string|nil
---@field subclass_id fun(self: SpdHeroHandle):string|nil
---@field armor_ability_id fun(self: SpdHeroHandle):string|nil
---@field level fun(self: SpdHeroHandle):integer
---@field exp fun(self: SpdHeroHandle):integer
---@field gain_exp fun(self: SpdHeroHandle, amount: integer)
---@field strength fun(self: SpdHeroHandle):integer
---@field effective_strength fun(self: SpdHeroHandle):integer
---@field bonus_strength fun(self: SpdHeroHandle, delta: integer)
---@field gold fun(self: SpdHeroHandle):integer
---@field add_gold fun(self: SpdHeroHandle, delta: integer)
---@field energy fun(self: SpdHeroHandle):integer
---@field add_energy fun(self: SpdHeroHandle, delta: integer)
---@field hunger fun(self: SpdHeroHandle):number
---@field satisfy_hunger fun(self: SpdHeroHandle, amount: number)
---@field weapon fun(self: SpdHeroHandle):SpdItemHandle|nil
---@field armor fun(self: SpdHeroHandle):SpdItemHandle|nil
---@field artifact fun(self: SpdHeroHandle):SpdItemHandle|nil
---@field misc fun(self: SpdHeroHandle):SpdItemHandle|nil
---@field ring fun(self: SpdHeroHandle):SpdItemHandle|nil
---@field items fun(self: SpdHeroHandle):SpdItemHandle[]
---@field find_item fun(self: SpdHeroHandle, id: string):SpdItemHandle|nil
---@field give_item fun(self: SpdHeroHandle, id: string, opts?: SpdItemOptions):SpdItemHandle|nil
---@field remove_item fun(self: SpdHeroHandle, item: SpdItemHandle, count: integer):boolean
---@field identify fun(self: SpdHeroHandle, item: SpdItemHandle):boolean
---@field talent_points fun(self: SpdHeroHandle, id: string):integer
---@field has_talent fun(self: SpdHeroHandle, id: string):boolean
---@field spend_and_next fun(self: SpdHeroHandle, time: number)
---@field interrupt fun(self: SpdHeroHandle)

---@class SpdItemHandle
---@field id fun(self: SpdItemHandle):integer
---@field content_id fun(self: SpdItemHandle):string|nil
---@field kind fun(self: SpdItemHandle):SpdItemKind
---@field name fun(self: SpdItemHandle):string
---@field quantity fun(self: SpdItemHandle):integer
---@field set_quantity fun(self: SpdItemHandle, quantity: integer)
---@field level fun(self: SpdItemHandle):integer
---@field buffed_level fun(self: SpdItemHandle):integer
---@field upgrade fun(self: SpdItemHandle, levels?: integer)
---@field degrade fun(self: SpdItemHandle, levels?: integer)
---@field is_identified fun(self: SpdItemHandle):boolean
---@field identify fun(self: SpdItemHandle)
---@field is_cursed fun(self: SpdItemHandle):boolean
---@field set_cursed fun(self: SpdItemHandle, cursed: boolean)
---@field is_equipped fun(self: SpdItemHandle):boolean
---@field enchantment_id fun(self: SpdItemHandle):string|nil
---@field set_enchantment fun(self: SpdItemHandle, id: string|nil):boolean
---@field glyph_id fun(self: SpdItemHandle):string|nil
---@field set_glyph fun(self: SpdItemHandle, id: string|nil):boolean
---@field charge fun(self: SpdItemHandle):integer
---@field max_charge fun(self: SpdItemHandle):integer
---@field set_charge fun(self: SpdItemHandle, charge: integer):boolean
---@field cooldown fun(self: SpdItemHandle):number
---@field set_cooldown fun(self: SpdItemHandle, cooldown: number):boolean
---@field state fun(self: SpdItemHandle):SpdData|nil

---@class SpdBuffHandle
---@field content_id fun(self: SpdBuffHandle):string|nil
---@field duration fun(self: SpdBuffHandle):number
---@field set_duration fun(self: SpdBuffHandle, duration: number):boolean
---@field postpone fun(self: SpdBuffHandle, duration: number):boolean
---@field stacks fun(self: SpdBuffHandle):integer
---@field set_stacks fun(self: SpdBuffHandle, stacks: integer):boolean
---@field detach fun(self: SpdBuffHandle)
---@field state fun(self: SpdBuffHandle):SpdData|nil

---@class SpdBallistics
---@field path integer[]
---@field collision_cell integer
---@field distance integer

---@class SpdShopEntry
---@field id string
---@field price integer
---@field opts? SpdItemOptions

---@alias SpdCellSelection fun(cell: integer, ctx: SpdActionContext)
---@alias SpdItemSelection fun(item: SpdItemHandle, ctx: SpdActionContext)
---@alias SpdOptionSelection fun(index: integer, ctx: SpdActionContext) Lua indices are one-based.

---@class SpdWorld Use colon syntax for methods. Cells and coordinates are zero-based; selection callbacks receive a new context.
---@field stop_target integer
---@field stop_chars integer
---@field stop_solid integer
---@field ignore_soft_solid integer
---@field projectile integer
---@field magic_bolt integer
---@field dungeon_data SpdData
---@field level_data SpdData
---@field depth fun(self: SpdWorld):integer
---@field branch fun(self: SpdWorld):integer
---@field level_id fun(self: SpdWorld):string|nil
---@field width fun(self: SpdWorld):integer
---@field height fun(self: SpdWorld):integer
---@field cell fun(self: SpdWorld, x: integer, y: integer):integer
---@field x fun(self: SpdWorld, cell: integer):integer
---@field y fun(self: SpdWorld, cell: integer):integer
---@field distance fun(self: SpdWorld, from_cell: integer, to_cell: integer):integer
---@field neighbors fun(self: SpdWorld, cell: integer):integer[]
---@field terrain fun(self: SpdWorld, cell: integer):string|nil
---@field set_terrain fun(self: SpdWorld, cell: integer, terrain: string)
---@field is_passable fun(self: SpdWorld, cell: integer):boolean
---@field in_fov fun(self: SpdWorld, cell: integer):boolean
---@field ballistica fun(self: SpdWorld, from_cell: integer, to_cell: integer, flags?: integer):SpdBallistics|nil
---@field hero fun(self: SpdWorld):SpdHeroHandle|nil
---@field actor_at fun(self: SpdWorld, cell: integer):SpdActorHandle|nil
---@field mobs fun(self: SpdWorld):SpdActorHandle[]
---@field mobs_in_radius fun(self: SpdWorld, cell: integer, radius: integer):SpdActorHandle[]
---@field find_actor fun(self: SpdWorld, actor_id: integer):SpdActorHandle|nil
---@field spawn_mob fun(self: SpdWorld, id: string, cell: integer, opts?: SpdMobOptions):SpdActorHandle|nil
---@field drop_item fun(self: SpdWorld, id: string, cell: integer, opts?: SpdItemOptions):SpdItemHandle|nil
---@field place_trap fun(self: SpdWorld, id: string, cell: integer, visible?: boolean):boolean
---@field place_plant fun(self: SpdWorld, id: string, cell: integer):boolean
---@field seed_blob fun(self: SpdWorld, id: string, cell: integer, amount: integer):boolean
---@field transit_to fun(self: SpdWorld, depth: integer, branch: integer, cell?: integer):boolean
---@field log fun(self: SpdWorld, text: string, style?: SpdLogStyle)
---@field float_text fun(self: SpdWorld, cell: integer, text: string, rgb: integer)
---@field sound fun(self: SpdWorld, id: string, pitch?: number, volume?: number):boolean
---@field vfx fun(self: SpdWorld, id: string, from_cell: integer, to_cell: integer, rgb: integer):boolean
---@field shake fun(self: SpdWorld, intensity: number, duration: number)
---@field has_challenge fun(self: SpdWorld, id: string):boolean
---@field unlock_badge fun(self: SpdWorld, id: string):boolean
---@field message fun(self: SpdWorld, title: string, body: string)
---@field options fun(self: SpdWorld, title: string, body: string, choices: string[], select: SpdOptionSelection)
---@field choose_cell fun(self: SpdWorld, prompt: string, select: SpdCellSelection)
---@field choose_item (fun(self: SpdWorld, prompt: string, select: SpdItemSelection))|(fun(self: SpdWorld, prompt: string, filter: SpdItemFilter|nil, select: SpdItemSelection))
---@field open_shop fun(self: SpdWorld, entries: SpdShopEntry[])

---@class SpdLevelEditor
---@field width fun(self: SpdLevelEditor):integer
---@field height fun(self: SpdLevelEditor):integer
---@field length fun(self: SpdLevelEditor):integer
---@field cell fun(self: SpdLevelEditor, x: integer, y: integer):integer
---@field resize fun(self: SpdLevelEditor, width: integer, height: integer)
---@field fill fun(self: SpdLevelEditor, terrain: string)
---@field rect fun(self: SpdLevelEditor, x: integer, y: integer, width: integer, height: integer, terrain: string)
---@field border fun(self: SpdLevelEditor, x: integer, y: integer, width: integer, height: integer, terrain: string)
---@field circle fun(self: SpdLevelEditor, x: integer, y: integer, radius: integer, terrain: string)
---@field line fun(self: SpdLevelEditor, x1: integer, y1: integer, x2: integer, y2: integer, terrain: string)
---@field set_terrain fun(self: SpdLevelEditor, cell: integer, terrain: string)
---@field terrain fun(self: SpdLevelEditor, cell: integer):string|nil
---@field random_passable_cell fun(self: SpdLevelEditor):integer
---@field random_empty_cell fun(self: SpdLevelEditor):integer
---@field set_entrance fun(self: SpdLevelEditor, cell: integer)
---@field set_exit fun(self: SpdLevelEditor, cell: integer)
---@field add_transition fun(self: SpdLevelEditor, cell: integer, depth: integer, branch: integer|string, kind: string)
---@field spawn_mob fun(self: SpdLevelEditor, id: string, cell: integer, opts?: SpdMobOptions):SpdActorHandle|nil
---@field drop_item fun(self: SpdLevelEditor, id: string, cell: integer, opts?: SpdItemOptions):SpdItemHandle|nil
---@field place_chest fun(self: SpdLevelEditor, cell: integer, id: string, locked?: boolean):SpdItemHandle|nil
---@field place_trap fun(self: SpdLevelEditor, id: string, cell: integer, visible?: boolean):boolean
---@field place_plant fun(self: SpdLevelEditor, id: string, cell: integer):boolean
---@field seed_blob fun(self: SpdLevelEditor, id: string, cell: integer, amount: integer):boolean
---@field place_npc fun(self: SpdLevelEditor, id: string, cell: integer):SpdActorHandle|nil

---@class SpdPoint
---@field x integer
---@field y integer

---@class SpdRoomContext
---@field rng SpdRandom
---@field id fun(self: SpdRoomContext, local_id: string):string
---@field depth fun(self: SpdRoomContext):integer
---@field branch fun(self: SpdRoomContext):integer

---@class SpdRoomEditor Coordinates are relative to the room.
---@field w fun(self: SpdRoomEditor):integer
---@field h fun(self: SpdRoomEditor):integer
---@field center fun(self: SpdRoomEditor):SpdPoint
---@field doors fun(self: SpdRoomEditor):SpdPoint[]
---@field fill fun(self: SpdRoomEditor, terrain: string)
---@field rect fun(self: SpdRoomEditor, x: integer, y: integer, width: integer, height: integer, terrain: string)
---@field set fun(self: SpdRoomEditor, x: integer, y: integer, terrain: string)
---@field drop fun(self: SpdRoomEditor, x: integer, y: integer, id: string, opts?: SpdItemOptions):boolean
---@field spawn fun(self: SpdRoomEditor, x: integer, y: integer, id: string, opts?: SpdMobOptions):boolean
---@field trap fun(self: SpdRoomEditor, x: integer, y: integer, id: string, visible?: boolean):boolean
---@field plant fun(self: SpdRoomEditor, x: integer, y: integer, id: string):boolean

-- Item declarations
---@alias SpdItemEffect fun(ctx: SpdActionContext, hero: SpdHeroHandle, item: SpdItemHandle)
---@alias SpdItemCellEffect fun(ctx: SpdActionContext, hero: SpdHeroHandle, cell: integer, item: SpdItemHandle)
---@alias SpdItemAction fun(ctx: SpdActionContext, hero: SpdHeroHandle, action: string, item: SpdItemHandle, target: SpdTarget)
---@alias SpdItemDamage fun(ctx: SpdActionContext, attacker: SpdActorHandle|nil, defender: SpdActorHandle|nil, damage: integer, item: SpdItemHandle):integer|nil
---@alias SpdItemText fun(ctx: SpdActionContext, item: SpdItemHandle):string|nil

---@class SpdItemSpec
---@field texture? string Mod-relative PNG.
---@field drop_weight? integer
---@field shop_weight? integer
---@field price? integer Omit for the native price.
---@field alchemy_energy? integer Omit for native alchemy energy.
---@field targeting? SpdTargeting
---@field item_filter? SpdItemFilter

---@class SpdPotionSpec: SpdItemSpec
---@field style? 'drinkable'|'throwable'|'both'|'brew'|'elixir'
---@field harmful? boolean
---@field identified? boolean
---@field exotic_id? string
---@field talent_factor? number
---@field on_drink? SpdItemEffect
---@field on_shatter? fun(ctx: SpdActionContext, cell: integer, item: SpdItemHandle)

---@class SpdScrollSpec: SpdItemSpec
---@field identified? boolean
---@field exotic_id? string
---@field runestone_id? string
---@field talent_factor? number
---@field on_read? SpdItemEffect
---@field on_target_cell? SpdItemCellEffect
---@field on_target_item? fun(ctx: SpdActionContext, hero: SpdHeroHandle, target: SpdItemHandle, item: SpdItemHandle)

---@class SpdFoodSpec: SpdItemSpec
---@field hunger_value? number Default 300.
---@field eat_time? number Default 3.
---@field on_eat? SpdItemEffect

---@class SpdActivationItemSpec: SpdItemSpec
---@field on_activate? fun(ctx: SpdActionContext, hero: SpdHeroHandle, target: SpdTarget, item: SpdItemHandle)

---@class SpdCustomItemSpec: SpdItemSpec
---@field stackable? boolean
---@field unique? boolean
---@field upgradable? boolean
---@field actions? string[]
---@field default_action? string
---@field on_action? SpdItemAction
---@field on_pickup? SpdItemEffect
---@field on_drop? SpdItemEffect
---@field desc_extra? fun(item: SpdItemHandle):string|nil

---@class SpdDuelistAbility
---@field charge? integer
---@field time? number
---@field prompt? string

---@class SpdCustomAction
---@field key string
---@field time? number
---@field targeting? SpdTargeting

---@class SpdScaling
---@field base? number
---@field per_lvl? number

---@class SpdArtifactAction
---@field key string
---@field cost? integer
---@field time? number

---@class SpdWeaponSpec: SpdItemSpec
---@field tier? integer 1–5, default 1.
---@field min_dmg? integer
---@field max_dmg? integer
---@field min_per_lvl? integer
---@field max_per_lvl? integer
---@field str_req? integer
---@field accuracy? number
---@field delay? number
---@field reach? integer
---@field defense_factor? integer
---@field duelist_ability? SpdDuelistAbility
---@field custom_actions? (string|SpdCustomAction)[]
---@field on_attack_roll? fun(ctx: SpdActionContext, attacker: SpdActorHandle, defender: SpdActorHandle|nil, accuracy: number, item: SpdItemHandle):number|nil
---@field on_damage? fun(ctx: SpdActionContext, owner: SpdActorHandle, damage: integer, item: SpdItemHandle):integer|nil
---@field on_proc? SpdItemDamage
---@field on_defense? SpdItemDamage
---@field on_equip? SpdItemEffect
---@field on_unequip? SpdItemEffect
---@field on_upgrade? SpdItemEffect
---@field on_action? SpdItemAction
---@field on_duelist_ability? SpdItemCellEffect

---@class SpdMissileSpec: SpdItemSpec
---@field tier? integer
---@field min_dmg? integer
---@field max_dmg? integer
---@field per_lvl? integer
---@field durability? number
---@field stick_to_enemy? boolean
---@field quantity_range? integer[] Two inclusive bounds.
---@field on_throw? SpdItemCellEffect
---@field on_miss? SpdItemCellEffect
---@field on_break? SpdItemCellEffect
---@field on_hit? fun(ctx: SpdActionContext, hero: SpdHeroHandle, target: SpdActorHandle, cell: integer, item: SpdItemHandle)

---@class SpdArmorSpec: SpdItemSpec
---@field tier? integer
---@field min_dr? integer
---@field max_dr? integer
---@field dr_per_lvl? integer
---@field str_req? integer
---@field evasion_factor? number
---@field stealth_factor? number
---@field custom_actions? (string|SpdCustomAction)[]
---@field on_defense_proc? SpdItemDamage
---@field on_damage_taken? SpdItemDamage
---@field on_turn? SpdItemEffect
---@field on_equip? SpdItemEffect
---@field on_unequip? SpdItemEffect
---@field on_action? SpdItemAction

---@class SpdArtifactSpec: SpdItemSpec
---@field level_cap? integer
---@field charge_cap? integer|SpdScaling Integral scaling.
---@field charge_rate? number|SpdScaling
---@field charge_on_exp? number
---@field charge_on_kill? number
---@field cooldown? integer
---@field unique? boolean
---@field active_action? SpdArtifactAction
---@field custom_actions? (string|SpdCustomAction)[]
---@field on_activate? fun(ctx: SpdActionContext, hero: SpdHeroHandle, item: SpdItemHandle, target: SpdTarget) Item precedes target, unlike consumables.
---@field on_passive_turn? SpdItemEffect
---@field on_equip? SpdItemEffect
---@field on_unequip? SpdItemEffect
---@field on_upgrade? SpdItemEffect
---@field on_cursed_effect? SpdItemEffect
---@field status_text? SpdItemText
---@field desc_extra? SpdItemText
---@field on_action? SpdItemAction

---@class SpdWandSpec: SpdItemSpec
---@field initial_charges? integer
---@field max_charges? integer
---@field min_dmg? integer
---@field max_dmg? integer
---@field per_lvl? integer
---@field zap_vfx? string
---@field zap_color? integer
---@field collision_flags? 'projectile'|'stop_target'|'stop_solid'|'magic_bolt'
---@field on_zap? SpdItemCellEffect
---@field on_cursed_zap? SpdItemCellEffect
---@field on_battlemage_hit? fun(ctx: SpdActionContext, hero: SpdHeroHandle, target: SpdActorHandle, damage: integer, item: SpdItemHandle)

---@alias SpdRingStat 'speed'|'evasion'|'accuracy'|'attack_speed'|'strength'|'max_health'|'melee_damage'|'missile_level'|'missile_durability'|'charge'|'wand_charge'|'artifact_charge'|'armor_charge'|'damage_taken'|'elemental_resistance'|'loot'|'arcana'
---@class SpdRingSpec: SpdItemSpec
---@field identified? boolean
---@field stat_modifiers? table<SpdRingStat, number>
---@field on_passive_turn? SpdItemEffect
---@field on_melee_damage? SpdItemDamage
---@field on_damage_taken? SpdItemDamage
---@field on_equip? SpdItemEffect
---@field on_unequip? SpdItemEffect

---@class SpdTrinketSpec: SpdItemSpec
---@field level_cap? integer
---@field upgrade_energy? integer|SpdScaling Integral scaling.
---@field on_passive_turn? SpdItemEffect
---@field desc_extra? SpdItemText
---@field on_loot_rolled? fun(ctx: SpdActionContext, hero: SpdHeroHandle, candidate: SpdItemHandle, category: string, tier: integer, item: SpdItemHandle)
---@field on_mob_spawned? fun(ctx: SpdActionContext, hero: SpdHeroHandle, mob: SpdActorHandle, item: SpdItemHandle)

---@class SpdRecipeStack
---@field id string
---@field qty? integer

---@alias SpdRecipeIngredient string|SpdRecipeStack
---@class SpdRecipeSpec
---@field inputs? SpdRecipeIngredient[] Up to three inputs. Requires inputs or test.
---@field output? SpdRecipeIngredient Requires output or brew.
---@field energy_cost? integer
---@field test? fun(ingredients: SpdItemHandle[]):boolean
---@field cost? fun(ingredients: SpdItemHandle[]):integer|nil
---@field brew? fun(ctx: SpdActionContext, ingredients: SpdItemHandle[]):SpdRecipeIngredient|nil

---@class SpdAffixSpec
---@field rarity? 'common'|'uncommon'|'rare'|'curse'
---@field name? string
---@field description? string
---@field glow_color? integer
---@field weight? integer
---@field proc_chance? SpdScaling
---@field on_proc? fun(ctx: SpdActionContext, attacker: SpdActorHandle, defender: SpdActorHandle, equipment: SpdItemHandle, damage: integer):integer|nil

---@param id string Local declaration ID.
---@param spec SpdMissileSpec
function spd.missile(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdArmorSpec
function spd.armor(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdPotionSpec
function spd.potion(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdScrollSpec
function spd.scroll(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdArtifactSpec
function spd.artifact(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdWandSpec
function spd.wand(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdRingSpec
function spd.ring(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdFoodSpec
function spd.food(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdActivationItemSpec
function spd.runestone(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdActivationItemSpec
function spd.spell(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdTrinketSpec
function spd.trinket(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdCustomItemSpec
function spd.item(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdRecipeSpec
function spd.recipe(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdAffixSpec
function spd.enchantment(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdAffixSpec
function spd.glyph(id, spec) end

---Add an item to a generator category, using a local or qualified reference.
---@param category string
---@param item_id string
---@param weight integer
function spd.loot_add(category, item_id, weight) end

---@param chapter integer 1–5.
---@param item_id string
---@param chance number 0–1.
---@param price integer
function spd.shop_add(chapter, item_id, chance, price) end

---@param mob_id string Local or qualified, including vanilla mobs.
---@param item_id string
---@param chance number 0–1, rolled independently.
function spd.mob_loot(mob_id, item_id, chance) end

---Run a mod-local Lua file during entry in the same sandbox. It runs on every call, unlike require.
---@param path string Mod-relative .lua path.
---@return any ... Values returned by the included chunk.
function spd.include(path) end

---Load a pack-local module from `name.lua` or `name/init.lua`; dots in a simple name
---are directory separators. An explicit relative `.lua` path also works. The first
---return value (or true for nil) is cached per mod revision, including across callbacks.
---@param name string
---@return any module
function require(name) end

---Host clocks available during entry and callbacks.
spd.time = {}

---Monotonic elapsed seconds since this Lua VM was created.
---@return number
function spd.time.clock() end

---Wall-clock milliseconds since the Unix epoch.
---@return number
function spd.time.millis() end

---Monotonic elapsed nanoseconds since this Lua VM was created.
---@return number
function spd.time.nanos() end

spd.json = {}

---JSON null sentinel, including inside arrays and objects.
spd.json.null = {}

---Encode a scalar, a string-keyed object, or a dense one-based array as JSON.
---An unmarked empty table is an object. Non-finite numbers and cycles are errors.
---@param value any
---@return string
function spd.json.encode(value) end

---Decode JSON into Lua data without evaluating code.
---@param text string
---@return any
function spd.json.decode(text) end

---Mark a table as an array. Use this to encode an empty array instead of `{}`.
---@param value? table
---@return table
function spd.json.array(value) end

---Reads mod-local resources, never host paths. Missing reads raise an error.
spd.resource = {}

---@param path string
---@return string
function spd.resource.read_text(path) end

---@param path string
---@return string bytes Binary Lua string.
function spd.resource.read_bytes(path) end

---@param path string
---@return boolean
function spd.resource.exists(path) end

---@param directory? string Use an empty path to list the entire package.
---@return string[] paths Full package-relative paths.
function spd.resource.list(directory) end

---@class SpdJavaRef Java object identity, wrapped as Lua userdata.
---@field [string] any Read/write Java fields with dot notation; invoke instance methods with obj:method(...).

---@class SpdJavaClass: SpdJavaRef

---Trusted local reflection on PC and Android, enabled by default in single-player. Use explicit
---get_field/set_field/call when a method is shadowed by a field of the same name. Array indices are 1-based.
---Java text is UTF-8 in Lua; pass binary data as Java byte arrays, not strings.
---In a matched room, presentation overrides may use Java to build their display, but never install
---a gameplay continuation with java.proxy. Keep gameplay and class_state writes on the authority.
spd.java = {}

---@param name string Java binary name, using '$' for nested classes.
---@return SpdJavaClass
function spd.java.import(name) end

---@param class_name string|SpdJavaClass
---@param ... any Constructor arguments.
---@return SpdJavaRef
function spd.java.new(class_name, ...) end

---@param object SpdJavaRef|nil
---@param class_name string|SpdJavaClass
---@return boolean
function spd.java.instanceof(object, class_name) end

---@alias SpdJavaDispatch fun(self: SpdJavaRef, method_name: string, ...: any):any

---Make a Java interface proxy (e.g. com.watabou.utils.Callback) or an adapter for
---CellSelector$Listener or WndBag$ItemSelector. Function form receives (self, method_name, ...);
---table form maps method names to functions taking (self, ...). Callbacks are retired on reload/unload.
---@param interface_name string|SpdJavaClass
---@param callback SpdJavaDispatch|table<string, function>
---@return SpdJavaRef
function spd.java.proxy(interface_name, callback) end

---Weak identity-keyed, per-revision extension table. Not persisted; use a Bundle hook for vanilla
---objects or class_state for named Lua subclasses. Avoid storing a strong reference back to object.
---@param object SpdJavaRef
---@return table
function spd.java.ext(object) end

---@param name string Fully qualified class name visible to the game class loader.
---@return SpdJavaClass
function spd.java.find_class(name) end

---@param target SpdJavaRef Pass a class for static fields, or an object for instance fields.
---@param field string
---@return SpdScalar|SpdJavaRef|nil
function spd.java.get_field(target, field) end

---@param target SpdJavaRef
---@param field string
---@param value SpdScalar|SpdJavaRef|nil
function spd.java.set_field(target, field, value) end

---@param target SpdJavaRef
---@param method string
---@param ... SpdScalar|SpdJavaRef|nil
---@return SpdScalar|SpdJavaRef|nil
function spd.java.call(target, method, ...) end

---@param class SpdJavaClass
---@param ... SpdScalar|SpdJavaRef|nil
---@return SpdJavaRef
function spd.java.new_instance(class, ...) end

-- Floors and level generation
---@alias SpdFloorTheme 'sewer'|'prison'|'caves'|'city'|'halls'|'mining'|'vault'
---@alias SpdFloorLayout 'default'|'loop'|'line'|'branches'|'arena'|'custom'
---@alias SpdFloorFeeling 'none'|'chasm'|'water'|'grass'|'dark'|'large'|'traps'|'secrets'
---@alias SpdCellTrigger fun(ctx: SpdActionContext, cell: integer, actor: SpdActorHandle|nil)
---@alias SpdFloorVisit fun(ctx: SpdActionContext, hero: SpdHeroHandle)

---@class SpdFloorEntry
---@field from_depth integer
---@field from_branch? integer|string
---@field room? string

---@class SpdFloorSize Each range contains two inclusive bounds.
---@field standard_rooms? integer[]
---@field special_rooms? integer[]
---@field secret_rooms? integer[]

---@class SpdFloorWeight
---@field id string
---@field weight? integer Default 1.

---@class SpdFloorLoot
---@field id string
---@field count? integer Default 1.

---@class SpdFloorBoss
---@field mob string
---@field seal_on_enter? boolean
---@field unseal_on_boss_death? boolean
---@field enabled_depths? integer[]

---@class SpdFloorSpec
---@field branch? integer|string Mutually exclusive with branch_id.
---@field branch_id? string
---@field depths? integer[] Explicit depth list, not a range.
---@field replace? boolean
---@field chance? number
---@field base_theme? SpdFloorTheme
---@field builder? SpdFloorLayout
---@field connect_after_depth? integer
---@field entry? SpdFloorEntry
---@field size? SpdFloorSize
---@field feelings? table<SpdFloorFeeling, integer>
---@field tiles_texture? string PNG.
---@field water_texture? string PNG.
---@field music? string OGG.
---@field mob_limit? integer
---@field respawn_cooldown? number
---@field mobs? SpdFloorWeight[]
---@field traps? SpdFloorWeight[]
---@field plants? SpdFloorWeight[]
---@field guaranteed_loot? SpdFloorLoot[]
---@field boss? SpdFloorBoss
---@field on_build_map? fun(ctx: SpdActionContext, editor: SpdLevelEditor):boolean Return true to accept the custom map.
---@field on_populate? fun(ctx: SpdActionContext, editor: SpdLevelEditor)
---@field on_enter? SpdFloorVisit
---@field on_exit? SpdFloorVisit

---@class SpdRoomSpec
---@field kind? SpdRoomKind
---@field weight? number
---@field unique_per_run? boolean
---@field min_width? integer
---@field max_width? integer
---@field min_height? integer
---@field max_height? integer
---@field depths? integer[] Two inclusive bounds.
---@field on_paint? fun(ctx: SpdRoomContext, room: SpdRoomEditor)

---@class SpdTrapSpec
---@field name? string
---@field description? string
---@field color? integer Trap palette index 0–8.
---@field shape? integer 0–6.
---@field texture? string
---@field visible? boolean
---@field searchable? boolean
---@field weight? number
---@field depths? integer[] Two inclusive bounds.
---@field on_trigger? SpdCellTrigger

---@class SpdPlantSpec
---@field name? string
---@field description? string
---@field plant_texture? string
---@field seed_texture? string
---@field image? integer
---@field seed_image? integer
---@field drop_weight? number
---@field alchemy_potion? string
---@field on_trigger? SpdCellTrigger

---@class SpdBlobSpec
---@field name? string
---@field description? string
---@field color? integer RGB.
---@field particle_style? string
---@field decay? integer
---@field on_cell_turn? fun(ctx: SpdActionContext, cell: integer, volume: integer, actor: SpdActorHandle|nil)

---@param id string Local declaration ID.
---@param spec SpdFloorSpec
function spd.floor(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdRoomSpec
function spd.room(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdTrapSpec
function spd.trap(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdPlantSpec
function spd.plant(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdBlobSpec
function spd.blob(id, spec) end

-- Hero classes and progression
---@alias SpdHeroEffect fun(ctx: SpdActionContext|nil, hero: SpdHeroHandle)
---@alias SpdHeroPoints fun(ctx: SpdActionContext|nil, hero: SpdHeroHandle, points: integer)
---@alias SpdHeroItemEffect fun(ctx: SpdActionContext|nil, hero: SpdHeroHandle, points: integer, item: SpdItemHandle)
---@alias SpdHeroDamage fun(ctx: SpdActionContext|nil, hero: SpdHeroHandle, other: SpdActorHandle|nil, damage: integer, points: integer):integer|nil
---@alias SpdHeroKill fun(ctx: SpdActionContext|nil, hero: SpdHeroHandle, victim: SpdActorHandle, points: integer)
---@alias SpdSkillCast fun(ctx: SpdActionContext, hero: SpdHeroHandle, target: SpdTarget, points: integer)

---@class SpdKitEntry: SpdItemOptions
---@field id string

---@class SpdHeroKit
---@field weapon? string|SpdKitEntry
---@field armor? string|SpdKitEntry
---@field artifact? string|SpdKitEntry
---@field items? (string|SpdKitEntry)[]
---@field identified? string[]

---@class SpdHeroStats
---@field base_hp? integer
---@field hp_per_level? integer
---@field base_str? integer
---@field attack_skill? integer
---@field defense_skill? integer
---@field speed? number
---@field view_distance? integer

---@class SpdHeroTalents Omit a tier to inherit it; an empty array disables it.
---@field tier1? string[]
---@field tier2? string[]
---@field tier3? string[]

---@class SpdHeroSpec
---@field base? 'warrior'|'mage'|'rogue'|'huntress'|'duelist'|'cleric'
---@field spritesheet? string
---@field splash? string
---@field avatar? string
---@field color? integer
---@field stats? SpdHeroStats
---@field kit? SpdHeroKit
---@field talents? SpdHeroTalents
---@field subclasses? string[]
---@field armor_abilities? string[]
---@field on_init? SpdHeroEffect
---@field on_level_up? SpdHeroEffect
---@field on_turn? SpdHeroEffect

---@class SpdHeroSkillSpec
---@field icon? string
---@field cooldown? integer
---@field targeting? 'none'|'self'|'cell'
---@field on_cast fun(ctx: SpdActionContext|nil, hero: SpdHeroHandle, target: SpdHeroHandle|integer|nil, points: integer)

---@class SpdTalentSpec
---@field tier? integer 1–4.
---@field max_points? integer 1–4, default 2.
---@field icon? string
---@field on_upgrade? SpdHeroPoints
---@field on_turn? SpdHeroPoints
---@field on_food_eaten? SpdHeroItemEffect
---@field on_potion_used? SpdHeroItemEffect
---@field on_scroll_used? SpdHeroItemEffect
---@field on_item_identified? SpdHeroItemEffect
---@field on_wand_zap? SpdHeroItemEffect
---@field on_artifact_used? SpdHeroItemEffect
---@field on_melee_attack? SpdHeroDamage
---@field on_damage_taken? SpdHeroDamage
---@field on_kill? SpdHeroKill
---@field description? fun(ctx: SpdActionContext|nil, hero: SpdHeroHandle|nil, points: integer):string|nil
---@field active_skill? SpdHeroSkillSpec

---@class SpdSubclassSpec
---@field icon? string
---@field tier3_talents? string[]
---@field on_choose? SpdHeroEffect
---@field on_turn? SpdHeroEffect
---@field on_melee_attack? SpdHeroDamage
---@field on_damage_taken? SpdHeroDamage
---@field on_kill? SpdHeroKill
---@field active_skill? SpdHeroSkillSpec

---@class SpdArmorAbilitySpec
---@field icon? string
---@field charge_cost? number
---@field targeting? 'none'|'self'|'cell'
---@field tier4_talents? string[]
---@field on_activate fun(ctx: SpdActionContext, hero: SpdHeroHandle, cell: integer)

---@param id string Local declaration ID.
---@param spec SpdHeroSpec
function spd.hero(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdTalentSpec
function spd.talent(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdSubclassSpec
function spd.subclass(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdArmorAbilitySpec
function spd.armor_ability(id, spec) end

---@param hero_id string
---@param tier integer 1–4.
---@param talent_id string
function spd.inject_talent(hero_id, tier, talent_id) end

---@param hero_id string
---@param old_id string
---@param talent_id string
function spd.replace_talent(hero_id, old_id, talent_id) end

-- Actors and effects
---@alias SpdMobProperty 'boss'|'miniboss'|'undead'|'demonic'|'inorganic'|'immovable'|'fiery'|'icy'|'electric'|'acidic'
---@alias SpdMobEffect fun(ctx: SpdActionContext, self: SpdActorHandle)
---@alias SpdMobCombat fun(ctx: SpdActionContext, self: SpdActorHandle, target: SpdActorHandle)
---@alias SpdBuffEffect fun(ctx: SpdActionContext|nil, buff: SpdBuffHandle)
---@alias SpdBuffDamage fun(ctx: SpdActionContext|nil, buff: SpdBuffHandle, other: SpdActorHandle|nil, damage: integer):integer|nil

---@class SpdSpriteSpec Frame indices are zero-based, row-major.
---@field texture string Mod-relative PNG.
---@field width? integer
---@field height? integer
---@field fps? integer
---@field idle? integer[]
---@field run? integer[]
---@field attack? integer[]
---@field die? integer[]

---@class SpdActorArt
---@field sprite? SpdSpriteSpec Cannot combine with base_sprite or tint.
---@field base_sprite? string
---@field tint? integer RGB.

---@class SpdMobRanged
---@field range? integer
---@field vfx? 'magic_bolt'|'fire'|'frost'|'shadow'|'none'
---@field color? integer

---@class SpdMobLoot
---@field id string
---@field chance? number 0–1, default 1.

---@class SpdBossPhase
---@field hp_ratio number Strictly between 0 and 1.
---@field on_enter fun(ctx: SpdActionContext, self: SpdActorHandle)

---@class SpdMobSpec: SpdActorArt
---@field hp? integer
---@field accuracy? integer
---@field evasion? integer
---@field dmg_min? integer
---@field dmg_max? integer
---@field dr_min? integer
---@field dr_max? integer
---@field exp? integer
---@field max_lvl? integer
---@field attack_delay? number
---@field speed? number
---@field view_distance? integer
---@field flying? boolean
---@field ranged? SpdMobRanged
---@field properties? SpdMobProperty[]
---@field immunities? string[]
---@field resistances? string[]
---@field guaranteed_loot? string[]
---@field loot? SpdMobLoot[]
---@field boss_phases? SpdBossPhase[]
---@field on_spawn? SpdMobEffect
---@field on_turn? SpdMobEffect
---@field on_death? SpdMobEffect
---@field on_attack? SpdMobCombat
---@field on_zap? SpdMobCombat
---@field on_damage_taken? fun(ctx: SpdActionContext, self: SpdActorHandle, hp_lost: integer)
---@field can_attack? fun(ctx: SpdActionContext, self: SpdActorHandle, target: SpdActorHandle):boolean

---@class SpdNpcSpawn
---@field depth integer
---@field branch? integer
---@field room_kind? SpdRoomKind

---@class SpdNpcSpec: SpdActorArt
---@field invulnerable? boolean
---@field quest_id? string
---@field spawn? SpdNpcSpawn
---@field on_interact? fun(ctx: SpdActionContext, hero: SpdHeroHandle, npc: SpdActorHandle)

---@class SpdBuffModifiers
---@field speed_mult? number
---@field attack_mult? number
---@field defense_mult? number
---@field damage_mult? number
---@field damage_taken_mult? number
---@field flat_protection? integer
---@field view_bonus? integer
---@field invisible? boolean
---@field flying? boolean
---@field paralyzed? boolean
---@field rooted? boolean

---@class SpdBuffSpec
---@field kind? 'timed'|'persistent'|'shield'|'counter'
---@field type? 'positive'|'negative'|'neutral'
---@field stack_mode? 'refresh'|'extend'|'stack'|'max'
---@field max_stacks? integer
---@field duration? number
---@field power? number
---@field protection? integer
---@field icon? string
---@field tint? integer
---@field modifiers? SpdBuffModifiers
---@field on_attach? SpdBuffEffect
---@field on_detach? SpdBuffEffect
---@field on_turn? SpdBuffEffect
---@field on_melee_attack? SpdBuffDamage
---@field on_damage_taken? SpdBuffDamage
---@field on_death? fun(ctx: SpdActionContext|nil, buff: SpdBuffHandle, source: SpdActorHandle|nil):boolean Return true to prevent death.
---@field icon_text? fun(buff: SpdBuffHandle):string|nil

---@class SpdChallengeSpec
---@field name? string
---@field desc? string
---@field icon? string Mod-relative PNG.

---@class SpdBadgeSpec: SpdChallengeSpec
---@field tier? integer Default 1.

---@class SpdActiveSkillSpec
---@field icon? string
---@field hero? string
---@field subclass? string
---@field talent? string
---@field cooldown? integer Actor turns, default 0.
---@field charges? integer Default 1.
---@field targeting? SpdTargeting
---@field item_filter? SpdItemFilter
---@field on_cast SpdSkillCast

---@param id string Local declaration ID.
---@param spec SpdNpcSpec
function spd.npc(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdChallengeSpec
function spd.challenge(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdBadgeSpec
function spd.badge(id, spec) end

---@param id string Local declaration ID.
---@param spec SpdActiveSkillSpec
function spd.active_skill(id, spec) end

-- Events: only fields marked writable are copied back. A failed callback or
-- invalid edit discards event field edits/cancellation, not world side effects.
---@class SpdEvent
---@field name SpdEventName
---@field ctx SpdActionContext
---@field world? SpdWorld

---@class SpdCancellableEvent: SpdEvent
---@field cancelled boolean Writable: set true to cancel.
---@field cancel fun(self: SpdCancellableEvent)

---@class SpdHeroEvent: SpdEvent
---@field hero? SpdHeroHandle

---@class SpdHeroItemEvent: SpdHeroEvent
---@field item? SpdItemHandle

---@class SpdCancellableHeroItemEvent: SpdCancellableEvent
---@field hero? SpdHeroHandle
---@field item? SpdItemHandle

---@class SpdGameInitEvent: SpdEvent

---@class SpdDungeonReadyEvent: SpdHeroEvent
---@field restored boolean
---@field depth integer
---@field dungeon_data? SpdData
---@field hero_data? SpdData

---@class SpdLevelReadyEvent: SpdEvent
---@field depth integer
---@field branch integer
---@field level_id? string
---@field restored boolean
---@field level_data? SpdData

---@class SpdLevelTransitionEvent: SpdCancellableEvent
---@field hero? SpdHeroHandle
---@field from_depth integer
---@field from_branch integer
---@field to_depth integer Writable.
---@field to_branch integer Writable.

---@class SpdSceneCreatedEvent: SpdEvent
---@field scene_name string

---@class SpdActorTurnEvent: SpdEvent
---@field kind 'hero'|'mob'|'buff'
---@field time number
---@field actor? SpdActorView
---@field content_id? string

---@class SpdHeroMoveEvent: SpdCancellableEvent
---@field hero? SpdHeroHandle
---@field from_cell integer
---@field to_cell integer

---@class SpdHeroLevelUpEvent: SpdHeroEvent
---@field new_level integer

---@class SpdTalentUpgradedEvent: SpdHeroEvent
---@field talent_id string
---@field new_points integer

---@class SpdSubclassChosenEvent: SpdHeroEvent
---@field subclass_id string

---@class SpdArmorAbilityChosenEvent: SpdHeroEvent
---@field ability_id string

---@class SpdAttackRollEvent: SpdEvent
---@field attacker? SpdActorView
---@field defender? SpdActorView
---@field weapon_id? string
---@field accuracy number Writable.
---@field evasion number Writable.
---@field hit? boolean Writable: nil uses the native roll.

---@class SpdMeleeDamageEvent: SpdCancellableEvent
---@field attacker? SpdActorView
---@field defender? SpdActorView
---@field weapon_id? string
---@field damage integer Writable.

---@class SpdRangedDamageEvent: SpdCancellableEvent
---@field attacker? SpdActorView
---@field defender? SpdActorView
---@field item_id? string
---@field damage integer Writable.

---@class SpdMagicDamageEvent: SpdCancellableEvent
---@field attacker? SpdActorView
---@field defender? SpdActorView
---@field source_id? string
---@field damage integer Writable.

---@class SpdDamageTakenEvent: SpdCancellableEvent
---@field target? SpdActorView
---@field source? SpdActorView
---@field damage_type? string
---@field damage integer Writable.

---@class SpdCharHealEvent: SpdCancellableEvent
---@field actor? SpdActorView
---@field amount integer Writable.

---@class SpdCharDeathEvent: SpdCancellableEvent
---@field victim? SpdActorView
---@field killer? SpdActorView
---@field cause? string

---@class SpdBuffAppliedEvent: SpdCancellableEvent
---@field actor? SpdActorView
---@field buff_id string
---@field duration number Writable.

---@class SpdBuffRemovedEvent: SpdEvent
---@field actor? SpdActorView
---@field buff_id string

---@class SpdItemPickedUpEvent: SpdCancellableHeroItemEvent
---@field cell integer
---@field content_id? string

---@class SpdItemDroppedEvent: SpdHeroItemEvent
---@field cell integer

---@class SpdItemEquippedEvent: SpdCancellableHeroItemEvent

---@class SpdItemUnequippedEvent: SpdCancellableHeroItemEvent

---@class SpdItemUsedEvent: SpdCancellableHeroItemEvent
---@field action string

---@class SpdItemUpgradedEvent: SpdHeroItemEvent
---@field new_level integer

---@class SpdItemIdentifiedEvent: SpdHeroItemEvent

---@class SpdItemCraftedEvent: SpdHeroEvent
---@field inputs SpdItemHandle[]
---@field output? SpdItemHandle

---@class SpdShopBuyEvent: SpdCancellableHeroItemEvent
---@field price integer Writable.

---@class SpdLootRolledEvent: SpdEvent
---@field category string
---@field tier integer
---@field content_id? string
---@field item_id? string Writable: give a local or qualified ID.

---@class SpdMobRolledEvent: SpdEvent
---@field depth integer
---@field branch integer
---@field content_id? string
---@field mob_id? string Writable: give a local or qualified ID.

---@class SpdMobSpawnedEvent: SpdEvent
---@field mob? SpdActorView
---@field cell integer

---@class SpdTrapTriggeredEvent: SpdCancellableEvent
---@field trap_id string
---@field cell integer
---@field actor? SpdActorView

---@class SpdPlantTriggeredEvent: SpdCancellableEvent
---@field plant_id string
---@field cell integer
---@field actor? SpdActorView

---@class SpdSearchUsedEvent: SpdHeroEvent
---@field cell integer
---@field radius integer

---@alias SpdEventName
---| 'frame_tick'
---| 'game_init'
---| 'dungeon_ready'
---| 'level_ready'
---| 'level_transition'
---| 'scene_created'
---| 'actor_turn'
---| 'hero_move'
---| 'hero_level_up'
---| 'talent_upgraded'
---| 'subclass_chosen'
---| 'armor_ability_chosen'
---| 'attack_roll'
---| 'melee_damage'
---| 'ranged_damage'
---| 'magic_damage'
---| 'damage_taken'
---| 'char_heal'
---| 'char_death'
---| 'buff_applied'
---| 'buff_removed'
---| 'item_picked_up'
---| 'item_dropped'
---| 'item_equipped'
---| 'item_unequipped'
---| 'item_used'
---| 'item_upgraded'
---| 'item_identified'
---| 'item_crafted'
---| 'shop_buy'
---| 'loot_rolled'
---| 'mob_rolled'
---| 'mob_spawned'
---| 'trap_triggered'
---| 'plant_triggered'
---| 'search_used'

---Subscribe during entry execution. Larger priorities run first; default 0.
---@overload fun(name: 'game_init', handler: fun(event: SpdGameInitEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'dungeon_ready', handler: fun(event: SpdDungeonReadyEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'level_ready', handler: fun(event: SpdLevelReadyEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'level_transition', handler: fun(event: SpdLevelTransitionEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'scene_created', handler: fun(event: SpdSceneCreatedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'actor_turn', handler: fun(event: SpdActorTurnEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'hero_move', handler: fun(event: SpdHeroMoveEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'hero_level_up', handler: fun(event: SpdHeroLevelUpEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'talent_upgraded', handler: fun(event: SpdTalentUpgradedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'subclass_chosen', handler: fun(event: SpdSubclassChosenEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'armor_ability_chosen', handler: fun(event: SpdArmorAbilityChosenEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'attack_roll', handler: fun(event: SpdAttackRollEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'melee_damage', handler: fun(event: SpdMeleeDamageEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'ranged_damage', handler: fun(event: SpdRangedDamageEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'magic_damage', handler: fun(event: SpdMagicDamageEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'damage_taken', handler: fun(event: SpdDamageTakenEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'char_heal', handler: fun(event: SpdCharHealEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'char_death', handler: fun(event: SpdCharDeathEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'buff_applied', handler: fun(event: SpdBuffAppliedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'buff_removed', handler: fun(event: SpdBuffRemovedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'item_picked_up', handler: fun(event: SpdItemPickedUpEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'item_dropped', handler: fun(event: SpdItemDroppedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'item_equipped', handler: fun(event: SpdItemEquippedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'item_unequipped', handler: fun(event: SpdItemUnequippedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'item_used', handler: fun(event: SpdItemUsedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'item_upgraded', handler: fun(event: SpdItemUpgradedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'item_identified', handler: fun(event: SpdItemIdentifiedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'item_crafted', handler: fun(event: SpdItemCraftedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'shop_buy', handler: fun(event: SpdShopBuyEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'loot_rolled', handler: fun(event: SpdLootRolledEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'mob_rolled', handler: fun(event: SpdMobRolledEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'mob_spawned', handler: fun(event: SpdMobSpawnedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'trap_triggered', handler: fun(event: SpdTrapTriggeredEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'plant_triggered', handler: fun(event: SpdPlantTriggeredEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'search_used', handler: fun(event: SpdSearchUsedEvent, ctx: SpdActionContext), priority?: integer)
---@overload fun(name: 'frame_tick', handler: fun(event: SpdHudFrame), priority?: integer)
---@param name SpdEventName
---@param handler fun(event: SpdEvent, ctx: SpdActionContext)
---@param priority? integer
function spd.on(name, handler, priority) end
