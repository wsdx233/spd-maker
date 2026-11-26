local game = 'com.shatteredpixel.shatteredpixeldungeon.'
local char = 'L' .. (game .. 'actors.Char'):gsub('%.', '/') .. ';'
local java = spd.java
local Dungeon = java.import(game .. 'Dungeon')
local Item = java.import(game .. 'items.Item')
local Actor = java.import(game .. 'actors.Actor')
local GameScene = java.import(game .. 'scenes.GameScene')
local Targeting = java.import(game .. 'scenes.CellSelector$Listener')
local ThrowingKnife = java.import(game .. 'items.weapon.missiles.ThrowingKnife')
local Images = java.import(game .. 'sprites.ItemSpriteSheet')
local Buff = java.import(game .. 'actors.buffs.Buff')
local Blindness = java.import(game .. 'actors.buffs.Blindness')
local Alignment = java.import(game .. 'actors.Char$Alignment')
local Random = java.import('com.watabou.utils.Random')
local ACTION = 'SHADOW_SHOT'

local function charges(self)
    local spent = tonumber(spd.class_state(self):get('spent')) or 0
    -- Upgrading increases capacity. Restoring vanilla item level grants no extra charges.
    return math.max(0, 2 + self:trueLevel() - spent), spent
end

-- Draw once per shot, not on each of the vanilla evasion / damage / defenseProc queries.
local shot
spd.hook_method(game .. 'actors.mobs.Mob', 'surprisedBy', '(' .. char .. 'Z)Z', {
    before = function(self, ctx, attacker, attacking)
        if shot and attacking and attacker == shot.hero and self == shot.target then
            ctx:cancel(true)
        end
    end,
})

local function fire(self, hero, cell)
    if cell == nil or Dungeon.hero ~= hero or not hero.belongings:contains(self) then return end
    local remaining, spent = charges(self)
    if remaining == 0 then return end

    local weapon = java.new(ThrowingKnife)
    java.call(weapon, 'level', self:trueLevel())
    weapon.spawnedForEffect = true
    local impact = weapon:throwPos(hero, cell)
    local target = Actor.findChar(impact)
    if not target or target.alignment ~= Alignment.ENEMY then return end

    spd.class_state(self):put('spent', spent + 1)
    local previous = shot
    local surprise = Random.Int(4) == 0
    shot = surprise and { hero = hero, target = target } or nil
    -- Hero.shoot temporarily exposes the missile as the hero's attacking weapon. Use the
    -- real combat resolver and landing rules; spawnedForEffect prevents a dropped/stuck item.
    local ok, hit = pcall(function() return hero:shoot(target, weapon) end)
    shot = previous
    if not ok then error(hit, 0) end
    if hit then
        weapon:rangedHit(target, impact)
        if surprise and target:isAlive() then Buff.prolong(target, Blindness, 3) end
    else
        weapon:rangedMiss(impact)
    end
    Item.updateQuickslot()
    hero:spendAndNext(weapon:castDelay(hero, impact))
end

local knife = spd.class('knife', 'Item', {
    name = function() return 'Shadow Knife' end,
    desc = function() return 'A charged shot has a 25% chance to force a surprise attack and blind a surviving target.' end,
    image = function() return Images.THROWING_KNIFE end,
    status = function(self) return tostring(charges(self)) .. ' charges' end,
    actions = function(self, super)
        local actions = super()
        if charges(self) > 0 then actions:add(ACTION) end
        return actions
    end,
    actionName = function(self, super, action)
        if action == ACTION then return 'Fire' end
        return super()
    end,
    defaultAction = function(self)
        if charges(self) > 0 then return ACTION end
        return nil
    end,
    isUpgradable = function() return true end,
    ['execute(L' .. (game .. 'actors.hero.Hero'):gsub('%.', '/') .. ';Ljava/lang/String;)V'] =
        function(self, super, hero, action)
            if action ~= ACTION then super(); return end
            if charges(self) == 0 then return end
            GameScene.selectCell(java.proxy(Targeting, {
                onSelect = function(_, cell) fire(self, hero, cell) end,
                prompt = function() return 'Choose a target for Shadow Knife' end,
            }))
        end,
})

spd.grant(knife.id, { quickslot = 0, identified = true })
