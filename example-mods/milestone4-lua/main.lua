local branch = "m4_cartographer:orrery"

spd.mob("sentinel", 42, 12, 4, 4, 7)
spd.potion("blue_dew", {
    -- Localized name and description are in en.properties.
    on_drink = function(ctx, hero) hero:heal(5) end,
})
spd.trap("ratchet", {
    name = "Ratchet trap", color = 2, shape = 1,
    visible = true, searchable = true,
    on_trigger = function(ctx, cell, actor)
        ctx.world:log("The ratchet snaps!")
        if actor then actor:damage(3) end
    end,
})
spd.plant("moonmoss", {
    name = "Moonmoss", alchemy_potion = "blue_dew",
    on_trigger = function(ctx, cell, actor)
        if actor then actor:heal(4) end
    end,
})
spd.blob("pollen", {color = 0xf2bc5c, particle_style = "mist", decay = 2})

spd.room("orrery_gallery", {
    kind = "standard", depths = {1, 1}, min_width = 6, max_width = 8,
    min_height = 6, max_height = 8, weight = 30,
    on_paint = function(ctx, room)
        if ctx:branch() ~= 0 then
            local center = room:center()
            room:rect(2, 2, 2, 2, "empty_deco")
            room:plant(center.x, center.y, "moonmoss")
            room:drop(center.x + 1, center.y, "moonmoss", {quantity = 3})
        end
    end,
})

spd.floor("gallery", {
    branch = branch, depths = {1}, entry = {from_depth = 2, room = "special"},
    base_theme = "prison", builder = "loop", size = {standard_rooms = {6, 7}},
    mob_limit = 0, traps = {{id = "ratchet", weight = 1}},
    guaranteed_loot = {{id = "moonmoss", count = 3}},
    on_populate = function(ctx, editor)
        local trap = editor:random_empty_cell()
        if trap >= 0 then editor:place_trap("ratchet", trap, true) end
        local moss = editor:random_empty_cell()
        if moss >= 0 then editor:place_plant("moonmoss", moss) end
        local gas = editor:random_empty_cell()
        if gas >= 0 then editor:seed_blob("pollen", gas, 12) end
    end,
    on_enter = function(ctx) ctx.world:log("You enter the orrery gallery.") end,
})

spd.floor("sanctuary", {
    branch = branch, depths = {2}, base_theme = "city", builder = "custom", mob_limit = 0,
    boss = {enabled_depths = {2}, mob = "sentinel", seal_on_enter = true, unseal_on_boss_death = true},
    on_build_map = function(ctx, editor)
        editor:resize(17, 13)
        editor:fill("wall")
        editor:rect(1, 1, 15, 11, "empty")
        editor:border(3, 3, 11, 7, "empty_deco")
        editor:set_entrance(editor:cell(2, 6))
        editor:set_exit(editor:cell(14, 6))
        return true
    end,
})

spd.floor("observatory", {
    branch = 0, depths = {27}, connect_after_depth = 26, base_theme = "halls",
    builder = "line", size = {standard_rooms = {5, 6}, special_rooms = {0, 0}},
    guaranteed_loot = {{id = "blue_dew", count = 1}},
})
