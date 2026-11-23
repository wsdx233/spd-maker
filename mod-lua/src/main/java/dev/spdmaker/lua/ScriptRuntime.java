package dev.spdmaker.lua;

import dev.spdmaker.api.ModContext;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.TitleMenuEdit;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.compiler.CompileException;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.LuaInterpretedFunction;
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
    private static final int MAX_CALLS = 512;
    private static final int MAX_DAMAGE = 1_000_000;
    private static final int STATE_ENTRIES = 32;
    private static final int STATE_KEY_BYTES = 64;
    private static final int STATE_VALUE_BYTES = 256;
    private static final int HOOK_ARGS = 255;
    private static final int HOOK_STRING_BYTES = 4096;
    private static final long EXACT_LONG = 1L << 53;

    private ScriptRuntime() { }

    public static Program compile(String modId, byte[] source) throws IOException {
        if (!Names.isModId(modId)) throw new IOException("Invalid Lua mod id: " + modId);
        try {
            LuaSandbox sandbox = new LuaSandbox();
            LuaFunction entry = sandbox.load(modId, source);
            Declarations declarations = new Declarations(new LuaTitleMenu(modId, sandbox));
            sandbox.env.rawset("spd", declarations.library());
            try {
                sandbox.run(entry, NONE, LuaSandbox.ENTRY_INSTRUCTIONS);
            } finally {
                declarations.open = false;
            }
            declarations.validateReferences();
            return new Program(modId, sandbox, declarations);
        } catch (IOException | CompileException | LuaError | RuntimeException e) {
            throw scriptError(modId, "entry", e);
        } catch (StackOverflowError e) {
            throw new IOException("Lua mod " + modId + " entry: source nesting is too deep", e);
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
        private final LuaTitleMenu titleMenu;

        private Program(String modId, LuaSandbox sandbox, Declarations declarations) {
            this.modId = modId;
            this.sandbox = sandbox;
            // The library is sealed after entry execution; these collections are never changed again.
            registrations = declarations.registrations;
            resources = Collections.unmodifiableSet(declarations.resources);
            damage = declarations.damage;
            hooks = declarations.hooks;
            hookIds = Collections.unmodifiableSet(hooks.keySet());
            titleMenu = declarations.titleMenu;
        }

        public void register(ModContext context) {
            if (!context.id("lua").equals(modId + ":lua")) throw new IllegalArgumentException("Wrong ModContext for " + modId);
            for (Registration registration : registrations) registration.apply(context);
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

        /** Checks durable declarations, excluding damage, hook and title menu behavior. */
        public boolean sameRegistrations(Program other) {
            return other != null && modId.equals(other.modId) && registrations.equals(other.registrations);
        }

        /** Mod-relative texture, message and overlay source paths. */
        public Set<String> requiredResources() {
            return resources;
        }

        Map<String, byte[]> roomWeapons(LuaPack pack) throws IOException {
            Map<String, byte[]> weapons = new LinkedHashMap<>();
            for (Registration registration : registrations) {
                if (registration.operation == Operation.WEAPON) {
                    weapons.put(modId + ':' + registration.text(0), pack.bytes(registration.text(2)));
                }
            }
            return weapons;
        }

        public boolean hasDamage(String kind, String localId) {
            return damageFunction(kind, localId) != null;
        }

        /** State must be mutable. Existing Java values enter Lua as strings, not inferred types. */
        public synchronized int damage(String kind, String localId, int base, Map<String, String> state) throws IOException {
            LuaFunction callback = damageFunction(kind, localId);
            if (callback == null) return base;
            try {
                LuaTable staged = stage(state);
                Varargs results = sandbox.run(callback, varargsOf(valueOf(base), staged), LuaSandbox.CALLBACK_INSTRUCTIONS);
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
        public synchronized Object hook(String localId, Object original, Object[] args) throws IOException {
            LuaFunction callback = hooks.get(localId);
            if (callback == null) return original;
            int count = args == null ? 0 : args.length;
            if (count > HOOK_ARGS) throw new IOException("Too many arguments for Lua hook " + modId + ':' + localId);
            LuaValue[] values = new LuaValue[count + 1];
            values[0] = hookArgument(original);
            for (int i = 0; i < count; i++) values[i + 1] = hookArgument(args[i]);
            try {
                Varargs results = sandbox.run(callback, varargsOf(values), LuaSandbox.CALLBACK_INSTRUCTIONS);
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

    private static Map<String, String> readState(LuaTable table) throws LuaError {
        Map<String, String> update = new LinkedHashMap<>();
        LuaValue key = NIL;
        for (;;) {
            Varargs next = table.next(key);
            key = next.first();
            if (key.isNil()) return update;
            if (update.size() == STATE_ENTRIES) throw new LuaError("state exceeds " + STATE_ENTRIES + " entries");
            String name = LuaSandbox.utf8(key, STATE_KEY_BYTES, "state key");
            if (name.isEmpty()) throw new LuaError("state key cannot be empty");
            LuaValue value = next.arg(2);
            String text;
            if (value instanceof LuaBoolean) {
                text = Boolean.toString(value.toBoolean());
            } else if (value instanceof LuaNumber && Double.isFinite(value.toDouble())) {
                double number = value.toDouble();
                text = isInteger(number, -EXACT_LONG, EXACT_LONG) ? Long.toString((long) number) : Double.toString(number);
            } else {
                text = LuaSandbox.utf8(value, STATE_VALUE_BYTES, "state value");
            }
            update.put(name, text);
        }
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
        MOB_SPAWN("mob_spawn", 4), GRANT("grant", 1), MESSAGES("messages", 2), OVERLAY("overlay", 2);

        final String name;
        final int arity;

        Operation(String name, int arity) {
            this.name = name;
            this.arity = arity;
        }
    }

    private static final class Declarations {
        final List<Registration> registrations = new ArrayList<>();
        final Set<String> resources = new LinkedHashSet<>();
        final Map<String, Map<String, LuaFunction>> damage = new LinkedHashMap<>();
        final Map<String, LuaFunction> hooks = new LinkedHashMap<>();
        final Map<Operation, Set<String>> declaredIds = new LinkedHashMap<>();
        final LuaTitleMenu titleMenu;
        boolean open = true;
        int calls;

        Declarations(LuaTitleMenu titleMenu) {
            this.titleMenu = titleMenu;
        }

        LuaTable library() {
            LuaTable table = new LuaTable();
            for (Operation operation : Operation.values()) {
                table.rawset(operation.name, RegisteredFunction.ofV(operation.name, (state, args) -> {
                    checkCall(operation.name, args, operation.arity);
                    declare(operation, args);
                    return NONE;
                }).create());
            }
            bindDamage(table, Operation.WEAPON);
            bindDamage(table, Operation.MOB);
            bindDamage(table, Operation.BUFF);
            table.rawset("hook", RegisteredFunction.ofV("hook", (state, args) -> {
                checkCall("hook", args, 2);
                bind(hooks, args, "hook");
                return NONE;
            }).create());
            table.rawset("title_menu", titleMenu.library(this::checkCall, resources));
            return table;
        }

        private void checkCall(String name, Varargs args, int arity) throws LuaError {
            if (!open) throw new LuaError("spd." + name + " is only allowed in the entry script");
            if (args.count() != arity) throw new LuaError("spd." + name + " expects " + arity + " arguments");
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

        private static void bind(Map<String, LuaFunction> callbacks, Varargs args, String name) throws LuaError {
            String id = localId(args.first());
            LuaValue function = args.arg(2);
            if (!(function instanceof LuaInterpretedFunction)) throw new LuaError("spd." + name + " needs a Lua function");
            if (callbacks.putIfAbsent(id, (LuaFunction) function) != null) throw new LuaError("duplicate " + name + ": " + id);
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

            String id = localId(args.first());
            switch (operation) {
                case WEAPON:
                    int tier = integer(args.arg(2), 1, 5, "weapon tier");
                    String texture = path(args.arg(3));
                    if (!texture.endsWith(".png")) throw new LuaError("weapon texture must end in .png");
                    unique(operation, id);
                    resources.add(texture);
                    add(operation, id, tier, texture);
                    break;
                case MOB:
                    int health = integer(args.arg(2), 1, Integer.MAX_VALUE, "mob health");
                    int accuracy = integer(args.arg(3), 1, Integer.MAX_VALUE, "mob accuracy");
                    int defense = integer(args.arg(4), 0, Integer.MAX_VALUE, "mob defense");
                    int minDamage = integer(args.arg(5), 0, 1000, "mob minimum damage");
                    int maxDamage = integer(args.arg(6), minDamage, 1000, "mob maximum damage");
                    unique(operation, id);
                    add(operation, id, health, accuracy, defense, minDamage, maxDamage);
                    break;
                case BUFF:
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
                case GRANT:
                    add(operation, id);
                    break;
                default:
                    throw new AssertionError(operation);
            }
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
                if (r.operation == Operation.WEAPON_DROP || r.operation == Operation.GRANT) require(Operation.WEAPON, r.text(0));
                if (r.operation == Operation.MOB_SPAWN) require(Operation.MOB, r.text(0));
            }
            for (Operation kind : new Operation[]{Operation.WEAPON, Operation.MOB, Operation.BUFF}) {
                for (String id : damage.get(kind.name).keySet()) require(kind, id);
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

    private static final class Registration {
        final Operation operation;
        private final Object[] args;

        Registration(Operation operation, Object[] args) {
            this.operation = operation;
            this.args = args;
        }

        String text(int i) { return (String) args[i]; }

        int number(int i) { return (Integer) args[i]; }

        void apply(ModContext context) {
            String first = text(0);
            switch (operation) {
                case WEAPON: context.meleeWeapon(first, number(1), text(2)); break;
                case MOB: context.mob(first, number(1), number(2), number(3), number(4), number(5)); break;
                case BUFF: context.buff(first, (Float) args[1], number(2)); break;
                case WEAPON_DROP: context.weaponDrop(first, number(1)); break;
                case MOB_SPAWN: context.mobSpawn(first, number(1), number(2), number(3)); break;
                case GRANT:
                    String qualified = context.id(first);
                    context.onHeroStart(grant -> grant.accept(qualified));
                    break;
                case MESSAGES: context.messages(first, text(1)); break;
                case OVERLAY: context.overlay(first, text(1)); break;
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
