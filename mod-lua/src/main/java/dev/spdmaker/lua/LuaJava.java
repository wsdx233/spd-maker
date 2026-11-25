package dev.spdmaker.lua;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.squiddev.cobalt.LuaBoolean;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaNumber;
import org.squiddev.cobalt.LuaString;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaUserdata;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.Varargs;
import org.squiddev.cobalt.function.RegisteredFunction;

import static org.squiddev.cobalt.Constants.NIL;
import static org.squiddev.cobalt.ValueFactory.userdataOf;
import static org.squiddev.cobalt.ValueFactory.valueOf;

/** Opt-in reflection with the same Java access as trusted local mods. */
final class LuaJava {
    private static final Object INCOMPATIBLE = new Object();
    private LuaJava() { }

    static LuaTable library() {
        LuaTable api = new LuaTable();
        bind(api, "find_class", 1, args -> {
            String name = args.first().checkString();
            return userdataOf(new Target(Class.forName(name, false, LuaMods.gameLoader()), null));
        });
        bind(api, "get_field", 2, args -> {
            Target target = target(args.first());
            Field field = field(target, args.arg(2).checkString());
            return value(field.get(target.object));
        });
        bind(api, "set_field", 3, args -> {
            Target target = target(args.first());
            Field field = field(target, args.arg(2).checkString());
            Object next = as(args.arg(3), field.getType());
            if (next == INCOMPATIBLE) throw new LuaError("Field value does not match " + field.getType().getSimpleName());
            field.set(target.object, next);
            return NIL;
        });
        bind(api, "call", 2, args -> {
            Target target = target(args.first());
            String name = args.arg(2).checkString();
            Varargs arguments = args.subargs(3);
            Match<Method> selected = null;
            for (Class<?> type = target.type; type != null; type = type.getSuperclass()) {
                selected = select(target, name, arguments, selected, type.getDeclaredMethods());
            }
            // Include inherited public interface methods, including defaults.
            selected = select(target, name, arguments, selected, target.type.getMethods());
            if (selected == null) throw new LuaError("No matching Java method: " + name);
            if (selected.ambiguous) throw new LuaError("Ambiguous Java overload: " + name);
            Method method = selected.member;
            if (target.object != null && Modifier.isPublic(method.getModifiers())
                    && !Modifier.isPublic(method.getDeclaringClass().getModifiers())) {
                // JDK collection factories often return non-public implementation classes.
                Method declaration = publicDeclaration(target.type, name, selected.parameters);
                if (declaration != null) method = declaration;
            }
            method.setAccessible(true);
            return value(method.invoke(target.object, selected.values));
        });
        bind(api, "new_instance", 1, args -> {
            Target target = target(args.first());
            if (target.object != null) throw new LuaError("Expected a Java class from find_class");
            Varargs arguments = args.subargs(2);
            Match<Constructor<?>> selected = null;
            for (Constructor<?> constructor : target.type.getDeclaredConstructors()) {
                selected = match(arguments, selected, constructor, constructor.getParameterTypes());
            }
            if (selected == null) throw new LuaError("No matching Java constructor");
            if (selected.ambiguous) throw new LuaError("Ambiguous Java constructor");
            selected.member.setAccessible(true);
            return userdataOf(selected.member.newInstance(selected.values));
        });
        return api;
    }

    private static Match<Method> select(Target target, String name, Varargs args, Match<Method> selected, Method[] methods) {
        for (Method method : methods) {
            if (method.isBridge() || method.isSynthetic() || !method.getName().equals(name)
                    || (target.object == null) != Modifier.isStatic(method.getModifiers())) continue;
            selected = match(args, selected, method, method.getParameterTypes());
        }
        return selected;
    }

    private static Method publicDeclaration(Class<?> type, String name, Class<?>[] parameters) {
        if (Modifier.isPublic(type.getModifiers())) {
            try {
                Method method = type.getMethod(name, parameters);
                if (Modifier.isPublic(method.getDeclaringClass().getModifiers())) return method;
            } catch (NoSuchMethodException ignored) { /* Try its ancestors. */ }
        }
        for (Class<?> iface : type.getInterfaces()) {
            Method method = publicDeclaration(iface, name, parameters);
            if (method != null) return method;
        }
        Class<?> parent = type.getSuperclass();
        return parent == null ? null : publicDeclaration(parent, name, parameters);
    }

    private static Field field(Target target, String name) throws ReflectiveOperationException, LuaError {
        Field field = declaredField(target.type, name);
        if ((target.object == null) != Modifier.isStatic(field.getModifiers())) {
            throw new LuaError("Expected a matching static or instance Java field: " + name);
        }
        field.setAccessible(true);
        return field;
    }

    private static Field declaredField(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try { return current.getDeclaredField(name); }
            catch (NoSuchFieldException ignored) { /* Look for inherited fields. */ }
        }
        return type.getField(name); // Public interface constants.
    }

    private static Target target(LuaValue value) throws LuaError {
        Object object = value instanceof LuaUserdata ? ((LuaUserdata) value).userdata() : null;
        if (object == null) throw new LuaError("Expected a Java class or object");
        return object instanceof Target ? (Target) object : new Target(object.getClass(), object);
    }

    private static LuaValue value(Object value) {
        if (value == null) return NIL;
        if (value instanceof Boolean) return valueOf((Boolean) value);
        if (value instanceof Integer || value instanceof Long || value instanceof Double || value instanceof Float
                || value instanceof Short || value instanceof Byte) return valueOf(((Number) value).doubleValue());
        if (value instanceof Character || value instanceof String) return valueOf(value.toString());
        return userdataOf(value);
    }

    private static <T> Match<T> match(Varargs args, Match<T> selected, T member, Class<?>[] types) {
        if (args.count() != types.length || selected != null && Arrays.equals(selected.parameters, types)) return selected;
        Object[] values = new Object[types.length];
        int widening = 0;
        for (int i = 0; i < types.length; i++) {
            LuaValue argument = args.arg(i + 1);
            Object value = as(argument, types[i]);
            if (value == INCOMPATIBLE) return selected;
            values[i] = value;
            // Prefer String over Object/CharSequence, and an int index over a boxed List element.
            if (value != null && (!types[i].isPrimitive() && types[i] != value.getClass()
                    || argument instanceof LuaString && value instanceof Character)) widening++;
        }
        if (selected == null || widening < selected.widening) return new Match<>(member, types, values, widening);
        if (widening == selected.widening) selected.ambiguous = true;
        return selected;
    }

    private static Object as(LuaValue value, Class<?> type) {
        if (value.isNil()) return type.isPrimitive() ? INCOMPATIBLE : null;
        if (value instanceof LuaString) {
            String text = value.toString();
            if (type.isAssignableFrom(String.class)) return text;
            if ((type == char.class || type == Character.class) && text.length() == 1) return text.charAt(0);
            return INCOMPATIBLE;
        }
        if (value instanceof LuaBoolean) {
            return type == boolean.class || type.isAssignableFrom(Boolean.class) ? value.toBoolean() : INCOMPATIBLE;
        }
        if (value instanceof LuaUserdata) {
            Object object = ((LuaUserdata) value).userdata();
            if (object instanceof Target) object = ((Target) object).type;
            return type.isInstance(object) ? object : INCOMPATIBLE;
        }
        if (!(value instanceof LuaNumber)) return INCOMPATIBLE;
        double number = value.toDouble();
        if (!Double.isFinite(number)) return INCOMPATIBLE;
        if (type == double.class || type.isAssignableFrom(Double.class)) return number;
        if ((type == float.class || type == Float.class) && Math.abs(number) <= Float.MAX_VALUE) return (float) number;
        if (number != Math.rint(number)) return INCOMPATIBLE;
        if ((type == int.class || type == Integer.class) && number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE) return (int) number;
        if ((type == long.class || type == Long.class) && Math.abs(number) <= 9_007_199_254_740_991d) return (long) number;
        if ((type == short.class || type == Short.class) && number >= Short.MIN_VALUE && number <= Short.MAX_VALUE) return (short) number;
        if ((type == byte.class || type == Byte.class) && number >= Byte.MIN_VALUE && number <= Byte.MAX_VALUE) return (byte) number;
        return INCOMPATIBLE;
    }

    private interface Operation { LuaValue invoke(Varargs args) throws ReflectiveOperationException, LuaError; }

    private static void bind(LuaTable table, String name, int minimum, Operation operation) {
        table.rawset(name, RegisteredFunction.ofV("java." + name, (vm, args) -> {
            if (!LuaMods.reflection()) throw new LuaError("Enable Java reflection in development settings first");
            if (args.count() < minimum) throw new LuaError("Missing arguments to java." + name);
            try { return operation.invoke(args); }
            catch (InvocationTargetException error) { throw new LuaError(String.valueOf(error.getCause())); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError error) { throw new LuaError(error.toString()); }
        }).create());
    }

    private static final class Match<T> {
        final T member;
        final Class<?>[] parameters;
        final Object[] values;
        final int widening;
        boolean ambiguous;

        Match(T member, Class<?>[] parameters, Object[] values, int widening) {
            this.member = member;
            this.parameters = parameters;
            this.values = values;
            this.widening = widening;
        }
    }

    private static final class Target {
        final Class<?> type;
        final Object object;
        Target(Class<?> type, Object object) { this.type = type; this.object = object; }
    }
}
