spd.weapon("blade", 1, "textures/blade.png")
spd.messages("en", "lang/en.properties")
spd.messages("zh", "lang/zh.properties")
spd.grant("blade")

spd.weapon_damage("blade", function(base, state)
    -- This counter follows the weapon through reloads and save/load.
    local hits = (tonumber(state.hits) or 0) + 1
    state.hits = hits
    return base + (hits % 3 == 0 and 2 or 0)
end)
