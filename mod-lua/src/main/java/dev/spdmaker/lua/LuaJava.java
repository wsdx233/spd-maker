package dev.spdmaker.lua;

import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaState;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaUserdata;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.LuaFunction;
import org.squiddev.cobalt.function.RegisteredFunction;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.lang.reflect.UndeclaredThrowableException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.Constants.NONE;
import static org.squiddev.cobalt.ValueFactory.userdataOf;
import static org.squiddev.cobalt.ValueFactory.valueOf;
import static org.squiddev.cobalt.ValueFactory.varargsOf;

/** Trusted local reflection; all Lua entry points use the owning VM's Java authority. */
final class LuaJava {
    private static final long MAX_SAFE_LONG = (1L << 53) - 1;
    private static final Object INCOMPATIBLE = new Object();
    private static final LuaValue BRIDGE_KEY = userdataOf(new Object());
    private static final LuaTable USERDATA_META = metatable();

    private LuaJava() { }

    static LuaTable library(LuaSandbox sandbox) {
        Bridge bridge = bridge(sandbox);
        LuaTable api = new LuaTable();
        bind(api, sandbox, "find_class", 1, args -> ref(bridge, loadClass(args.first()), true));
        bind(api, sandbox, "get_field", 2, args -> {
            JavaRef target = bridge.target(args.first());
            return value(bridge, field(target, memberName(args.arg(2))).get(target.receiver()));
        });
        bind(api, sandbox, "set_field", 3, args -> {
            JavaRef target = bridge.target(args.first());
            writeField(target, memberName(args.arg(2)), args.arg(3));
            return NIL;
        });
        bind(api, sandbox, "call", 2, args -> {
            JavaRef target = bridge.target(args.first());
            String name = memberName(args.arg(2));
            return invoke(target, name, methods(target, name), args.subargs(3), false);
        });
        bind(api, sandbox, "new_instance", 1, args -> ref(bridge, construct(classArgument(args.first()), args.subargs(2)), false));
        bind(api, sandbox, "import", 1, args -> ref(bridge, loadClass(args.first()), true));
        bind(api, sandbox, "new", 1, args -> ref(bridge, construct(classArgument(args.first()), args.subargs(2)), false));
        bind(api, sandbox, "instanceof", 2, args -> {
            Class<?> type = classArgument(args.arg(2));
            return valueOf(!args.first().isNil() && type.isInstance(bridge.target(args.first()).object));
        });
        bind(api, sandbox, "proxy", 2, args -> proxy(sandbox, bridge, classArgument(args.first()), args.arg(2)));
        bind(api, sandbox, "ext", 1, args -> bridge.extension(bridge.target(args.first()).object));
        return api;
    }

    private static Bridge bridge(LuaSandbox sandbox) {
        synchronized (sandbox) {
            LuaTable registry = sandbox.state().registry().get();
            LuaValue existing = registry.rawget(BRIDGE_KEY);
            if (!existing.isNil()) return (Bridge) ((LuaUserdata) existing).userdata();
            Bridge bridge = new Bridge(sandbox);
            registry.rawsetImpl(BRIDGE_KEY, userdataOf(bridge));
            sandbox.onRetire(bridge::clear);
            return bridge;
        }
    }

    private static LuaTable metatable() {
        LuaTable table = new LuaTable();
        table.rawset("__metatable", valueOf("Java reference"));
        table.rawset("__index", RegisteredFunction.ofV("java.__index", (vm, args) -> {
            JavaRef target = checkedRef(vm, args.first());
            LuaValue key = args.arg(2);
            Object object = target.object;
            if (object.getClass().isArray() && key instanceof LuaNumber) {
                return value(target.bridge, Array.get(object, arrayIndex(object, key)));
            }
            if (!(key instanceof LuaString)) return NIL;
            String name = memberName(key);
            if (object.getClass().isArray() && name.equals("length")) return valueOf(Array.getLength(object));
            return guarded(() -> {
                Field field;
                try { field = field(target, name); }
                catch (NoSuchFieldException absent) { return bound(target, args.first(), name); }
                return value(target.bridge, field.get(target.receiver()));
            });
        }).create());
        table.rawset("__newindex", RegisteredFunction.ofV("java.__newindex", (vm, args) -> {
            JavaRef target = checkedRef(vm, args.first());
            Object object = target.object;
            LuaValue key = args.arg(2);
            if (object.getClass().isArray() && key instanceof LuaNumber) {
                Array.set(object, arrayIndex(object, key), fromLua(args.arg(3), object.getClass().getComponentType()));
                return NONE;
            }
            return guarded(() -> {
                writeField(target, memberName(key), args.arg(3));
                return NONE;
            });
        }).create());
        table.rawset("__len", RegisteredFunction.ofV("java.__len", (vm, args) -> {
            Object object = checkedRef(vm, args.first()).object;
            if (!object.getClass().isArray()) throw new LuaError("Expected a Java array");
            return valueOf(Array.getLength(object));
        }).create());
        table.rawset("__tostring", RegisteredFunction.ofV("java.__tostring", (vm, args) -> {
            JavaRef target = checkedRef(vm, args.first());
            if (target.object instanceof Long) return valueOf(target.object.toString());
            if (target.staticAccess) return text(target.type().getName());
            return text(target.type().getName() + '@' + Integer.toHexString(System.identityHashCode(target.object)));
        }).create());
        return table;
    }

    private static JavaRef checkedRef(LuaState vm, LuaValue value) throws LuaError {
        JavaRef target = reference(value);
        target.bridge.checkJava(vm);
        return target;
    }

    private static LuaValue bound(JavaRef target, LuaValue receiver, String name) {
        List<Method> candidates = methods(target, name);
        if (candidates.isEmpty()) return NIL;
        return RegisteredFunction.ofV("java." + name, (vm, args) -> {
            target.bridge.checkJava(vm);
            boolean hasReceiver = args.count() > 0 && args.first() == receiver;
            // An object colon call always includes its receiver. Static dot calls may intentionally pass the class.
            Varargs actual = hasReceiver && !target.staticAccess ? args.subargs(2) : args;
            return guarded(() -> invoke(target, name, candidates, actual, hasReceiver && target.staticAccess));
        }).create();
    }

    private static LuaValue proxy(LuaSandbox sandbox, Bridge bridge, Class<?> type, LuaValue callback)
            throws LuaError, ReflectiveOperationException {
        sandbox.useLowLevel(); // Presentation cannot install gameplay continuations.
        if (!(callback instanceof LuaFunction) && !(callback instanceof LuaTable)) {
            throw new LuaError("java.proxy expects a function or method table");
        }
        if (!type.isInterface()) return value(bridge, LuaProxyRuntime.adapt(sandbox, type, callback));
        InterfaceHandler handler = new InterfaceHandler(bridge);
        Object proxy = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
        bridge.callbacks.put(handler, callback);
        return ref(bridge, proxy, false);
    }

    private static final class InterfaceHandler implements InvocationHandler {
        // A proxy retained by the game must not keep a VM (or a closure that references it) alive.
        private final WeakReference<Bridge> owner;

        InterfaceHandler(Bridge owner) { this.owner = new WeakReference<>(owner); }

        @Override public Object invoke(Object self, Method method, Object[] arguments) throws LuaError {
            if (method.getDeclaringClass() == Object.class) {
                switch (method.getName()) {
                    case "toString": return "LuaJavaProxy(" + self.getClass().getInterfaces()[0].getName() + ')';
                    case "hashCode": return System.identityHashCode(self);
                    case "equals": return self == arguments[0];
                }
            }
            Class<?> resultType = method.getReturnType();
            Bridge bridge = owner.get();
            LuaSandbox sandbox = bridge == null ? null : bridge.sandbox.get();
            if (sandbox == null) return defaultValue(resultType);
            synchronized (sandbox) {
                if (!sandbox.javaAllowed()) return defaultValue(resultType);
                LuaValue callback = bridge.callbacks.get(this);
                if (callback == null) return defaultValue(resultType);
                boolean dispatch = callback instanceof LuaFunction;
                LuaValue function = dispatch ? callback : ((LuaTable) callback).rawget(text(method.getName()));
                if (function.isNil()) return defaultValue(resultType);
                if (!(function instanceof LuaFunction)) throw new LuaError("Expected a Lua callback for " + method.getName());
                int offset = dispatch ? 2 : 1;
                LuaValue[] inputs = new LuaValue[offset + (arguments == null ? 0 : arguments.length)];
                inputs[0] = ref(bridge, self, false);
                if (dispatch) inputs[1] = text(method.getName());
                for (int i = offset; i < inputs.length; i++) inputs[i] = value(bridge, arguments[i - offset]);
                Varargs result = sandbox.run((LuaFunction) function, varargsOf(inputs), LuaSandbox.CALLBACK_TIMEOUT_MS);
                return fromLua(result.first(), resultType);
            }
        }
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        return null;
    }

    static LuaValue value(LuaSandbox sandbox, Object object) {
        LuaValue scalar = scalar(object);
        return scalar == null ? ref(bridge(sandbox), object, false) : scalar;
    }

    private static LuaValue value(Bridge bridge, Object object) {
        LuaValue scalar = scalar(object);
        return scalar == null ? ref(bridge, object, false) : scalar;
    }

    private static LuaValue scalar(Object object) {
        if (object == null) return NIL;
        if (object instanceof Boolean) return valueOf((Boolean) object);
        if (object instanceof Integer || object instanceof Short || object instanceof Byte) return valueOf(((Number) object).intValue());
        if (object instanceof Float || object instanceof Double) return valueOf(((Number) object).doubleValue());
        if (object instanceof Long) {
            long number = (Long) object;
            // Cobalt numbers cannot distinguish adjacent integers past the double safe-integer range.
            if (number >= -MAX_SAFE_LONG && number <= MAX_SAFE_LONG) return valueOf((double) number);
        }
        if (object instanceof String) return text((String) object);
        if (object instanceof Character) {
            char character = (Character) object;
            if (character < '\ud800' || character > '\udfff') return text(object.toString());
        }
        return null;
    }

    private static LuaString text(String text) {
        // Cobalt's String overload is byte-oriented, not UTF-8.
        return valueOf(text.getBytes(StandardCharsets.UTF_8));
    }

    private static LuaUserdata ref(Bridge bridge, Object object, boolean staticAccess) {
        return userdataOf(new JavaRef(bridge, object, staticAccess), USERDATA_META);
    }

    static Object rawObject(LuaValue value) throws LuaError {
        if (!(value instanceof LuaUserdata)) throw new LuaError("Expected Java userdata");
        return unwrap((LuaUserdata) value);
    }

    private static Object unwrap(LuaUserdata value) {
        Object data = value.userdata();
        return data instanceof JavaRef ? ((JavaRef) data).object : data;
    }

    private static JavaRef reference(LuaValue value) throws LuaError {
        if (value instanceof LuaUserdata) {
            Object data = ((LuaUserdata) value).userdata();
            if (data instanceof JavaRef) return (JavaRef) data;
        }
        throw new LuaError("Expected a Java class or object");
    }

    private static Class<?> loadClass(LuaValue name) throws ClassNotFoundException, LuaError {
        return Class.forName(memberName(name), false, LuaMods.gameLoader());
    }

    private static Class<?> classArgument(LuaValue value) throws ClassNotFoundException, LuaError {
        if (value instanceof LuaString) return loadClass(value);
        Object object = rawObject(value);
        if (!(object instanceof Class)) throw new LuaError("Expected a Java class");
        return (Class<?>) object;
    }

    private static String memberName(LuaValue name) throws LuaError {
        return LuaSandbox.utf8(name, Integer.MAX_VALUE, "Java member or class name");
    }

    private static List<Method> methods(JavaRef target, String name) {
        List<Method> candidates = new ArrayList<>();
        Class<?> type = target.type();
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            addMethods(candidates, current.getDeclaredMethods(), name, target.staticAccess);
        }
        addMethods(candidates, type.getMethods(), name, target.staticAccess);
        return candidates;
    }

    private static void addMethods(List<Method> candidates, Method[] source, String name, boolean isStatic) {
        methods: for (Method method : source) {
            if (!method.getName().equals(name) || method.isBridge() || method.isSynthetic()
                    || Modifier.isStatic(method.getModifiers()) != isStatic) continue;
            for (Method previous : candidates) {
                if (Arrays.equals(previous.getParameterTypes(), method.getParameterTypes())) continue methods;
            }
            candidates.add(method);
        }
    }

    private static LuaValue invoke(JavaRef target, String name, List<Method> candidates, Varargs args, boolean tryWithoutReceiver)
            throws ReflectiveOperationException, LuaError {
        Choices<Method> choices = methodChoices(candidates, args);
        if (choices.empty() && tryWithoutReceiver) choices = methodChoices(candidates, args.subargs(2));
        Match<Method> match = choices.best("Java method: " + name);
        Method method = match.member;
        Object receiver = target.receiver();
        if (publicMember(method.getDeclaringClass(), method.getModifiers())) {
            try { return value(target.bridge, method.invoke(receiver, match.values)); }
            catch (IllegalAccessException inaccessible) { /* Look for a public declaration before opening access. */ }
        }
        if (receiver != null && Modifier.isPublic(method.getModifiers())) {
            Object result = invokePublicDeclaration(target.type(), match, receiver);
            if (result != INCOMPATIBLE) return value(target.bridge, result);
        }
        method.setAccessible(true);
        return value(target.bridge, method.invoke(receiver, match.values));
    }

    private static Choices<Method> methodChoices(List<Method> candidates, Varargs args) throws LuaError {
        Choices<Method> choices = new Choices<>();
        for (Method method : candidates) choices.add(method, method.getParameterTypes(), args);
        return choices;
    }

    private static Object invokePublicDeclaration(Class<?> type, Match<Method> match, Object receiver)
            throws InvocationTargetException {
        Method implementation = match.member;
        if (Modifier.isPublic(type.getModifiers()) && type != implementation.getDeclaringClass()) {
            try {
                Method declaration = type.getDeclaredMethod(implementation.getName(), match.parameters);
                if (Modifier.isPublic(declaration.getModifiers()) && !Modifier.isStatic(declaration.getModifiers())) {
                    return declaration.invoke(receiver, match.values);
                }
            } catch (NoSuchMethodException | IllegalAccessException ignored) {
                // A public class may be in an unexported package; keep looking for an accessible declaration.
            }
        }
        for (Class<?> iface : type.getInterfaces()) {
            Object result = invokePublicDeclaration(iface, match, receiver);
            if (result != INCOMPATIBLE) return result;
        }
        Class<?> parent = type.getSuperclass();
        return parent == null ? INCOMPATIBLE : invokePublicDeclaration(parent, match, receiver);
    }

    static Object construct(Class<?> type, Varargs args) throws ReflectiveOperationException, LuaError {
        Choices<Constructor<?>> choices = new Choices<>();
        for (Constructor<?> constructor : type.getDeclaredConstructors()) choices.add(constructor, constructor.getParameterTypes(), args);
        Match<Constructor<?>> match = choices.best("Java constructor: " + type.getName());
        Constructor<?> constructor = match.member;
        if (publicMember(type, constructor.getModifiers())) {
            try { return constructor.newInstance(match.values); }
            catch (IllegalAccessException inaccessible) { /* Preserve access to declared constructors. */ }
        }
        constructor.setAccessible(true);
        return constructor.newInstance(match.values);
    }

    private static Field field(JavaRef target, String name) throws NoSuchFieldException {
        Class<?> type = target.type();
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                if (target.staticAccess == Modifier.isStatic(field.getModifiers())) return accessible(field);
            } catch (NoSuchFieldException ignored) { }
        }
        Field field = type.getField(name);
        if (target.staticAccess != Modifier.isStatic(field.getModifiers())) throw new NoSuchFieldException(name);
        return accessible(field);
    }

    private static Field accessible(Field field) {
        if (!publicMember(field.getDeclaringClass(), field.getModifiers())) field.setAccessible(true);
        return field;
    }

    private static boolean publicMember(Class<?> type, int modifiers) {
        return Modifier.isPublic(type.getModifiers()) && Modifier.isPublic(modifiers);
    }

    private static void writeField(JavaRef target, String name, LuaValue value)
            throws ReflectiveOperationException, LuaError {
        Field field = field(target, name);
        field.set(target.receiver(), fromLua(value, field.getType()));
    }

    static Object fromLua(LuaValue value, Class<?> type) throws LuaError {
        Object result = convert(value, type);
        if (result == INCOMPATIBLE) throw new LuaError("Expected " + type.getName() + ", got " + value.typeName());
        return result;
    }

    private static Object convert(LuaValue value, Class<?> type) throws LuaError {
        if (type == void.class) return value.isNil() ? null : INCOMPATIBLE;
        if (value.isNil()) return type.isPrimitive() ? INCOMPATIBLE : null;
        Class<?> boxed = boxed(type);
        if (value instanceof LuaUserdata) {
            Object object = unwrap((LuaUserdata) value);
            return boxed.isInstance(object) ? object : INCOMPATIBLE;
        }
        if (value instanceof LuaString) {
            if (boxed.isAssignableFrom(String.class) || boxed == Character.class) {
                String text = LuaSandbox.utf8(value, Integer.MAX_VALUE, "Java string argument");
                if (boxed != Character.class) return text;
                if (text.length() == 1) return text.charAt(0);
            }
        } else if (value instanceof LuaBoolean) {
            if (boxed.isAssignableFrom(Boolean.class)) return value.toBoolean();
        } else if (value instanceof LuaNumber) {
            double number = value.toDouble();
            if (Double.isNaN(number) || Double.isInfinite(number)) return INCOMPATIBLE;
            if (boxed.isAssignableFrom(Double.class)) return number;
            if (boxed == Float.class) {
                float narrowed = (float) number;
                if (Math.abs(number) <= Float.MAX_VALUE && (number == 0 || narrowed != 0)) return narrowed;
                return INCOMPATIBLE;
            }
            if (number != Math.rint(number)) return INCOMPATIBLE;
            if (boxed == Integer.class && number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE) return (int) number;
            if (boxed == Long.class && number >= -MAX_SAFE_LONG && number <= MAX_SAFE_LONG) return (long) number;
            if (boxed == Short.class && number >= Short.MIN_VALUE && number <= Short.MAX_VALUE) return (short) number;
            if (boxed == Byte.class && number >= Byte.MIN_VALUE && number <= Byte.MAX_VALUE) return (byte) number;
        } else if (value instanceof LuaTable && type.isArray()) {
            return convertArray((LuaTable) value, type.getComponentType());
        }
        return INCOMPATIBLE;
    }

    private static Object convertArray(LuaTable table, Class<?> component) throws LuaError {
        int count = 0, last = 0;
        for (LuaValue key = table.next(NIL).first(); !key.isNil(); key = table.next(key).first()) {
            int index = positiveIndex(key);
            if (index == 0) return INCOMPATIBLE;
            last = Math.max(last, index);
            count++;
        }
        if (last != count) return INCOMPATIBLE; // All keys must be consecutive positive integers, with no extras.
        Object result = Array.newInstance(component, count);
        for (int i = 0; i < count; i++) {
            Object element = convert(table.rawget(i + 1), component);
            if (element == INCOMPATIBLE) return INCOMPATIBLE;
            Array.set(result, i, element);
        }
        return result;
    }

    private static int positiveIndex(LuaValue value) {
        if (!(value instanceof LuaNumber)) return 0;
        double number = value.toDouble();
        int index = (int) number;
        return number == index && index > 0 ? index : 0;
    }

    private static int arrayIndex(Object array, LuaValue value) throws LuaError {
        int index = positiveIndex(value);
        if (index == 0 || index > Array.getLength(array)) throw new LuaError("Java array index out of bounds");
        return index - 1;
    }

    private static Class<?> boxed(Class<?> type) {
        if (!type.isPrimitive()) return type;
        if (type == boolean.class) return Boolean.class;
        if (type == char.class) return Character.class;
        if (type == byte.class) return Byte.class;
        if (type == short.class) return Short.class;
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == float.class) return Float.class;
        if (type == double.class) return Double.class;
        return Void.class;
    }

    private static int conversionCost(LuaValue input, Class<?> type, Object output) {
        if (output == null) return 0;
        Class<?> boxed = boxed(type);
        if (boxed != output.getClass()) return 20;
        int penalty = type.isPrimitive() || input instanceof LuaUserdata ? 0 : 1;
        if (input instanceof LuaUserdata && type.isPrimitive()) return 1;
        if (input instanceof LuaString && boxed == Character.class) return 22 + penalty;
        if (!(input instanceof LuaNumber)) return penalty;
        double number = input.toDouble();
        if (boxed == Integer.class) return penalty;
        if (boxed == Long.class) return number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE ? 2 + penalty : penalty;
        boolean integral = number == Math.rint(number) && number >= -MAX_SAFE_LONG && number <= MAX_SAFE_LONG;
        if (boxed == Double.class) return (integral ? 4 : 0) + penalty;
        if (boxed == Float.class) return (integral ? 6 : 2) + penalty;
        return (boxed == Short.class ? 8 : 10) + penalty;
    }

    private interface Operation { Varargs invoke(Varargs args) throws ReflectiveOperationException, LuaError; }
    private interface Access { Varargs run() throws ReflectiveOperationException, LuaError; }

    private static Varargs guarded(Access access) throws LuaError {
        try { return access.run(); }
        catch (InvocationTargetException error) {
            Throwable cause = error.getCause();
            if (cause instanceof UndeclaredThrowableException && cause.getCause() instanceof LuaError) {
                cause = cause.getCause();
            }
            if (cause instanceof LuaError) throw (LuaError) cause;
            // In particular, do not turn the host watchdog's abort into a catchable Lua error.
            if (cause instanceof Error) throw (Error) cause;
            throw new LuaError(cause == null ? error : cause);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            throw new LuaError(error);
        }
    }

    private static void bind(LuaTable table, LuaSandbox sandbox, String name, int minimum, Operation operation) {
        table.rawset(name, RegisteredFunction.ofV("java." + name, (vm, args) -> {
            if (sandbox.state() != vm) throw new LuaError("Java bridge belongs to another VM");
            sandbox.checkJava();
            if (args.count() < minimum) throw new LuaError("Missing arguments to java." + name);
            return guarded(() -> operation.invoke(args));
        }).create());
    }

    private static final class Choices<T> {
        private Match<T> first;
        private List<Match<T>> ties;

        boolean empty() { return first == null; }

        void add(T member, Class<?>[] parameters, Varargs args) throws LuaError {
            if (args.count() != parameters.length) return;
            Object[] values = new Object[parameters.length];
            int cost = 0;
            for (int i = 0; i < values.length; i++) {
                LuaValue input = args.arg(i + 1);
                Object result = convert(input, parameters[i]);
                if (result == INCOMPATIBLE) return;
                cost += conversionCost(input, parameters[i], result);
                if (first != null && cost > first.cost) return;
                values[i] = result;
            }
            Match<T> match = new Match<>(member, parameters, values, cost);
            if (first == null || cost < first.cost) {
                first = match;
                ties = null;
            } else {
                if (ties == null) {
                    ties = new ArrayList<>();
                    ties.add(first);
                }
                ties.add(match);
            }
        }

        Match<T> best(String description) throws LuaError {
            if (first == null) throw new LuaError("No matching " + description);
            if (ties == null) return first;
            candidates: for (Match<T> candidate : ties) {
                for (Match<T> other : ties) {
                    if (other != candidate && !moreSpecific(candidate.parameters, other.parameters)) continue candidates;
                }
                return candidate;
            }
            throw new LuaError("Ambiguous " + description);
        }

        private static boolean moreSpecific(Class<?>[] candidate, Class<?>[] other) {
            boolean strict = false;
            for (int i = 0; i < candidate.length; i++) {
                Class<?> left = boxed(candidate[i]), right = boxed(other[i]);
                if (!right.isAssignableFrom(left)) return false;
                strict |= left != right;
            }
            return strict;
        }
    }

    private static final class Match<T> {
        final T member;
        final Class<?>[] parameters;
        final Object[] values;
        final int cost;
        Match(T member, Class<?>[] parameters, Object[] values, int cost) {
            this.member = member;
            this.parameters = parameters;
            this.values = values;
            this.cost = cost;
        }
    }

    private static final class JavaRef {
        final Bridge bridge;
        final Object object;
        final boolean staticAccess;
        JavaRef(Bridge bridge, Object object, boolean staticAccess) {
            this.bridge = bridge;
            this.object = object;
            this.staticAccess = staticAccess;
        }
        Class<?> type() { return staticAccess ? (Class<?>) object : object.getClass(); }
        Object receiver() { return staticAccess ? null : object; }

        // Cobalt uses userdata equality and hash codes for ==, rawequal and table keys. Never call Java equals/hashCode.
        @Override public int hashCode() { return System.identityHashCode(object); }
        @Override public boolean equals(Object other) {
            if (!(other instanceof JavaRef)) return false;
            JavaRef ref = (JavaRef) other;
            return bridge == ref.bridge && object == ref.object;
        }
    }

    private static final class Bridge {
        final WeakReference<LuaSandbox> sandbox;
        final WeakIdentityMap<LuaValue> callbacks = new WeakIdentityMap<>();
        private final WeakIdentityMap<LuaTable> extensions = new WeakIdentityMap<>();

        Bridge(LuaSandbox sandbox) { this.sandbox = new WeakReference<>(sandbox); }

        void checkJava(LuaState vm) throws LuaError {
            LuaSandbox owner = sandbox.get();
            if (owner == null || owner.state() != vm) throw new LuaError("Java reference belongs to another VM");
            owner.checkJava();
        }

        JavaRef target(LuaValue value) throws LuaError {
            JavaRef ref = reference(value);
            if (ref.bridge != this) throw new LuaError("Java reference belongs to another VM");
            return ref;
        }

        LuaTable extension(Object object) {
            LuaTable table = extensions.get(object);
            if (table == null) {
                table = new LuaTable();
                extensions.put(object, table);
            }
            return table;
        }

        void clear() {
            callbacks.clear();
            extensions.clear();
        }
    }

    /** Retirement may close these maps from outside the VM's execution lock. */
    private static final class WeakIdentityMap<V> {
        private final ReferenceQueue<Object> queue = new ReferenceQueue<>();
        private final Map<IdentityKey, V> entries = new HashMap<>();
        private boolean closed;

        synchronized V get(Object object) {
            drain();
            return entries.get(new IdentityKey(object, null));
        }

        synchronized void put(Object object, V value) {
            if (closed) return;
            drain();
            entries.put(new IdentityKey(object, queue), value);
        }

        synchronized void clear() {
            closed = true;
            entries.clear();
            drain();
        }

        private void drain() {
            IdentityKey key;
            while ((key = (IdentityKey) queue.poll()) != null) entries.remove(key);
        }
    }

    private static final class IdentityKey extends WeakReference<Object> {
        private final int hash;
        IdentityKey(Object object, ReferenceQueue<Object> queue) {
            super(object, queue);
            hash = System.identityHashCode(object);
        }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) {
            if (other == this) return true;
            if (!(other instanceof IdentityKey)) return false;
            Object object = get();
            return object != null && object == ((IdentityKey) other).get();
        }
    }
}
