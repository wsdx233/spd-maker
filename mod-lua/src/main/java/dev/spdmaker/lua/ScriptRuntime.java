package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.TitleMenuEdit;
import dev.spdmaker.api.hero.TalentEdit;
import dev.spdmaker.api.item.ArmorSpec;
import dev.spdmaker.api.item.ArtifactSpec;
import dev.spdmaker.api.item.CustomItemSpec;
import dev.spdmaker.api.item.FoodSpec;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.item.MissileSpec;
import dev.spdmaker.api.item.PotionSpec;
import dev.spdmaker.api.item.RingSpec;
import dev.spdmaker.api.item.RunestoneSpec;
import dev.spdmaker.api.item.ScrollSpec;
import dev.spdmaker.api.item.SpellSpec;
import dev.spdmaker.api.item.TrinketSpec;
import dev.spdmaker.api.item.WandSpec;
import dev.spdmaker.api.item.WeaponSpec;
import dev.spdmaker.api.world.ItemOptions;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.ValueFactory.valueOf;
import static org.squiddev.cobalt.ValueFactory.varargsOf;

/** Loads declarative content and isolated Lua callbacks for a single mod. */
public final class ScriptRuntime {
    private static final Pattern LOCAL_ID = Pattern.compile("[a-z][a-z0-9_.-]*");
    private static final Pattern LANGUAGE = Pattern.compile("[a-zA-Z0-9]+(?:[-_][a-zA-Z0-9]+)*");
    private static final int MAX_ID_BYTES = 128;
    private static final int MAX_PATH_BYTES = 1024;
    private static final int MAX_CALLS = 65_536;
    private static final int MAX_DAMAGE = 1_000_000;
    private static final int STATE_ENTRIES = ModState.MAX_ENTRIES;
    private static final int STATE_KEY_BYTES = ModState.MAX_KEY_BYTES;
    private static final int STATE_VALUE_BYTES = ModState.MAX_VALUE_BYTES;
    private static final int HOOK_ARGS = 255;
    private static final int HOOK_STRING_BYTES = 4096;
    private static final long EXACT_LONG = 1L << 53;

    private ScriptRuntime() { }

    /** Host setting: -1 restores the defaults; zero disables the Lua execution timeout. */
    public static void setTimeoutMillis(long millis) {
        LuaSandbox.setTimeoutMillis(millis);
    }

    public static Program compile(String modId, byte[] source) throws IOException {
        byte[] snapshot = source != null && source.length <= LuaSandbox.SOURCE_BYTES ? source.clone() : source;
        return compile(modId, modId, snapshot, null);
    }

    static Program compile(LuaPack pack) throws IOException {
        LuaPack.Manifest manifest = pack.manifest;
        if (manifest == null) throw new IOException("Expected a compatible Lua manifest");
        return compile(manifest.id, manifest.entry, pack.script(manifest.entry), pack);
    }

    private static Program compile(String modId, String name, byte[] source, LuaPack pack) throws IOException {
        if (!Names.isModId(modId)) throw new IOException("Invalid Lua mod id: " + modId);
        LuaSandbox sandbox = null;
        boolean prepared = false;
        try {
            sandbox = new LuaSandbox(modId, pack == null ? null : pack.manifest.multiplayer);
            if (source == null || source.length > LuaSandbox.SOURCE_BYTES) {
                throw new IOException("Lua source exceeds 16 MiB or is absent");
            }
            LuaFunction entry = sandbox.load(name, source);
            LuaModules modules = sandbox.installModules(pack, name, source.length);
            Declarations declarations = new Declarations(modId, sandbox);
            sandbox.env.rawset("spd", declarations.library(modules, pack));
            try {
                sandbox.run(entry, NONE, LuaSandbox.ENTRY_TIMEOUT_MS);
            } finally {
                declarations.open = false;
            }
            declarations.validateReferences();
            declarations.validateMultiplayer();
            if (pack != null) declarations.validateTalentIcons(pack);
            prepared = true;
            return new Program(modId, sandbox, declarations);
        } catch (IOException | CompileException | LuaError | RuntimeException e) {
            throw scriptError(modId, "entry", e);
        } catch (StackOverflowError e) {
            throw new IOException("Lua mod " + modId + " entry: source nesting is too deep", e);
        } finally {
            if (!prepared && sandbox != null) sandbox.retire();
        }
    }

    public static final class Program {
        private final String modId;
        private final LuaSandbox sandbox;
        private final List<Registration> registrations;
        private final Set<String> resources;
        private final Map<String, Map<String, LuaFunction>> damage;
        private final Map<String, LuaFunction> hooks;
        private final Set<String> hookIds;
        private final LuaUniversalHooks.Scope universalHooks;
        private final LuaProxyRuntime.Scope proxyClasses;
        private final LuaTitleMenu titleMenu;
        private final List<LuaEvents.Subscription<?>> listeners;
        private final LuaEvents.Callbacks callbacks;
        private final LuaHud hud;
        private volatile boolean retired;

        private Program(String modId, LuaSandbox sandbox, Declarations declarations) {
            this.modId = modId;
            this.sandbox = sandbox;
            // The library is sealed after entry execution; these collections are never changed again.
            registrations = declarations.registrations;
            resources = Collections.unmodifiableSet(declarations.resources);
            damage = declarations.damage;
            hooks = declarations.hooks;
            hookIds = Collections.unmodifiableSet(hooks.keySet());
            universalHooks = declarations.universalHooks;
            proxyClasses = declarations.proxyClasses;
            titleMenu = declarations.titleMenu;
            listeners = declarations.listeners;
            callbacks = declarations.callbacks;
            hud = declarations.hud;
        }

        public void register(ModContext context) {
            if (!context.id("lua").equals(modId + ":lua")) throw new IllegalArgumentException("Wrong ModContext for " + modId);
            for (Registration registration : registrations) registration.apply(context);
            for (LuaEvents.Subscription<?> listener : listeners) listener.register(context, callbacks);
            hud.apply(context);
            registerTitleMenu(context.titleMenu());
        }

        /** Applies title edits independently of immutable game-content registrations. */
        public void registerTitleMenu(TitleMenuEdit editor) {
            titleMenu.apply(editor);
        }

        /** Makes queued actions and open dialog selections from the old revision inert. */
        public void retireTitleMenu() {
            titleMenu.retire();
        }

        void publish() {
            proxyClasses.publish();
            universalHooks.publish();
        }

        LuaMultiplayerMode multiplayerMode() {
            return sandbox.mode != null ? sandbox.mode : sandbox.usesLowLevel() ? LuaMultiplayerMode.UNSUPPORTED : null;
        }

        void retire() {
            retired = true;
            sandbox.retire();
            hud.retire();
            retireTitleMenu();
            callbacks.retire();
        }

        org.json.JSONObject evaluate(String code, dev.spdmaker.api.world.World world) throws org.json.JSONException {
            if (retired || !sandbox.callbacksAllowed()) throw new IllegalStateException("This Lua revision is disabled or retired");
            return LuaDeveloper.evaluate(modId, sandbox, callbacks, code, world);
        }

        /** Checks durable declarations, excluding gameplay callbacks, subscriptions and title edits. */
        public boolean sameRegistrations(Program other) {
            return other != null && modId.equals(other.modId) && registrations.equals(other.registrations);
        }

        /** Mod-relative texture, message and overlay source paths. */
        public Set<String> requiredResources() {
            return resources;
        }

        void validateRoomItemBudget() throws IOException {
            int count = 0;
            for (Registration registration : registrations) {
                if (registration.itemTexture() != null && ++count > LuaRoomPacks.MAX_ITEM_TEXTURES) {
                    throw new IOException("Too many room item textures: " + modId);
                }
            }
        }

        Map<String, byte[]> roomItems(LuaPack pack) throws IOException {
            validateRoomItemBudget();
            Map<String, byte[]> items = new LinkedHashMap<>();
            for (Registration registration : registrations) {
                String texture = registration.itemTexture();
                if (texture != null) {
                    String id = modId + ':' + registration.text(0);
                    if (items.putIfAbsent(id, pack.bytes(texture)) != null) {
                        throw new IOException("Duplicate room item texture: " + id);
                    }
                }
            }
            return items;
        }

        public boolean hasDamage(String kind, String localId) {
            return sandbox.callbacksAllowed() && damageFunction(kind, localId) != null;
        }

        /** State must be mutable. Existing Java values enter Lua as strings, not inferred types. */
        public int damage(String kind, String localId, int base, Map<String, String> state) throws IOException {
            LuaFunction callback = damageFunction(kind, localId);
            if (callback == null || !sandbox.callbacksAllowed()) return base;
            try {
                LuaTable staged = stage(state);
                Varargs results = sandbox.run(callback, varargsOf(valueOf(base), staged), LuaSandbox.CALLBACK_TIMEOUT_MS);
                if (results.count() > 1) throw new LuaError("damage callback must return at most one value");
                LuaValue result = results.first();
                int resolved = result.isNil() ? base : integer(result, 0, MAX_DAMAGE, "damage result");
                Map<String, String> update = readState(staged);
                if (!update.equals(state)) {
                    state.clear();
                    state.putAll(update);
                }
                return resolved;
            } catch (LuaError | CharacterCodingException | RuntimeException e) {
                throw scriptError(modId, kind + " damage " + localId, e);
            }
        }

        private LuaFunction damageFunction(String kind, String localId) {
            Map<String, LuaFunction> callbacks = damage.get(kind);
            return callbacks == null ? null : callbacks.get(localId);
        }

        public Set<String> hookIds() {
            return hookIds;
        }

        /** The host gates dispatch and checks that hook IDs are declared in the mod manifest. */
        public Object hook(String localId, Object original, Object[] args) throws IOException {
            LuaFunction callback = hooks.get(localId);
            if (callback == null || !sandbox.callbacksAllowed()) return original;
            int count = args == null ? 0 : args.length;
            if (count > HOOK_ARGS) throw new IOException("Too many arguments for Lua hook " + modId + ':' + localId);
            LuaValue[] values = new LuaValue[count + 1];
            values[0] = hookArgument(original);
            for (int i = 0; i < count; i++) values[i + 1] = hookArgument(args[i]);
            try {
                Varargs results = sandbox.run(callback, varargsOf(values), LuaSandbox.CALLBACK_TIMEOUT_MS);
                return values[0].isNil() || results.count() != 1 ? original : hookResult(original, results.first());
            } catch (LuaError | RuntimeException e) {
                throw scriptError(modId, "hook " + localId, e);
            }
        }
    }

    private static LuaTable stage(Map<String, String> state) throws LuaError, CharacterCodingException {
        if (state == null || state.size() > STATE_ENTRIES) throw new LuaError("state must have at most " + STATE_ENTRIES + " entries");
        LuaTable table = new LuaTable(0, state.size());
        for (Map.Entry<String, String> entry : state.entrySet()) {
            LuaString key = LuaSandbox.utf8(entry.getKey(), STATE_KEY_BYTES);
            if (key.length() == 0) throw new LuaError("state key cannot be empty");
            table.rawset(key, LuaSandbox.utf8(entry.getValue(), STATE_VALUE_BYTES));
        }
        return table;
    }

    static Map<String, String> readState(LuaTable table) throws LuaError {
        Map<String, String> update = new LinkedHashMap<>();
        LuaValue key = NIL;
        for (;;) {
            Varargs next = table.next(key);
            key = next.first();
            if (key.isNil()) return update;
            if (update.size() == STATE_ENTRIES) throw new LuaError("state exceeds " + STATE_ENTRIES + " entries");
            String name = LuaSandbox.utf8(key, STATE_KEY_BYTES, "state key");
            if (name.isEmpty()) throw new LuaError("state key cannot be empty");
            update.put(name, scalar(next.arg(2)));
        }
    }

    static String scalar(LuaValue value) throws LuaError {
        if (value instanceof LuaBoolean) return Boolean.toString(value.toBoolean());
        if (value instanceof LuaNumber && Double.isFinite(value.toDouble())) {
            double number = value.toDouble();
            return isInteger(number, -EXACT_LONG, EXACT_LONG) ? Long.toString((long) number) : Double.toString(number);
        }
        return LuaSandbox.utf8(value, STATE_VALUE_BYTES, "state value");
    }

    private static LuaValue hookArgument(Object value) {
        if (value instanceof Boolean) return valueOf((Boolean) value);
        if (value instanceof Integer || value instanceof Short || value instanceof Byte) return valueOf(((Number) value).intValue());
        if (value instanceof Long) {
            long number = (Long) value;
            return number >= -EXACT_LONG && number <= EXACT_LONG ? valueOf((double) number) : NIL;
        }
        if (value instanceof Double || value instanceof Float) {
            double number = ((Number) value).doubleValue();
            return Double.isFinite(number) ? valueOf(number) : NIL;
        }
        if (value instanceof String || value instanceof Character) {
            try {
                return LuaSandbox.utf8(value.toString(), HOOK_STRING_BYTES);
            } catch (LuaError | CharacterCodingException e) {
                return NIL;
            }
        }
        return NIL;
    }

    private static Object hookResult(Object original, LuaValue value) {
        if (original instanceof Boolean && value instanceof LuaBoolean) return value.toBoolean();
        if ((original instanceof String || original instanceof Character) && value instanceof LuaString) {
            try {
                String text = LuaSandbox.utf8(value, HOOK_STRING_BYTES, "hook result");
                if (original instanceof String) return text;
                if (text.length() == 1) return text.charAt(0);
            } catch (LuaError ignored) {
                return original;
            }
        }
        if (value instanceof LuaNumber) {
            double number = value.toDouble();
            if (original instanceof Integer && isInteger(number, Integer.MIN_VALUE, Integer.MAX_VALUE)) return (int) number;
            if (original instanceof Short && isInteger(number, Short.MIN_VALUE, Short.MAX_VALUE)) return (short) number;
            if (original instanceof Byte && isInteger(number, Byte.MIN_VALUE, Byte.MAX_VALUE)) return (byte) number;
            if (original instanceof Long && isInteger(number, -EXACT_LONG, EXACT_LONG)) return (long) number;
            if (original instanceof Double && Double.isFinite(number)) return number;
            if (original instanceof Float && Double.isFinite(number)) {
                float narrowed = (float) number;
                if (!Float.isInfinite(narrowed) && (narrowed != 0 || number == 0)) return narrowed;
            }
        }
        return original;
    }

    private static boolean isInteger(double number, double min, double max) {
        return number >= min && number <= max && Math.floor(number) == number;
    }

    static int integer(LuaValue value, int min, int max, String label) throws LuaError {
        if (!(value instanceof LuaNumber) || !isInteger(value.toDouble(), min, max)) {
            throw new LuaError(label + " must be an integer in " + min + ".." + max);
        }
        return (int) value.toDouble();
    }

    private static IOException scriptError(String modId, String operation, Throwable error) {
        return new IOException("Lua mod " + modId + ' ' + operation + ": " + error.getMessage(), error);
    }

    private enum Operation {
        WEAPON("weapon", 3), MOB("mob", 6), BUFF("buff", 3), WEAPON_DROP("weapon_drop", 2),
        MOB_SPAWN("mob_spawn", 4), GRANT("grant", 1), MESSAGES("messages", 2), OVERLAY("overlay", 2),
        MISSILE("missile", 2), ARMOR("armor", 2), POTION("potion", 2), SCROLL("scroll", 2),
        ARTIFACT("artifact", 2), WAND("wand", 2), RING("ring", 2), FOOD("food", 2),
        RUNESTONE("runestone", 2), SPELL("spell", 2), TRINKET("trinket", 2), ITEM("item", 2),
        RECIPE("recipe", 2), ENCHANTMENT("enchantment", 2), GLYPH("glyph", 2),
        LOOT_ADD("loot_add", 3), SHOP_ADD("shop_add", 4),
        HERO("hero", 2), TALENT("talent", 2), SUBCLASS("subclass", 2), ARMOR_ABILITY("armor_ability", 2),
        FLOOR("floor", 2), ROOM("room", 2), TRAP("trap", 2), PLANT("plant", 2), BLOB("blob", 2),
        NPC("npc", 2), MOB_LOOT("mob_loot", 3), CHALLENGE("challenge", 2), BADGE("badge", 2), ACTIVE_SKILL("active_skill", 2),
        INJECT_TALENT("inject_talent", 3), REPLACE_TALENT("replace_talent", 3);

        final String name;
        final int arity;

        Operation(String name, int arity) {
            this.name = name;
            this.arity = arity;
        }
    }

    private static final class Declarations {
        final String modId;
        final LuaSandbox sandbox;
        final LuaEvents.Callbacks callbacks;
        final Set<String> itemIds = new LinkedHashSet<>();
        final Map<Operation, Set<String>> declaredIds = new LinkedHashMap<>();
        final List<Registration> registrations = new ArrayList<>();
        final Set<String> resources = new LinkedHashSet<>();
        final Map<String, Map<String, LuaFunction>> damage = new LinkedHashMap<>();
        final Map<String, LuaFunction> hooks = new LinkedHashMap<>();
        final LuaUniversalHooks.Scope universalHooks;
        final LuaProxyRuntime.Scope proxyClasses;
        final LuaTitleMenu titleMenu;
        final LuaHud hud;
        final List<LuaEvents.Subscription<?>> listeners = new ArrayList<>();
        boolean open = true;
        int calls;

        Declarations(String modId, LuaSandbox sandbox) {
            this.modId = modId;
            this.sandbox = sandbox;
            titleMenu = new LuaTitleMenu(modId, sandbox);
            callbacks = new LuaEvents.Callbacks(modId, sandbox);
            universalHooks = new LuaUniversalHooks.Scope(sandbox);
            proxyClasses = new LuaProxyRuntime.Scope(sandbox);
            sandbox.onRetire(universalHooks::close);
            sandbox.onRetire(proxyClasses::close);
            hud = new LuaHud(modId, (function, args) -> {
                if (sandbox.callbacksAllowed()) sandbox.run(function, args, LuaSandbox.CALLBACK_TIMEOUT_MS);
            });
        }

        void validateMultiplayer() throws LuaError {
            LuaMultiplayerMode mode = sandbox.mode;
            if (mode != LuaMultiplayerMode.CLIENT_ONLY && mode != LuaMultiplayerMode.HOST_ONLY) return;
            if (mode == LuaMultiplayerMode.CLIENT_ONLY) {
                for (Registration registration : registrations) {
                    if (registration.operation != Operation.MESSAGES && registration.operation != Operation.OVERLAY) {
                        throw new LuaError("multiplayer=client_only cannot register " + registration.operation.name
                                + " in the shared gameplay registry; use host_only or both_required");
                    }
                }
            }
            proxyClasses.validateMultiplayer(mode);
        }

        LuaTable library(LuaModules modules, LuaPack pack) {
            LuaTable table = sandbox.utilities();
            table.rawset("hud", hud.declaration(this::checkCall));
            table.rawset("perf", LuaHud.perf());
            table.rawset("resource", LuaDeveloper.resources(pack));
            table.rawset("java", LuaJava.library(sandbox));
            for (Operation operation : Operation.values()) {
                table.rawset(operation.name, RegisteredFunction.ofV(operation.name, (state, args) -> {
                    int min = operation == Operation.WEAPON || operation == Operation.MOB || operation == Operation.BUFF ? 2 : operation.arity;
                    int max = operation == Operation.GRANT ? 2 : operation.arity;
                    checkCall(operation.name, args, min, max);
                    declare(operation, args);
                    return NONE;
                }).create());
            }
            bindDamage(table, Operation.WEAPON);
            bindDamage(table, Operation.MOB);
            bindDamage(table, Operation.BUFF);
            table.rawset("hook", RegisteredFunction.ofV("hook", (state, args) -> {
                checkCall("hook", args, 2);
                sandbox.useLowLevel();
                bind(hooks, args, "hook");
                return NONE;
            }).create());
            table.rawset("hook_method", RegisteredFunction.ofV("hook_method", (state, args) ->
                    universalHooks.declare(args, open)).create());
            table.rawset("class", RegisteredFunction.ofV("class", (state, args) -> {
                checkCall("class", args, 3);
                String id = localId(args.first());
                LuaProxyRuntime.Definition definition = proxyClasses.declare(id, args.arg(2).checkString(), args.arg(3).checkTable());
                if (definition.item) uniqueItem(id);
                return definition.handle();
            }).create());
            table.rawset("class_state", RegisteredFunction.of("class_state", (state, object) ->
                    LuaProxyRuntime.state(sandbox, object)).create());
            table.rawset("on", RegisteredFunction.ofV("on", (state, args) -> {
                checkCall("on", args, 2, 3);
                listeners.add(LuaEvents.subscription(sandbox, args));
                return NONE;
            }).create());
            table.rawset("include", modules.include(args -> checkCall("include", args, 1)));
            table.rawset("title_menu", titleMenu.library(this::checkCall, resources));
            return table;
        }

        private void checkCall(String name, Varargs args, int arity) throws LuaError {
            checkCall(name, args, arity, arity);
        }

        private void checkCall(String name, Varargs args, int min, int max) throws LuaError {
            if (!open) throw new LuaError("spd." + name + " is only allowed in the entry script");
            if (args.count() < min || args.count() > max) {
                throw new LuaError("spd." + name + " expects " + (min == max ? min : min + " to " + max) + " arguments");
            }
            if (++calls > MAX_CALLS) throw new LuaError("too many spd declarations and callbacks");
        }

        private void bindDamage(LuaTable table, Operation kind) {
            String name = kind.name + "_damage";
            Map<String, LuaFunction> callbacks = new LinkedHashMap<>();
            damage.put(kind.name, callbacks);
            table.rawset(name, RegisteredFunction.ofV(name, (state, args) -> {
                checkCall(name, args, 2);
                bind(callbacks, args, name);
                return NONE;
            }).create());
        }

        private void bind(Map<String, LuaFunction> callbacks, Varargs args, String name) throws LuaError {
            String id = localId(args.first());
            LuaFunction function = sandbox.callable(args.arg(2), "spd." + name + " needs a Lua function or callable value");
            if (callbacks.putIfAbsent(id, function) != null) throw new LuaError("duplicate " + name + ": " + id);
        }

        private void declare(Operation operation, Varargs args) throws LuaError {
            if (operation == Operation.MESSAGES) {
                String tag = LuaSandbox.utf8(args.first(), 64, "language");
                if (!LANGUAGE.matcher(tag).matches()) throw new LuaError("invalid language: " + tag);
                String path = path(args.arg(2));
                resources.add(path);
                add(operation, tag.toLowerCase(Locale.ROOT).replace('-', '_'), path);
                return;
            }
            if (operation == Operation.OVERLAY) {
                String target = path(args.first()), path = path(args.arg(2));
                if (!overlayAllowed(target, path)) throw new LuaError("invalid overlay: " + target + " -> " + path);
                resources.add(path);
                add(operation, target, path);
                return;
            }
            if (operation == Operation.GRANT) {
                String item = LuaSandbox.utf8(args.first(), 2 * MAX_ID_BYTES + 1, "grant item id");
                if (item.indexOf(':') < 0) item = localId(args.first());
                else if (!Names.isQualifiedId(item)) throw new LuaError("invalid grant item id: " + item);
                ItemOptions opts = LuaHandles.itemOptions(args.arg(2));
                boolean legacy = item.indexOf(':') < 0 && opts.quantity == 1 && opts.level == 0
                        && opts.identified == null && opts.cursed == null && opts.quickslot == -1;
                add(operation, item, opts.quantity, opts.level, opts.identified, opts.cursed, opts.quickslot, legacy);
                return;
            }
            if (operation == Operation.LOOT_ADD || operation == Operation.SHOP_ADD) {
                String item = itemReference(args.arg(2));
                if (operation == Operation.LOOT_ADD) {
                    String category = LuaSandbox.utf8(args.first(), 32, "loot category");
                    add(operation, category, item, weight(args.arg(3)));
                } else {
                    int chapter = integer(args.first(), 1, 5, "shop chapter");
                    float chance = LuaHandles.number(args.arg(3), 0, 1, "shop chance");
                    int price = integer(args.arg(4), 0, 1_000_000, "shop price");
                    add(operation, item, chapter, chance, price);
                }
                return;
            }
            if (operation == Operation.MOB_LOOT) {
                add(operation, LuaItemFields.qualify(modId, args.first()), itemReference(args.arg(2)),
                        LuaHandles.number(args.arg(3), 0, 1, "mob loot chance"));
                return;
            }
            if (operation == Operation.INJECT_TALENT || operation == Operation.REPLACE_TALENT) {
                String hero = LuaItemFields.qualify(modId, args.first());
                String talent = LuaItemFields.qualify(modId, args.arg(3));
                TalentEdit edit;
                if (operation == Operation.INJECT_TALENT) {
                    edit = new TalentEdit(hero, integer(args.arg(2), 1, 4, "talent tier"), null, talent);
                    add(operation, edit.heroId, edit.tier, edit.talentId);
                } else {
                    edit = new TalentEdit(hero, 0, LuaItemFields.qualify(modId, args.arg(2)), talent);
                    add(operation, edit.heroId, edit.replacedId, edit.talentId);
                }
                return;
            }

            String id = localId(args.first());
            switch (operation) {
                case WEAPON:
                    if (args.count() == 2) {
                        declareContent(operation, id, args.arg(2));
                        break;
                    }
                    uniqueItem(id);
                    int tier = integer(args.arg(2), 1, 5, "weapon tier");
                    String texture = path(args.arg(3));
                    if (!texture.endsWith(".png")) throw new LuaError("weapon texture must end in .png");
                    unique(operation, id);
                    resources.add(texture);
                    add(operation, id, tier, texture);
                    break;
                case MOB:
                    if (args.count() == 2) {
                        declareContent(operation, id, args.arg(2));
                        break;
                    }
                    int health = integer(args.arg(2), 1, Integer.MAX_VALUE, "mob health");
                    int accuracy = integer(args.arg(3), 1, Integer.MAX_VALUE, "mob accuracy");
                    int defense = integer(args.arg(4), 0, Integer.MAX_VALUE, "mob defense");
                    int minDamage = integer(args.arg(5), 0, 1000, "mob minimum damage");
                    int maxDamage = integer(args.arg(6), minDamage, 1000, "mob maximum damage");
                    unique(operation, id);
                    add(operation, id, health, accuracy, defense, minDamage, maxDamage);
                    break;
                case BUFF:
                    if (args.count() == 2) {
                        declareContent(operation, id, args.arg(2));
                        break;
                    }
                    LuaValue seconds = args.arg(2);
                    float duration = (float) seconds.toDouble();
                    if (!(seconds instanceof LuaNumber) || !(duration > 0) || Float.isInfinite(duration)) {
                        throw new LuaError("buff duration must be a positive finite float");
                    }
                    int protection = integer(args.arg(3), 0, Integer.MAX_VALUE, "buff protection");
                    unique(operation, id);
                    add(operation, id, duration, protection);
                    break;
                case WEAPON_DROP:
                    int weight = weight(args.arg(2));
                    unique(operation, id);
                    add(operation, id, weight);
                    break;
                case MOB_SPAWN:
                    int first = integer(args.arg(2), 1, 26, "first spawn depth");
                    int last = integer(args.arg(3), first, 26, "last spawn depth");
                    add(operation, id, first, last, weight(args.arg(4)));
                    break;
                default:
                    declareContent(operation, id, args.arg(2));
            }
        }

        private void declareContent(Operation operation, String id, LuaValue value) throws LuaError {
            unique(operation, id);
            LuaItemFields f = new LuaItemFields(modId, operation.name + ' ' + id, value, resources, callbacks);
            Consumer<ModContext> register;
            String itemTexture = null;
            switch (operation) {
                case MOB: register = LuaMobSpecs.parse(operation.name, id, f); break;
                case BUFF: register = LuaBuffSpecs.parse(operation.name, id, f); break;
                case NPC: register = LuaNpcSpecs.parse(id, f); break;
                case CHALLENGE: case BADGE: register = LuaProgressSpecs.parse(operation.name, id, f); break;
                case ACTIVE_SKILL: register = LuaActiveSkillSpecs.parse(operation.name, id, f); break;
                case HERO: case TALENT: case SUBCLASS: case ARMOR_ABILITY:
                    register = LuaHeroSpecs.parse(operation.name, id, f);
                    break;
                case FLOOR: case ROOM: case TRAP: case PLANT: case BLOB:
                    if (operation == Operation.PLANT) uniqueItem(id);
                    register = LuaLevelSpecs.parse(operation.name, id, f);
                    break;
                case RECIPE: case ENCHANTMENT: case GLYPH:
                    register = LuaRecipeSpecs.parse(operation.name, id, f);
                    break;
                default:
                    uniqueItem(id);
                    ItemSpec spec;
                    switch (operation) {
                        case POTION: case SCROLL: case FOOD: case RUNESTONE: case SPELL: case ITEM:
                            spec = LuaConsumableSpecs.parse(operation.name, f);
                            break;
                        default:
                            spec = LuaEquipmentSpecs.parse(operation.name, f);
                    }
                    register = context -> registerItem(context, id, spec);
                    itemTexture = spec.texture;
            }
            Map<String, Object> shape = f.finish();
            if (operation == Operation.PLANT) itemTexture = (String) shape.get("seed_texture");
            add(operation, id, new ContentDeclaration(shape, register, itemTexture));
        }

        private void uniqueItem(String id) throws LuaError {
            if (!itemIds.add(id)) throw new LuaError("duplicate item: " + id);
        }

        private String itemReference(LuaValue value) throws LuaError {
            String item = LuaSandbox.utf8(value, 2 * MAX_ID_BYTES + 1, "item id");
            if (item.indexOf(':') < 0) return modId + ':' + localId(value);
            if (!Names.isQualifiedId(item)) throw new LuaError("invalid item id: " + item);
            return item;
        }

        private static int weight(LuaValue value) throws LuaError {
            // The aggregate of all allowed Lua packs must fit in the shared int-weight pools.
            return integer(value, 1, 10_000, "pool weight");
        }

        private void unique(Operation operation, String id) throws LuaError {
            if (!declaredIds.computeIfAbsent(operation, ignored -> new LinkedHashSet<>()).add(id)) {
                throw new LuaError("duplicate " + operation.name + ": " + id);
            }
        }

        private void add(Operation operation, Object... arguments) {
            registrations.add(new Registration(operation, arguments));
        }

        void validateReferences() throws LuaError {
            for (Registration r : registrations) {
                if (r.operation == Operation.WEAPON_DROP) require(Operation.WEAPON, r.text(0));
                if (r.operation == Operation.GRANT && r.text(0).indexOf(':') < 0 && !itemIds.contains(r.text(0))) {
                    throw new LuaError("unknown weapon or item: " + r.text(0));
                }
                if (r.operation == Operation.MOB_SPAWN) require(Operation.MOB, r.text(0));
            }
            for (Operation kind : new Operation[]{Operation.WEAPON, Operation.MOB, Operation.BUFF}) {
                for (String id : damage.get(kind.name).keySet()) require(kind, id);
            }
        }

        void validateTalentIcons(LuaPack pack) throws IOException {
            for (Registration registration : registrations) {
                if (registration.operation != Operation.TALENT) continue;
                String icon = (String) ((ContentDeclaration) registration.args[1]).shape.get("icon");
                if (icon == null || icon.startsWith("vanilla:")) continue;
                long size = LuaPack.pngSize(pack.bytes(icon), icon);
                if (size >>> 32 != 16 || (int) size != 16) {
                    throw new IOException("Talent icon must be 16x16: " + icon);
                }
            }
        }

        private void require(Operation kind, String id) throws LuaError {
            if (!declaredIds.getOrDefault(kind, Collections.emptySet()).contains(id)) {
                throw new LuaError("unknown " + kind.name + ": " + id);
            }
        }
    }

    static String localId(LuaValue value) throws LuaError {
        String id = LuaSandbox.utf8(value, MAX_ID_BYTES, "local id");
        if (!LOCAL_ID.matcher(id).matches()) throw new LuaError("invalid local id: " + id);
        return id;
    }

    static String path(LuaValue value) throws LuaError {
        String path = LuaSandbox.utf8(value, MAX_PATH_BYTES, "resource path");
        if (!Names.isResourcePath(path)) throw new LuaError("invalid resource path: " + path);
        return path;
    }

    private static boolean overlayAllowed(String target, String source) {
        int extension = target.lastIndexOf('.');
        if (extension < 0) return false;
        String suffix = target.substring(extension);
        return source.endsWith(suffix) && (suffix.equals(".png") || suffix.equals(".properties")
                || suffix.equals(".ogg") || suffix.equals(".mp3") || suffix.equals(".wav"));
    }

    private static void registerItem(ModContext context, String id, ItemSpec spec) {
        switch (spec.kind) {
            case WEAPON: context.meleeWeapon(id, (WeaponSpec) spec); break;
            case MISSILE: context.missileWeapon(id, (MissileSpec) spec); break;
            case ARMOR: context.armor(id, (ArmorSpec) spec); break;
            case POTION: context.potion(id, (PotionSpec) spec); break;
            case SCROLL: context.scroll(id, (ScrollSpec) spec); break;
            case ARTIFACT: context.artifact(id, (ArtifactSpec) spec); break;
            case WAND: context.wand(id, (WandSpec) spec); break;
            case RING: context.ring(id, (RingSpec) spec); break;
            case FOOD: context.food(id, (FoodSpec) spec); break;
            case RUNESTONE: context.runestone(id, (RunestoneSpec) spec); break;
            case SPELL: context.spell(id, (SpellSpec) spec); break;
            case TRINKET: context.trinket(id, (TrinketSpec) spec); break;
            case ITEM: context.item(id, (CustomItemSpec) spec); break;
            default: throw new AssertionError(spec.kind);
        }
    }

    private static final class ContentDeclaration {
        final Map<String, Object> shape;
        final Consumer<ModContext> register;
        final String itemTexture;

        ContentDeclaration(Map<String, Object> shape, Consumer<ModContext> register, String itemTexture) {
            this.shape = shape;
            this.register = register;
            this.itemTexture = itemTexture;
        }

        @Override public boolean equals(Object other) {
            return other instanceof ContentDeclaration && shape.equals(((ContentDeclaration) other).shape);
        }

        @Override public int hashCode() { return shape.hashCode(); }
    }

    private static final class Registration {
        final Operation operation;
        private final Object[] args;

        Registration(Operation operation, Object[] args) {
            this.operation = operation;
            this.args = args;
        }

        String itemTexture() {
            if (args.length > 1 && args[1] instanceof ContentDeclaration) {
                return ((ContentDeclaration) args[1]).itemTexture;
            }
            return operation == Operation.WEAPON ? text(2) : null;
        }

        String text(int i) { return (String) args[i]; }

        int number(int i) { return (Integer) args[i]; }

        void apply(ModContext context) {
            String first = text(0);
            switch (operation) {
                case WEAPON:
                    if (args[1] instanceof ContentDeclaration) ((ContentDeclaration) args[1]).register.accept(context);
                    else context.meleeWeapon(first, number(1), text(2));
                    break;
                case MOB:
                    if (args[1] instanceof ContentDeclaration) ((ContentDeclaration) args[1]).register.accept(context);
                    else context.mob(first, number(1), number(2), number(3), number(4), number(5));
                    break;
                case BUFF:
                    if (args[1] instanceof ContentDeclaration) ((ContentDeclaration) args[1]).register.accept(context);
                    else context.buff(first, (Float) args[1], number(2));
                    break;
                case MOB_LOOT: context.addMobLoot(first, text(1), (Float) args[2]); break;
                case WEAPON_DROP: context.weaponDrop(first, number(1)); break;
                case MOB_SPAWN: context.mobSpawn(first, number(1), number(2), number(3)); break;
                case GRANT:
                    String qualified = first.indexOf(':') < 0 ? context.id(first) : first;
                    if ((Boolean) args[6]) context.onHeroStart(grant -> grant.accept(qualified));
                    else {
                        ItemOptions options = new ItemOptions(number(1), number(2), (Boolean) args[3], (Boolean) args[4], number(5));
                        context.onHeroStart(grant -> {
                            try { grant.accept(qualified, options); }
                            catch (IllegalArgumentException e) { LuaMods.report("grant " + qualified, e); }
                        });
                    }
                    break;
                case MESSAGES: context.messages(first, text(1)); break;
                case OVERLAY: context.overlay(first, text(1)); break;
                case LOOT_ADD: context.addLoot(first, text(1), number(2)); break;
                case SHOP_ADD: context.addShopItem(number(1), first, (Float) args[2], number(3)); break;
                case INJECT_TALENT: context.injectTalent(first, number(1), text(2)); break;
                case REPLACE_TALENT: context.replaceTalent(first, text(1), text(2)); break;
                default: ((ContentDeclaration) args[1]).register.accept(context); break;
            }
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Registration)) return false;
            Registration registration = (Registration) other;
            return operation == registration.operation && Arrays.equals(args, registration.args);
        }

        @Override
        public int hashCode() {
            return 31 * operation.hashCode() + Arrays.hashCode(args);
        }
    }
}
