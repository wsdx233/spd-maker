package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.mage.WildMagic;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.NPC;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.DriedRose;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.MasterThievesArmband;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.InventoryScroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.ExoticPotion;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfDivineInspiration;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfDragonsBreath;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.exotic.PotionOfMastery;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfEnchantment;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfMetamorphosis;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.exotic.ScrollOfSirensSong;
import com.shatteredpixel.shatteredpixeldungeon.items.spells.MagicalInfusion;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndSupportPrompt;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem;
import com.watabou.noosa.audio.Sample;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/** An authority-only continuation. No client-provided class or callback is ever instantiated. */
public final class RoomPrompts {
    public enum Kind { CELL, ITEM, OPTIONS, SUBCLASS, ABILITY, BUY, SELL, ALCHEMY, UPGRADE, REWARD, ENCHANTMENT, AUGMENT, GHOST_OUTFIT, DIVINATION, GIFT_QUANTITY }

    /** Lets the client identify its selector after vanilla replaces the bag on a tab change. */
    public interface BagAccess {
        WndBag.ItemSelector roomSelector();
    }

    private static Consumer<Request> sink;
    private static GeneratedInscription activeInscription;

    private static final class GeneratedInscription {
        final Hero owner;
        final Item item;
        final Level level;

        GeneratedInscription(Hero owner, Item item) {
            this.owner = owner;
            this.item = item;
            this.level = Dungeon.level;
        }

        boolean validFor(Hero hero) {
            return owner == hero && hero.isAlive() && Authority.active()
                    && Dungeon.hero == hero && Dungeon.level == level;
        }
    }

    private RoomPrompts() { }

    public static Authority.Scope capture(Consumer<Request> receiver) {
        if (!Authority.active() || sink != null) throw new IllegalStateException("Invalid prompt scope");
        sink = receiver;
        return () -> sink = null;
    }

    private static boolean capturing() { return Authority.active() && sink != null; }

    public static boolean capturingSpellbookRead() { return capturing(); }

    /** A recalled inscription or spellbook roll is an exact transient item, never a backpack stack. */
    public static void useGeneratedInscription(Hero hero, Item source, Runnable use) {
        GeneratedInscription previous = activeInscription;
        Object user = get(Fields.USER), item = get(Fields.ITEM);
        Field identification = identificationField(source);
        Object previousIdentification = identification == null ? null : get(identification);
        try {
            activeInscription = new GeneratedInscription(hero, source);
            set(Fields.USER, hero);
            set(Fields.ITEM, source);
            use.run();
        } finally {
            if (identification != null) set(identification, previousIdentification);
            set(Fields.ITEM, item);
            set(Fields.USER, user);
            activeInscription = previous;
        }
    }

    /** Vanilla Recall schedules an anonymous callback after setting its newly created stone current. */
    public static void throwRecalledStone(Hero hero, Runnable use) {
        useGeneratedInscription(hero, (Item) get(Fields.ITEM), use);
    }

    public static boolean usingGeneratedInscription(Hero hero, Item source) {
        return activeInscription != null && activeInscription.item == source && activeInscription.validFor(hero);
    }

    private static final class Fields {
        static final Field USER = field(Item.class, "curUser");
        static final Field THROWER = field(Item.class, "thrower"), ZAPPER = field(Wand.class, "zapper");
        static final Field STAFF_WAND = field(MagesStaff.class, "wand");
        static final Field ITEM = field(Item.class, "curItem");
        static final Field[] IDENTIFICATION = java.util.stream.Stream.of(InventoryScroll.class,
                ScrollOfEnchantment.class, ScrollOfMetamorphosis.class, ScrollOfSirensSong.class,
                PotionOfDivineInspiration.class, PotionOfDragonsBreath.class, PotionOfMastery.class)
                .map(type -> field(type, "identifiedByUse")).toArray(Field[]::new);
    }

    static Field[] identificationFields() { return Fields.IDENTIFICATION; }

    private static Field identificationField(Item source) {
        if (source == null) return null;
        for (Field field : Fields.IDENTIFICATION) {
            if (field.getDeclaringClass().isInstance(source)) return field;
        }
        return null;
    }

    private static boolean detached(Item source) {
        Field field = identificationField(source);
        return field != null && (boolean) get(field);
    }

    private static final class RewardOffer {
        final List<Item> items;
        final NPC npc;
        final Level level;
        final BooleanSupplier valid;

        RewardOffer(NPC npc, Item first, Item second, BooleanSupplier valid) {
            items = List.of(first, second);
            this.npc = npc;
            this.level = Dungeon.level;
            this.valid = valid;
        }
    }

    public static final class Discoveries {
        public final int scrollImage;
        public final List<Item> items;

        private Discoveries(Scroll scroll, List<Item> items) {
            this.scrollImage = scroll.image();
            this.items = List.copyOf(items);
        }
    }

    public static final class Request {
        public final Kind kind;
        public final String title, body;
        public final String[] options;
        private final CellSelector.Listener cell;
        private final WndBag.ItemSelector item;
        private final Consumer<Integer> option;
        private final Hero owner;
        private final Item source;
        private final boolean identified;
        private final GeneratedInscription generated;
        private final int progressionChoices;
        private final BooleanSupplier progressionValid;
        private final int stockCell, tradeChoices;
        public final boolean alchemy;
        public final RoomAlchemy.Workbench workbench;
        public final Item targetItem;
        private final RewardOffer reward;
        public final List<String> enchantmentInfo;
        public final Discoveries discoveries;
        private final IntPredicate instantChoice;

        private Request(Kind kind, String title, String body, String[] options,
                        CellSelector.Listener cell, WndBag.ItemSelector item, Consumer<Integer> option) {
            this(kind, title, body, options, cell, item, option, (Hero) get(Fields.USER),
                    (Item) get(Fields.ITEM), detached((Item) get(Fields.ITEM)));
        }

        private Request(Kind kind, String title, String body, String[] options,
                        CellSelector.Listener cell, WndBag.ItemSelector item, Consumer<Integer> option,
                        Hero owner, Item source, boolean identified) {
            this(kind, title, body, options, cell, item, option, owner, source, identified, 0, null);
        }

        private Request(Kind kind, String title, String body, String[] options,
                        CellSelector.Listener cell, WndBag.ItemSelector item, Consumer<Integer> option,
                        Hero owner, Item source, boolean identified, int progressionChoices, BooleanSupplier progressionValid) {
            this(kind, title, body, options, cell, item, option, owner, source, identified,
                    progressionChoices, progressionValid, -1, 0);
        }

        private Request(Kind kind, String title, String body, String[] options,
                        CellSelector.Listener cell, WndBag.ItemSelector item, Consumer<Integer> option,
                        Hero owner, Item source, boolean identified, int progressionChoices, BooleanSupplier progressionValid,
                        int stockCell, int tradeChoices) {
            this(kind, title, body, options, cell, item, option, owner, source, identified,
                    progressionChoices, progressionValid, stockCell, tradeChoices, false, null);
        }

        private Request(Kind kind, String title, String body, String[] options,
                        CellSelector.Listener cell, WndBag.ItemSelector item, Consumer<Integer> option,
                        Hero owner, Item source, boolean identified, int progressionChoices, BooleanSupplier progressionValid,
                        int stockCell, int tradeChoices, boolean alchemy, RoomAlchemy.Workbench workbench) {
            this(kind, title, body, options, cell, item, option, owner, source, identified,
                    progressionChoices, progressionValid, stockCell, tradeChoices, alchemy, workbench, null, null, List.of(), null);
        }

        private Request(Kind kind, String title, String body, String[] options,
                        CellSelector.Listener cell, WndBag.ItemSelector item, Consumer<Integer> option,
                        Hero owner, Item source, boolean identified, int progressionChoices, BooleanSupplier progressionValid,
                        int stockCell, int tradeChoices, boolean alchemy, RoomAlchemy.Workbench workbench,
                        Item targetItem, RewardOffer reward, List<String> enchantmentInfo, Discoveries discoveries) {
            this(kind, title, body, options, cell, item, option, owner, source, identified,
                    progressionChoices, progressionValid, stockCell, tradeChoices, alchemy, workbench,
                    targetItem, reward, enchantmentInfo, discoveries, null);
        }

        private Request(Kind kind, String title, String body, String[] options,
                        CellSelector.Listener cell, WndBag.ItemSelector item, Consumer<Integer> option,
                        Hero owner, Item source, boolean identified, int progressionChoices, BooleanSupplier progressionValid,
                        int stockCell, int tradeChoices, boolean alchemy, RoomAlchemy.Workbench workbench,
                        Item targetItem, RewardOffer reward, List<String> enchantmentInfo, Discoveries discoveries,
                        IntPredicate instantChoice) {
            this.kind = kind;
            this.title = title;
            this.body = body;
            this.options = options;
            this.cell = cell;
            this.item = item;
            this.option = option;
            this.owner = owner;
            this.source = source;
            this.generated = activeInscription != null && activeInscription.owner == owner
                    && activeInscription.item == source ? activeInscription : null;
            this.identified = identified || generated != null;
            this.progressionChoices = progressionChoices;
            this.progressionValid = progressionValid;
            this.stockCell = stockCell;
            this.tradeChoices = tradeChoices;
            this.alchemy = alchemy;
            this.workbench = workbench;
            this.targetItem = targetItem;
            this.reward = reward;
            this.enchantmentInfo = enchantmentInfo;
            this.discoveries = discoveries;
            this.instantChoice = instantChoice;
        }

        public boolean validFor(Hero hero) {
            // Room polling can check a nested upgrade/augment prompt without mounting the seat.
            // The callback additionally checks the mounted hero and floor in respond().
            if (generated != null && (generated.owner != hero || !hero.isAlive())) return false;
            if (kind == Kind.REWARD) return Authority.active() && Dungeon.hero == hero && Dungeon.level == reward.level
                    && rewardInReach(hero) && (source == null || source.quantity() > 0 && hero.belongings.contains(source))
                    && reward.valid.getAsBoolean();
            if (kind == Kind.UPGRADE) return owner == hero && hero.belongings.contains(targetItem)
                    && (identified || hero.belongings.contains(source));
            if (kind == Kind.ENCHANTMENT) return owner == hero && progressionValid.getAsBoolean();
            if (kind == Kind.AUGMENT) return owner == hero && source.quantity() > 0
                    && (generated != null || hero.belongings.contains(source)) && hero.belongings.contains(targetItem)
                    && progressionValid.getAsBoolean();
            if (progressionValid != null) return owner == hero && source != null && source.quantity() > 0
                    && hero.belongings.contains(source) && progressionValid.getAsBoolean();
            // MagesStaff delegates ZAP to its embedded wand. Restore that wand for the
            // callback, but verify ownership via the staff rather than the backpack.
            if (owner == hero && source instanceof Wand && cell == get(Fields.ZAPPER)) {
                if (hero.belongings.contains(source)) return true;
                for (Item item : hero.belongings) {
                    if (item instanceof MagesStaff && hero.belongings.contains(item)
                            && get(Fields.STAFF_WAND, item) == source) return true;
                }
                return false;
            }
            return owner == null || owner == hero && (source == null || hero.belongings.contains(source) || identified);
        }

        public Item progressionSource() { return progressionValid == null ? null : source; }

        public boolean acceptsAugment(int target) {
            return target > 0 && target <= Integer.SIZE && (progressionChoices & (1 << (target - 1))) != 0;
        }

        public boolean acceptsProgression(int target) { return target > 0 && target <= progressionChoices; }

        public int quantityMax() { return source == null ? 0 : source.quantity(); }

        public int stockCell() { return stockCell; }

        public Item saleItem() { return source; }

        public Item upgradeSource() { return source; }

        public boolean upgradeDetached() { return identified; }

        public boolean acceptsTrade(int target) {
            return target > 0 && target <= 2 && (tradeChoices & (1 << (target - 1))) != 0;
        }

        public boolean accepts(Item selected) { return item != null && item.itemSelectable(selected); }

        public List<Item> rewardItems() { return reward.items; }

        /** The room clock can expire a displaced viewer or NPC without mounting vanilla statics. */
        public boolean rewardInReach(Hero hero) {
            NPC npc = reward.npc;
            boolean[] fov = hero.fieldOfView;
            // The Ghost and Wandmaker are neutral, so vanilla interaction requires adjacency.
            return owner == hero && hero.isAlive() && npc.isAlive() && reward.level.mobs.contains(npc)
                    && fov != null && npc.pos >= 0 && npc.pos < fov.length && fov[npc.pos]
                    && reward.level.adjacent(hero.pos, npc.pos);
        }

        public boolean acceptsReward(int target) { return target > 0 && target <= reward.items.size(); }

        /** Cancelling an anonymous inventory scroll may still spend reading time, unlike a stone selector. */
        public boolean cancelsWithoutTurn() { return generated == null || !(source instanceof Scroll); }

        /** Selecting an item here only opens the upgrade confirmation dialog without spending a turn. */
        public boolean upgradesWithConfirm() {
            return kind == Kind.ITEM && (source instanceof ScrollOfUpgrade || source instanceof MagicalInfusion);
        }

        /** True when choosing this 1-based option target only opens another selector/menu or spends 0 turns. */
        public boolean isInstantChoice(int target) {
            return instantChoice != null && target > 0 && instantChoice.test(target - 1);
        }

        public boolean replaceableAim() {
            return kind == Kind.CELL && cancelsWithoutTurn()
                    && (cell == get(Fields.THROWER) || cell == get(Fields.ZAPPER));
        }

        /** Only the actual vanilla zapper has these no-op cases. THROW on a wand still casts an item. */
        public boolean isNoOpZap(Hero hero, int target) {
            if (kind != Kind.CELL || cell != get(Fields.ZAPPER) || !(source instanceof Wand)) return false;
            Wand wand = (Wand) source;
            boolean unusable = wand.curCharges <= 0 || hero.buff(MagicImmune.class) != null;
            if (target == hero.pos) return unusable || !hero.hasTalent(Talent.SHIELD_BATTERY);
            return unusable && hero.buff(WildMagic.WildMagicTracker.class) == null;
        }

        /** The caller binds the requesting seat, then resolves exactly once in the actor timeline. */
        public void respond(Integer choice, Item selected) {
            if (generated != null && !generated.validFor(owner)) return;
            GeneratedInscription previous = activeInscription;
            Field identification = identificationField(source);
            Object user = get(Fields.USER), current = get(Fields.ITEM);
            Object previousIdentification = identification == null ? null : get(identification);
            try {
                activeInscription = generated;
                set(Fields.USER, owner);
                set(Fields.ITEM, source);
                if (identification != null) set(identification, identified);
                switch (kind) {
                    case CELL: cell.onSelect(choice); break;
                    case ITEM: item.onSelect(selected); break;
                    case OPTIONS:
                    case ENCHANTMENT:
                        if (choice == null || choice >= 0 && choice < options.length) option.accept(choice);
                        break;
                    case UPGRADE:
                        if (choice == null || choice == 0 || choice == 1) option.accept(choice);
                        break;
                    case AUGMENT:
                        if (validFor(owner) && (choice == null || acceptsAugment(choice + 1))) option.accept(choice);
                        break;
                    case GHOST_OUTFIT:
                        if (validFor(owner) && (choice == null || acceptsProgression(choice + 1))) option.accept(choice);
                        break;
                    case REWARD:
                        if (choice != null && acceptsReward(choice + 1) && validFor(owner)) option.accept(choice);
                        break;
                    case ALCHEMY:
                        if (choice == null || workbench.accepts(choice + 1)) option.accept(choice);
                        break;
                    case BUY:
                    case SELL:
                        if (choice == null || acceptsTrade(choice + 1)) option.accept(choice);
                        break;
                    case SUBCLASS:
                    case ABILITY:
                        if (choice != null && choice >= 0 && choice < progressionChoices && validFor(owner)) option.accept(choice);
                        break;
                    case GIFT_QUANTITY:
                        if (choice != null && choice >= 0 && choice < quantityMax() && validFor(owner)) option.accept(choice + 1);
                        break;
                }
            } finally {
                activeInscription = previous;
                set(Fields.USER, user);
                set(Fields.ITEM, current);
                if (identification != null) set(identification, previousIdentification);
            }
        }
    }

    public static boolean cell(CellSelector.Listener listener) {
        if (!capturing()) return false;
        sink.accept(new Request(Kind.CELL, listener.prompt(), "", null, listener, null, null));
        return true;
    }

    public static boolean item(WndBag.ItemSelector selector) {
        if (!capturing()) return false;
        sink.accept(new Request(Kind.ITEM, selector.textPrompt(), "", null, null, selector, null));
        return true;
    }

    public static boolean item(Hero owner, Item source, WndBag.ItemSelector selector) {
        if (!capturing()) return false;
        sink.accept(new Request(Kind.ITEM, selector.textPrompt(), "", null, null, selector, null,
                owner, source, false));
        return true;
    }

    public static boolean options(Hero owner, Item source, String title, String body, String[] labels,
                                  Consumer<Integer> select) {
        return options(owner, source, title, body, labels, select, null);
    }

    public static boolean options(Hero owner, Item source, String title, String body, String[] labels,
                                  Consumer<Integer> select, IntPredicate instantChoice) {
        if (!capturing()) return false;
        sink.accept(optionRequest(owner, source, title, body, labels, select, instantChoice));
        return true;
    }

    /** Create options for another room seat without re-entering the current seat's capture scope. */
    public static Request optionRequest(Hero owner, Item source, String title, String body, String[] labels,
                                        Consumer<Integer> select) {
        return optionRequest(owner, source, title, body, labels, select, null);
    }

    public static Request optionRequest(Hero owner, Item source, String title, String body, String[] labels,
                                        Consumer<Integer> select, IntPredicate instantChoice) {
        return new Request(Kind.OPTIONS, title, body, labels, null, null, select, owner, source, false,
                0, null, -1, 0, false, null, null, null, List.of(), null, instantChoice);
    }

    public static boolean ghostOutfit(Hero owner, DriedRose rose, BooleanSupplier valid, Consumer<Integer> selected) {
        if (!capturing()) return false;
        Request request = new Request(Kind.GHOST_OUTFIT, "", "", null, null, null, selected, owner, rose, false, 2, valid);
        if (request.validFor(owner)) sink.accept(request);
        return true;
    }

    public static boolean giftQuantity(Hero owner, Item source, BooleanSupplier valid, Consumer<Integer> selected) {
        if (!capturing()) return false;
        Request request = new Request(Kind.GIFT_QUANTITY, "", "", null, null, null, selected, owner, source, false, 0, valid);
        if (request.validFor(owner)) sink.accept(request);
        return true;
    }

    public static void divination(Hero hero, Scroll scroll, List<Item> items) {
        if (!capturing()) {
            Authority.requirePresentation("Divination results require an active room action");
            return;
        }
        // The discoveries have already applied; dismissing only closes the viewer's result.
        sink.accept(new Request(Kind.DIVINATION, "", "", null, null, null, null, hero, null, false,
                0, null, -1, 0, false, null, null, null, List.of(), new Discoveries(scroll, items)));
    }

    static boolean enchantment(Hero hero, Item target, String title, String body, String[] labels, List<String> descriptions,
                               BooleanSupplier valid, Consumer<Integer> select) {
        if (!capturing()) return false;
        sink.accept(new Request(Kind.ENCHANTMENT, title, body, labels, null, null, select, hero, target, false,
                0, valid, -1, 0, false, null, null, null, descriptions, null));
        return true;
    }

    static void reward(NPC npc, Hero hero, Item source, String title, String body, Item first, Item second,
                       BooleanSupplier valid, Consumer<Item> claim) {
        if (!capturing()) return;
        RewardOffer reward = new RewardOffer(npc, first, second, valid);
        Request request = new Request(Kind.REWARD, title, body, null, null, null,
                choice -> claim.accept(reward.items.get(choice)), hero, source, false,
                0, null, -1, 0, false, null, null, reward, List.of(), null);
        if (request.validFor(hero)) sink.accept(request);
    }

    static void alchemy(Hero hero, RoomAlchemy.Workbench workbench, Consumer<Integer> select) {
        if (capturing()) sink.accept(new Request(Kind.ALCHEMY, "", "", null, null, null,
                select, hero, null, false, 0, null, -1, 0, true, workbench));
    }

    static void alchemyItem(Hero hero, WndBag.ItemSelector selector) {
        if (capturing()) sink.accept(new Request(Kind.ITEM, selector.textPrompt(), "", null, null, selector,
                null, hero, null, false, 0, null, -1, 0, true, null));
    }

    static void alchemyOptions(Hero hero, String title, String body, String[] labels, Consumer<Integer> select) {
        if (capturing()) sink.accept(new Request(Kind.OPTIONS, title, body, labels, null, null,
                select, hero, null, false, 0, null, -1, 0, true, null));
    }

    private static void trade(Kind kind, Hero hero, Item subject, int cell, int choices, Consumer<Integer> select) {
        sink.accept(new Request(kind, "", "", null, null, null, select, hero, subject, false,
                0, null, cell, choices));
    }

    static boolean progression(Kind kind, Hero owner, Item source, int choices, BooleanSupplier eligible,
                               Consumer<Integer> select) {
        if (!capturing()) return false;
        Request request = new Request(kind, "", "", null, null, null, select, owner, source, false, choices, eligible);
        if (!request.validFor(owner)) Authority.requirePresentation("That progression choice is no longer available");
        sink.accept(request);
        return true;
    }

    public static boolean transferSeal(Hero hero, Armor armor, Armor oldArmor, BrokenSeal seal) {
        if (!capturing()) return false;
        return options(hero, armor, Messages.titleCase(seal.trueName()), Messages.get(Armor.class, "seal_transfer"),
                new String[]{Messages.get(Armor.class, "seal_transfer_yes"), Messages.get(Armor.class, "seal_transfer_no")}, choice -> {
                    if (choice != null && choice == 0 && hero.belongings.armor == armor && armor.checkSeal() == null
                            && hero.belongings.contains(oldArmor) && oldArmor.checkSeal() == seal) {
                        seal.affixToArmor(armor, oldArmor);
                        Item.updateQuickslot();
                    }
                });
    }

    public static boolean sealGlyph(Hero hero, Armor armor, Item outgoing, BrokenSeal seal) {
        if (!capturing()) return false;
        Armor.Glyph current = armor.glyph, incoming = seal.getGlyph();
        return options(hero, outgoing, Messages.get(BrokenSeal.class, "choose_title"),
                Messages.get(BrokenSeal.class, "choose_desc", current.name(), incoming.name()),
                new String[]{current.name(), incoming.name()}, choice -> {
                    if (choice == null || !hero.belongings.contains(armor) || armor.checkSeal() != null
                            || armor.glyph != current || seal.getGlyph() != incoming) return;
                    if (outgoing == seal) {
                        seal.detach(hero.belongings.backpack);
                    } else if (outgoing instanceof Armor && ((Armor) outgoing).checkSeal() == seal) {
                        ((Armor) outgoing).detachSeal();
                    } else {
                        return;
                    }
                    if (choice == 0) seal.setGlyph(null);
                    GLog.p(Messages.get(BrokenSeal.class, "affix"));
                    hero.sprite.operate(hero.pos);
                    Sample.INSTANCE.play(Assets.Sounds.UNLOCK);
                    armor.affixSeal(seal);
                    hero.next();
                    Item.updateQuickslot();
                });
    }

    public static boolean upgrade(ScrollOfUpgrade scroll, Item target, boolean alreadyDetached) {
        Hero hero = Dungeon.hero;
        return upgradeConfirmation(hero, scroll, target, alreadyDetached, choice -> {
            if (choice == null || choice == 1) {
                scroll.reShowSelector(alreadyDetached);
                return;
            }
            if (!hero.belongings.contains(target) || !target.isUpgradable()
                    || !alreadyDetached && !hero.belongings.contains(scroll)) {
                Authority.requirePresentation("That item can no longer be upgraded");
                return;
            }
            scroll.readAnimation();
            Item upgraded = scroll.upgradeItem(target);
            Sample.INSTANCE.play(Assets.Sounds.READ);
            if (!alreadyDetached) scroll.detach(hero.belongings.backpack);
            ScrollOfUpgrade more = hero.belongings.getItem(ScrollOfUpgrade.class);
            if (more != null && hero.belongings.contains(upgraded) && upgraded.isUpgradable()) {
                upgrade(more, upgraded, false);
            }
        });
    }

    public static boolean augmentation(Hero hero, Item source, Item target, int choiceMask,
                                       BooleanSupplier unchanged, Consumer<Integer> select) {
        if (!capturing()) return false;
        sink.accept(new Request(Kind.AUGMENT, "", "", null, null, null, select, hero, source, false,
                choiceMask, unchanged, -1, 0, false, null, target, null, List.of(), null));
        return true;
    }

    public static boolean upgradeConfirmation(Hero hero, Item source, Item target, boolean detached,
                                              Consumer<Integer> choose) {
        if (!capturing()) return false;
        sink.accept(new Request(Kind.UPGRADE, "", "", null, null, null, choose, hero, source, detached,
                0, null, -1, 0, false, null, target, null, List.of(), null));
        return true;
    }

    /** Explicitly handles the cancellation warning for an inventory scroll consumed on identification. */
    public static boolean discardInventoryScroll(InventoryScroll scroll, Runnable discard, Runnable selectAgain) {
        if (!capturing()) return false;
        sink.accept(new Request(Kind.OPTIONS, Messages.titleCase(scroll.name()), Messages.get(scroll, "warning"),
                new String[]{Messages.get(scroll, "yes"), Messages.get(scroll, "no")}, null, null,
                choice -> { if (choice != null && choice == 0) discard.run(); else selectAgain.run(); }));
        return true;
    }

    /** The selector still belongs to the original action even though identification spent its potion. */
    public static boolean discardMasteryPotion(WndBag.ItemSelector selector) {
        if (!capturing()) return false;
        Item source = (Item) get(Fields.ITEM);
        Hero hero = (Hero) get(Fields.USER);
        if (!(source instanceof PotionOfMastery) || !detached(source) || hero != Dungeon.hero) return false;
        sink.accept(new Request(Kind.OPTIONS, Messages.titleCase(source.name()), Messages.get(ExoticPotion.class, "warning"),
                new String[]{Messages.get(ExoticPotion.class, "yes"), Messages.get(ExoticPotion.class, "no")}, null, null,
                choice -> {
                    if (choice != null && choice == 0) hero.spendAndNext(1f);
                    else GameScene.selectItem(selector);
                }));
        return true;
    }

    public static boolean shop(Shopkeeper shop, Hero hero) {
        if (!capturing()) return false;
        if (!atShop(shop, hero)) return true;

        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(Messages.get(shop, "sell"));
        actions.add(() -> sellSelector(shop, hero));
        labels.add(Messages.get(shop, "talk"));
        actions.add(() -> shopTalk(shop, hero, shop.chatText()));
        for (int i = 0; i < Math.min(3, shop.buybackItems.size()); i++) {
            Item sold = shop.buybackItems.get(i);
            int price = sold.value();
            if (price <= 0 || price > Dungeon.gold) continue;
            labels.add(Messages.get(Heap.class, "for_sale", price, Messages.titleCase(sold.title())));
            actions.add(() -> buyBack(shop, hero, sold, price));
        }
        shopOptions(hero, shop.name(), balance(), labels.toArray(new String[0]), choice -> {
            if (choice != null && requireShop(shop, hero)) actions.get(choice).run();
        });
        return true;
    }

    private static void shopTalk(Shopkeeper shop, Hero hero, String remaining) {
        // DungeonWorld sends up to 120 code points. Break the in-game dialogue at word boundaries.
        int end = remaining.offsetByCodePoints(0, Math.min(120, remaining.codePointCount(0, remaining.length())));
        if (end == remaining.length()) {
            shopOptions(hero, shop.name(), remaining, new String[]{closeLabel()}, choice -> {});
            return;
        }
        int space = remaining.lastIndexOf(' ', end);
        if (space > 0) end = space;
        String next = remaining.substring(end).trim();
        shopOptions(hero, shop.name(), remaining.substring(0, end),
                new String[]{closeLabel(), Messages.get(WndGameInProgress.class, "continue")},
                choice -> { if (choice != null && choice == 1 && requireShop(shop, hero)) shopTalk(shop, hero, next); });
    }

    public static boolean buy(Hero hero) {
        if (!capturing()) return false;
        int cell = hero.pos;
        Heap heap = Dungeon.level.heaps.get(cell);
        if (heap == null || heap.type != Heap.Type.FOR_SALE || heap.size() != 1) return true;
        Item stock = heap.peek();
        int price = Shopkeeper.sellPrice(stock);
        boolean affordable = price >= 0 && price <= Dungeon.gold;
        MasterThievesArmband.Thievery thievery = hero.buff(MasterThievesArmband.Thievery.class);
        int charges = thievery == null || thievery.isCursed() ? 0 : thievery.chargesToUse(stock);
        float chance = charges > 0 ? thievery.stealChance(stock) : 0f;
        int choices = (affordable ? 1 : 0) | (charges > 0 ? 2 : 0);
        trade(Kind.BUY, hero, null, cell, choices, choice -> {
            if (choice == null || !requireStock(hero, cell, heap, stock)) return;
            if (choice == 0) {
                if (price != Shopkeeper.sellPrice(stock) || price > Dungeon.gold) {
                    Authority.requirePresentation("That price or your gold balance has changed");
                    return;
                }
                int finalPrice = GameEvents.buy(hero, stock, price);
                if (finalPrice < 0 || !requireStock(hero, cell, heap, stock)) return;
                if (finalPrice > Dungeon.gold) {
                    Authority.requirePresentation("Not enough gold at the adjusted price");
                    return;
                }
                Item bought = heap.pickUp();
                Dungeon.gold -= finalPrice;
                Catalog.countUses(Gold.class, finalPrice);
                deliver(hero, cell, bought);
            } else if (charges > 0) {
                Runnable attempt = () -> steal(hero, cell, heap, stock, thievery, charges, chance);
                if (chance >= 1f) attempt.run();
                else shopOptions(hero, stock.title(), Messages.get(WndTradeItem.class, "steal_warn"),
                        new String[]{Messages.get(WndTradeItem.class, "steal_warn_yes"), Messages.get(WndTradeItem.class, "steal_warn_no")},
                        answer -> { if (answer != null && answer == 0) attempt.run(); });
            }
        });
        return true;
    }

    private static void sellSelector(Shopkeeper shop, Hero hero) {
        WndBag.ItemSelector selector = new WndBag.ItemSelector() {
            @Override public String textPrompt() { return Messages.get(shop, "sell"); }
            @Override public boolean itemSelectable(Item item) { return Shopkeeper.canSell(item); }
            @Override public void onSelect(Item item) {
                if (item != null && requireShop(shop, hero) && requireSellable(hero, item)) sellOffer(shop, hero, item);
            }
        };
        sink.accept(new Request(Kind.ITEM, selector.textPrompt(), "", null, null, selector, null, hero, null, false));
    }

    private static void sellOffer(Shopkeeper shop, Hero hero, Item item) {
        int quantity = item.quantity();
        int price = item.value();
        boolean split = quantity > 1 && !(item instanceof MissileWeapon && item.isUpgradable());
        trade(Kind.SELL, hero, item, -1, split ? 3 : 2, choice -> {
            if (!requireShop(shop, hero)) return;
            if (choice != null) {
                if (!requireSellable(hero, item)) return;
                if (item.quantity() != quantity || item.value() != price) {
                    Authority.requirePresentation("That sale offer has changed");
                    return;
                }
                if (choice == 0) WndTradeItem.sellOne(item, shop);
                else WndTradeItem.sell(item, shop);
            }
            sellSelector(shop, hero);
        });
    }

    private static void buyBack(Shopkeeper shop, Hero hero, Item item, int price) {
        if (!shop.buybackItems.contains(item) || item.value() != price || price > Dungeon.gold) {
            Authority.requirePresentation("That buyback offer has changed");
            return;
        }
        shop.buybackItems.remove(item);
        Dungeon.gold -= price;
        Statistics.goldCollected -= price;
        if (item instanceof MissileWeapon && item.isUpgradable()) {
            Buff.affect(hero, MissileWeapon.UpgradedSetTracker.class).levelThresholds
                    .put(((MissileWeapon) item).setID, item.level());
        }
        GLog.i(Messages.get(shop, "buyback"));
        deliver(hero, hero.pos, item);
    }

    private static void steal(Hero hero, int cell, Heap heap, Item stock, MasterThievesArmband.Thievery thievery,
                              int charges, float chance) {
        if (!requireStock(hero, cell, heap, stock)) return;
        if (hero.buff(MasterThievesArmband.Thievery.class) != thievery || thievery.isCursed()
                || thievery.chargesToUse(stock) != charges || thievery.stealChance(stock) != chance) {
            Authority.requirePresentation("That steal offer has changed");
            return;
        }
        if (thievery.steal(stock)) {
            deliver(hero, cell, heap.pickUp());
            return;
        }
        for (Mob mob : Dungeon.level.mobs) {
            if (mob instanceof Shopkeeper) {
                mob.yell(Messages.get(mob, "thief"));
                ((Shopkeeper) mob).flee();
                break;
            }
        }
    }

    private static boolean requireStock(Hero hero, int cell, Heap heap, Item stock) {
        if (hero.pos == cell && Dungeon.level.heaps.get(cell) == heap && heap.type == Heap.Type.FOR_SALE
                && heap.size() == 1 && heap.peek() == stock) return true;
        Authority.requirePresentation("That item is no longer for sale");
        return false;
    }

    private static boolean atShop(Shopkeeper shop, Hero hero) {
        return shop.isAlive() && Dungeon.level.mobs.contains(shop) && shop.canInteract(hero);
    }

    private static boolean requireShop(Shopkeeper shop, Hero hero) {
        if (atShop(shop, hero)) return true;
        Authority.requirePresentation("The shopkeeper is no longer in reach");
        return false;
    }

    private static boolean requireSellable(Hero hero, Item item) {
        if (hero.belongings.contains(item) && Shopkeeper.canSell(item)) return true;
        Authority.requirePresentation("That item can no longer be sold");
        return false;
    }

    private static void deliver(Hero hero, int cell, Item item) {
        if (!item.doPickUp(hero)) Dungeon.level.drop(item, cell);
    }

    private static void shopOptions(Hero hero, String title, String body, String[] labels, Consumer<Integer> onSelect) {
        sink.accept(new Request(Kind.OPTIONS, Messages.titleCase(title), body, labels,
                null, null, onSelect, hero, null, false));
    }

    private static String closeLabel() { return Messages.get(WndSupportPrompt.class, "close"); }
    private static String balance() { return Messages.titleCase(Messages.get(Gold.class, "name")) + ": " + Dungeon.gold; }

    private static Field field(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("Vanilla prompt state changed", e); }
    }

    private static Object get(Field field) {
        return get(field, null);
    }

    private static Object get(Field field, Object owner) {
        try { return field.get(owner); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    private static void set(Field field, Object value) {
        try { field.set(null, value); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }
}
