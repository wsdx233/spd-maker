package dev.spdmaker.api.runtime;

import dev.spdmaker.api.Names;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.json.JSONException;
import org.json.JSONObject;

/** Dependency resolution shared by the Java, Lua and platform loaders. */
public final class ModDependencies {
    private ModDependencies() { }

    public static Map<String, String> read(JSONObject manifest) throws JSONException, IOException {
        if (!manifest.has("depends")) return Collections.emptyMap();
        JSONObject dependencies = manifest.getJSONObject("depends");
        Map<String, String> result = new TreeMap<>();
        for (Iterator<String> keys = dependencies.keys(); keys.hasNext();) {
            String id = keys.next();
            Object constraint = dependencies.get(id);
            if (!Names.isModId(id) || !(constraint instanceof String)
                    || !((String) constraint).matches("(?:\\*|=?[A-Za-z0-9][A-Za-z0-9._+-]*(?:\\.\\*)?)")) {
                throw new IOException("Invalid dependency: " + id);
            }
            result.put(id, (String) constraint);
        }
        return Collections.unmodifiableMap(result);
    }

    public interface Entry {
        String version();
        Map<String, String> dependencies();
    }

    public static boolean matches(String version, String constraint) {
        if (version == null) return false;
        if ("*".equals(constraint)) return true;
        if (constraint.startsWith("=")) constraint = constraint.substring(1);
        if (constraint.endsWith(".*")) {
            return version.startsWith(constraint.substring(0, constraint.length() - 1));
        }
        return version.equals(constraint);
    }

    public static void check(String id, Map<String, String> dependencies, Map<String, String> available) throws IOException {
        for (Map.Entry<String, String> dependency : dependencies.entrySet()) {
            String installed = available.get(dependency.getKey());
            if (!matches(installed, dependency.getValue())) {
                throw new IOException(id + " requires " + dependency.getKey() + ' ' + dependency.getValue()
                        + (installed == null ? " (not active)" : " (found " + installed + ')'));
            }
        }
    }

    /** Dependency-first order, with deterministic independent ordering and isolated diagnostics. */
    public static Order order(Map<String, ? extends Entry> entries, Map<String, String> external) {
        List<String> ready = new ArrayList<>();
        Map<String, IOException> errors = new TreeMap<>();
        Set<String> visiting = new HashSet<>();
        Map<String, String> available = new TreeMap<>(external);
        entries.forEach((id, entry) -> available.put(id, entry.version()));
        Set<String> sorted = new HashSet<>();
        for (String id : new TreeMap<>(entries).keySet()) {
            visit(id, entries, available, sorted, visiting, ready, errors);
        }
        return new Order(ready, errors);
    }

    private static boolean visit(String id, Map<String, ? extends Entry> entries, Map<String, String> available,
                                 Set<String> sorted, Set<String> visiting, List<String> ready,
                                 Map<String, IOException> errors) {
        if (sorted.contains(id)) return true;
        if (errors.containsKey(id)) return false;
        if (!visiting.add(id)) {
            errors.put(id, new IOException("Dependency cycle involving " + id));
            return false;
        }
        try {
            Map<String, String> dependencies = entries.get(id).dependencies();
            check(id, dependencies, available);
            for (String dependency : new TreeMap<>(dependencies).keySet()) {
                if (entries.containsKey(dependency) && !visit(dependency, entries, available, sorted, visiting, ready, errors)) {
                    throw new IOException(id + " has an invalid dependency: " + dependency, errors.get(dependency));
                }
            }
            sorted.add(id);
            ready.add(id);
            return true;
        } catch (IOException error) {
            errors.putIfAbsent(id, error);
            return false;
        } finally {
            visiting.remove(id);
        }
    }

    public static final class Order {
        public final List<String> ids;
        public final Map<String, IOException> errors;
        private Order(List<String> ids, Map<String, IOException> errors) {
            this.ids = Collections.unmodifiableList(ids);
            this.errors = Collections.unmodifiableMap(errors);
        }
    }
}
