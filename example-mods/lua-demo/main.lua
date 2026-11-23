spd.weapon("spark_blade", 1, "textures/spark_blade.png")
spd.weapon_drop("spark_blade", 10)
spd.grant("spark_blade")
spd.mob("spark_rat", 8, 11, 3, 1, 3)
spd.mob_spawn("spark_rat", 1, 3, 4)
spd.buff("spark_guard", 8, 1)
spd.messages("en", "lang/en.properties")
spd.messages("zh", "lang/zh.properties")

-- This counter lasts only as long as the current Lua revision.
local reads = 0
local function tr(key, fallback)
    return { key = "notes." .. key, fallback = fallback }
end
local notes_title = tr("title", "Spark Notes")
local notes_body = tr("body", "Every third hit from the spark blade carries a stronger charge.")

spd.title_menu.add("field_notes", {
    label = notes_title,
    icon = { png = "textures/spark_blade.png" },
    badge = function()
        if reads > 0 then return { text = tostring(reads), color = 0xffd573 } end
    end,
    on_click = function()
        spd.title_menu.options(notes_title, tr("prompt", "Open the field notes or reset the read count."), {
            tr("open", "Read notes"), tr("reset", "Reset counter"),
        }, function(index)
            if index == 1 then
                reads = math.min(99, reads + 1)
                spd.title_menu.message(notes_title, notes_body)
            else
                reads = 0
            end
        end)
    end,
    on_long_click = function()
        spd.title_menu.message(notes_title, notes_body)
    end,
})
spd.title_menu.move("field_notes", { section = "grid", after = "vanilla:journal" })

-- A counter lives on this particular weapon, not in the Lua VM.
local bonus = 2
spd.weapon_damage("spark_blade", function(base, state)
    local hits = (tonumber(state.hits) or 0) + 1
    state.hits = hits
    return base + bonus + (hits % 3 == 0 and 4 or 0)
end)

spd.mob_damage("spark_rat", function(base, state)
    state.hits = (tonumber(state.hits) or 0) + 1
    return base + 1
end)

spd.buff_damage("spark_guard", function(base, state)
    local blocks = (tonumber(state.blocks) or 0) + 1
    state.blocks = blocks
    return math.max(0, base - (blocks % 2))
end)
