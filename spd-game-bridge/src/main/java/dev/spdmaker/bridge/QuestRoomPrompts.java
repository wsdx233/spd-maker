package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.FetidRat;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.GnollTrickster;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.GreatCrab;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Blacksmith;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Ghost;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Imp;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.NPC;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.VaultMirror;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.VaultTokenDoor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Wandmaker;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.CorpseDust;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.DwarfToken;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.Embers;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.Pickaxe;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.plants.Rotberry;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBlacksmith;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndImpOld;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndSadGhost;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndSupportPrompt;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndWandmaker;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Room counterparts of the NPC windows. Only display data and choice slots leave the authority. */
public final class QuestRoomPrompts {
    private static final int PAGE_CODE_POINTS = 120; // DungeonWorld's per-field wire text limit.
    private static final String SMITH_MESSAGES = "windows.wndblacksmith";

    private QuestRoomPrompts() { }

    // These fields are already part of the mounted quest state in AuthorityStatics.
    private static final class State {
        static final Field GHOST_TYPE = field(Ghost.Quest.class, "type");
        static final Field GHOST_GIVEN = field(Ghost.Quest.class, "given");
        static final Field WAND_TYPE = field(Wandmaker.Quest.class, "type");
        static final Field WAND_GIVEN = field(Wandmaker.Quest.class, "given");
        static final Field SMITH_GIVEN = field(Blacksmith.Quest.class, "given");
        static final Field SMITH_COMPLETED = field(Blacksmith.Quest.class, "completed");
        static final Field IMP_GIVEN = field(Imp.Quest.class, "given");
        static final Field IMP_COMPLETED = field(Imp.Quest.class, "completed");
        static final Field IMP_ALTERNATIVE = field(Imp.Quest.class, "alternative");
        static final Field IMP_SCORE = field(Imp.Quest.class, "score");
    }

    public static boolean ghost(Ghost ghost, Char customer) {
        if (!roomHero(customer)) return false;
        Hero hero = (Hero) customer;
        int type = (int) read(State.GHOST_TYPE);
        String enemy = type == 2 ? "gnoll" : type == 3 ? "crab" : "rat";
        if ((boolean) read(State.GHOST_GIVEN)) {
            if (Ghost.Quest.weapon == null) return true;
            if (!Ghost.Quest.processed()) return dialogue(ghost, hero, Messages.get(ghost, enemy + "_2"));
            Weapon weapon = Ghost.Quest.weapon;
            Armor armor = Ghost.Quest.armor;
            if (armor == null) return true;
            String title = Messages.get(WndSadGhost.class, enemy + "_title");
            String body = Messages.get(WndSadGhost.class, enemy) + "\n\n" + Messages.get(WndSadGhost.class, "give_item");
            return nativeReward(ghost, hero, null, title, body, weapon, armor,
                    () -> (boolean) read(State.GHOST_GIVEN) && (int) read(State.GHOST_TYPE) == type
                            && Ghost.Quest.processed() && Ghost.Quest.weapon == weapon && Ghost.Quest.armor == armor,
                    reward -> {
                enchantReward(reward, Ghost.Quest.enchant, Ghost.Quest.glyph);
                deliver(hero, reward.identify(false), ghost.pos);
                ghost.yell(Messages.get(WndSadGhost.class, "farewell"));
                ghost.die(null);
                Ghost.Quest.complete();
            });
        }

        Mob boss = type == 2 ? new GnollTrickster() : type == 3 ? new GreatCrab() : new FetidRat();
        boss.pos = Dungeon.level.randomRespawnCell(ghost);
        if (boss.pos == -1) return true;
        if (!dialogue(ghost, hero, Messages.get(ghost, enemy + "_1", heroName(hero)))) return false;
        GameScene.add(boss);
        write(State.GHOST_GIVEN, true);
        return true;
    }

    public static boolean wandmaker(Wandmaker wandmaker, Char customer) {
        if (!roomHero(customer)) return false;
        Hero hero = (Hero) customer;
        int type = (int) read(State.WAND_TYPE);
        String quest = type == 2 ? "ember" : type == 3 ? "berry" : "dust";
        if ((boolean) read(State.WAND_GIVEN)) {
            if (Wandmaker.Quest.wand1 == null || Wandmaker.Quest.wand2 == null) return true;
            Item item = type == 2 ? hero.belongings.getItem(Embers.class)
                    : type == 3 ? hero.belongings.getItem(Rotberry.Seed.class) : hero.belongings.getItem(CorpseDust.class);
            if (item == null) return dialogue(wandmaker, hero, Messages.get(wandmaker, "reminder_" + quest, heroName(hero)));
            Item wand1 = Wandmaker.Quest.wand1, wand2 = Wandmaker.Quest.wand2;
            return nativeReward(wandmaker, hero, item, item.title(), Messages.get(WndWandmaker.class, quest), wand1, wand2,
                    () -> (boolean) read(State.WAND_GIVEN) && (int) read(State.WAND_TYPE) == type
                            && Wandmaker.Quest.wand1 == wand1 && Wandmaker.Quest.wand2 == wand2,
                    reward -> {
                if (item.detach(hero.belongings.backpack) == null) return;
                deliver(hero, reward.identify(false), wandmaker.pos);
                wandmaker.yell(Messages.get(WndWandmaker.class, "farewell", heroName(hero)));
                wandmaker.destroy();
                Wandmaker.Quest.complete();
            });
        }

        String intro = Messages.get(wandmaker, "intro_" + heroClass(hero), heroName(hero)) + Messages.get(wandmaker, "intro_1");
        String details = Messages.get(wandmaker, "intro_" + quest) + Messages.get(wandmaker, "intro_2");
        if (!dialogue(wandmaker, hero, intro + "\n\n" + details)) return false;
        write(State.WAND_GIVEN, true);
        return true;
    }

    public static boolean blacksmith(Blacksmith smith, Char customer) {
        if (!roomHero(customer)) return false;
        Hero hero = (Hero) customer;
        int type = Blacksmith.Quest.Type();
        String quest = type == Blacksmith.Quest.GNOLL ? "gnoll" : type == Blacksmith.Quest.FUNGI ? "fungi" : "crystal";
        if (!Blacksmith.Quest.given()) {
            String intro = Messages.get(smith, "intro_quest_" + heroClass(hero)) + "\n\n" + Messages.get(smith, "intro_quest_start");
            return page(smith, hero, smith.name(), intro, new String[]{continueLabel()}, choice -> {
                if (!selected(choice) || !available(!Blacksmith.Quest.given() && Blacksmith.Quest.Type() == type)) return;
                write(State.SMITH_GIVEN, true);
                write(State.SMITH_COMPLETED, false);
                Item pickaxe = Blacksmith.Quest.pickaxe == null ? new Pickaxe() : Blacksmith.Quest.pickaxe;
                Blacksmith.Quest.pickaxe = null;
                deliver(hero, pickaxe, hero.pos);
                dialogue(smith, hero, Messages.get(smith, "intro_quest_" + quest));
            });
        }
        if (!Blacksmith.Quest.completed()) {
            return dialogue(smith, hero, Messages.get(smith, "reminder") + "\n\n" + Messages.get(smith, "reminder_" + quest));
        }
        if (smithRewardPending()) return smithReward(smith, hero);
        if (!Blacksmith.Quest.rewardsAvailable()) return dialogue(smith, hero, Messages.get(smith, "get_lost"));
        return smithServices(smith, hero);
    }

    private enum Service {
        PICKAXE, REFORGE, HARDEN, UPGRADE, SMITH, CASHOUT;

        int cost() {
            switch (this) {
                case PICKAXE: return Blacksmith.Quest.freePickaxe ? 0 : 250;
                case REFORGE: return 500 + 1000 * Blacksmith.Quest.reforges;
                case HARDEN: return 500 + 1000 * Blacksmith.Quest.hardens;
                case UPGRADE: return 1000 + 1000 * Blacksmith.Quest.upgrades;
                case SMITH: return 2000;
                case CASHOUT: return Blacksmith.Quest.favor;
                default: throw new AssertionError(this);
            }
        }

        boolean offered(int price) {
            return Blacksmith.Quest.completed() && !smithRewardPending() && price == cost() && price <= Blacksmith.Quest.favor
                    && (this != PICKAXE || Blacksmith.Quest.pickaxe != null) && (this != CASHOUT || price > 0);
        }

        String key() { return name().toLowerCase(Locale.ROOT); }
    }

    private static boolean smithServices(Blacksmith smith, Hero hero) {
        List<String> labels = new ArrayList<>();
        List<Runnable> choices = new ArrayList<>();
        for (Service service : Service.values()) {
            int cost = service.cost();
            if (!service.offered(cost)) continue;
            String text = Messages.get(WndBlacksmith.class, service.key(), cost);
            // Vanilla's long buttons start with a highlighted label (including the price).
            int end = text.startsWith("_") ? text.indexOf('_', 1) : -1;
            labels.add(end > 0 ? text.substring(1, end) : text);
            choices.add(() -> smithService(smith, hero, service, cost));
        }
        return page(smith, hero, smith.name(), Messages.get(WndBlacksmith.class, "prompt", Blacksmith.Quest.favor),
                labels.toArray(new String[0]), choice -> choices.get(choice).run());
    }

    private static void smithService(Blacksmith smith, Hero hero, Service service, int cost) {
        if (!available(service.offered(cost))) return;
        switch (service) {
            case REFORGE:
                page(smith, hero, smith.name(), Messages.get(SMITH_MESSAGES + "$wndreforge.message"),
                        new String[]{continueLabel()}, choice -> {
                            if (selected(choice) && available(service.offered(cost))) reforge(smith, hero, cost);
                        });
                return;
            case HARDEN:
                selectItem(smith, hero, Messages.get(SMITH_MESSAGES + "$hardenselector.prompt"), QuestRoomPrompts::canHarden, item -> {
                    if (!available(service.offered(cost))) return;
                    if (item instanceof Weapon) ((Weapon) item).enchantHardened = true;
                    else ((Armor) item).glyphHardened = true;
                    Blacksmith.Quest.hardens++;
                    spendFavor(cost);
                });
                return;
            case UPGRADE:
                selectItem(smith, hero, Messages.get(SMITH_MESSAGES + "$upgradeselector.prompt"),
                        item -> workable(item) && item.level() < 2, item -> {
                            if (!available(service.offered(cost))) return;
                            item.upgrade();
                            Blacksmith.Quest.upgrades++;
                            Badges.validateItemLevelAquired(item);
                            Catalog.countUse(item.getClass());
                            spendFavor(cost);
                        });
                return;
            default:
                String key = service.key();
                Item pickaxe = Blacksmith.Quest.pickaxe;
                String body = Messages.get(WndBlacksmith.class, key + "_verify", cost);
                if (service == Service.PICKAXE && cost == 0) body += "\n\n" + Messages.get(WndBlacksmith.class, "pickaxe_free");
                page(smith, hero, smith.name(), body,
                        new String[]{Messages.get(WndBlacksmith.class, key + "_yes"), Messages.get(WndBlacksmith.class, key + "_no")}, choice -> {
                            if (!selected(choice) || !available(service.offered(cost))) return;
                            switch (service) {
                                case PICKAXE:
                                    if (!available(pickaxe == Blacksmith.Quest.pickaxe)) return;
                                    Blacksmith.Quest.pickaxe = null;
                                    deliver(hero, pickaxe, hero.pos);
                                    spendFavor(cost);
                                    break;
                                case SMITH:
                                    if (Blacksmith.Quest.smithRewards == null || Blacksmith.Quest.smithRewards.isEmpty()) {
                                        Blacksmith.Quest.generateRewards(false);
                                    }
                                    Blacksmith.Quest.smiths++;
                                    spendFavor(cost);
                                    smithReward(smith, hero);
                                    break;
                                case CASHOUT:
                                    new Gold(cost).doPickUp(hero, hero.pos);
                                    spendFavor(cost);
                                    break;
                                default: throw new AssertionError(service);
                            }
                        });
        }
    }

    private static void reforge(Blacksmith smith, Hero hero, int cost) {
        String prompt = Messages.get(SMITH_MESSAGES + "$wndreforge.prompt");
        selectItem(smith, hero, prompt, QuestRoomPrompts::workable, first -> {
            if (!available(Service.REFORGE.offered(cost))) return;
            selectItem(smith, hero, prompt, second -> matching(first, second), second -> {
                if (!available(Service.REFORGE.offered(cost) && hero.belongings.contains(first) && workable(first))) return;
                Item keep = first.trueLevel() >= second.trueLevel() ? first : second;
                Item consume = keep == first ? second : first;
                String body = Messages.titleCase(keep.title()) + " / " + Messages.titleCase(consume.title())
                        + "\n\n" + Messages.get(SMITH_MESSAGES + "$wndreforge.message");
                page(smith, hero, smith.name(), body,
                        new String[]{Messages.get(SMITH_MESSAGES + "$wndreforge.reforge"), cancelLabel()}, choice -> {
                            if (!selected(choice) || !available(Service.REFORGE.offered(cost)
                                    && hero.belongings.contains(keep) && hero.belongings.contains(consume)
                                    && workable(keep) && matching(keep, consume) && keep.trueLevel() >= consume.trueLevel())) return;
                            if (consume.isEquipped(hero) && !((EquipableItem) consume).doUnequip(hero, false)) return;
                            consume.detachAll(hero.belongings.backpack);
                            if (consume instanceof Armor && ((Armor) consume).checkSeal() != null) {
                                Dungeon.level.drop(((Armor) consume).checkSeal(), hero.pos);
                            } else if (consume instanceof MissileWeapon) {
                                Buff.affect(hero, MissileWeapon.UpgradedSetTracker.class)
                                        .levelThresholds.put(((MissileWeapon) consume).setID, Integer.MAX_VALUE);
                            }
                            if (keep instanceof Weapon && ((Weapon) keep).hasGoodEnchant()) ((Weapon) keep).upgrade(true);
                            else if (keep instanceof Armor && ((Armor) keep).hasGoodGlyph()) ((Armor) keep).upgrade(true);
                            else keep.upgrade();
                            Badges.validateItemLevelAquired(keep);
                            Item.updateQuickslot();
                            Blacksmith.Quest.reforges++;
                            spendFavor(cost);
                        });
            });
        });
    }

    private static boolean smithRewardPending() {
        return Blacksmith.Quest.smiths > 0 && Blacksmith.Quest.smithRewards != null;
    }

    private static boolean smithReward(Blacksmith smith, Hero hero) {
        List<Item> rewards = Blacksmith.Quest.smithRewards;
        return chooseReward(smith, hero, smith.name(), Messages.get(WndBlacksmith.WndSmith.class, "prompt"),
                rewards.toArray(new Item[0]), reward -> {
                    if (!available(Blacksmith.Quest.completed() && smithRewardPending()
                            && rewards == Blacksmith.Quest.smithRewards && rewards.contains(reward))) return;
                    enchantReward(reward, Blacksmith.Quest.smithEnchant, Blacksmith.Quest.smithGlyph);
                    Blacksmith.Quest.smithRewards = null;
                    deliver(hero, reward.identify(false), hero.pos);
                    spendFavor(0);
                });
    }

    private static void spendFavor(int cost) {
        Blacksmith.Quest.favor -= cost;
        if (!Blacksmith.Quest.rewardsAvailable()) Notes.remove(Notes.Landmark.TROLL);
    }

    private static boolean workable(Item item) { return item.isIdentified() && !item.cursed && item.isUpgradable(); }

    private static boolean matching(Item first, Item second) {
        return first != second && first.getClass() == second.getClass() && workable(second);
    }

    private static boolean canHarden(Item item) {
        return workable(item) && (item instanceof Weapon && !((Weapon) item).enchantHardened
                || item instanceof Armor && !((Armor) item).glyphHardened);
    }

    public static boolean imp(Imp imp, Char customer) {
        if (!roomHero(customer)) return false;
        Hero hero = (Hero) customer;
        if (Imp.Quest.isOld()) {
            boolean alternative = (boolean) read(State.IMP_ALTERNATIVE);
            String target = alternative ? "old_monks_" : "old_golems_";
            if (!Imp.Quest.given()) {
                String intro = Messages.get(imp, "old_intro") + "\n\n" + Messages.get(imp, target + "1", heroName(hero));
                if (!dialogue(imp, hero, intro)) return false;
                acceptImp();
                return true;
            }
            DwarfToken tokens = hero.belongings.getItem(DwarfToken.class);
            int required = alternative ? 5 : 4;
            Item reward = Imp.Quest.reward;
            if (tokens == null || tokens.quantity() < required || reward == null) {
                return dialogue(imp, hero, Messages.get(imp, target + "2", heroName(hero)));
            }
            return page(imp, hero, tokens.title(), Messages.get(WndImpOld.class, "message"),
                    new String[]{Messages.get(WndImpOld.class, "reward")}, choice -> {
                        if (!selected(choice) || !available(Imp.Quest.isOld() && Imp.Quest.given() && !Imp.Quest.isCompleted()
                                && Imp.Quest.reward == reward && hero.belongings.contains(tokens) && tokens.quantity() >= required)) return;
                        tokens.detachAll(hero.belongings.backpack);
                        deliver(hero, reward.identify(false), imp.pos);
                        imp.flee();
                        Imp.Quest.oldComplete();
                    });
        }
        if (!Imp.Quest.given()) {
            return page(imp, hero, imp.name(), Messages.get(imp, "quest_intro_1"), new String[]{continueLabel()}, choice -> {
                if (!selected(choice) || !available(!Imp.Quest.isOld() && !Imp.Quest.given())) return;
                acceptImp();
                dialogue(imp, hero, Messages.get(imp, "quest_intro_2"));
            });
        }
        int score = (int) read(State.IMP_SCORE);
        String key = !Imp.Quest.isCompleted() ? "quest_in_progress"
                : score <= 2000 ? "quest_completed_bad" : score < 4000 ? "quest_completed_good" : "quest_completed_great";
        return dialogue(imp, hero, Messages.get(imp, key));
    }

    private static void acceptImp() {
        write(State.IMP_GIVEN, true);
        write(State.IMP_COMPLETED, false);
    }

    public static boolean vaultDoor(VaultTokenDoor door, Char customer) {
        if (!roomHero(customer)) return false;
        Hero hero = (Hero) customer;
        DwarfToken tokens = hero.belongings.getItem(DwarfToken.class);
        String key = tokens == null ? "no_tokens" : tokens.quantity() < 10 ? "too_few_tokens" : "enough_tokens";
        String body = door.description() + "\n\n" + Messages.get(door, key);
        if (tokens == null || tokens.quantity() < 10) return dialogue(door, hero, body);
        return page(door, hero, door.name(), body, new String[]{Messages.get(door, "open"), Messages.get(door, "not_yet")}, choice -> {
            if (!selected(choice) || !available(hero.belongings.contains(tokens) && tokens.quantity() >= 10)) return;
            tokens.detachAll(hero.belongings.backpack);
            door.destroy();
            Level.set(door.pos, Terrain.DOOR);
            GameScene.updateMap(door.pos);
            GLog.p(Messages.get(door, "unlocked"));
        });
    }

    public static boolean vaultMirror(VaultMirror mirror, Char customer) {
        if (!roomHero(customer)) return false;
        Hero hero = (Hero) customer;
        Item reward = mirror.reward;
        if (reward == null) return dialogue(mirror, hero, Messages.get(mirror, "scene_nothing"));
        String body = Messages.get(mirror, "approach") + "\n\n" + Messages.get(mirror, "scene_" + heroClass(hero))
                + "\n\n" + Messages.get(mirror, "scene_final");
        return page(mirror, hero, mirror.name(), body, new String[]{Messages.get(mirror, "take")}, choice -> {
            if (!selected(choice) || !available(mirror.reward == reward && !Imp.Quest.mirrorUsed)) return;
            mirror.reward = null;
            Imp.Quest.mirrorUsed = true;
            deliver(hero, reward, hero.pos);
            dialogue(mirror, hero, Messages.get(mirror, "scene_take"));
        });
    }

    private static boolean roomHero(Char customer) {
        return Authority.active() && customer instanceof Hero && customer == Dungeon.hero;
    }

    private static boolean inReach(Mob npc, Hero hero) {
        if (hero == Dungeon.hero && hero.isAlive() && npc.isAlive() && Dungeon.level.mobs.contains(npc) && npc.canInteract(hero)) return true;
        Authority.requirePresentation("The quest character is no longer in reach");
        return false;
    }

    private static boolean available(boolean condition) {
        if (!condition) Authority.requirePresentation("That quest offer is no longer available");
        return condition;
    }

    private static void selectItem(Mob npc, Hero hero, String title, Predicate<Item> filter, Consumer<Item> select) {
        RoomPrompts.item(hero, null, new WndBag.ItemSelector() {
            @Override public String textPrompt() { return title; }
            @Override public boolean itemSelectable(Item item) { return filter.test(item); }
            @Override public void onSelect(Item item) {
                if (item != null && inReach(npc, hero) && available(hero.belongings.contains(item) && filter.test(item))) select.accept(item);
            }
        });
    }

    private static boolean nativeReward(NPC npc, Hero hero, Item source, String title, String body, Item first, Item second,
                                        BooleanSupplier valid, Consumer<Item> claim) {
        RoomPrompts.reward(npc, hero, source, Messages.titleCase(title), body, first, second, valid, claim);
        return true; // During authority execution, never fall through to a solo reward window.
    }

    private static boolean chooseReward(Mob npc, Hero hero, String title, String body, Item[] rewards, Consumer<Item> claim) {
        String[] labels = new String[rewards.length];
        for (int i = 0; i < rewards.length; i++) labels[i] = Messages.titleCase(rewards[i].title());
        return page(npc, hero, title, body, labels, choice -> {
            if (choice == null) return;
            Item reward = rewards[choice];
            page(npc, hero, reward.title(), reward.info(), new String[]{Messages.get(WndSadGhost.class, "confirm"), cancelLabel()},
                    confirm -> { if (selected(confirm)) claim.accept(reward); });
        });
    }

    private static void enchantReward(Item reward, Weapon.Enchantment enchant, Armor.Glyph glyph) {
        if (reward instanceof Weapon && enchant != null) ((Weapon) reward).enchant(enchant);
        else if (reward instanceof Armor && glyph != null) ((Armor) reward).inscribe(glyph);
    }

    private static void deliver(Hero hero, Item item, int dropCell) {
        if (item.doPickUp(hero)) GLog.i(Messages.capitalize(Messages.get(hero, "you_now_have", item.name())));
        else Dungeon.level.drop(item, dropCell);
    }

    private static boolean dialogue(Mob npc, Hero hero, String body) {
        return page(npc, hero, npc.name(), body, new String[]{Messages.get(WndSupportPrompt.class, "close")}, choice -> { });
    }

    /** Only the last page offers the actual decision. Back always dismisses without choosing. */
    private static boolean page(Mob npc, Hero hero, String title, String body, String[] labels, Consumer<Integer> select) {
        if (body.codePointCount(0, body.length()) <= PAGE_CODE_POINTS) {
            return RoomPrompts.options(hero, null, Messages.titleCase(title), body, labels, choice -> {
                if (choice != null && inReach(npc, hero)) select.accept(choice);
            });
        }
        int end = body.offsetByCodePoints(0, PAGE_CODE_POINTS);
        for (int i = end - 1; i > 0; i--) {
            if (Character.isWhitespace(body.charAt(i))) {
                end = i;
                break;
            }
        }
        String rest = body.substring(end).trim();
        return RoomPrompts.options(hero, null, Messages.titleCase(title), body.substring(0, end), new String[]{continueLabel()}, choice -> {
            if (selected(choice) && inReach(npc, hero)) page(npc, hero, title, rest, labels, select);
        });
    }

    private static boolean selected(Integer choice) { return choice != null && choice == 0; }
    private static String continueLabel() { return Messages.get(WndGameInProgress.class, "continue"); }
    private static String cancelLabel() { return Messages.get(WndSadGhost.class, "cancel"); }
    private static String heroClass(Hero hero) { return hero.heroClass.name().toLowerCase(Locale.ROOT); }
    private static String heroName(Hero hero) { return Messages.titleCase(hero.name()); }

    private static Field field(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException e) { throw new IllegalStateException("Vanilla quest state changed", e); }
    }

    private static Object read(Field field) {
        try { return field.get(null); }
        catch (IllegalAccessException e) { throw new IllegalStateException("Cannot read " + field, e); }
    }

    private static void write(Field field, boolean value) {
        try { field.setBoolean(null, value); }
        catch (IllegalAccessException e) { throw new IllegalStateException("Cannot write " + field, e); }
    }
}
