package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.Tag;
import com.shatteredpixel.shatteredpixeldungeon.ui.TalentIcon;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.watabou.noosa.BitmapText;
import com.watabou.noosa.Image;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.hero.HeroEffects;
import dev.spdmaker.api.hero.SubclassSpec;
import dev.spdmaker.api.hero.TalentSpec;
import dev.spdmaker.api.meta.ActiveSkillSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.Targeting;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A dedicated action tag; never replaces the vanilla ActionIndicator's current action. */
public final class HeroSkillTag extends Tag {
    private static final int PAGE_SIZE = 4;
    private static volatile int revision;
    private int seenRevision = -1;
    private Hero seenHero;
    private HeroClass seenClass;
    private HeroSubClass seenSubclass;
    private Map<String, ActiveSkillSpec> seenSkills;
    private Map<String, TalentSpec> seenTalents;
    private Map<String, SubclassSpec> seenSubclasses;
    private Image art;
    private BitmapText badge;
    private float shownTime = Float.NaN;
    private boolean shownHeroReady;
    private List<Entry> choices = List.of();

    public HeroSkillTag() {
        super(0x44335C);
        visible = false;
    }

    public static void invalidate() { revision++; }

    @Override public void update() {
        super.update();
        Hero hero = HeroActions.enabled(Dungeon.hero) ? Dungeon.hero : null;
        HeroClass heroClass = hero == null ? null : hero.heroClass;
        HeroSubClass subclass = hero == null ? null : hero.subClass;
        var skills = ModRuntime.activeSkills();
        var talents = ModRuntime.talents();
        var subclasses = ModRuntime.subclasses();
        if (seenRevision != revision || hero != seenHero || heroClass != seenClass || subclass != seenSubclass
                || skills != seenSkills || talents != seenTalents || subclasses != seenSubclasses) {
            seenRevision = revision;
            seenHero = hero;
            seenClass = heroClass;
            seenSubclass = subclass;
            seenSkills = skills;
            seenTalents = talents;
            seenSubclasses = subclasses;
            choices = collect(hero, skills);
            shownTime = Float.NaN;
            boolean wasVisible = visible;
            visible = !choices.isEmpty();
            if (art != null) { remove(art); art.destroy(); art = null; }
            if (visible) {
                art = choices.size() == 1 ? choices.get(0).icon() : Icons.TALENT.get();
                add(art);
                if (badge == null) {
                    badge = new BitmapText(PixelScene.pixelFont);
                    badge.visible = false;
                } else remove(badge);
                add(badge);
                layout();
            }
            if (wasVisible != visible) GameScene.layoutTags();
        }
        if (!visible) return;
        float now = time();
        if (now == shownTime && hero.ready == shownHeroReady) return;
        shownTime = now;
        shownHeroReady = hero.ready;
        int count = 0;
        String display = "";
        if (choices.size() == 1) {
            Entry entry = choices.get(0);
            int status = entry.status(hero, now);
            count = status > 0 ? 1 : 0;
            if (status < 0) display = status < -999 ? "999+" : Integer.toString(-status);
            else if (entry.spec != null && entry.spec.charges > 1) display = Integer.toString(status);
        } else {
            for (Entry entry : choices) if (entry.status(hero, now) > 0) count++;
            display = count > 999 ? "999+" : Integer.toString(count);
        }
        if (!display.equals(badge.text())) {
            badge.text(display);
            badge.measure();
            badge.visible = !display.isEmpty();
            layout();
        }
        art.alpha(count > 0 && hero.ready ? 1f : 0.5f);
    }

    @Override protected void layout() {
        super.layout();
        float left = flipped ? right() - SIZE : x;
        if (art != null) {
            art.x = left + (SIZE - art.width()) / 2;
            art.y = y + (height() - art.height()) / 2;
            PixelScene.align(art);
        }
        if (badge != null) {
            badge.x = left + SIZE - badge.width() - 2;
            badge.y = bottom() - badge.baseLine() - 2;
            PixelScene.align(badge);
        }
    }

    @Override protected String hoverText() {
        return choices.size() == 1 ? choices.get(0).name() : "Skills";
    }

    @Override protected void onClick() {
        super.onClick();
        Hero hero = Dungeon.hero;
        if (!canAct(hero)) return;
        List<Entry> entries = collect(hero, ModRuntime.activeSkills());
        if (entries.size() == 1) cast(hero, entries.get(0));
        else if (!entries.isEmpty()) showPage(hero, entries, 0);
    }

    private static void showPage(Hero hero, List<Entry> entries, int start) {
        if (!canAct(hero)) return;
        int end = Math.min(start + PAGE_SIZE, entries.size());
        int count = end - start;
        boolean hasPrev = start > 0, hasNext = end < entries.size();
        String[] names = new String[count + (hasPrev ? 1 : 0) + (hasNext ? 1 : 0)];
        float now = time();
        for (int i = 0; i < count; i++) names[i] = entries.get(start + i).label(hero, now);
        if (hasPrev) names[count] = "←";
        if (hasNext) names[names.length - 1] = "→";
        GameScene.show(new WndOptions("Skills", "", names) {
            @Override protected boolean enabled(int i) { return i >= count || ready(hero, entries.get(start + i)); }
            @Override protected boolean hasIcon(int i) { return i < count; }
            @Override protected Image getIcon(int i) { return entries.get(start + i).icon(); }
            @Override protected void onSelect(int i) {
                if (i < count) cast(hero, entries.get(start + i));
                else showPage(hero, entries, hasPrev && i == count ? start - PAGE_SIZE : end);
            }
        });
    }

    private static List<Entry> collect(Hero hero, Map<String, ActiveSkillSpec> skills) {
        if (hero == null) return List.of();
        List<Entry> result = new ArrayList<>();
        for (HeroTalents.Learned talent : HeroTalents.learned(hero)) {
            if (talent.spec.activeSkill != null) result.add(new Entry(talent.id, false, talent.spec.activeSkill, null));
        }
        String id = HeroArchetypes.subclassId(hero);
        var subclass = ModRuntime.subclass(id);
        if (subclass != null && subclass.activeSkill != null) result.add(new Entry(id, true, subclass.activeSkill, null));
        for (var skill : skills.entrySet()) {
            if (rank(hero, skill.getValue()) > 0) result.add(new Entry(skill.getKey(), false, null, skill.getValue()));
        }
        return result;
    }

    static int rank(Hero hero, ActiveSkillSpec spec) {
        if (spec.heroId != null && !matches(spec.heroId, HeroArchetypes.id(hero), hero.heroClass)) return 0;
        if (spec.subclassId != null && !matches(spec.subclassId, HeroArchetypes.subclassId(hero), hero.subClass)) return 0;
        return spec.talentId == null ? 1 : HeroTalents.points(hero, spec.talentId);
    }

    private static boolean matches(String requested, String registered, Enum<?> vanilla) {
        if (registered != null) return requested.equals(registered);
        return vanilla != null && (requested.equals(VanillaIds.id(vanilla))
                || requested.equals("vanilla:" + vanilla.name().toLowerCase(Locale.ROOT)));
    }

    private static ActiveSkillState state(Hero hero) {
        return ((ActiveSkillState.Holder) hero).spdBridge$activeSkillState();
    }

    private static float time() { return Statistics.duration + Actor.now(); }

    private static boolean canAct(Hero hero) {
        return HeroActions.enabled(hero) && hero.ready && hero.isAlive();
    }

    private static boolean ready(Hero hero, Entry entry) {
        return canAct(hero) && entry.currentRank(hero) > 0 && entry.status(hero, time()) > 0;
    }

    private static void cast(Hero hero, Entry entry) {
        if (!ready(hero, entry)) return;
        switch (entry.targeting()) {
            case CELL:
                HeroActions.context(hero, entry.id).world().chooseCell(entry.name(), cell -> use(hero, entry, cell));
                break;
            case ITEM:
                HeroActions.context(hero, entry.id).world().chooseItem(entry.name(), entry.spec.itemFilter,
                        item -> use(hero, entry, item));
                break;
            default: use(hero, entry, null); break;
        }
    }

    private static void use(Hero hero, Entry entry, Object selection) {
        if (!canAct(hero)) return;
        int rank = entry.currentRank(hero);
        if (rank <= 0) return;
        float now = time();
        HeroEffects.Cast callback;
        if (entry.spec != null) {
            if (!state(hero).spend(entry.id, entry.spec, now)) return;
            callback = entry.spec.onCast;
        } else {
            if (entry.status(hero, now) <= 0) return;
            ((ModDataComponent.Holder) hero).spdBridge$modData().putFloat(entry.cooldownKey(), now + entry.legacy.cooldown);
            callback = entry.legacy.onCast;
        }
        ConsumableUse.run(() -> {
            ActionContext ctx = HeroActions.context(hero, entry.id);
            var handle = ctx.hero();
            callback.run(ctx, handle, entry.targeting() == Targeting.SELF ? handle : selection, rank);
        });
        hero.spendAndNext(Actor.TICK);
    }

    private static final class Entry {
        final String id;
        final boolean subclass;
        final HeroEffects.Skill legacy;
        final ActiveSkillSpec spec;

        Entry(String id, boolean subclass, HeroEffects.Skill legacy, ActiveSkillSpec spec) {
            this.id = id;
            this.subclass = subclass;
            this.legacy = legacy;
            this.spec = spec;
        }

        Targeting targeting() { return spec == null ? legacy.targeting : spec.targeting; }

        int currentRank(Hero hero) {
            if (spec != null) return ModRuntime.activeSkill(id) == spec ? rank(hero, spec) : 0;
            if (subclass) {
                SubclassSpec current = ModRuntime.subclass(id);
                return current != null && current.activeSkill == legacy && id.equals(HeroArchetypes.subclassId(hero)) ? 1 : 0;
            }
            TalentSpec current = ModRuntime.talent(id);
            return current != null && current.activeSkill == legacy ? HeroTalents.points(hero, id) : 0;
        }

        String name() { return HeroArchetypes.text(id + ".name", id); }
        String label(Hero hero, float now) {
            String name = Messages.titleCase(name());
            int status = status(hero, now);
            if (status < 0) return name + " (" + -status + ")";
            return spec != null && spec.charges > 1 ? name + " (" + status + "/" + spec.charges + ")" : name;
        }
        Image icon() {
            String icon = spec == null ? legacy.icon : spec.icon;
            Image image = HeroProgression.icon(id, icon);
            if (image == null) {
                var talent = HeroTalents.vanilla(icon);
                if (talent != null) image = new TalentIcon(talent);
            }
            if (image == null && icon != null && icon.startsWith("vanilla:")) {
                try { image = Icons.valueOf(icon.substring("vanilla:".length()).toUpperCase(Locale.ROOT)).get(); }
                catch (IllegalArgumentException ignored) { /* Not a vanilla interface icon. */ }
            }
            return image == null ? Icons.TALENT.get() : image;
        }
        /** Positive for usable charges, negative for turns until usable. */
        int status(Hero hero, float now) {
            float next;
            if (spec == null) {
                next = ((ModDataComponent.Holder) hero).spdBridge$modData().getFloat(cooldownKey(), 0);
                if (next <= now) return 1;
            } else {
                ActiveSkillState.Status status = state(hero).status(id, spec, now);
                if (status.charges > 0) return status.charges;
                next = status.next;
            }
            return -Math.max(1, (int) Math.ceil(next - now));
        }
        String cooldownKey() { return id + (subclass ? ".subclass_cooldown" : ".talent_cooldown"); }
    }
}
