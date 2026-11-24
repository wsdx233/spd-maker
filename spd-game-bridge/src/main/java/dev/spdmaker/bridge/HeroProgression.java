package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.HeroIcon;
import com.shatteredpixel.shatteredpixeldungeon.ui.TalentsPane;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseAbility;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndChooseSubclass;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndHeroInfo;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndInfoArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndInfoSubclass;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.watabou.noosa.Image;
import com.watabou.utils.Random;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Vfs;
import dev.spdmaker.api.hero.HeroEffects;
import dev.spdmaker.api.hero.HeroSpec;
import dev.spdmaker.api.hero.SubclassSpec;
import dev.spdmaker.api.world.ActionContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class HeroProgression {
    public static final String SUBCLASS_KEY = "spd_bridge.subclass_id";
    private static final String SLOT = "SPD_MODDED";
    private static final int PAGE = 4;

    public interface SubclassHolder {
        String spdBridge$subclassId();
        void spdBridge$subclassId(String id);
    }

    private HeroProgression() { }

    public static boolean isSlot(HeroSubClass subclass) { return subclass != null && SLOT.equals(subclass.name()); }
    public static HeroSubClass slot() { return HeroSubClass.valueOf(SLOT); }

    public static String subclassId(Hero hero) {
        return hero != null && isSlot(hero.subClass) ? ((SubclassHolder) hero).spdBridge$subclassId() : null;
    }

    public static String armorAbilityId(Hero hero) {
        return hero != null && hero.armorAbility instanceof RegisteredArmorAbility ? abilityId(hero.armorAbility) : null;
    }

    public static String abilityId(ArmorAbility ability) {
        return ability instanceof RegisteredArmorAbility ? ((RegisteredArmorAbility) ability).id() : VanillaIds.id(ability);
    }

    public static void onChoose(Hero hero) {
        String id = subclassId(hero);
        SubclassSpec spec = ModRuntime.subclass(id);
        if (spec != null) effect(id, hero, spec.onChoose);
    }

    public static void onTurn(Hero hero) {
        String id = subclassId(hero);
        SubclassSpec spec = ModRuntime.subclass(id);
        if (spec != null) effect(id, hero, spec.onTurn);
    }

    static String namespace(String id) { return id.substring(0, id.indexOf(':')); }

    private static void effect(String id, Hero hero, HeroEffects.Effect effect) {
        if (effect == null || Dungeon.hero != hero || Dungeon.level == null || MirrorBundles.active() != null) return;
        ActionContext ctx = GameWorld.context(namespace(id), hero, null);
        ConsumableUse.run(() -> effect.run(ctx, ctx.hero()));
    }

    static String text(String id, String suffix, String fallback) {
        String value = Vfs.findText(id + suffix, Messages.lang().code());
        return value == null ? fallback : value;
    }

    public static String subclassName(String id) { return text(id, ".name", id); }

    static Image icon(String id, String art) {
        if (art == null) return null;
        Object vanilla = VanillaIds.value(art);
        if (vanilla instanceof HeroSubClass) return new HeroIcon((HeroSubClass) vanilla);
        Class<? extends ArmorAbility> ability = VanillaIds.type(art, ArmorAbility.class);
        if (ability != null) return new HeroIcon(Reflection.newInstance(ability));
        if (art.startsWith("vanilla:")) return null;
        try {
            Image image = new Image(namespace(id) + ":" + art);
            image.scale.set(16f / Math.max(image.width, image.height));
            return image;
        } catch (RuntimeException e) {
            com.watabou.noosa.Game.reportException(e);
            return null;
        }
    }

    public static boolean chooseSubclass(TengusMask mask, Hero hero) {
        if (!HeroArchetypes.isSlot(hero.heroClass)) return false;
        HeroSpec spec = HeroArchetypes.spec(hero);
        List<String> ids = spec != null && spec.subclasses != null ? spec.subclasses
                : Arrays.stream(HeroArchetypes.base(hero).subClasses()).map(VanillaIds::id).collect(java.util.stream.Collectors.toList());
        List<Choice> choices = new ArrayList<>();
        HeroSubClass previous = hero.subClass;
        String previousId = subclassId(hero);
        for (String id : ids) {
            Object vanilla = VanillaIds.value(id);
            String name;
            HeroSubClass subclass;
            SubclassSpec custom = ModRuntime.subclass(id);
            if (custom != null) {
                name = subclassName(id);
                subclass = slot();
            } else if (vanilla instanceof HeroSubClass && vanilla != HeroSubClass.NONE) {
                subclass = (HeroSubClass) vanilla;
                name = subclass.title();
            } else continue;
            java.util.function.BooleanSupplier use = () -> {
                if (Dungeon.hero != hero || !hero.isAlive() || !hero.belongings.contains(mask)
                        || HeroArchetypes.spec(hero) != spec || hero.subClass != previous
                        || !java.util.Objects.equals(previousId, subclassId(hero))) return false;
                ((SubclassHolder) hero).spdBridge$subclassId(custom == null ? null : id);
                mask.setCurrent(hero);
                mask.choose(subclass);
                HeroSkillTag.invalidate();
                return true;
            };
            choices.add(new Choice(name,
                    () -> custom == null ? new HeroIcon(subclass) : icon(id, custom.icon),
                    () -> custom == null ? new WndInfoSubclass(HeroArchetypes.base(hero), subclass)
                            : new SubclassDetails(hero, id, icon(id, custom.icon)), use));
        }
        showChoices(hero, mask, mask.name(), WndChooseSubclass.class, "message", true, choices);
        return true;
    }

    public static boolean chooseAbility(KingsCrown crown, Armor armor, Hero hero) {
        if (!HeroArchetypes.isSlot(hero.heroClass)) return false;
        HeroSpec spec = HeroArchetypes.spec(hero);
        List<String> ids = spec != null && spec.armorAbilities != null ? spec.armorAbilities
                : Arrays.stream(HeroArchetypes.base(hero).armorAbilities()).map(VanillaIds::id).collect(java.util.stream.Collectors.toList());
        ArmorAbility previous = hero.armorAbility;
        List<Choice> choices = new ArrayList<>();
        for (String id : ids) {
            ArmorAbility ability;
            if (ModRuntime.armorAbility(id) != null) ability = new RegisteredArmorAbility(id);
            else {
                Class<? extends ArmorAbility> builtin = VanillaIds.type(id, ArmorAbility.class);
                if (builtin == null) continue;
                ability = Reflection.newInstance(builtin);
            }
            java.util.function.BooleanSupplier use = () -> {
                if (Dungeon.hero != hero || !hero.isAlive() || hero.belongings.armor() != armor
                        || HeroArchetypes.spec(hero) != spec || hero.armorAbility != previous
                        || (crown != null && !hero.belongings.contains(crown))) return false;
                (crown == null ? new KingsCrown() : crown).upgradeArmor(hero, crown == null ? null : armor, ability);
                return true;
            };
            choices.add(new Choice(ability.name(), () -> new HeroIcon(ability),
                    () -> new WndInfoArmorAbility(HeroArchetypes.base(hero), ability), use));
        }
        Item source = crown == null ? armor : crown;
        showChoices(hero, source, source.name(), WndChooseAbility.class,
                crown == null ? "message_no_crown" : "message", crown != null, choices);
        return true;
    }

    private static final class Choice {
        final String name;
        final java.util.function.Supplier<Image> icon;
        final java.util.function.Supplier<WndTitledMessage> details;
        final java.util.function.BooleanSupplier use;

        Choice(String name, java.util.function.Supplier<Image> icon,
               java.util.function.Supplier<WndTitledMessage> details, java.util.function.BooleanSupplier use) {
            this.name = name;
            this.icon = icon;
            this.details = details;
            this.use = use;
        }
    }

    private static void showChoices(Hero hero, Item source, String title, Class<?> strings, String message,
                                    boolean random, List<Choice> choices) {
        if (choices.isEmpty()) {
            GLog.w("No progression choices are available.");
            return;
        }
        String description = Messages.get(strings, message);
        String randomLabel = Messages.get(strings, "random_title");
        if (Authority.active()) {
            String[] labels = choices.stream().map(choice -> choice.name).toArray(String[]::new);
            if (random) {
                labels = Arrays.copyOf(labels, labels.length + 1);
                labels[choices.size()] = randomLabel;
            }
            RoomPrompts.options(hero, source, title, description, labels, index -> {
                if (index == null) return;
                if (random && index == choices.size()) choices.get(Random.Int(choices.size())).use.getAsBoolean();
                else if (index >= 0 && index < choices.size()) select(choices.get(index));
            });
        } else showPage(title, description, strings, random ? randomLabel : null, choices, 0);
    }

    private static void showPage(String title, String description, Class<?> strings, String randomLabel,
                                 List<Choice> choices, int start) {
        int end = Math.min(start + PAGE, choices.size());
        List<Choice> shown = choices.subList(start, end);
        List<String> labels = new ArrayList<>();
        shown.forEach(choice -> labels.add(choice.name));
        int random = labels.size();
        if (randomLabel != null) labels.add(randomLabel);
        int previous = labels.size();
        if (start > 0) labels.add("←");
        int next = labels.size();
        if (end < choices.size()) labels.add("→");
        labels.add(Messages.get(strings, "cancel"));
        GameScene.show(new WndOptions(title, description, labels.toArray(new String[0])) {
            @Override protected boolean hasIcon(int index) { return index < shown.size(); }
            @Override protected Image getIcon(int index) { return shown.get(index).icon.get(); }
            @Override protected boolean hasInfo(int index) { return index < shown.size(); }
            @Override protected void onInfo(int index) { GameScene.show(shown.get(index).details.get()); }
            @Override protected void onSelect(int index) {
                if (index < shown.size()) {
                    Choice choice = shown.get(index);
                    confirm(strings, choice.icon.get(), choice.name, "are_you_sure", () -> select(choice));
                } else if (randomLabel != null && index == random) {
                    confirm(strings, null, randomLabel, "random_sure", () -> {
                        Choice choice = choices.get(Random.Int(choices.size()));
                        if (choice.use.getAsBoolean()) GameScene.show(choice.details.get());
                    });
                } else if (start > 0 && index == previous) {
                    showPage(title, description, strings, randomLabel, choices, start - PAGE);
                } else if (end < choices.size() && index == next) {
                    showPage(title, description, strings, randomLabel, choices, end);
                }
            }
        });
    }

    private static void confirm(Class<?> strings, Image icon, String title, String prompt, Runnable use) {
        GameScene.show(new WndOptions(icon, title, Messages.get(strings, prompt),
                Messages.get(strings, "yes"), Messages.get(strings, "no")) {
            @Override protected void onSelect(int index) { if (index == 0) use.run(); }
        });
    }

    private static void select(Choice choice) {
        if (choice.use.getAsBoolean()) Statistics.qualifiedForRandomVictoryBadge = false;
    }

    private static final class SubclassDetails extends WndTitledMessage {
        SubclassDetails(Hero hero, String id, Image icon) {
            super(icon, subclassName(id), text(id, ".desc", subclassName(id)));
            TalentsPane.TalentTierPane pane = HeroTalents.previewSubclass(HeroArchetypes.base(hero), id);
            pane.title.text(Messages.titleCase(Messages.get(WndHeroInfo.class, "talents")));
            pane.setRect(0, height + 5, width, pane.height());
            add(pane);
            resize(width, (int) pane.bottom());
        }
        @Override protected float targetHeight() { return super.targetHeight() - 40; }
    }
}
