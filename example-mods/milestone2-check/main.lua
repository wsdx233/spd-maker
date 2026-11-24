-- Exercises real item actions and alchemy, without depending on the other example mods.
local prefix = 'm2_validation:'

spd.potion('tonic', {
    texture = 'textures/tonic.png', style = 'drinkable',
    identified = false, drop_weight = 10000, alchemy_energy = 4,
    on_drink = function(ctx, hero, item)
        hero:heal(4)
        ctx.world.dungeon_data().inc('drunk', 1)
    end,
})

spd.scroll('inscription', {
    targeting = 'none', identified = false,
    on_read = function(ctx, hero, item)
        ctx.world.dungeon_data().inc('read', 1)
    end,
})

spd.artifact('compass', {
    charge_cap = { base = 4, per_lvl = 1 },
    active_action = { key = 'ACTIVATE', cost = 1, time = 1 },
    targeting = 'none',
    on_activate = function(ctx, hero, item, target)
        item:state().inc('uses', 1)
    end,
})

spd.wand('lumen', {
    initial_charges = 3, max_charges = 4,
    on_zap = function(ctx, hero, cell, wand)
        assert(cell >= 0)
        ctx.world.dungeon_data().inc('zaps', 1)
    end,
})

spd.ring('band', {
    identified = true,
    stat_modifiers = { strength = 2 },
})

spd.armor('mantle', { tier = 2 })

spd.recipe('etch', {
    inputs = {{ id = 'tonic', qty = 1 }, { id = 'vanilla:food_ration', qty = 1 }},
    energy_cost = 2,
    output = { id = 'inscription', qty = 2 },
})

spd.grant(prefix .. 'tonic', { quantity = 3 })
spd.grant(prefix .. 'inscription', { quantity = 2 })
spd.grant(prefix .. 'compass', { identified = true, cursed = false })
spd.grant(prefix .. 'lumen', { identified = true, cursed = false })
spd.grant(prefix .. 'band', { identified = true, cursed = false })
spd.grant(prefix .. 'mantle', { identified = true, cursed = false })
