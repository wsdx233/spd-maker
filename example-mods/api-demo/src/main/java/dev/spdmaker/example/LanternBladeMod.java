package dev.spdmaker.example;

import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.SpdMod;

public final class LanternBladeMod implements SpdMod {
    @Override
    public void register(ModContext context) {
        context.meleeWeapon("lantern_blade", 2, "textures/lantern_blade.png");
        context.weaponDrop("lantern_blade", 20);
        context.mob("cinder_rat", 11, 9, 2, 1, 4);
        context.mobSpawn("cinder_rat", 1, 4, 40);
        context.buff("lamplight", 4f, 1);
        context.messages("en", "lang/items.properties");
        context.messages("zh", "lang/items_zh.properties");
        String blade = context.id("lantern_blade");
        context.onHeroStart(inventory -> inventory.accept(blade));
        String lamplight = context.id("lamplight");
        context.on(Events.MeleeDamage.class, 0, event -> {
            if (event.attacker.isHero() && blade.equals(event.weaponId) && event.damage() > 0) {
                event.setDamage(event.damage() + 1);
                event.attacker.applyBuff(lamplight);
            }
        });
    }
}
