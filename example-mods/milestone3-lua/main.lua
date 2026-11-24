spd.messages('en', 'en.properties')

local icon = 'art/icon.png'
spd.talent('spark', {
    icon = icon,
    on_upgrade = function(ctx, hero, points) hero:data():put('spark_rank', points) end,
    active_skill = {
        icon = icon,
        cooldown = 5,
        targeting = 'self',
        on_cast = function(ctx, hero, target, points) hero:add_shield(points * 2) end,
    },
})
spd.talent('ember', {tier = 2, icon = icon})
for _, name in ipairs({'flare', 'wick', 'lantern'}) do
    spd.talent(name, {tier = 3, icon = icon, max_points = 3})
end
for _, name in ipairs({'beacon', 'dawn', 'daybreak'}) do
    spd.talent(name, {tier = 4, icon = icon, max_points = 3})
end
for _, name in ipairs({'cinder', 'firewatch'}) do
    spd.subclass(name, {
        icon = icon,
        tier3_talents = {'flare', 'wick', 'lantern'},
        on_choose = function(ctx, hero) hero:data():put('path', name) end,
    })
end
for _, name in ipairs({'afterglow', 'bonfire', 'sunrise'}) do
    spd.armor_ability(name, {
        icon = icon,
        tier4_talents = {'beacon', 'dawn', 'daybreak'},
        on_activate = function(ctx, hero, cell) hero:add_shield(8) end,
    })
end
spd.hero('lamplighter', {
    base = 'mage',
    spritesheet = 'art/hero.png', splash = 'art/splash.png', avatar = icon,
    color = 0xefb077,
    talents = {tier1 = {'spark'}, tier2 = {'ember'}, tier3 = {}},
    subclasses = {'cinder', 'firewatch'},
    armor_abilities = {'afterglow', 'bonfire', 'sunrise'},
})
spd.replace_talent('vanilla:mage', 'vanilla:backup_barrier', 'spark')
