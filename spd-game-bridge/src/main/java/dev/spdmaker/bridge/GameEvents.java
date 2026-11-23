package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import dev.spdmaker.api.EventBus;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModRuntime;

/** Adapts game objects to the portable callback API only for subscribed events. */
public final class GameEvents {
    private GameEvents() { }

    public static void turn(Actor actor) {
        EventBus events = ModRuntime.events();
        if (!events.hasListeners(Events.ActorTurn.class)) return;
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
        events.post(new Events.ActorTurn(kind, Actor.now(), new View(character), ContentBundles.id(actor)));
    }

    public static void meleeDamage(Char attacker, Char defender, int damage) {
        if (damage >= 0) {
            EventBus events = ModRuntime.events();
            if (events.hasListeners(Events.MeleeDamage.class)) {
                String weaponId = attacker instanceof Hero ? ContentBundles.id(((Hero) attacker).belongings.attackingWeapon()) : null;
                Events.MeleeDamage event = new Events.MeleeDamage(new View(attacker), new View(defender), weaponId, damage);
                events.post(event);
                if (event.cancelled()) return;
                damage = event.damage();
            }
            // Registered buffs are opt-in; do not create the filtered HashSet used by Char.buffs(Class).
            if (ModRuntime.hasBuffs()) damage = protect(defender, damage);
        }
        defender.damage(damage, attacker);
    }

    private static int protect(Char defender, int damage) {
        for (Buff buff : defender.buffs()) {
            if (buff instanceof RegisteredBuff) damage = ((RegisteredBuff) buff).protect(damage);
        }
        return damage;
    }

    public static void pickedUp(Item item, Hero hero, int cell) {
        EventBus events = ModRuntime.events();
        if (events.hasListeners(Events.ItemPickedUp.class)) {
            events.post(new Events.ItemPickedUp(new View(hero), ContentBundles.id(item), cell));
        }
    }

    public static void dungeonReady(boolean restored, ModDataComponent data) {
        EventBus events = ModRuntime.events();
        if (events.hasListeners(Events.DungeonReady.class)) {
            Hero hero = Dungeon.hero;
            events.post(new Events.DungeonReady(restored, Dungeon.depth, new View(hero), data,
                    ((ModDataComponent.Holder) hero).spdBridge$modData()));
        }
    }

    public static void levelReady(Level level, boolean restored) {
        EventBus events = ModRuntime.events();
        if (events.hasListeners(Events.LevelReady.class)) {
            events.post(new Events.LevelReady(Dungeon.depth, Dungeon.branch, restored,
                    ((ModDataComponent.Holder) level).spdBridge$modData()));
        }
    }

    private static final class View implements Events.Actor {
        private final Char actor;

        View(Char actor) { this.actor = actor; }
        @Override public int id() { return actor.id(); }
        @Override public int cell() { return actor.pos; }
        @Override public int health() { return actor.HP; }
        @Override public int maxHealth() { return actor.HT; }
        @Override public String contentId() { return ContentBundles.id(actor); }
        @Override public boolean isHero() { return actor instanceof Hero; }
        @Override public boolean applyBuff(String id) { return RegisteredBuff.apply(actor, id); }
    }
}
