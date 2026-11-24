package dev.spdmaker.api;

import java.util.regex.Pattern;

public final class Names {
    private static final Pattern MOD = Pattern.compile("[a-z][a-z0-9_-]*");
    private static final Pattern ENTRY = Pattern.compile("[a-z][a-z0-9_.-]*");
    private Names() { }

    public static boolean isModId(String id) {
        return id != null && MOD.matcher(id).matches();
    }

    public static boolean isContentKey(String id) {
        return id != null && ENTRY.matcher(id).matches();
    }

    public static boolean isQualifiedId(String id) {
        if (id == null) return false;
        int separator = id.indexOf(':');
        return separator > 0 && isModId(id.substring(0, separator)) && isContentKey(id.substring(separator + 1));
    }

    public static boolean isResourcePath(String path) {
        if (path == null || path.isEmpty() || path.indexOf(':') >= 0 || path.indexOf('\\') >= 0) return false;
        for (int i = 0; i < path.length(); i++) {
            if (Character.isISOControl(path.charAt(i))) return false;
        }
        for (String part : path.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        }
        return true;
    }
}
