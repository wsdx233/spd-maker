package dev.spdmaker.instrumentation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.tree.MethodNode;

/** Pinned-game method IDs. Zero is reserved by the dispatcher. */
final class UniversalMethodIndex {
    static final String RESOURCE = "dev/spdmaker/lua/universal-methods.tsv";
    private static final int CAPACITY = 1 << 20;

    private UniversalMethodIndex() { }

    static Map<String, List<Entry>> assign(List<Entry> methods) {
        methods.sort(Comparator.comparing((Entry entry) -> entry.owner)
                .thenComparing(entry -> entry.method.name).thenComparing(entry -> entry.method.desc));
        if (methods.size() >= CAPACITY) throw new IllegalStateException("Universal dispatcher capacity exceeded");
        Map<String, List<Entry>> byOwner = new LinkedHashMap<>();
        for (int i = 0; i < methods.size(); i++) {
            Entry entry = methods.get(i);
            entry.id = i + 1;
            byOwner.computeIfAbsent(entry.owner, unused -> new ArrayList<>()).add(entry);
        }
        return byOwner;
    }

    static final class Entry {
        final String owner;
        final MethodNode method;
        int id;

        Entry(String owner, MethodNode method) {
            this.owner = owner;
            this.method = method;
        }

        void appendTo(StringBuilder index) {
            index.append(id).append('\t').append(owner).append('\t').append(method.name)
                    .append('\t').append(method.desc).append('\n');
        }
    }
}
