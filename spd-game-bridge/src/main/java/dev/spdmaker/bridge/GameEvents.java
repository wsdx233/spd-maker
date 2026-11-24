package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.FlavourBuff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.ClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.CursedWand;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.watabou.noosa.Scene;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.world.ItemHandle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/** Synchronous adapters; query the bus before resolving IDs, handles or event payloads. */
public final class GameEvents {
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean();
    private static final ThreadLocal<TimedBuff> TIMED_BUFF = new ThreadLocal<>();
    private static final ThreadLocal<Char> LETHAL = new ThreadLocal<>();

    static {
        Events.installWorldProvider(GameWorld::world, id -> GameWorld.context(id, null, null));
    }

    private GameEvents() { }

    public static boolean listening(Class<? extends Events.Event> type) {
        return ModRuntime.events().hasListeners(type) && MirrorBundles.active() == null
                && (Authority.active() || !NativePlay.active());
    }

    private static <E extends Events.Event> E post(E event) {
        ModRuntime.events().post(event);
        return event;
    }

    private static String id(Object object) {
        if (object == null) return null;
        if (object instanceof Class) return VanillaIds.id(object);
        String registered = ContentBundles.id(object);
        return registered != null ? registered : VanillaIds.id(object);
    }

    public static void gameInit() {
        if (INITIALIZED.get() || !listening(Events.GameInit.class) || !INITIALIZED.compareAndSet(false, true)) return;
        post(new Events.GameInit());
    }

    public static void sceneCreated(Scene scene) {
        if (listening(Events.SceneCreated.class)) post(new Events.SceneCreated(scene.getClass().getSimpleName()));
    }

    public static void turn(Actor actor) {
        if (actor instanceof Hero) HeroActions.turn((Hero) actor);
        if (!listening(Events.ActorTurn.class)) return;
        Events.ActorTurn.Kind kind;
        Char character;
        if (actor instanceof Hero) {
            kind = Events.ActorTurn.Kind.HERO;
            character = (Hero) actor;
        } else if (actor instanceof Mob) {
            kind = Events.ActorTurn.Kind.MOB;
            character = (Mob) actor;
        } else if (actor instanceof Buff && ((Buff) actor).target != null) {
            kind = Events.ActorTurn.Kind.BUFF;
            character = ((Buff) actor).target;
        } else {
            return;
        }
        post(new Events.ActorTurn(kind, Actor.now(), GameWorld.actor(character), ContentBundles.id(actor)));
    }

    public static void meleeDamage(Char attacker, Char defender, int damage) {
        if (damage >= 0) {
            Item weapon = attacker instanceof Hero ? ((Hero) attacker).belongings.attackingWeapon() : null;
            if (weapon instanceof MissileWeapon && listening(Events.RangedDamage.class)) {
                Events.RangedDamage event = post(new Events.RangedDamage(GameWorld.actor(attacker), GameWorld.actor(defender), id(weapon), damage));
                if (event.cancelled()) return;
                damage = event.damage();
            }
            // The legacy melee callback also saw thrown weapon attacks through Char.attack.
            if (listening(Events.MeleeDamage.class)) {
                Events.MeleeDamage event = post(new Events.MeleeDamage(GameWorld.actor(attacker), GameWorld.actor(defender), ContentBundles.id(weapon), damage));
                if (event.cancelled()) return;
                damage = event.damage();
            }
            if (attacker instanceof Hero && !(weapon instanceof MissileWeapon)) {
                damage = HeroActions.damage((Hero) attacker, defender, damage, true);
            }
            damage = BuffHooks.melee(attacker, defender, damage);
            if (ModRuntime.hasBuffs()) {
                for (Buff buff : defender.buffs()) {
                    if (buff instanceof RegisteredBuff) damage = ((RegisteredBuff) buff).protect(damage);
                }
            }
        }
        defender.damage(damage, attacker);
    }

    public static Events.AttackRoll attackRoll(Char attacker, Char defender, float accuracy, float evasion) {
        Item weapon = attacker instanceof Hero ? ((Hero) attacker).belongings.attackingWeapon() : null;
        return post(new Events.AttackRoll(GameWorld.actor(attacker), GameWorld.actor(defender), id(weapon), accuracy, evasion));
    }

    /** Magic sources retain their own object for vanilla resistances and death messages. */
    public static int magicDamage(Char target, int damage, Object source) {
        if (damage < 0 || !(source instanceof Wand || source instanceof ClericSpell || source instanceof CursedWand)
                || !listening(Events.MagicDamage.class)) return damage;
        Events.MagicDamage event = post(new Events.MagicDamage(GameWorld.actor(Dungeon.hero),
                GameWorld.actor(target), sourceId(source), damage));
        return event.cancelled() ? -1 : event.damage();
    }

    /** Intercept damage before the final HP/shield mutation. A negative result means cancel. */
    public static int damageTaken(Char target, int damage, Object source) {
        if (listening(Events.DamageTaken.class)) {
            Events.DamageTaken event = post(new Events.DamageTaken(GameWorld.actor(target), actor(source), sourceId(source), damage));
            if (event.cancelled()) return -1;
            damage = event.damage();
        }
        if (target instanceof Hero) damage = HeroActions.damage((Hero) target, source instanceof Char ? (Char) source : null, damage, false);
        return BuffHooks.damageTaken(target, source instanceof Char ? (Char) source : null, damage);
    }

    public static boolean death(Char victim, Object source) {
        if (LETHAL.get() == victim) return true;
        if (BuffHooks.preventDeath(victim, source instanceof Char ? (Char) source : null)) {
            if (victim.HP <= 0) victim.HP = 1;
            return false;
        }
        if (listening(Events.CharDeath.class)
                && post(new Events.CharDeath(GameWorld.actor(victim), actor(source), sourceId(source))).cancelled()) {
            if (victim.HP <= 0) victim.HP = 1;
            return false;
        }
        return true;
    }

    public static void lethal(Char victim, Object source) {
        if (!death(victim, source)) return;
        Char parent = LETHAL.get();
        LETHAL.set(victim);
        try {
            victim.die(source);
        } finally {
            if (parent == null) LETHAL.remove();
            else LETHAL.set(parent);
        }
    }

    private static String sourceId(Object source) {
        String registered = id(source);
        if (registered != null || source == null) return registered;
        Class<?> type = source instanceof Class<?> ? (Class<?>) source : source.getClass();
        return type.getName();
    }

    private static Events.Actor actor(Object value) {
        return value instanceof Char ? GameWorld.actor((Char) value) : null;
    }

    public static int heal(Char actor, int amount) {
        if (amount <= 0 || !listening(Events.CharHeal.class)) return amount;
        Events.CharHeal event = post(new Events.CharHeal(GameWorld.actor(actor), amount));
        return event.cancelled() ? 0 : event.amount();
    }

    public static void dungeonReady(boolean restored, ModDataComponent data) {
        gameInit();
        if (!listening(Events.DungeonReady.class)) return;
        Hero hero = Dungeon.hero;
        if (hero != null) post(new Events.DungeonReady(restored, Dungeon.depth, GameWorld.actor(hero), data,
                ((ModDataComponent.Holder) hero).spdBridge$modData()));
    }

    public static void levelReady(Level level, boolean restored) {
        if (listening(Events.LevelReady.class)) post(new Events.LevelReady(Dungeon.depth, Dungeon.branch, id(level),
                restored, ((ModDataComponent.Holder) level).spdBridge$modData()));
    }

    public static Events.LevelTransition levelTransition(Hero hero, int depth, int branch) {
        if (!listening(Events.LevelTransition.class)) return null;
        return post(new Events.LevelTransition(GameWorld.actor(hero), Dungeon.depth, Dungeon.branch, depth, branch));
    }

    /** Copy changed stairs so subsequent uses still see the original destination. */
    public static LevelTransition transition(Hero hero, Level level, LevelTransition stairs) {
        Events.LevelTransition event = levelTransition(hero, stairs.destDepth, stairs.destBranch);
        if (event == null) return stairs;
        if (event.cancelled()) return null;
        if (event.toDepth() == stairs.destDepth && event.toBranch() == stairs.destBranch) return stairs;
        LevelTransition copy = new LevelTransition(level, stairs.cell(), stairs.type, event.toDepth(), event.toBranch(), stairs.destType);
        copy.set(stairs);
        return copy;
    }

    public static boolean move(Hero hero, int cell) {
        return !listening(Events.HeroMove.class) || !post(new Events.HeroMove(GameWorld.actor(hero), hero.pos, cell)).cancelled();
    }

    public static void levelUp(Hero hero) {
        if (listening(Events.HeroLevelUp.class)) post(new Events.HeroLevelUp(GameWorld.actor(hero), hero.lvl));
        HeroActions.levelUp(hero);
    }

    public static void talent(Hero hero, Talent talent) {
        if (listening(Events.TalentUpgraded.class)) {
            String id = HeroTalents.id(hero, talent);
            post(new Events.TalentUpgraded(GameWorld.actor(hero), id == null ? "vanilla:" + talent.name().toLowerCase(Locale.ROOT) : id,
                    hero.pointsInTalent(talent)));
        }
    }

    public static void subclass(Hero hero, HeroSubClass subClass) {
        if (listening(Events.SubclassChosen.class)) {
            String id = HeroProgression.subclassId(hero);
            post(new Events.SubclassChosen(GameWorld.actor(hero), id == null ? "vanilla:" + subClass.name().toLowerCase(Locale.ROOT) : id));
        }
    }

    public static void armorAbility(Hero hero, ArmorAbility ability) {
        if (listening(Events.ArmorAbilityChosen.class)) post(new Events.ArmorAbilityChosen(GameWorld.actor(hero), HeroProgression.abilityId(ability)));
    }

    public static void search(Hero hero, int radius) {
        if (listening(Events.SearchUsed.class)) post(new Events.SearchUsed(GameWorld.actor(hero), hero.pos, radius));
    }

    public static boolean pickup(Item item, Hero hero, int cell) {
        return !listening(Events.ItemPickedUp.class) || !post(new Events.ItemPickedUp(GameWorld.actor(hero),
                ContentBundles.id(item), cell, GameWorld.item(item))).cancelled();
    }

    public static void dropped(Item item, Hero hero, int cell) {
        if (listening(Events.ItemDropped.class)) post(new Events.ItemDropped(GameWorld.actor(hero), GameWorld.item(item), cell));
    }

    public static boolean equip(Item item, Hero hero) {
        return !listening(Events.ItemEquipped.class) || !post(new Events.ItemEquipped(GameWorld.actor(hero), GameWorld.item(item))).cancelled();
    }

    public static boolean unequip(Item item, Hero hero) {
        return !listening(Events.ItemUnequipped.class) || !post(new Events.ItemUnequipped(GameWorld.actor(hero), GameWorld.item(item))).cancelled();
    }

    public static boolean use(Item item, Hero hero, String action) {
        return action == null || !listening(Events.ItemUsed.class)
                || !post(new Events.ItemUsed(GameWorld.actor(hero), GameWorld.item(item), action)).cancelled();
    }

    public static void upgrade(Item item) {
        if (Dungeon.hero != null && listening(Events.ItemUpgraded.class)) post(new Events.ItemUpgraded(
                GameWorld.actor(Dungeon.hero), GameWorld.item(item), item.level()));
    }

    public static void identify(Item item) {
        if (Dungeon.hero != null && listening(Events.ItemIdentified.class)) post(new Events.ItemIdentified(
                GameWorld.actor(Dungeon.hero), GameWorld.item(item)));
        HeroActions.item(Dungeon.hero, item, HeroActions.ItemUse.IDENTIFIED);
    }

    public static Item brew(Hero hero, Recipe recipe, ArrayList<Item> ingredients) {
        if (!listening(Events.ItemCrafted.class)) return recipe.brew(ingredients);
        List<ItemHandle> inputs = new ArrayList<>(ingredients.size());
        for (Item item : ingredients) inputs.add(GameWorld.item(item));
        Item result = recipe.brew(ingredients);
        if (result != null) post(new Events.ItemCrafted(GameWorld.actor(hero), inputs, GameWorld.item(result)));
        return result;
    }

    /** Negative is the sentinel for a cancelled purchase. */
    public static int buy(Hero hero, Item item, int price) {
        if (!listening(Events.ShopBuy.class)) return price;
        Events.ShopBuy event = post(new Events.ShopBuy(GameWorld.actor(hero), GameWorld.item(item), price));
        return event.cancelled() ? -1 : event.price();
    }

    public static Item loot(Item item, com.shatteredpixel.shatteredpixeldungeon.items.Generator.Category category, int tier) {
        if (item == null) return null;
        String pool = category.name().toLowerCase(Locale.ROOT);
        item = EquipmentHooks.loot(Dungeon.hero, item, pool, tier, category.superClass);
        if (!listening(Events.LootRolled.class)) return item;
        String original = id(item);
        Events.LootRolled event = post(new Events.LootRolled(pool, tier, original, ContentBundles.id(item)));
        if (Objects.equals(original, event.itemId()) || event.itemId() == null) return item;
        Item replacement = ContentBundles.newItem(event.itemId());
        return category.superClass != null && category.superClass.isInstance(replacement) ? replacement : item;
    }

    public static Mob mob(Mob mob) {
        if (mob == null || !listening(Events.MobRolled.class)) return mob;
        String original = id(mob);
        Events.MobRolled event = post(new Events.MobRolled(Dungeon.depth, Dungeon.branch, original, ContentBundles.id(mob)));
        String replacement = event.mobId();
        if (Objects.equals(original, replacement) || replacement == null) return mob;
        dev.spdmaker.api.MobSpec registered = ModRuntime.mob(replacement);
        if (registered != null) return new RegisteredMob(registered);
        Class<? extends Mob> type = VanillaIds.type(replacement, Mob.class);
        Mob result = type == null ? null : Reflection.newInstance(type);
        return result != null ? result : mob;
    }

    public static void spawned(Mob mob) {
        EquipmentHooks.spawned(Dungeon.hero, mob);
        if (listening(Events.MobSpawned.class)) post(new Events.MobSpawned(GameWorld.actor(mob), mob.pos));
    }

    public static boolean trap(Trap trap, int cell) {
        return !listening(Events.TrapTriggered.class) || !post(new Events.TrapTriggered(id(trap), cell, actor(Actor.findChar(cell)))).cancelled();
    }

    public static boolean plant(Plant plant, int cell) {
        return !listening(Events.PlantTriggered.class) || !post(new Events.PlantTriggered(id(plant), cell, actor(Actor.findChar(cell)))).cancelled();
    }

    public static boolean applying(Buff buff, Char target) {
        // Registered application dispatches the event before committing stacks, state and timing.
        // Restore is silent and does not re-run application policy.
        if (buff instanceof RegisteredBuff) return true;
        if (!listening(Events.BuffApplied.class)) return true;
        TimedBuff timed = TIMED_BUFF.get();
        boolean belongs = timed != null && !timed.handled && timed.type == buff.getClass() && timed.target == target;
        if (belongs) timed.handled = true;
        float duration = belongs ? timed.duration : Float.POSITIVE_INFINITY;
        Events.BuffApplied event = post(new Events.BuffApplied(GameWorld.actor(target), id(buff), duration));
        if (belongs) timed.duration = event.duration();
        if (!belongs && !event.cancelled() && buff instanceof FlavourBuff && !Float.isInfinite(event.duration())) {
            ((TimedAccess) buff).spdBridge$delay(event.duration(), true);
        }
        return !event.cancelled();
    }

    public static void removed(Buff buff, Char target) {
        if (listening(Events.BuffRemoved.class)) post(new Events.BuffRemoved(GameWorld.actor(target), id(buff)));
    }

    public static <T extends FlavourBuff> T timedBuff(Char target, Class<T> type, float duration,
                                                     boolean append, boolean postpone) {
        TimedBuff previous = TIMED_BUFF.get();
        TimedBuff timed = new TimedBuff(type, target, duration);
        TIMED_BUFF.set(timed);
        try {
            T buff = append ? Buff.append(target, type) : Buff.affect(target, type);
            if (!timed.handled && buff.target == target) timed.duration = buffDuration(buff, target, duration);
            if (buff.target != null && timed.duration >= 0) {
                ((TimedAccess) buff).spdBridge$delay(timed.duration * target.resist(type), postpone);
            }
            return buff;
        } finally {
            restoreTimed(previous);
        }
    }

    public static float buffDuration(Buff buff, Char target, float duration) {
        if (!listening(Events.BuffApplied.class)) return duration;
        Events.BuffApplied event = post(new Events.BuffApplied(GameWorld.actor(target), id(buff), duration));
        return event.cancelled() ? -1 : event.duration();
    }

    private static void restoreTimed(TimedBuff previous) {
        if (previous == null) TIMED_BUFF.remove();
        else TIMED_BUFF.set(previous);
    }

    public interface TimedAccess {
        void spdBridge$delay(float delay, boolean postpone);
    }

    private static final class TimedBuff {
        final Class<?> type;
        final Char target;
        float duration;
        boolean handled;

        TimedBuff(Class<?> type, Char target, float duration) {
            this.type = type;
            this.target = target;
            this.duration = duration;
        }
    }
}
