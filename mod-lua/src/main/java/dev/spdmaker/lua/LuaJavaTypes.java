// Keep this decoder independent of the game class loader until a callback needs it.
package dev.spdmaker.lua;

import java.util.ArrayList;
import java.util.List;

/** JVM descriptor decoding without MethodType (unavailable on API 21). */
final class LuaJavaTypes {
    final String descriptor;
    final Class<?>[] parameters;
    final Class<?> result;

    LuaJavaTypes(String descriptor, ClassLoader loader) throws ClassNotFoundException {
        this.descriptor = descriptor;
        int i = 1;
        List<Class<?>> types = new ArrayList<>();
        while (descriptor.charAt(i) != ')') {
            int end = i;
            while (descriptor.charAt(end) == '[') end++;
            end = descriptor.charAt(end) == 'L' ? descriptor.indexOf(';', end) + 1 : end + 1;
            types.add(type(descriptor.substring(i, end), loader));
            i = end;
        }
        parameters = types.toArray(new Class<?>[0]);
        result = type(descriptor.substring(i + 1), loader);
    }

    private static Class<?> type(String descriptor, ClassLoader loader) throws ClassNotFoundException {
        switch (descriptor.charAt(0)) {
            case 'V': return void.class;
            case 'Z': return boolean.class;
            case 'B': return byte.class;
            case 'C': return char.class;
            case 'S': return short.class;
            case 'I': return int.class;
            case 'J': return long.class;
            case 'F': return float.class;
            case 'D': return double.class;
            case '[': return Class.forName(descriptor.replace('/', '.'), false, loader);
            case 'L': return Class.forName(descriptor.substring(1, descriptor.length() - 1).replace('/', '.'), false, loader);
            default: throw new IllegalArgumentException("Not a JVM type: " + descriptor);
        }
    }
}
