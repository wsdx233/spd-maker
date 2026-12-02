local game = 'com.shatteredpixel.shatteredpixeldungeon.'
local java = spd.java
local Dungeon = java.import(game .. 'Dungeon')
local Item = java.import(game .. 'items.Item')
local Wand = java.import(game .. 'items.wands.Wand')
local GameScene = java.import(game .. 'scenes.GameScene')
local CellSelector = java.import(game .. 'scenes.CellSelector$Listener')
local ItemSelector = java.import(game .. 'windows.WndBag$ItemSelector')
local Messages = java.import(game .. 'messages.Messages')
local ModRuntime = java.import('dev.spdmaker.api.ModRuntime')
local Content = java.import('dev.spdmaker.bridge.ContentBundles')
local forms = require('forms')
local combat = require('combat')
local SHOT, IMBUE = 'DART_ROGUE_SHOT', 'DART_ROGUE_IMBUE'

spd.messages('en', 'lang/en.properties')
spd.messages('zh', 'lang/zh.properties')

local function text(key)
    local language = java.call(Messages, 'lang')
    return ModRuntime.text('dart_rogue:projector.' .. key, java.call(language, 'code'))
end

local function currentForm(self)
    local id = spd.class_state(self):get('form')
    return forms.valid(id) and id or forms.default
end

local function available(self, hero)
    return hero ~= nil and hero == Dungeon.hero and hero:isAlive() and hero.belongings:contains(self)
end

local function aim(self, hero)
    GameScene.selectCell(java.proxy(CellSelector, {
        prompt = function() return text('aim') end,
        onSelect = function(_, cell)
            if cell == nil or not available(self, hero) or self.curCharges <= 0
                or cell == hero.pos or not Dungeon.level:insideMap(cell) then return end

            local form = currentForm(self)
            local missile = forms.new(form)
            java.call(missile, 'level', java.call(self, 'level'))
            java.call(missile, 'quantity', 1)
            combat.prepare(missile, form)

            self.curCharges = self.curCharges - 1
            Item.updateQuickslot()
            -- The native cast animates, resolves the throw and spends the correct time. Its
            -- detach on this unowned, non-stackable missile returns the temporary item itself.
            missile:cast(hero, cell)
        end,
    }))
end

local function imbue(self, hero)
    GameScene.selectItem(java.proxy(ItemSelector, {
        textPrompt = function() return text('select_donor') end,
        itemSelectable = function(_, item)
            local form = forms.donor(item)
            return form ~= nil and form ~= currentForm(self)
        end,
        onSelect = function(_, item)
            if item == nil or not available(self, hero) or not hero.belongings:contains(item) then return end
            local form = forms.donor(item)
            if not form or form == currentForm(self) or item:detach(hero.belongings.backpack) == nil then return end
            spd.class_state(self):put('form', form)
            self.image = forms.image(form)
            Item.updateQuickslot()
            hero:spendAndNext(1)
        end,
    }))
end

-- Use Wand exclusively for item levels, charge persistence and the vanilla Charger buff.
-- Shadow shots use actual MissileWeapon instances, not the wand combat/targeting path.
local function rejectZap() end

local projector = spd.class('projector', 'Wand', {
    __init = function(self)
        self.unique, self.bones = true, false
        self.image = forms.image(forms.default)
        self:updateLevel()
        self.curCharges = self.maxCharges
    end,
    restoreFromBundle = function(self, super)
        super()
        self.unique, self.bones = true, false
        self.image = forms.image(currentForm(self))
    end,
    initialCharges = function() return 3 end,
    value = function() return 0 end,
    tryToZap = function() return false end,
    onZap = rejectZap,
    onHit = rejectZap,
    image = function(self) return forms.image(currentForm(self)) end,
    name = function(self) return text('name'):format(forms.preview(currentForm(self)):name()) end,
    desc = function() return text('desc') end,
    statsDesc = function(self) return text('stats'):format(self.curCharges, self.maxCharges) end,
    targetingPos = function(self, _, hero, cell) return forms.preview(currentForm(self)):throwPos(hero, cell) end,
    defaultAction = function(self)
        if self.curCharges > 0 then return SHOT end
        return nil
    end,
    actions = function(self, super)
        local actions = super()
        actions:remove(Wand.AC_ZAP)
        actions:remove(Item.AC_THROW)
        if self.curCharges > 0 then actions:add(SHOT) end
        actions:add(IMBUE)
        return actions
    end,
    actionName = function(_, super, action)
        if action == SHOT then return text('throw') end
        if action == IMBUE then return text('imbue') end
        return super()
    end,
    ['execute(Lcom/shatteredpixel/shatteredpixeldungeon/actors/hero/Hero;Ljava/lang/String;)V'] =
        function(self, super, hero, action)
            if action == Item.AC_DROP then return super() end
            if not available(self, hero) then return end
            if action == SHOT and self.curCharges > 0 then
                aim(self, hero)
            elseif action == IMBUE then
                imbue(self, hero)
            elseif action == Wand.AC_ZAP then
                rejectZap()
            end
        end,
})

-- Do not let the native Mage's Staff swallow the charge housing as if it were a real wand.
spd.hook_method(game .. 'items.weapon.melee.MagesStaff$1', 'itemSelectable', {
    after = function(_, allowed, item)
        if allowed and Content.id(item) == projector.id then return false end
    end,
})

require('hero')(projector.id)
