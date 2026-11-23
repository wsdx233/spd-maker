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

---Declare a melee weapon and its mod-relative PNG sprite (tier 1–5).
---@param id string
---@param tier integer
---@param png string
function spd.weapon(id, tier, png) end

---Declare an enemy's base stats. Damage range is inclusive.
---@param id string
---@param health integer
---@param accuracy integer
---@param defense integer
---@param min_damage integer
---@param max_damage integer
function spd.mob(id, health, accuracy, defense, min_damage, max_damage) end

---Declare a timed buff with flat melee protection.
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

---Give a declared weapon to each new hero; it is not automatically equipped.
---@param id string
function spd.grant(id) end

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

---Bind an ID declared under lua_hooks. PC development mode only.
---@param id string
---@param handler SpdReturnHook
function spd.hook(id, handler) end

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
---@field text string At most 12 UTF-8 bytes.
---@field color integer RGB (0x000000–0xffffff).

---@class SpdTitlePosition
---@field section SpdTitleSection
---@field priority? integer Higher priorities sort first; default 0.
---@field before? string Local or qualified ID in the same section.
---@field after? string Local or qualified ID in the same section.

---@class SpdTitlePatch Omitted fields are unchanged when modifying an item.
---@field label? SpdTitleText|fun():string At most 80 UTF-8 bytes.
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
---@param title SpdTitleText At most 80 UTF-8 bytes.
---@param body SpdTitleText At most 512 UTF-8 bytes; may contain newlines.
function spd.title_menu.message(title, body) end

---Show native choices. Cancellation does not call select; selections from a retired revision are ignored.
---@param title SpdTitleText
---@param body SpdTitleText
---@param choices SpdTitleText[] Dense array of 1–6 labels, each at most 80 UTF-8 bytes.
---@param select fun(index: integer) Lua indices are one-based. May open a follow-on dialog.
function spd.title_menu.options(title, body, choices, select) end
