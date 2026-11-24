package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import dev.spdmaker.api.meta.ActiveSkillSpec;
import org.junit.Test;

import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;

public class HeroSkillTagTest {
    @Test public void bindingsMatchVanillaHeroSubclassAndLearnedTalentTogether() {
        Hero hero = new Hero();
        hero.heroClass = HeroClass.WARRIOR;
        hero.subClass = HeroSubClass.GLADIATOR;
        ActiveSkillSpec skill = new ActiveSkillSpec.Builder().hero("vanilla:warrior")
                .subclass("vanilla:subclass_gladiator").talent("vanilla:hearty_meal")
                .onCast((ctx, self, target, points) -> { }).build();

        assertEquals(0, HeroSkillTag.rank(hero, skill));
        LinkedHashMap<Talent, Integer> tier = new LinkedHashMap<>();
        tier.put(Talent.HEARTY_MEAL, 2);
        hero.talents.add(tier);
        assertEquals(2, HeroSkillTag.rank(hero, skill));
        hero.subClass = HeroSubClass.BERSERKER;
        assertEquals(0, HeroSkillTag.rank(hero, skill));
        hero.subClass = HeroSubClass.GLADIATOR;
        hero.heroClass = HeroClass.MAGE;
        assertEquals(0, HeroSkillTag.rank(hero, skill));
    }
}
