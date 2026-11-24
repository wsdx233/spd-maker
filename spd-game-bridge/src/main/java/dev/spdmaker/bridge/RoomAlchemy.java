package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.MagicImmune;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.EnergyCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.Trinket;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.TrinketCatalyst;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndEnergizeItem;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndSadGhost;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndSupportPrompt;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndUpgrade;
import com.watabou.noosa.audio.Sample;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** One alchemy workbench, reachable only through a seat's single-use prompt continuations. */
public final class RoomAlchemy {
    public interface CatalystAccess {
        ArrayList<Trinket> authorityTrinkets();
    }

    private static final int SLOT_COUNT = 3;
    private static final int TOOLKIT_UPGRADE_COST = 6;
    private static final int TRINKET_CHOICES = 4;
    public static final int PICK = 1, ENERGIZE = 2, CLEAR = 3, REPEAT = 4, REMOVE = 5, CRAFT = 8;
    private static final int POPULATE = 1 << 27, INDEX_MASK = 511;
    private static final int MAX_GUIDE_ITEMS = 256;

    public static final class Workbench {
        public final List<Item> inputs, eligible;
        public final List<Output> outputs;
        public final int energy, toolkitEnergy;
        public final boolean canRepeat;

        private Workbench(List<Item> inputs, List<Output> outputs, List<Item> eligible,
                          int energy, int toolkitEnergy, boolean canRepeat) {
            this.inputs = List.copyOf(inputs);
            this.outputs = List.copyOf(outputs);
            this.eligible = List.copyOf(eligible);
            this.energy = energy;
            this.toolkitEnergy = toolkitEnergy;
            this.canRepeat = canRepeat;
        }

        public boolean accepts(int target) {
            if (target == PICK) return inputs.size() < SLOT_COUNT;
            if (target == ENERGIZE) return true;
            if (target == CLEAR) return !inputs.isEmpty();
            if (target == REPEAT) return canRepeat;
            if (target >= REMOVE && target < REMOVE + inputs.size()) return true;
            if (target >= CRAFT && target < CRAFT + outputs.size()) {
                return outputs.get(target - CRAFT).cost <= (long) energy + Math.max(0, toolkitEnergy);
            }
            if (target <= POPULATE || target >= 2 * POPULATE) return false;
            int packed = target - POPULATE;
            while (packed != 0) {
                int index = packed & INDEX_MASK;
                if (index == 0 || index > eligible.size()) return false;
                Item item = eligible.get(index - 1);
                int count = 1;
                for (int rest = packed >>> 9; rest != 0; rest >>>= 9) {
                    if ((rest & INDEX_MASK) == index) count++;
                }
                if (count > item.quantity() || count > 1 && wholeStack(item)) return false;
                packed >>>= 9;
            }
            return true;
        }
    }

    public static final class Output {
        public final Item item;
        public final int cost;
        private final Recipe recipe;

        private Output(Item item, int cost, Recipe recipe) {
            this.item = item;
            this.cost = cost;
            this.recipe = recipe;
        }
    }

    /** Pack at most three one-based indices into the current offer's eligible item table. */
    public static int populateTarget(List<Integer> indices) {
        if (indices.isEmpty() || indices.size() > SLOT_COUNT) return 0;
        int target = POPULATE;
        for (int i = 0; i < indices.size(); i++) {
            int index = indices.get(i);
            if (index <= 0 || index > MAX_GUIDE_ITEMS) return 0;
            target |= index << (i * 9);
        }
        return target;
    }

    private final Hero hero;
    private final Level floor;
    private final int pot;
    private final AlchemistsToolkit toolkit;
    private final ArrayList<Item> slots = new ArrayList<>(SLOT_COUNT);
    private List<Item> lastIngredients = List.of();

    private RoomAlchemy(Hero hero, int pot, AlchemistsToolkit toolkit) {
        this.hero = hero;
        this.floor = Dungeon.level;
        this.pot = pot;
        this.toolkit = toolkit;
    }

    public static void openPot(Hero hero, int pot) {
        if (bound(hero)) new RoomAlchemy(hero, pot, null).open();
    }

    public static void openToolkit(Hero hero, AlchemistsToolkit kit) {
        if (bound(hero)) new RoomAlchemy(hero, -1, kit).open();
    }

    public static void upgradeToolkit(Hero hero, AlchemistsToolkit kit, int levelCap) {
        if (!bound(hero) || !canUseToolkit(hero, kit)) return;
        int level = kit.level();
        int max = Math.min(levelCap - level, Dungeon.energy / TOOLKIT_UPGRADE_COST);
        if (max <= 0) {
            if (Dungeon.energy < TOOLKIT_UPGRADE_COST) GLog.w(Messages.get(kit, "need_energy"));
            return;
        }
        String one = Messages.get(kit, "energize_1");
        String[] labels = max == 1 ? new String[]{one, closeLabel()} : new String[]{one,
                Messages.get(kit, "energize_all", TOOLKIT_UPGRADE_COST * max, max), closeLabel()};
        Level floor = Dungeon.level;
        RoomPrompts.options(hero, null, kit.title(), Messages.get(kit, "energize_desc"), labels, choice -> {
            if (choice == null || choice == labels.length - 1) return;
            int levels = choice == 0 ? 1 : max;
            int cost = TOOLKIT_UPGRADE_COST * levels;
            if (!bound(hero) || Dungeon.level != floor || !canUseToolkit(hero, kit)
                    || kit.level() != level || cost > Dungeon.energy) {
                Authority.requirePresentation("That toolkit upgrade is no longer available");
                return;
            }
            Dungeon.energy -= cost;
            kit.upgrade(levels);
            Catalog.countUses(AlchemistsToolkit.class, levels);
            Item.updateQuickslot();
            Sample.INSTANCE.play(Assets.Sounds.DRINK);
            Sample.INSTANCE.playDelayed(Assets.Sounds.PUFF, 0.5f);
        });
    }

    private static boolean bound(Hero hero) {
        Authority.Member member = Authority.currentMember();
        return member != null && member.hero() == hero && Dungeon.hero == hero && hero.isAlive();
    }

    private static boolean canUseToolkit(Hero hero, AlchemistsToolkit kit) {
        return hero.belongings.contains(kit) && kit.isEquipped(hero) && !kit.cursed
                && hero.buff(MagicImmune.class) == null;
    }

    private boolean atWorkbench() {
        if (!bound(hero) || Dungeon.level != floor || floor == null) return false;
        if (toolkit != null) return canUseToolkit(hero, toolkit);
        AlchemistsToolkit.kitEnergy kit = hero.buff(AlchemistsToolkit.kitEnergy.class);
        return pot >= 0 && pot < floor.length() && floor.map[pot] == Terrain.ALCHEMY
                && floor.distance(hero.pos, pot) <= 1 && (kit == null || !kit.isCursed());
    }

    private boolean requireWorkbench() {
        if (atWorkbench()) return true;
        Authority.requirePresentation("This alchemy workbench is no longer within reach");
        return false;
    }

    private void open() {
        if (!atWorkbench()) return;
        for (Item item : hero.belongings) {
            if (item instanceof TrinketCatalyst && inPack(item) && ((TrinketCatalyst) item).hasRolledTrinkets()) {
                trinketMenu((TrinketCatalyst) item);
                return;
            }
        }
        menu();
    }

    private void menu() {
        if (!requireWorkbench()) return;
        ArrayList<Item> preview = previewInputs();
        if (preview == null) {
            slots.clear();
            preview = new ArrayList<>();
        }
        ArrayList<Output> outputs = new ArrayList<>();
        if (!preview.isEmpty()) {
            for (Recipe recipe : Recipe.findRecipes(preview)) {
                int cost = recipe.cost(preview);
                Item output = recipe.sampleOutput(preview);
                if (output != null && cost >= 0) outputs.add(new Output(output, cost, recipe));
                if (outputs.size() == SLOT_COUNT) break;
            }
        }
        ArrayList<Item> eligible = new ArrayList<>();
        for (Item item : hero.belongings) {
            if (inPack(item) && Recipe.usableInRecipe(item)) eligible.add(item);
            if (eligible.size() == MAX_GUIDE_ITEMS) break;
        }
        Workbench workbench = new Workbench(preview, outputs, eligible, Dungeon.energy,
                toolkit == null ? -1 : toolkit.availableEnergy(), !lastIngredients.isEmpty() && repeatInputs() != null);
        RoomPrompts.alchemy(hero, workbench, choice -> {
            if (choice == null || !requireWorkbench()) return;
            int target = choice + 1;
            if (target == PICK) ingredientSelector();
            else if (target == ENERGIZE) energySelector();
            else if (target == CLEAR) { slots.clear(); menu(); }
            else if (target == REPEAT) replaceSlots(repeatInputs());
            else if (target >= POPULATE) {
                ArrayList<Item> requested = new ArrayList<>(SLOT_COUNT);
                int packed = target - POPULATE;
                while (packed != 0) {
                    requested.add(workbench.eligible.get((packed & INDEX_MASK) - 1));
                    packed >>>= 9;
                }
                replaceSlots(requested);
            } else if (target >= CRAFT) {
                Output output = workbench.outputs.get(target - CRAFT);
                brew(output.recipe, output.cost);
            } else {
                int slot = target - REMOVE;
                slots.remove(slot);
                ingredientSelector();
            }
        });
    }

    private void ingredientSelector() {
        select(alchemy("select"), this::canSelectIngredient, item -> {
            if (item != null) {
                if (slots.size() == SLOT_COUNT || !canSelectIngredient(item)) {
                    Authority.requirePresentation("That ingredient is no longer available");
                    return;
                }
                slots.add(item);
            }
            menu();
        });
    }

    private void replaceSlots(List<Item> requested) {
        if (requested != null && !requested.isEmpty()) {
            List<Item> previous = List.copyOf(slots);
            slots.clear();
            for (Item item : requested) {
                if (!canSelectIngredient(item)) {
                    slots.clear();
                    slots.addAll(previous);
                    menu();
                    Authority.requirePresentation("Those ingredients are no longer available");
                    return;
                }
                slots.add(item);
            }
            menu();
        } else {
            menu();
            Authority.requirePresentation("Those ingredients are no longer available");
        }
    }

    private List<Item> repeatInputs() {
        ArrayList<Item> selected = new ArrayList<>(SLOT_COUNT);
        for (Item previous : lastIngredients) {
            Item found = null;
            for (Item item : RegisteredRecipe.similarItems(hero.belongings, previous)) {
                if (!inPack(item) || !Recipe.usableInRecipe(item)) continue;
                int count = 0;
                for (Item existing : selected) if (existing == item) count++;
                if (count == 0 || !wholeStack(item) && count < item.quantity()) {
                    found = item;
                    break;
                }
            }
            if (found == null) return null;
            selected.add(found);
        }
        return selected;
    }

    private boolean canSelectIngredient(Item item) {
        return inPack(item) && Recipe.usableInRecipe(item) && reserved(item) < item.quantity();
    }

    private boolean inPack(Item item) {
        return item != null && item.quantity() > 0 && hero.belongings.contains(item)
                && hero.belongings.backpack.contains(item);
    }

    private int reserved(Item item) {
        int count = 0;
        for (Item slot : slots) if (slot == item) count++;
        return count > 0 && wholeStack(item) ? item.quantity() : count;
    }

    private static boolean wholeStack(Item item) {
        return RegisteredRecipe.wholeStack(item);
    }

    private ArrayList<Item> previewInputs() {
        ArrayList<Item> preview = new ArrayList<>(slots.size());
        for (Item item : slots) {
            if (!inPack(item) || !Recipe.usableInRecipe(item) || reserved(item) > item.quantity()) return null;
            Item input = wholeStack(item) || item.quantity() == 1 ? item : item.duplicate();
            if (input == null) return null;
            if (input != item) input.quantity(1);
            preview.add(input);
        }
        return preview;
    }

    private void brew(Recipe recipe, int offeredCost) {
        ArrayList<Item> preview = previewInputs();
        if (preview == null || !Recipe.findRecipes(preview).contains(recipe) || recipe.cost(preview) != offeredCost) {
            slots.clear();
            menu();
            Authority.requirePresentation("That recipe or its ingredients have changed");
            return;
        }
        if (offeredCost < 0 || offeredCost > availableEnergy()) {
            menu();
            Authority.requirePresentation("Not enough alchemy energy");
            return;
        }
        if (recipe instanceof TrinketCatalyst.Recipe) {
            // Vanilla keeps a paid catalyst in the bag until the player picks a reward.
            // Keep the original, with its rolled choices, rather than making a UI window and a copy.
            TrinketCatalyst catalyst = (TrinketCatalyst) slots.get(0);
            if (!catalyst.hasRolledTrinkets()) {
                pay(offeredCost);
                ArrayList<Trinket> trinkets = trinkets(catalyst);
                while (trinkets.size() < TRINKET_CHOICES) trinkets.add((Trinket) Generator.random(Generator.Category.TRINKET));
            }
            slots.clear();
            trinketMenu(catalyst);
            return;
        }

        ArrayList<Item> repeat = new ArrayList<>(preview.size());
        for (Item input : preview) {
            Item copy = input.duplicate();
            if (copy != null) repeat.add(copy);
        }
        // No inventory was touched during the prompt chain. Detach now, during the actor turn.
        ArrayList<Item> inputs = new ArrayList<>(slots.size());
        for (Item item : slots) {
            Item detached = wholeStack(item) ? item.detachAll(hero.belongings.backpack) : item.detach(hero.belongings.backpack);
            if (detached == null) {
                for (Item input : inputs) deliver(input);
                Authority.requirePresentation("That ingredient could not be split");
                return;
            }
            inputs.add(detached);
        }
        slots.clear();
        // Native recipes may consult the reduced energy balance. Resolve registered outputs before charging.
        Recipe ready = recipe instanceof RegisteredRecipe ? ((RegisteredRecipe) recipe).prepare(inputs, offeredCost) : recipe;
        Item result = null;
        if (ready != null) {
            pay(offeredCost);
            result = GameEvents.brew(hero, ready, inputs);
        }
        for (Item input : inputs) if (input != result) deliver(input);
        if (result != null) {
            lastIngredients = repeat.size() == preview.size() ? repeat : List.of();
            craft(result);
        }
        menu();
    }

    private void pay(int cost) {
        if (toolkit != null) {
            cost = toolkit.consumeEnergy(cost);
            Item.updateQuickslot();
        }
        Dungeon.energy -= cost;
        Catalog.countUses(EnergyCrystal.class, cost);
    }

    private void trinketMenu(TrinketCatalyst catalyst) {
        ArrayList<Trinket> choices = trinkets(catalyst);
        String[] labels = new String[choices.size() + 1];
        for (int i = 0; i < choices.size(); i++) labels[i] = choices.get(i).title();
        labels[labels.length - 1] = closeLabel();
        String title = Messages.get(TrinketCatalyst.class, "window_title");
        options(title, Messages.get(TrinketCatalyst.class, "window_text"), labels, choice -> {
            if (choice == null || choice == labels.length - 1) return;
            if (!inPack(catalyst) || choice >= choices.size()) {
                Authority.requirePresentation("That catalyst is no longer available");
                return;
            }
            Trinket trinket = choices.get(choice);
            options(trinket.title(), trinket.desc(), new String[]{Messages.get(WndSadGhost.class, "confirm"), backLabel()}, confirm -> {
                if (confirm == null || confirm != 0) {
                    trinketMenu(catalyst);
                    return;
                }
                if (!inPack(catalyst) || choice >= choices.size() || choices.get(choice) != trinket
                        || catalyst.detach(hero.belongings.backpack) == null) {
                    Authority.requirePresentation("That catalyst is no longer available");
                    return;
                }
                Catalog.countUse(TrinketCatalyst.class);
                craft(trinket.identify());
                menu();
            });
        });
    }

    private static ArrayList<Trinket> trinkets(TrinketCatalyst catalyst) {
        return ((CatalystAccess) catalyst).authorityTrinkets();
    }

    private void energySelector() {
        select(Messages.get(WndEnergizeItem.class, "prompt"), this::canEnergize, item -> {
            if (item == null) menu();
            else if (canEnergize(item)) energyOffer(item);
            else Authority.requirePresentation("That item can no longer be energized");
        });
    }

    private boolean canEnergize(Item item) {
        if (item == null || item.quantity() <= 0 || !hero.belongings.contains(item) || item.energyVal() <= 0) return false;
        if (item.isEquipped(hero)) return item instanceof EquipableItem;
        return inPack(item) && (reserved(item) == 0 || item.quantity() > reserved(item) && item.energyVal() / item.quantity() > 0);
    }

    private void energyOffer(Item item) {
        int quantity = item.quantity();
        int value = item.energyVal();
        int oneValue = value / quantity;
        boolean one = quantity > 1 && oneValue > 0 && !item.isEquipped(hero);
        boolean all = reserved(item) == 0;
        ArrayList<String> labels = new ArrayList<>(3);
        ArrayList<Runnable> actions = new ArrayList<>(3);
        if (one) add(labels, actions, Messages.get(WndEnergizeItem.class, "energize_1", oneValue),
                () -> energize(item, quantity, value, false));
        if (all) add(labels, actions, Messages.get(WndEnergizeItem.class, quantity == 1 ? "energize" : "energize_all", value), () -> {
            if (item instanceof Trinket) {
                options(item.title(), Messages.get(WndEnergizeItem.class, "trinket_warn"), new String[]{
                        Messages.get(WndEnergizeItem.class, "trinket_yes"), Messages.get(WndEnergizeItem.class, "trinket_no")}, confirm -> {
                    if (confirm != null && confirm == 0) energize(item, quantity, value, true);
                    else energySelector();
                });
            } else energize(item, quantity, value, true);
        });
        add(labels, actions, backLabel(), this::energySelector);
        options(item.title(), energyText(), labels.toArray(new String[0]), choice -> {
            if (choice == null) energySelector();
            else actions.get(choice).run();
        });
    }

    private void energize(Item item, int quantity, int value, boolean all) {
        if (!canEnergize(item) || item.quantity() != quantity || item.energyVal() != value
                || (all ? reserved(item) != 0 : item.isEquipped(hero) || quantity <= 1)) {
            Authority.requirePresentation("That energy offer has changed");
            return;
        }
        if (item.isEquipped(hero) && !((EquipableItem) item).doUnequip(hero, false)) {
            menu();
            return;
        }
        Item consumed = all ? item.detachAll(hero.belongings.backpack) : item.detach(hero.belongings.backpack);
        if (consumed == null) {
            Authority.requirePresentation("That item could not be split");
            return;
        }
        Dungeon.energy += consumed.energyVal();
        if (!consumed.isIdentified()) consumed.identify();
        Sample.INSTANCE.play(Assets.Sounds.LIGHTNING);
        menu();
    }

    private void craft(Item result) {
        String name = result.title();
        deliver(result);
        Statistics.itemsCrafted++;
        Badges.validateItemsCrafted();
        Sample.INSTANCE.play(Assets.Sounds.PUFF);
        GLog.i(alchemy("craft") + ": " + name);
    }

    private void deliver(Item item) {
        if (item.quantity() > 0 && !item.collect()) floor.drop(item, hero.pos);
    }

    private int availableEnergy() { return Dungeon.energy + (toolkit == null ? 0 : toolkit.availableEnergy()); }

    private String energyText() {
        return alchemy("energy") + " " + Dungeon.energy + (toolkit == null ? "" : " + " + toolkit.availableEnergy());
    }

    private void select(String title, Predicate<Item> accepted, Consumer<Item> select) {
        RoomPrompts.alchemyItem(hero, new WndBag.ItemSelector() {
            @Override public String textPrompt() { return title; }
            @Override public boolean itemSelectable(Item item) { return atWorkbench() && accepted.test(item); }
            @Override public void onSelect(Item item) { if (requireWorkbench()) select.accept(item); }
        });
    }

    private void options(String title, String body, String[] labels, Consumer<Integer> select) {
        RoomPrompts.alchemyOptions(hero, title, body, labels, choice -> {
            if (requireWorkbench()) select.accept(choice);
        });
    }

    private static void add(ArrayList<String> labels, ArrayList<Runnable> actions, String label, Runnable action) {
        labels.add(label);
        actions.add(action);
    }

    private static String alchemy(String key) { return Messages.get(AlchemyScene.class, key); }
    private static String backLabel() { return Messages.get(WndUpgrade.class, "back"); }
    private static String closeLabel() { return Messages.get(WndSupportPrompt.class, "close"); }
}
