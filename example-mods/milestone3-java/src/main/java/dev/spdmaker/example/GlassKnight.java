package dev.spdmaker.example;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.SpdMod;
import dev.spdmaker.api.hero.HeroEffects;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.world.Targeting;

import java.util.List;

/** Java half of the Milestone 3 progression acceptance fixture. */
public final class GlassKnight implements SpdMod {
    private static final String ICON = "art/icon.png";

    @Override public void register(ModContext mod) {
        mod.messages("en", "en.properties");
        mod.talent("facet", t -> t.icon(ICON)
                .onUpgrade((ctx, hero, points) -> hero.data().putInt("facet_rank", points))
                .activeSkill(new HeroEffects.Skill(ICON, 5, Targeting.SELF,
                        (ctx, hero, target, points) -> hero.addShield(2 * points))));
        mod.talent("glint", t -> t.tier(2).icon(ICON)
                .onMeleeAttack((ctx, hero, other, damage, points) -> damage + points));
        List<String> tier3 = series(mod, "prism_", 3);
        List<String> tier4 = series(mod, "dome_", 4);
        for (String id : List.of("cutglass", "lookingglass")) {
            mod.subclass(id, s -> s.icon(ICON).tier3Talents(tier3)
                    .onChoose((ctx, hero) -> hero.data().put("path", id)));
        }
        for (String id : List.of("refraction", "splinter", "mirrorwall")) {
            mod.armorAbility(id, a -> a.icon(ICON).tier4Talents(tier4)
                    .onActivate((ctx, hero, cell) -> hero.addShield(8)));
        }
        mod.hero("glass_knight", h -> h.base(HeroSpec.Base.WARRIOR).color(0x8bd7ef)
                .spritesheet("art/hero.png").splash("art/splash.png").avatar(ICON)
                .tier1(List.of(mod.id("facet"))).tier2(List.of(mod.id("glint"))).tier3(List.of())
                .subclasses(List.of(mod.id("cutglass"), mod.id("lookingglass")))
                .armorAbilities(List.of(mod.id("refraction"), mod.id("splinter"), mod.id("mirrorwall"))));
        mod.injectTalent("vanilla:warrior", 1, mod.id("facet"));
    }

    private static List<String> series(ModContext mod, String prefix, int tier) {
        for (int i = 1; i <= 3; i++) mod.talent(prefix + i, t -> t.icon(ICON).tier(tier).maxPoints(3));
        return List.of(mod.id(prefix + 1), mod.id(prefix + 2), mod.id(prefix + 3));
    }
}
