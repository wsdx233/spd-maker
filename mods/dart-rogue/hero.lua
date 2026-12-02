return function(projector)
    local function talent(id, tier, icon, skill)
        spd.talent(id, {
            tier = tier, max_points = tier == 3 and 3 or 2,
            icon = 'vanilla:' .. icon, active_skill = skill,
        })
    end

    talent('fine_edge', 1, 'sucker_punch')
    talent('soot', 1, 'go_for_the_eyes')
    talent('keen_eye', 1, 'farsight')
    talent('thin_smoke', 1, 'protective_shadows')
    talent('false_step', 2, 'expose_weakness')
    talent('pinning_hit', 2, 'striking_force')
    talent('longshot', 2, 'projectile_momentum')
    talent('fade', 2, 'inscribed_stealth', {
        icon = 'vanilla:inscribed_stealth', targeting = 'self', cooldown = 18,
        on_cast = function(_, hero, _, points)
            hero:apply_buff('vanilla:invisibility', {duration = 1 + points})
        end,
    })
    talent('needle_tip', 3, 'assassins_reach')
    talent('clean_exit', 3, 'lethal_haste')

    talent('patient_aim', 3, 'patient_strike')
    talent('execution', 3, 'enhanced_lethality')
    talent('withdraw', 3, 'speedy_stealth')
    spd.subclass('nightstalker', {
        icon = 'vanilla:subclass_assassin',
        tier3_talents = {'patient_aim', 'execution', 'withdraw'},
    })

    talent('deep_shadow', 3, 'fear_the_reaper')
    talent('binding_smoke', 3, 'shadow_step')
    talent('dark_aegis', 3, 'deathly_durability')
    spd.subclass('shadebinder', {
        icon = 'vanilla:subclass_freerunner',
        tier3_talents = {'deep_shadow', 'binding_smoke', 'dark_aegis'},
    })

    spd.hero('rogue', {
        base = 'rogue', avatar = 'art/avatar.png', color = 0x9c80bd,
        kit = {items = {{id = projector, identified = true, quickslot = 0}}},
        talents = {
            tier1 = {'fine_edge', 'soot', 'keen_eye', 'thin_smoke'},
            tier2 = {'false_step', 'pinning_hit', 'longshot', 'fade'},
            tier3 = {'needle_tip', 'clean_exit'},
        },
        subclasses = {'nightstalker', 'shadebinder'},
    })
end
