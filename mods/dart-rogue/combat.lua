local game = 'com.shatteredpixel.shatteredpixeldungeon.'
local java = spd.java
local Dungeon = java.import(game .. 'Dungeon')
local Alignment = java.import(game .. 'actors.Char$Alignment')
local Buff = java.import(game .. 'actors.buffs.Buff')
local Blindness = java.import(game .. 'actors.buffs.Blindness')
local Cripple = java.import(game .. 'actors.buffs.Cripple')
local Weakness = java.import(game .. 'actors.buffs.Weakness')
local Barrier = java.import(game .. 'actors.buffs.Barrier')
local Haste = java.import(game .. 'actors.buffs.Haste')
local Invisibility = java.import(game .. 'actors.buffs.Invisibility')
local Random = java.import('com.watabou.utils.Random')
local HeroTalents = java.import('dev.spdmaker.bridge.HeroTalents')
local HeroProgression = java.import('dev.spdmaker.bridge.HeroProgression')
local forms = require('forms')
local id = 'dart_rogue:'
local FORM_KEY, ROLL_KEY = id .. 'form', id .. 'roll'
local mob = game .. 'actors.mobs.Mob'
local heroClass = game .. 'actors.hero.Hero'
local missile = game .. 'items.weapon.missiles.MissileWeapon'

local function rank(hero, talent)
    return HeroTalents.points(hero, id .. talent)
end

local function mark(weapon, form, roll)
    weapon.spawnedForEffect = true
    weapon.stackable = false
    weapon.image = forms.image(form)
    java.ext(weapon).shadow = {form = form, roll = roll}
end

local function shot(weapon)
    if weapon and weapon.spawnedForEffect then return java.ext(weapon).shadow end
end

local function strike(hero, target)
    if hero == nil or hero ~= Dungeon.hero then return end
    local state = shot(hero.belongings.thrownWeapon)
    if state and state.target == target then return state end
end

-- The native throw may hit several targets (force cube) or hit again later (boomerang).
-- Roll once at launch; native evasion, damage and defenseProc see the same decision per hit.
spd.hook_method(heroClass, 'shoot', {
    before = function(hero, _, target, weapon)
        local state = shot(weapon)
        if not state or hero ~= Dungeon.hero or target.alignment ~= Alignment.ENEMY then return end
        state.target = target
        state.distance = Dungeon.level:distance(hero.pos, target.pos)
        state.path = HeroProgression.subclassId(hero)
        local chance = 25 + 5 * rank(hero, 'false_step')
        if state.distance >= 4 then chance = chance + 5 * rank(hero, 'patient_aim') end
        state.forced = state.roll < chance
        state.surprised = false
    end,
    after = function(hero, hit, target, weapon)
        local state = shot(weapon)
        if not state or state.target ~= target then return end
        state.target = nil
        if not hit or not state.surprised then return end

        if target:isAlive() and target.alignment == Alignment.ENEMY then
            local blind = 3 + rank(hero, 'soot') + rank(hero, 'deep_shadow')
            if state.path == id .. 'shadebinder' then blind = blind + 2 end
            Buff.prolong(target, Blindness, blind)
            local pin, smoke = rank(hero, 'pinning_hit'), rank(hero, 'binding_smoke')
            if pin > 0 then Buff.prolong(target, Cripple, pin) end
            if smoke > 0 then Buff.prolong(target, Weakness, smoke) end
        elseif not target:isAlive() and hero:isAlive() then
            local haste, fade = rank(hero, 'clean_exit'), rank(hero, 'withdraw')
            if haste > 0 and state.distance >= 3 then Buff.prolong(hero, Haste, 1 + haste) end
            if fade > 0 then Buff.prolong(hero, Invisibility, 1 + fade) end
        end

        local shield = rank(hero, 'dark_aegis')
        if state.distance >= 3 then shield = shield + rank(hero, 'thin_smoke') end
        if shield > 0 and hero:isAlive() then Buff.affect(hero, Barrier):setShield(shield) end
    end,
})

spd.hook_method(mob, 'surprisedBy', '(Lcom/shatteredpixel/shatteredpixeldungeon/actors/Char;Z)Z', {
    before = function(target, ctx, hero, attacking)
        if not attacking then return end
        local state = strike(hero, target)
        if state and state.forced then ctx:cancel(true) end
    end,
})

spd.hook_method(heroClass, 'attackSkill', {
    after = function(hero, accuracy, target)
        local state = strike(hero, target)
        if state and state.distance >= 3 then
            local points = rank(hero, 'keen_eye')
            if points > 0 then return math.min(2147483647, math.floor(accuracy * (1 + 0.15 * points) + 0.5)) end
        end
    end,
})

spd.hook_method(mob, 'defenseProc', {
    before = function(target, ctx, hero, damage)
        local state = strike(hero, target)
        if not state then return end
        -- Read it before the native defenseProc makes an unaware mob notice the attacker.
        state.surprised = target:surprisedBy(hero)
        if state.distance >= 4 then damage = damage * (1 + 0.1 * rank(hero, 'longshot')) end
        if state.surprised then
            damage = damage + rank(hero, 'fine_edge')
            if target.HP * 2 <= target.HT then damage = damage + 2 * rank(hero, 'execution') end
            if state.distance >= 3 then
                damage = damage + rank(hero, 'needle_tip')
                if state.path == id .. 'nightstalker' then damage = damage * 1.2 end
            end
        end
        ctx:set(2, math.floor(damage + 0.5))
    end,
})

-- Returning boomerangs carry the native missile inside the CircleBack buff's Bundle.
spd.hook_method(missile, 'storeInBundle', {
    after = function(weapon, _, bundle)
        local state = shot(weapon)
        if state then
            bundle:put(FORM_KEY, state.form)
            bundle:put(ROLL_KEY, state.roll)
        end
    end,
})
spd.hook_method(missile, 'restoreFromBundle', {
    after = function(weapon, _, bundle)
        if not weapon.spawnedForEffect or not bundle:contains(FORM_KEY) then return end
        local form = bundle:getString(FORM_KEY)
        if forms.valid(form) then mark(weapon, form, bundle:getInt(ROLL_KEY)) end
    end,
})

return {
    prepare = function(weapon, form) mark(weapon, form, Random.Int(100)) end,
}
