package dev.spdmaker.api.runtime;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Recent mod diagnostics, shared by the in-game log and developer tools. */
public final class ModDiagnostics {
    private static final int CAPACITY = 256;
    private static final ArrayDeque<Entry> entries = new ArrayDeque<>(CAPACITY);
    private static long nextSequence;

    private ModDiagnostics() { }

    public static synchronized void info(String text) { add(text, "", true); }

    public static synchronized void warning(String text) { add("Warning: " + text, "", false); }

    public static synchronized void error(String context, Throwable error) {
        String message = error.getMessage();
        add("Error: " + context + " — " + (message == null ? error.getClass().getSimpleName() : message),
                stackTrace(error), false);
    }

    public static String stackTrace(Throwable error) {
        StringWriter result = new StringWriter();
        error.printStackTrace(new PrintWriter(result));
        return result.toString();
    }

    private static void add(String text, String trace, boolean stdout) {
        // Errors in frame callbacks can repeat every frame; retain a single copy until cleared or evicted.
        if (!stdout) for (Entry entry : entries) {
            if (entry.message.equals(text) && entry.stacktrace.equals(trace)) return;
        }
        if (entries.size() == CAPACITY) entries.removeFirst();
        entries.addLast(new Entry(++nextSequence, text, trace));
        PrintWriter terminal = new PrintWriter(stdout ? System.out : System.err, true);
        terminal.println("[SPD Mod] " + text);
        if (!trace.isEmpty()) terminal.println(trace);
    }

    public static synchronized List<Entry> since(long sequence) {
        List<Entry> result = new ArrayList<>(entries.size());
        for (Entry entry : entries) if (entry.sequence > sequence) result.add(entry);
        return result;
    }

    public static synchronized void clear() { entries.clear(); }

    public static final class Entry {
        public final long sequence;
        public final String message;
        public final String stacktrace;

        private Entry(long sequence, String message, String stacktrace) {
            this.sequence = sequence;
            this.message = message;
            this.stacktrace = stacktrace;
        }
    }
}
