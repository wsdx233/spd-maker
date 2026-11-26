package dev.spdmaker.lua;

import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.World;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import static dev.spdmaker.lua.LuaHandles.name;
import static dev.spdmaker.lua.LuaHandles.natural;
import static dev.spdmaker.lua.LuaHandles.number;
import static dev.spdmaker.lua.LuaHandles.optionalBool;
import static dev.spdmaker.lua.LuaHandles.text;
import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.ValueFactory.valueOf;
import static org.squiddev.cobalt.ValueFactory.varargsOf;

/** Explicitly maps public Java events to Lua snapshot tables and validated writebacks. */
final class LuaEvents {
    private static final Map<String, Type<?>> TYPES = new HashMap<>();
    static {
        define("game_init", Events.GameInit.class, (p, e) -> { });
        define("dungeon_ready", Events.DungeonReady.class, (p, e) -> {
            p.set("restored", valueOf(e.restored)); p.set("depth", valueOf(e.depth)); p.subject("hero", e.hero);
            p.set("dungeon_data", p.handles.data(e.dungeonData)); p.set("hero_data", p.handles.data(e.heroData));
        });
        define("level_ready", Events.LevelReady.class, (p, e) -> {
            p.set("depth", valueOf(e.depth)); p.set("branch", valueOf(e.branch)); p.set("level_id", text(e.levelId));
            p.set("restored", valueOf(e.restored)); p.set("level_data", p.handles.data(e.levelData));
        });
        define("level_transition", Events.LevelTransition.class, (p, e) -> {
            p.subject("hero", e.hero); p.set("from_depth", valueOf(e.fromDepth)); p.set("from_branch", valueOf(e.fromBranch));
            p.integer("to_depth", e.toDepth(), e::setToDepth); p.integer("to_branch", e.toBranch(), e::setToBranch);
        });
        define("scene_created", Events.SceneCreated.class, (p, e) -> p.set("scene_name", text(e.sceneName)));
        define("frame_tick", Events.FrameTick.class, (p, e) -> LuaHud.fill(p.table, e.frame));
        define("actor_turn", Events.ActorTurn.class, (p, e) -> {
            p.set("kind", name(e.kind)); p.set("time", valueOf(e.time)); p.subject("actor", e.actor); p.set("content_id", text(e.contentId));
        });
        define("hero_move", Events.HeroMove.class, (p, e) -> {
            p.subject("hero", e.hero); p.set("from_cell", valueOf(e.fromCell)); p.set("to_cell", valueOf(e.toCell));
        });
        define("hero_level_up", Events.HeroLevelUp.class, (p, e) -> { p.subject("hero", e.hero); p.set("new_level", valueOf(e.newLevel)); });
        define("talent_upgraded", Events.TalentUpgraded.class, (p, e) -> {
            p.subject("hero", e.hero); p.set("talent_id", text(e.talentId)); p.set("new_points", valueOf(e.newPoints));
        });
        define("subclass_chosen", Events.SubclassChosen.class, (p, e) -> { p.subject("hero", e.hero); p.set("subclass_id", text(e.subClassId)); });
        define("armor_ability_chosen", Events.ArmorAbilityChosen.class, (p, e) -> { p.subject("hero", e.hero); p.set("ability_id", text(e.abilityId)); });
        define("attack_roll", Events.AttackRoll.class, (p, e) -> {
            p.combat(e.attacker, e.defender, "weapon_id", e.weaponId);
            p.decimal("accuracy", e.accuracy(), e::setAccuracy); p.decimal("evasion", e.evasion(), e::setEvasion);
            p.edit("hit", e.hit() == null ? NIL : valueOf(e.hit()), v -> optionalBool(v, "hit"), e::setHit);
        });
        define("melee_damage", Events.MeleeDamage.class, (p, e) -> {
            p.combat(e.attacker, e.defender, "weapon_id", e.weaponId); p.integer("damage", e.damage(), e::setDamage);
        });
        define("ranged_damage", Events.RangedDamage.class, (p, e) -> {
            p.combat(e.attacker, e.defender, "item_id", e.itemId); p.integer("damage", e.damage(), e::setDamage);
        });
        define("magic_damage", Events.MagicDamage.class, (p, e) -> {
            p.combat(e.attacker, e.defender, "source_id", e.sourceId); p.integer("damage", e.damage(), e::setDamage);
        });
        define("damage_taken", Events.DamageTaken.class, (p, e) -> {
            p.subject("target", e.target); p.set("source", p.handles.actor(e.source));
            p.set("damage_type", text(e.damageType)); p.integer("damage", e.damage(), e::setDamage);
        });
        define("char_heal", Events.CharHeal.class, (p, e) -> { p.subject("actor", e.actor); p.integer("amount", e.amount(), e::setAmount); });
        define("char_death", Events.CharDeath.class, (p, e) -> {
            p.subject("victim", e.victim); p.set("killer", p.handles.actor(e.killer)); p.set("cause", text(e.cause));
        });
        define("buff_applied", Events.BuffApplied.class, (p, e) -> {
            p.subject("actor", e.actor); p.set("buff_id", text(e.buffId)); p.decimal("duration", e.duration(), e::setDuration);
        });
        define("buff_removed", Events.BuffRemoved.class, (p, e) -> { p.subject("actor", e.actor); p.set("buff_id", text(e.buffId)); });
        define("item_picked_up", Events.ItemPickedUp.class, (p, e) -> {
            p.item(e.hero, e.item); p.set("cell", valueOf(e.cell)); p.set("content_id", text(e.contentId));
        });
        define("item_dropped", Events.ItemDropped.class, (p, e) -> { p.item(e.hero, e.item); p.set("cell", valueOf(e.cell)); });
        define("item_equipped", Events.ItemEquipped.class, (p, e) -> p.item(e.hero, e.item));
        define("item_unequipped", Events.ItemUnequipped.class, (p, e) -> p.item(e.hero, e.item));
        define("item_used", Events.ItemUsed.class, (p, e) -> { p.item(e.hero, e.item); p.set("action", text(e.action)); });
        define("item_upgraded", Events.ItemUpgraded.class, (p, e) -> { p.item(e.hero, e.item); p.set("new_level", valueOf(e.newLevel)); });
        define("item_identified", Events.ItemIdentified.class, (p, e) -> p.item(e.hero, e.item));
        define("item_crafted", Events.ItemCrafted.class, (p, e) -> {
            p.subject("hero", e.hero); p.set("inputs", LuaHandles.list(e.inputs, p.handles::item)); p.set("output", p.handles.item(e.output));
        });
        define("shop_buy", Events.ShopBuy.class, (p, e) -> { p.item(e.hero, e.item); p.integer("price", e.price(), e::setPrice); });
        define("loot_rolled", Events.LootRolled.class, (p, e) -> {
            p.set("category", text(e.category)); p.set("tier", valueOf(e.tier)); p.set("content_id", text(e.contentId));
            p.edit("item_id", text(e.itemId()), p.handles::id, e::setItemId);
        });
        define("mob_rolled", Events.MobRolled.class, (p, e) -> {
            p.set("depth", valueOf(e.depth)); p.set("branch", valueOf(e.branch)); p.set("content_id", text(e.contentId));
            p.edit("mob_id", text(e.mobId()), p.handles::id, e::setMobId);
        });
        define("mob_spawned", Events.MobSpawned.class, (p, e) -> { p.subject("mob", e.mob); p.set("cell", valueOf(e.cell)); });
        define("trap_triggered", Events.TrapTriggered.class, (p, e) -> {
            p.set("trap_id", text(e.trapId)); p.set("cell", valueOf(e.cell)); p.subject("actor", e.actor);
        });
        define("plant_triggered", Events.PlantTriggered.class, (p, e) -> {
            p.set("plant_id", text(e.plantId)); p.set("cell", valueOf(e.cell)); p.subject("actor", e.actor);
        });
        define("search_used", Events.SearchUsed.class, (p, e) -> {
            p.subject("hero", e.hero); p.set("cell", valueOf(e.cell)); p.set("radius", valueOf(e.radius));
        });
    }

    private LuaEvents() { }

    private static <E extends Events.Event> void define(String name, Class<E> event, Mapping<E> mapping) {
        TYPES.put(name, new Type<>(name, event, mapping));
    }

    static Subscription<?> subscription(LuaSandbox sandbox, Varargs args) throws LuaError {
        String name = LuaSandbox.utf8(args.first(), 64, "event name");
        Type<?> type = TYPES.get(name);
        if (type == null) throw new LuaError("unknown event: " + name);
        int priority = args.arg(3).isNil() ? 0 : LuaHandles.integer(args.arg(3), "event priority");
        return new Subscription<>(type, sandbox.callable(args.arg(2), "expected a Lua function or callable value"), priority);
    }

    private interface Mapping<E extends Events.Event> { void fill(Payload payload, E event); }
    private interface FloatSetter { void set(float value); }
    private interface Decoder<T> { T decode(LuaValue value) throws LuaError; }
    private interface Edit { Runnable prepare() throws LuaError; }

    private static final class Type<E extends Events.Event> {
        final String name;
        final Class<E> event;
        final Mapping<E> mapping;
        Type(String name, Class<E> event, Mapping<E> mapping) { this.name = name; this.event = event; this.mapping = mapping; }
    }

    static final class Subscription<E extends Events.Event> {
        final Type<E> type;
        final LuaFunction function;
        final int priority;
        Subscription(Type<E> type, LuaFunction function, int priority) { this.type = type; this.function = function; this.priority = priority; }

        void register(ModContext mod, Callbacks callbacks) {
            mod.on(type.event, priority, event -> callbacks.event(this, event));
        }
    }

    private static final class Payload {
        final LuaTable table = new LuaTable();
        final LuaHandles handles;
        final List<Edit> changes = new ArrayList<>(3);
        Events.Actor actor;
        boolean cancelled;

        Payload(LuaHandles handles, String name, Events.Event event) {
            this.handles = handles;
            set("name", valueOf(name));
            if (event instanceof Events.Cancellable) {
                set("cancelled", valueOf(false));
                handles.bind(table, "cancel", 0, 0, a -> {
                    cancelled = true;
                    set("cancelled", valueOf(true));
                    return NONE;
                });
            }
        }

        void set(String key, LuaValue value) { table.rawset(key, value); }
        void subject(String key, Events.Actor value) { actor = value; set(key, handles.actor(value)); }
        void item(Events.Actor hero, ItemHandle item) { subject("hero", hero); set("item", handles.item(item)); }
        void combat(Events.Actor attacker, Events.Actor defender, String idKey, String id) {
            subject("attacker", attacker); set("defender", handles.actor(defender)); set(idKey, text(id));
        }

        <T> void edit(String field, LuaValue old, Decoder<T> decode, Consumer<T> write) {
            set(field, old);
            changes.add(() -> {
                LuaValue v = table.rawget(field);
                if (v.equals(old)) return null;
                T parsed = decode.decode(v);
                return () -> write.accept(parsed);
            });
        }
        void integer(String field, int old, java.util.function.IntConsumer setter) {
            edit(field, valueOf(old), v -> natural(v, field), setter::accept);
        }
        void decimal(String field, float old, FloatSetter setter) {
            edit(field, valueOf(old), v -> number(v, 0, Float.MAX_VALUE, field), setter::set);
        }

        void commit(Events.Event event) throws LuaError {
            // Validate every field before changing the Java event. If the Lua callback failed,
            // neither cancellation nor partial scalar edits should leak to other listeners.
            boolean cancel = cancelled || event instanceof Events.Cancellable
                    && Boolean.TRUE.equals(optionalBool(table.rawget("cancelled"), "cancelled"));
            Runnable[] updates = new Runnable[changes.size()];
            for (int i = 0; i < updates.length; i++) updates[i] = changes.get(i).prepare();
            for (Runnable update : updates) if (update != null) update.run();
            if (cancel) ((Events.Cancellable) event).cancel();
        }
    }

    static final class Callbacks {
        private final String modId;
        private final LuaSandbox sandbox;
        private volatile boolean retired;

        Callbacks(String modId, LuaSandbox sandbox) { this.modId = modId; this.sandbox = sandbox; }
        void retire() { retired = true; }

        LuaValue content(String label, LuaFunction callback, ActionContext context, Object[] args) {
            return content(label, callback, context, false, args);
        }

        LuaValue content(String label, LuaFunction callback, ActionContext context, boolean keepContextSlot, Object[] args) {
            if (retired || !sandbox.callbacksAllowed() || callback == null) return NIL;
            try (LuaHandles scope = new LuaHandles(modId, this)) {
                int offset = context != null || keepContextSlot ? 1 : 0;
                LuaValue[] values = new LuaValue[args.length + offset];
                if (context != null) {
                    World world = context.world();
                    scope.setWorld(world);
                    values[0] = scope.context(context, world, null);
                } else if (keepContextSlot) {
                    values[0] = NIL;
                }
                for (int i = 0; i < args.length; i++) values[i + offset] = contentValue(scope, args[i]);
                return sandbox.run(callback, varargsOf(values), LuaSandbox.CALLBACK_TIMEOUT_MS).first();
            } catch (LuaError | RuntimeException e) {
                LuaMods.report(modId + " " + label, e);
                return NIL;
            }
        }

        private static LuaValue contentValue(LuaHandles scope, Object value) {
            if (value == null) return NIL;
            if (value instanceof Events.Actor) return scope.actor((Events.Actor) value);
            if (value instanceof ItemHandle) return scope.item((ItemHandle) value);
            if (value instanceof dev.spdmaker.api.world.BuffHandle) return scope.buff((dev.spdmaker.api.world.BuffHandle) value);
            if (value instanceof dev.spdmaker.api.world.LevelEditor) return scope.levelEditor((dev.spdmaker.api.world.LevelEditor) value);
            if (value instanceof dev.spdmaker.api.level.RoomContext) return scope.roomContext((dev.spdmaker.api.level.RoomContext) value);
            if (value instanceof dev.spdmaker.api.level.RoomEditor) return scope.roomEditor((dev.spdmaker.api.level.RoomEditor) value);
            if (value instanceof String) return text((String) value);
            if (value instanceof Integer) return valueOf((Integer) value);
            if (value instanceof Float || value instanceof Double) return valueOf(((Number) value).doubleValue());
            if (value instanceof Boolean) return valueOf((Boolean) value);
            if (value instanceof List<?>) return LuaHandles.list((List<?>) value, entry -> contentValue(scope, entry));
            throw new IllegalArgumentException("Unsupported Lua callback argument: " + value.getClass().getSimpleName());
        }

        LuaFunction callable(LuaValue value, String problem) throws LuaError { return sandbox.callable(value, problem); }
        void setMetatable(LuaTable table, LuaTable meta) { sandbox.setMetatable(table, meta); }

        private <E extends Events.Event> void event(Subscription<E> listener, E event) {
            if (retired || !sandbox.callbacksAllowed()) return;
            try (LuaHandles scope = new LuaHandles(modId, this)) {
                Payload p = new Payload(scope, listener.type.name, event);
                ActionContext ctx = event.context(modId);
                World world = ctx == null ? event.world() : ctx.world();
                scope.setWorld(world);
                listener.type.mapping.fill(p, event);
                LuaTable context = scope.context(ctx, world, p.actor);
                p.set("world", context.rawget("world"));
                p.set("ctx", context);
                sandbox.run(listener.function, varargsOf(p.table, context), LuaSandbox.CALLBACK_TIMEOUT_MS);
                p.commit(event);
            } catch (LuaError | RuntimeException e) {
                LuaMods.report(modId + " event " + listener.type.name, e);
            }
        }

        void deferred(World world, LuaFunction callback, Function<LuaHandles, LuaValue> argument) {
            if (retired || !sandbox.callbacksAllowed()) return;
            try (LuaHandles scope = new LuaHandles(modId, this)) {
                scope.setWorld(world);
                sandbox.run(callback, varargsOf(argument.apply(scope), scope.context(null, world, null)), LuaSandbox.CALLBACK_TIMEOUT_MS);
            } catch (LuaError | RuntimeException e) {
                LuaMods.report(modId + " selection", e);
            }
        }

        boolean filter(World world, LuaFunction callback, ItemHandle item) {
            if (retired || !sandbox.callbacksAllowed()) return false;
            try (LuaHandles scope = new LuaHandles(modId, this)) {
                scope.setWorld(world);
                Varargs result = sandbox.run(callback, varargsOf(scope.item(item), scope.context(null, world, null)), LuaSandbox.CALLBACK_TIMEOUT_MS);
                return LuaHandles.bool(result.first(), "selection filter result");
            } catch (LuaError | RuntimeException e) {
                LuaMods.report(modId + " selection filter", e);
                return false;
            }
        }
    }
}
