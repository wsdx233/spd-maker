package dev.spdmaker.lua;

import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModData;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.level.RoomContext;
import dev.spdmaker.api.level.RoomEditor;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ActorHandle;
import dev.spdmaker.api.world.BuffHandle;
import dev.spdmaker.api.world.BuffOptions;
import dev.spdmaker.api.world.GameRandom;
import dev.spdmaker.api.world.HeroHandle;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.LevelEditor;
import dev.spdmaker.api.world.ItemOptions;
import dev.spdmaker.api.world.MobOptions;
import dev.spdmaker.api.world.ShopEntry;
import dev.spdmaker.api.world.World;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.ValueFactory.valueOf;

/** Callback-local capabilities. Lua gets tables, never Java userdata or Java object access. */
final class LuaHandles implements AutoCloseable {
    private static final int MAX_LIST = 4096;
    private static final int MAX_BOUND_METHODS = 262_144;
    private static final int MAX_QUICKSLOT = 5; // Native 4.0.2 exposes six slots.
    private final String modId;
    private final LuaEvents.Callbacks callbacks;
    private List<Method> methods = new ArrayList<>();
    private Map<LuaTable, Object> handles = new IdentityHashMap<>();
    private Map<Object, LuaTable> tables = new IdentityHashMap<>();
    private HeroHandle contextualHero;

    LuaHandles(String modId, LuaEvents.Callbacks callbacks) {
        this.modId = modId;
        this.callbacks = callbacks;
    }

    @Override public void close() {
        methods = null;
        handles = null;
        contextualHero = null;
        tables = null;
    }

    @FunctionalInterface interface Method { Varargs call(Varargs args) throws LuaError; }
    @FunctionalInterface private interface Effect { void call(Varargs args) throws LuaError; }

    void bind(LuaTable table, String name, int min, int max, Method method) {
        if (methods.size() == MAX_BOUND_METHODS) throw new IllegalStateException("too many gameplay handles in one callback");
        int index = methods.size();
        methods.add(method);
        table.rawset(name, RegisteredFunction.ofV(name, (vm, args) -> {
            if (methods == null) throw new LuaError("gameplay handle is no longer active");
            // Methods accept both world.foo(...) and hero:foo(...).
            if (args.first() == table) args = args.subargs(2);
            if (args.count() < min || args.count() > max) throw new LuaError("invalid arguments to " + name);
            return methods.get(index).call(args);
        }).create());
    }

    private void bind(LuaTable table, String name, int arity, Method method) {
        bind(table, name, arity, arity, method);
    }

    private void effect(LuaTable table, String name, int min, int max, Effect method) {
        bind(table, name, min, max, args -> { method.call(args); return NONE; });
    }

    private void effect(LuaTable table, String name, int arity, Effect method) {
        effect(table, name, arity, arity, method);
    }

    private LuaTable track(Object handle) {
        LuaTable table = new LuaTable();
        tables.put(handle, table);
        handles.put(table, handle);
        return table;
    }

    private <T> T handle(LuaValue value, Class<T> type, boolean optional) throws LuaError {
        if (optional && value.isNil()) return null;
        Object handle = value instanceof LuaTable ? handles.get(value) : null;
        if (!type.isInstance(handle)) throw new LuaError("expected an active " + type.getSimpleName());
        return type.cast(handle);
    }

    void setWorld(World world) {
        contextualHero = world == null ? null : world.hero();
    }

    LuaTable context(ActionContext context, World world, Events.Actor actor) {
        LuaTable table = new LuaTable();
        table.rawset("world", world(world));
        table.rawset("actor", actor(actor != null || context == null ? actor : context.actor()));
        table.rawset("hero", actor(contextualHero));
        if (context != null) {
            table.rawset("rng", rng(context.rng()));
            table.rawset("state", state(context.state()));
        }
        bind(table, "id", 1, a -> valueOf(modId + ':' + ScriptRuntime.localId(a.first())));
        return table;
    }

    LuaValue actor(Events.Actor a) {
        if (a == null) return NIL;
        ActorHandle typed = a.handle();
        if (typed != null) a = typed;
        if (a instanceof HeroHandle && contextualHero != null && a.id() == contextualHero.id()) a = contextualHero;
        LuaTable cached = tables.get(a);
        if (cached != null) return cached;
        LuaTable t = track(a);
        Events.Actor view = a;
        bind(t, "id", 0, x -> valueOf(view.id()));
        bind(t, "cell", 0, x -> valueOf(view.cell()));
        bind(t, "content_id", 0, x -> text(view.contentId()));
        bind(t, "is_hero", 0, x -> valueOf(view.isHero()));
        bind(t, "hp", 0, x -> valueOf(view.health()));
        bind(t, "max_hp", 0, x -> valueOf(view.maxHealth()));
        if (!(a instanceof ActorHandle)) {
            bind(t, "apply_buff", 1, x -> valueOf(view.applyBuff(id(x.first()))));
            return t;
        }
        ActorHandle h = (ActorHandle) a;
        bind(t, "is_alive", 0, x -> valueOf(h.isAlive()));
        bind(t, "alignment", 0, x -> name(h.alignment()));
        effect(t, "set_alignment", 1, x -> h.setAlignment(enumValue(x.first(), ActorHandle.Alignment.class)));
        bind(t, "shield", 0, x -> valueOf(h.shield()));
        effect(t, "set_hp", 1, x -> h.setHp(natural(x.first(), "hp")));
        effect(t, "set_max_hp", 1, x -> h.setMaxHp(positive(x.first(), "max hp")));
        effect(t, "heal", 1, x -> h.heal(natural(x.first(), "amount")));
        effect(t, "damage", 1, 3, x -> h.damage(natural(x.first(), "amount"), handle(x.arg(2), ActorHandle.class, true), nullableId(x.arg(3))));
        effect(t, "add_shield", 1, x -> h.addShield(natural(x.first(), "amount")));
        bind(t, "move_to", 1, x -> valueOf(h.moveTo(cell(x.first()))));
        bind(t, "teleport", 1, x -> valueOf(h.teleport(cell(x.first()))));
        bind(t, "knockback", 2, x -> valueOf(h.knockback(cell(x.first()), natural(x.arg(2), "distance"))));
        effect(t, "spend", 1, x -> h.spend(number(x.first(), 0, Float.MAX_VALUE, "time")));
        effect(t, "die", 0, 1, x -> h.die(handle(x.first(), ActorHandle.class, true)));
        bind(t, "apply_buff", 1, 2, x -> buff(h.applyBuff(id(x.first()), buffOptions(x.arg(2)))));
        bind(t, "has_buff", 1, x -> valueOf(h.hasBuff(id(x.first()))));
        bind(t, "buff", 1, x -> buff(h.buff(id(x.first()))));
        bind(t, "remove_buff", 1, x -> valueOf(h.removeBuff(id(x.first()))));
        bind(t, "buffs", 0, x -> list(h.buffs(), this::buff));
        bind(t, "can_see", 1, x -> valueOf(x.first() instanceof LuaNumber ? h.canSee(cell(x.first()))
                : h.canSee(handle(x.first(), ActorHandle.class, false))));
        bind(t, "state", 0, x -> state(h.state()));
        if (a instanceof HeroHandle) hero(t, (HeroHandle) a);
        return t;
    }

    private void hero(LuaTable t, HeroHandle h) {
        bind(t, "hero_id", 0, a -> text(h.heroId()));
        bind(t, "subclass_id", 0, a -> text(h.subClassId()));
        bind(t, "armor_ability_id", 0, a -> text(h.armorAbilityId()));
        bind(t, "level", 0, a -> valueOf(h.level()));
        bind(t, "exp", 0, a -> valueOf(h.exp()));
        effect(t, "gain_exp", 1, a -> h.gainExp(natural(a.first(), "experience")));
        bind(t, "strength", 0, a -> valueOf(h.strength()));
        bind(t, "effective_strength", 0, a -> valueOf(h.effectiveStrength()));
        effect(t, "bonus_strength", 1, a -> h.bonusStrength(integer(a.first(), "strength delta")));
        bind(t, "gold", 0, a -> valueOf(h.gold()));
        effect(t, "add_gold", 1, a -> h.addGold(integer(a.first(), "gold delta")));
        bind(t, "energy", 0, a -> valueOf(h.energy()));
        effect(t, "add_energy", 1, a -> h.addEnergy(integer(a.first(), "energy delta")));
        bind(t, "hunger", 0, a -> valueOf(h.hunger()));
        effect(t, "satisfy_hunger", 1, a -> h.satisfyHunger(number(a.first(), 0, Float.MAX_VALUE, "hunger")));
        bind(t, "weapon", 0, a -> item(h.weapon()));
        bind(t, "armor", 0, a -> item(h.armor()));
        bind(t, "artifact", 0, a -> item(h.artifact()));
        bind(t, "misc", 0, a -> item(h.misc()));
        bind(t, "ring", 0, a -> item(h.ring()));
        bind(t, "items", 0, a -> list(h.items(), this::item));
        bind(t, "find_item", 1, a -> item(h.findItem(id(a.first()))));
        bind(t, "give_item", 1, 2, a -> item(h.giveItem(id(a.first()), itemOptions(a.arg(2)))));
        bind(t, "remove_item", 2, a -> valueOf(h.removeItem(handle(a.first(), ItemHandle.class, false), positive(a.arg(2), "count"))));
        bind(t, "identify", 1, a -> valueOf(h.identify(handle(a.first(), ItemHandle.class, false))));
        bind(t, "talent_points", 1, a -> valueOf(h.talentPoints(id(a.first()))));
        bind(t, "has_talent", 1, a -> valueOf(h.hasTalent(id(a.first()))));
        effect(t, "spend_and_next", 1, a -> h.spendAndNext(number(a.first(), 0, Float.MAX_VALUE, "time")));
        effect(t, "interrupt", 0, a -> h.interrupt());
        t.rawset("data", lazyData(t, h::data));
    }

    LuaValue item(ItemHandle h) {
        if (h == null) return NIL;
        LuaTable cached = tables.get(h);
        if (cached != null) return cached;
        LuaTable t = track(h);
        bind(t, "id", 0, a -> valueOf(h.id()));
        bind(t, "content_id", 0, a -> text(h.contentId()));
        bind(t, "kind", 0, a -> name(h.kind()));
        bind(t, "name", 0, a -> text(h.name()));
        bind(t, "quantity", 0, a -> valueOf(h.quantity()));
        effect(t, "set_quantity", 1, a -> h.setQuantity(positive(a.first(), "quantity")));
        bind(t, "level", 0, a -> valueOf(h.level()));
        bind(t, "buffed_level", 0, a -> valueOf(h.buffedLevel()));
        // Native upgrade/degrade called with an integer loops over individual upgrades.
        effect(t, "upgrade", 0, 1, a -> h.upgrade(levelSteps(a.first())));
        effect(t, "degrade", 0, 1, a -> h.degrade(levelSteps(a.first())));
        bind(t, "is_identified", 0, a -> valueOf(h.isIdentified()));
        effect(t, "identify", 0, a -> h.identify());
        bind(t, "is_cursed", 0, a -> valueOf(h.isCursed()));
        effect(t, "set_cursed", 1, a -> h.setCursed(bool(a.first(), "cursed")));
        bind(t, "is_equipped", 0, a -> valueOf(h.isEquipped()));
        bind(t, "enchantment_id", 0, a -> text(h.enchantmentId()));
        bind(t, "set_enchantment", 1, a -> valueOf(h.setEnchantment(nullableId(a.first()))));
        bind(t, "glyph_id", 0, a -> text(h.glyphId()));
        bind(t, "set_glyph", 1, a -> valueOf(h.setGlyph(nullableId(a.first()))));
        bind(t, "charge", 0, a -> valueOf(h.charge()));
        bind(t, "max_charge", 0, a -> valueOf(h.maxCharge()));
        bind(t, "set_charge", 1, a -> valueOf(h.setCharge(natural(a.first(), "charge"))));
        bind(t, "cooldown", 0, a -> valueOf(h.cooldown()));
        bind(t, "set_cooldown", 1, a -> valueOf(h.setCooldown(number(a.first(), 0, Float.MAX_VALUE, "cooldown"))));
        bind(t, "state", 0, a -> state(h.state()));
        return t;
    }

    LuaValue buff(BuffHandle h) {
        if (h == null) return NIL;
        LuaTable cached = tables.get(h);
        if (cached != null) return cached;
        LuaTable t = track(h);
        bind(t, "content_id", 0, a -> text(h.contentId()));
        bind(t, "duration", 0, a -> valueOf(h.duration()));
        bind(t, "set_duration", 1, a -> valueOf(h.setDuration(number(a.first(), 0, Float.MAX_VALUE, "duration"))));
        bind(t, "postpone", 1, a -> valueOf(h.postpone(number(a.first(), 0, Float.MAX_VALUE, "duration"))));
        bind(t, "stacks", 0, a -> valueOf(h.stacks()));
        bind(t, "set_stacks", 1, a -> valueOf(h.setStacks(positive(a.first(), "stacks"))));
        effect(t, "detach", 0, a -> h.detach());
        bind(t, "state", 0, a -> state(h.state()));
        return t;
    }

    private LuaValue world(World w) {
        if (w == null) return NIL;
        LuaTable t = new LuaTable();
        bind(t, "depth", 0, a -> valueOf(w.depth()));
        bind(t, "branch", 0, a -> valueOf(w.branch()));
        bind(t, "level_id", 0, a -> text(w.levelId()));
        bind(t, "width", 0, a -> valueOf(w.width()));
        bind(t, "height", 0, a -> valueOf(w.height()));
        bind(t, "cell", 2, a -> valueOf(w.cell(integer(a.first(), "x"), integer(a.arg(2), "y"))));
        bind(t, "x", 1, a -> valueOf(w.x(cell(a.first()))));
        bind(t, "y", 1, a -> valueOf(w.y(cell(a.first()))));
        bind(t, "distance", 2, a -> valueOf(w.distance(cell(a.first()), cell(a.arg(2)))));
        bind(t, "neighbors", 1, a -> list(w.neighbors(cell(a.first())), n -> valueOf(n.intValue())));
        bind(t, "terrain", 1, a -> text(w.terrain(cell(a.first()))));
        effect(t, "set_terrain", 2, a -> w.setTerrain(cell(a.first()), id(a.arg(2))));
        bind(t, "is_passable", 1, a -> valueOf(w.isPassable(cell(a.first()))));
        bind(t, "in_fov", 1, a -> valueOf(w.inFov(cell(a.first()))));
        bind(t, "ballistica", 2, 3, a -> {
            int flags = a.arg(3).isNil() ? World.PROJECTILE : ScriptRuntime.integer(a.arg(3), 0, 15, "ballistica flags");
            World.Ballistics result = w.ballistica(cell(a.first()), cell(a.arg(2)), flags);
            if (result == null) return NIL;
            LuaTable out = new LuaTable();
            out.rawset("path", list(result.path(), n -> valueOf(n.intValue())));
            out.rawset("collision_cell", valueOf(result.collisionCell()));
            out.rawset("distance", valueOf(result.distance()));
            return out;
        });
        t.rawset("stop_target", valueOf(World.STOP_TARGET));
        t.rawset("stop_chars", valueOf(World.STOP_CHARS));
        t.rawset("stop_solid", valueOf(World.STOP_SOLID));
        t.rawset("ignore_soft_solid", valueOf(World.IGNORE_SOFT_SOLID));
        t.rawset("projectile", valueOf(World.PROJECTILE));
        t.rawset("magic_bolt", valueOf(World.MAGIC_BOLT));
        bind(t, "hero", 0, a -> actor(contextualHero));
        bind(t, "actor_at", 1, a -> actor(w.actorAt(cell(a.first()))));
        bind(t, "mobs", 0, a -> list(w.mobs(), this::actor));
        bind(t, "mobs_in_radius", 2, a -> list(w.mobsInRadius(cell(a.first()), natural(a.arg(2), "radius")), this::actor));
        bind(t, "find_actor", 1, a -> actor(w.findActor(natural(a.first(), "actor id"))));
        bind(t, "spawn_mob", 2, 3, a -> actor(w.spawnMob(id(a.first()), cell(a.arg(2)), mobOptions(a.arg(3)))));
        bind(t, "drop_item", 2, 3, a -> item(w.dropItem(id(a.first()), cell(a.arg(2)), itemOptions(a.arg(3)))));
        bind(t, "place_trap", 2, 3, a -> valueOf(w.placeTrap(id(a.first()), cell(a.arg(2)), a.arg(3).isNil() || bool(a.arg(3), "visible"))));
        bind(t, "place_plant", 2, a -> valueOf(w.placePlant(id(a.first()), cell(a.arg(2)))));
        bind(t, "seed_blob", 3, a -> valueOf(w.seedBlob(id(a.first()), cell(a.arg(2)), positive(a.arg(3), "amount"))));
        bind(t, "transit_to", 2, 3, a -> valueOf(w.transitTo(natural(a.first(), "depth"), natural(a.arg(2), "branch"),
                a.arg(3).isNil() ? -1 : cell(a.arg(3)))));
        effect(t, "log", 1, 2, a -> w.log(uiText(a.first()), a.arg(2).isNil() ? World.LogStyle.INFO : enumValue(a.arg(2), World.LogStyle.class)));
        effect(t, "float_text", 3, a -> w.floatingText(cell(a.first()), uiText(a.arg(2)), rgb(a.arg(3))));
        bind(t, "sound", 1, 3, a -> valueOf(w.sound(string(a.first(), "sound id"),
                a.arg(2).isNil() ? 1 : number(a.arg(2), 0, Float.MAX_VALUE, "pitch"),
                a.arg(3).isNil() ? 1 : number(a.arg(3), 0, 1, "volume"))));
        bind(t, "vfx", 4, a -> valueOf(w.vfx(string(a.first(), "vfx id"), cell(a.arg(2)), cell(a.arg(3)), rgb(a.arg(4)))));
        effect(t, "shake", 2, a -> w.shake(number(a.first(), 0, Float.MAX_VALUE, "intensity"), number(a.arg(2), 0, Float.MAX_VALUE, "duration")));
        t.rawset("dungeon_data", lazyData(t, w::dungeonData));
        t.rawset("level_data", lazyData(t, w::levelData));
        bind(t, "has_challenge", 1, a -> valueOf(w.isChallengeActive(id(a.first()))));
        bind(t, "unlock_badge", 1, a -> valueOf(w.unlockBadge(id(a.first()))));
        effect(t, "message", 2, a -> w.showMessage(uiText(a.first()), uiText(a.arg(2))));
        LuaEvents.Callbacks dispatch = callbacks;
        effect(t, "options", 4, a -> {
            List<String> choices = array(a.arg(3), LuaHandles::uiText);
            LuaFunction listener = function(a.arg(4));
            w.showOptions(uiText(a.first()), uiText(a.arg(2)), choices,
                    index -> dispatch.deferred(w, listener, scope -> valueOf(index + 1)));
        });
        effect(t, "choose_cell", 2, a -> {
            LuaFunction listener = function(a.arg(2));
            w.chooseCell(uiText(a.first()), selected -> dispatch.deferred(w, listener, scope -> valueOf(selected)));
        });
        effect(t, "choose_item", 2, 3, a -> {
            LuaFunction filter = a.count() == 2 || a.arg(2).isNil() ? null : function(a.arg(2));
            LuaFunction listener = function(a.arg(a.count()));
            w.chooseItem(uiText(a.first()), selected -> filter == null || dispatch.filter(w, filter, selected),
                    selected -> dispatch.deferred(w, listener, scope -> scope.item(selected)));
        });
        effect(t, "open_shop", 1, a -> w.openShop(array(a.first(), v -> {
            LuaTable row = fields(v, "shop entry", "id", "price", "opts");
            return new ShopEntry(id(row.rawget("id")), natural(row.rawget("price"), "price"), itemOptions(row.rawget("opts")));
        })));
        return t;
    }

    LuaValue levelEditor(LevelEditor editor) {
        LuaTable t = track(editor);
        bind(t, "width", 0, a -> valueOf(editor.width()));
        bind(t, "height", 0, a -> valueOf(editor.height()));
        bind(t, "length", 0, a -> valueOf(editor.length()));
        bind(t, "cell", 2, a -> valueOf(editor.cell(integer(a.first(), "x"), integer(a.arg(2), "y"))));
        effect(t, "resize", 2, a -> editor.resize(positive(a.first(), "width"), positive(a.arg(2), "height")));
        effect(t, "fill", 1, a -> editor.fill(terrainId(a.first())));
        effect(t, "rect", 5, a -> editor.rect(integer(a.first(), "x"), integer(a.arg(2), "y"),
                positive(a.arg(3), "width"), positive(a.arg(4), "height"), terrainId(a.arg(5))));
        effect(t, "border", 5, a -> editor.border(integer(a.first(), "x"), integer(a.arg(2), "y"),
                positive(a.arg(3), "width"), positive(a.arg(4), "height"), terrainId(a.arg(5))));
        effect(t, "circle", 4, a -> editor.circle(integer(a.first(), "x"), integer(a.arg(2), "y"),
                natural(a.arg(3), "radius"), terrainId(a.arg(4))));
        effect(t, "line", 5, a -> editor.line(integer(a.first(), "x1"), integer(a.arg(2), "y1"),
                integer(a.arg(3), "x2"), integer(a.arg(4), "y2"), terrainId(a.arg(5))));
        effect(t, "set_terrain", 2, a -> editor.setTerrain(cell(a.first()), terrainId(a.arg(2))));
        bind(t, "terrain", 1, a -> text(editor.terrain(cell(a.first()))));
        bind(t, "random_passable_cell", 0, a -> valueOf(editor.randomPassableCell()));
        bind(t, "random_empty_cell", 0, a -> valueOf(editor.randomEmptyCell()));
        effect(t, "set_entrance", 1, a -> editor.setEntrance(cell(a.first())));
        effect(t, "set_exit", 1, a -> editor.setExit(cell(a.first())));
        effect(t, "add_transition", 4, a -> editor.addTransition(cell(a.first()), natural(a.arg(2), "depth"),
                a.arg(3) instanceof LuaNumber ? natural(a.arg(3), "branch")
                        : dev.spdmaker.api.level.FloorSpec.branchNumber(id(a.arg(3))), string(a.arg(4), "transition type")));
        bind(t, "spawn_mob", 2, 3, a -> actor(editor.spawnMob(id(a.first()), cell(a.arg(2)), mobOptions(a.arg(3)))));
        bind(t, "drop_item", 2, 3, a -> item(editor.dropItem(id(a.first()), cell(a.arg(2)), itemOptions(a.arg(3)))));
        bind(t, "place_chest", 2, 3, a -> item(editor.placeChest(cell(a.first()), id(a.arg(2)),
                !a.arg(3).isNil() && bool(a.arg(3), "locked"))));
        bind(t, "place_trap", 2, 3, a -> valueOf(editor.placeTrap(id(a.first()), cell(a.arg(2)),
                a.arg(3).isNil() || bool(a.arg(3), "visible"))));
        bind(t, "place_plant", 2, a -> valueOf(editor.placePlant(id(a.first()), cell(a.arg(2)))));
        bind(t, "seed_blob", 3, a -> valueOf(editor.seedBlob(id(a.first()), cell(a.arg(2)), positive(a.arg(3), "amount"))));
        bind(t, "place_npc", 2, a -> actor(editor.placeNpc(id(a.first()), cell(a.arg(2)))));
        return t;
    }

    LuaValue roomContext(RoomContext context) {
        LuaTable t = new LuaTable();
        t.rawset("rng", rng(context.rng()));
        bind(t, "id", 1, a -> valueOf(context.id(ScriptRuntime.localId(a.first()))));
        bind(t, "depth", 0, a -> valueOf(context.depth()));
        bind(t, "branch", 0, a -> valueOf(context.branch()));
        return t;
    }

    LuaValue roomEditor(RoomEditor room) {
        LuaTable t = track(room);
        bind(t, "w", 0, a -> valueOf(room.w()));
        bind(t, "h", 0, a -> valueOf(room.h()));
        bind(t, "center", 0, a -> point(room.center()));
        bind(t, "doors", 0, a -> list(room.doors(), LuaHandles::point));
        effect(t, "fill", 1, a -> room.fill(terrainId(a.first())));
        effect(t, "rect", 5, a -> room.rect(integer(a.first(), "x"), integer(a.arg(2), "y"),
                positive(a.arg(3), "width"), positive(a.arg(4), "height"), terrainId(a.arg(5))));
        effect(t, "set", 3, a -> room.set(integer(a.first(), "x"), integer(a.arg(2), "y"), terrainId(a.arg(3))));
        bind(t, "drop", 3, 4, a -> valueOf(room.drop(integer(a.first(), "x"), integer(a.arg(2), "y"),
                id(a.arg(3)), itemOptions(a.arg(4)))));
        bind(t, "spawn", 3, 4, a -> valueOf(room.spawn(integer(a.first(), "x"), integer(a.arg(2), "y"),
                id(a.arg(3)), mobOptions(a.arg(4)))));
        bind(t, "trap", 3, 4, a -> valueOf(room.trap(integer(a.first(), "x"), integer(a.arg(2), "y"),
                id(a.arg(3)), a.arg(4).isNil() || bool(a.arg(4), "visible"))));
        bind(t, "plant", 3, a -> valueOf(room.plant(integer(a.first(), "x"), integer(a.arg(2), "y"), id(a.arg(3)))));
        return t;
    }

    private static LuaTable point(RoomEditor.Point p) {
        LuaTable t = new LuaTable();
        t.rawset("x", valueOf(p.x));
        t.rawset("y", valueOf(p.y));
        return t;
    }

    private String terrainId(LuaValue value) throws LuaError {
        String terrain = string(value, "terrain ID");
        return terrain.indexOf(':') < 0 ? "vanilla:" + ScriptRuntime.localId(value) : id(value);
    }

    private LuaValue rng(GameRandom rng) {
        if (rng == null) return NIL;
        LuaTable t = new LuaTable();
        bind(t, "int", 2, a -> {
            int min = integer(a.first(), "minimum");
            return valueOf(rng.nextInt(min, randomMax(a.arg(2), min)));
        });
        bind(t, "normal_int", 2, a -> {
            int min = integer(a.first(), "minimum");
            return valueOf(rng.normalInt(min, randomMax(a.arg(2), min)));
        });
        bind(t, "float", 0, a -> valueOf(rng.nextFloat()));
        bind(t, "chance", 1, a -> valueOf(rng.chance(number(a.first(), 0, 1, "probability"))));
        return t;
    }

    LuaValue data(ModData data) {
        return data == null ? NIL : data(() -> data.scoped(modId), false);
    }

    private LuaValue state(ModState state) {
        return state == null ? NIL : data(() -> state, true);
    }

    private LuaTable lazyData(LuaTable owner, Supplier<ModData> open) {
        // Resolve only when touched: the world is also exposed before a floor is available.
        LuaTable table = data(() -> open.get().scoped(modId), false);
        LuaTable meta = new LuaTable();
        bind(meta, "__call", 1, 2, a -> {
            if (a.count() == 2 && a.arg(2) != owner) throw new LuaError("invalid arguments to data accessor");
            return table;
        });
        callbacks.setMetatable(table, meta);
        return table;
    }

    private LuaTable data(Supplier<ModData> open, boolean instanceState) {
        Supplier<ModData> data = new Supplier<>() {
            private ModData value;
            @Override public ModData get() {
                if (value == null) value = open.get();
                return value;
            }
        };
        LuaTable t = new LuaTable();
        bind(t, "get", 1, 2, a -> {
            String v = data.get().get(key(a.first(), instanceState));
            return v == null ? a.arg(2) : text(v);
        });
        effect(t, "put", 2, a -> data.get().put(key(a.first(), instanceState), ScriptRuntime.scalar(a.arg(2))));
        bind(t, "remove", 1, a -> valueOf(data.get().remove(key(a.first(), instanceState))));
        bind(t, "int", 1, 2, a -> valueOf(data.get().getInt(key(a.first(), instanceState), a.arg(2).isNil() ? 0 : integer(a.arg(2), "fallback"))));
        bind(t, "float", 1, 2, a -> valueOf(data.get().getFloat(key(a.first(), instanceState), a.arg(2).isNil()
                ? 0 : number(a.arg(2), -Float.MAX_VALUE, Float.MAX_VALUE, "fallback"))));
        bind(t, "bool", 1, 2, a -> valueOf(data.get().getBool(key(a.first(), instanceState), !a.arg(2).isNil() && bool(a.arg(2), "fallback"))));
        bind(t, "inc", 1, 2, a -> valueOf(data.get().inc(key(a.first(), instanceState), a.arg(2).isNil() ? 1 : integer(a.arg(2), "delta"))));
        bind(t, "keys", 0, a -> list(data.get().keys(), LuaHandles::text));
        return t;
    }

    private static String key(LuaValue value, boolean instanceState) throws LuaError {
        if (!instanceState) return ScriptRuntime.localId(value);
        String key = LuaSandbox.utf8(value, ModState.MAX_KEY_BYTES, "state key");
        if (key.isEmpty()) throw new LuaError("state key cannot be empty");
        return key;
    }

    static ItemOptions itemOptions(LuaValue value) throws LuaError {
        if (value.isNil()) return ItemOptions.DEFAULT;
        return decodeItemOptions(fields(value, "item options", "quantity", "level", "identified", "cursed", "quickslot"));
    }

    static ItemOptions kitOptions(LuaTable value) throws LuaError {
        return decodeItemOptions(fields(value, "kit entry", "id", "quantity", "level", "identified", "cursed", "quickslot"));
    }

    private static ItemOptions decodeItemOptions(LuaTable t) throws LuaError {
        LuaValue q = t.rawget("quantity"), l = t.rawget("level"), s = t.rawget("quickslot");
        int quickslot = s.isNil() ? -1 : s instanceof LuaBoolean ? (s.toBoolean() ? 0 : -1)
                : ScriptRuntime.integer(s, -1, MAX_QUICKSLOT, "quickslot");
        return new ItemOptions(q.isNil() ? 1 : positive(q, "quantity"), l.isNil() ? 0 : integer(l, "level"),
                optionalBool(t.rawget("identified"), "identified"), optionalBool(t.rawget("cursed"), "cursed"), quickslot);
    }

    private static MobOptions mobOptions(LuaValue value) throws LuaError {
        if (value.isNil()) return MobOptions.DEFAULT;
        LuaTable t = fields(value, "mob options", "hp", "alignment");
        LuaValue hp = t.rawget("hp"), alignment = t.rawget("alignment");
        return new MobOptions(hp.isNil() ? null : positive(hp, "hp"), alignment.isNil() ? null : enumValue(alignment, ActorHandle.Alignment.class));
    }

    private static BuffOptions buffOptions(LuaValue value) throws LuaError {
        if (value.isNil()) return BuffOptions.DEFAULT;
        LuaTable t = fields(value, "buff options", "duration", "power", "stacks", "state");
        LuaValue duration = t.rawget("duration"), power = t.rawget("power"), stacks = t.rawget("stacks"), state = t.rawget("state");
        return new BuffOptions(duration.isNil() ? null : number(duration, 0, Float.MAX_VALUE, "duration"),
                power.isNil() ? null : number(power, -Float.MAX_VALUE, Float.MAX_VALUE, "power"),
                stacks.isNil() ? null : positive(stacks, "stacks"),
                state.isNil() ? null : new InitialState(ScriptRuntime.readState(state.checkTable())));
    }

    private static final class InitialState implements ModState {
        final Map<String, String> values;
        InitialState(Map<String, String> values) { this.values = values; }
        @Override public String get(String key) { return values.get(key); }
        @Override public void put(String key, String value) { throw new UnsupportedOperationException("initial state is read-only"); }
        @Override public boolean remove(String key) { throw new UnsupportedOperationException("initial state is read-only"); }
        @Override public java.util.Set<String> keys() { return java.util.Collections.unmodifiableSet(values.keySet()); }
    }

    private static LuaTable fields(LuaValue value, String label, String... allowed) throws LuaError {
        LuaTable table = value.checkTable();
        LuaValue key = NIL;
        entries: for (;;) {
            key = table.next(key).first();
            if (key.isNil()) return table;
            String name = LuaSandbox.utf8(key, 32, label + " key");
            for (String candidate : allowed) if (candidate.equals(name)) continue entries;
            throw new LuaError("unknown " + label + " field: " + name);
        }
    }

    private interface Decode<T> { T get(LuaValue value) throws LuaError; }

    private static <T> List<T> array(LuaValue value, Decode<T> decoder) throws LuaError {
        LuaTable table = value.checkTable();
        int size = table.size();
        if (size < 1 || size > MAX_LIST) throw new LuaError("expected 1 to " + MAX_LIST + " entries");
        List<T> result = new ArrayList<>(size);
        for (int i = 1; i <= size; i++) {
            LuaValue entry = table.rawget(i);
            if (entry.isNil()) throw new LuaError("expected a dense array");
            result.add(decoder.get(entry));
        }
        return result;
    }

    static <T> LuaValue list(Iterable<T> values, Function<T, LuaValue> encoder) {
        LuaTable table = new LuaTable();
        int index = 1;
        for (T value : values) table.rawset(index++, encoder.apply(value));
        return table;
    }

    private int levelSteps(LuaValue value) throws LuaError {
        int steps = value.isNil() ? 1 : natural(value, "levels");
        // Native upgrades do their work in a single Java call, outside the VM instruction checks.
        if (steps > 65_536) throw new LuaError("too many levels to change in one operation");
        return steps;
    }

    private LuaFunction function(LuaValue value) throws LuaError {
        return callbacks.callable(value, "expected a Lua function or callable value");
    }

    static LuaValue text(String value) { return value == null ? NIL : valueOf(value); }
    static LuaValue name(Enum<?> value) { return value == null ? NIL : valueOf(value.name().toLowerCase(Locale.ROOT)); }
    private static String string(LuaValue value, String label) throws LuaError { return LuaSandbox.utf8(value, 257, label); }
    private static String uiText(LuaValue value) throws LuaError { return LuaSandbox.utf8(value, 4096, "text"); }

    String id(LuaValue value) throws LuaError {
        String id = string(value, "content id");
        if (id.indexOf(':') < 0) return modId + ':' + ScriptRuntime.localId(value);
        if (!Names.isQualifiedId(id)) throw new LuaError("invalid content id: " + id);
        return id;
    }

    private String nullableId(LuaValue value) throws LuaError { return value.isNil() ? null : id(value); }

    static float number(LuaValue value, float min, float max, String label) throws LuaError {
        double n = value.toDouble();
        if (!(value instanceof LuaNumber) || !(n >= min && n <= max)) throw new LuaError(label + " is not a number in range");
        return (float) n;
    }

    static int integer(LuaValue value, String label) throws LuaError { return ScriptRuntime.integer(value, Integer.MIN_VALUE, Integer.MAX_VALUE, label); }
    static int natural(LuaValue value, String label) throws LuaError { return ScriptRuntime.integer(value, 0, Integer.MAX_VALUE, label); }
    private static int positive(LuaValue value, String label) throws LuaError { return ScriptRuntime.integer(value, 1, Integer.MAX_VALUE, label); }
    private static int cell(LuaValue value) throws LuaError { return natural(value, "cell"); }
    private static int rgb(LuaValue value) throws LuaError { return ScriptRuntime.integer(value, 0, 0xffffff, "color"); }
    private static int randomMax(LuaValue value, int min) throws LuaError {
        return ScriptRuntime.integer(value, min, (int) Math.min(Integer.MAX_VALUE, (long) min + Integer.MAX_VALUE - 1), "maximum");
    }

    static boolean bool(LuaValue value, String label) throws LuaError {
        if (!(value instanceof LuaBoolean)) throw new LuaError(label + " must be a boolean");
        return value.toBoolean();
    }

    static Boolean optionalBool(LuaValue value, String label) throws LuaError { return value.isNil() ? null : bool(value, label); }

    private static <E extends Enum<E>> E enumValue(LuaValue value, Class<E> type) throws LuaError {
        String name = LuaSandbox.utf8(value, 32, type.getSimpleName());
        try { return Enum.valueOf(type, name.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw new LuaError("unknown " + type.getSimpleName() + ": " + name); }
    }
}
