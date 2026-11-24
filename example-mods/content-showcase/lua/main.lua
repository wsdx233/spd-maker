-- The Glassworks: the same content and progression as the Java example.
spd.messages("en", "en.properties")

local icon = "textures/ward.png"
local seed = "vanilla:sungrass_seed"
local quest = "return_the_lens"
local challenge = "thin_draughts"
local keeper = "Keeper Tansy"

spd.challenge(challenge, {
    name = "Thin Draughts", icon = "textures/tonic.png",
    desc = "Dew Tonic restores 3 HP instead of 8. Other healing is unchanged.",
})

spd.potion("dew_tonic", {
    texture = "textures/tonic.png", identified = true, price = 6, alchemy_energy = 1,
    on_drink = function(ctx, hero)
        local thin = ctx.world:has_challenge(ctx:id(challenge))
        hero:heal(thin and 3 or 8)
        ctx.world:log(thin and "Thin Draughts weakens the dew tonic." or "The dew tonic soothes your wounds.")
    end,
})
spd.scroll("ward_scroll", {
    texture = "textures/scroll.png", identified = true, price = 10, alchemy_energy = 1,
    on_read = function(ctx, hero)
        hero:add_shield(6)
        ctx.world:log("A paper ward unfolds around you.")
    end,
})
spd.artifact("ward_lantern", {
    texture = "textures/lantern.png",
    charge_cap = {base = 3}, charge_rate = {base = 0.25},
    active_action = {key = "KINDLE", cost = 1, time = 1},
    on_activate = function(ctx, hero)
        hero:add_shield(4)
        ctx.world:log("The ward lantern flares.")
    end,
})
spd.item("brass_lens", {texture = "textures/lens.png", unique = true, price = 0, alchemy_energy = 0})
spd.recipe("etch_ward", {
    inputs = {{id = "dew_tonic", qty = 1}, {id = seed, qty = 1}}, energy_cost = 2,
    output = {id = "ward_scroll", qty = 1},
})

spd.talent("pocket_ward", {
    icon = icon,
    active_skill = {
        icon = icon, cooldown = 6, targeting = "self",
        on_cast = function(ctx, hero, target, points) hero:add_shield(2 * points) end,
    },
})
spd.talent("paper_armour", {
    tier = 2, icon = icon,
    on_scroll_used = function(ctx, hero, points) hero:add_shield(points) end,
})
spd.talent("second_wind", {
    tier = 3, max_points = 3, icon = icon,
    on_kill = function(ctx, hero, victim, points) hero:heal(points) end,
})
spd.talent("bright_flame", {
    tier = 4, max_points = 3, icon = icon,
    on_artifact_used = function(ctx, hero, points) hero:add_shield(points) end,
})
spd.subclass("lamplighter", {icon = icon, tier3_talents = {"second_wind"}})
spd.armor_ability("beacon", {
    icon = icon, targeting = "self", tier4_talents = {"bright_flame"},
    on_activate = function(ctx, hero) hero:add_shield(10) end,
})
spd.hero("glasswright", {
    base = "warrior", color = 0x72dbc5, avatar = icon,
    talents = {tier1 = {"pocket_ward"}, tier2 = {"paper_armour"}, tier3 = {}},
    subclasses = {"lamplighter"}, armor_abilities = {"beacon"},
    kit = {items = {{id = "dew_tonic"}, {id = "ward_scroll"}}},
})

spd.npc("tansy", {
    quest_id = quest,
    on_interact = function(ctx, hero)
        local world = ctx.world
        local data = world:dungeon_data()
        local stage = data:get(quest, "new")
        if stage == "complete" then
            world:open_shop({
                {id = ctx:id("dew_tonic"), price = 6},
                {id = ctx:id("ward_scroll"), price = 10},
                {id = seed, price = 4},
            })
            return
        end
        local lens = hero:find_item(ctx:id("brass_lens"))
        if lens and hero:remove_item(lens, 1) then
            data:put(quest, "complete")
            hero:add_gold(25)
            hero:add_energy(2)
            world:message(keeper, "My brass lens! Take 25 gold and 2 energy. Try a Dew Tonic and a "
                .. "Sungrass seed in my alchemy pot. Talk to me again to trade.")
        elseif stage == "new" then
            data:put(quest, "searching")
            world:message(keeper, "A rat made off with my Brass Lens. Check the chest in the east room "
                .. "and bring it back. The Ward Lantern on the west shelf is yours to borrow.")
        else
            world:message(keeper, "The Brass Lens is in the chest east of here. Bring it back when you find it.")
        end
    end,
})

spd.floor("glassworks", {
    branch_id = "glassworks_route", depths = {1}, entry = {from_depth = 1, room = "portal"},
    base_theme = "prison", builder = "custom", mob_limit = 0,
    on_build_map = function(ctx, map)
        map:resize(19, 11)
        map:fill("wall")
        map:rect(1, 1, 17, 9, "empty")
        map:line(3, 5, 17, 5, "empty_deco")
        map:rect(9, 1, 1, 3, "wall")
        map:rect(9, 7, 1, 3, "wall")
        map:set_terrain(map:cell(5, 7), "alchemy")
        map:set_entrance(map:cell(2, 5))
        return true
    end,
    on_populate = function(ctx, map)
        map:place_npc(ctx:id("tansy"), map:cell(4, 4))
        map:drop_item(ctx:id("ward_lantern"), map:cell(5, 3), {identified = true, cursed = false})
        map:drop_item(ctx:id("dew_tonic"), map:cell(4, 7), {quantity = 2})
        map:drop_item(seed, map:cell(6, 7), {quantity = 2})
        map:place_chest(map:cell(16, 5), ctx:id("brass_lens"))
        map:spawn_mob("vanilla:rat", map:cell(14, 4))
    end,
    on_enter = function(ctx)
        ctx.world:log("You enter the Glassworks. Keeper Tansy is by the stairs.")
    end,
})
