package dev.spdmaker.mp.server;

/** One owner-lane mirror delta. Never encoded as a network packet. */
public final class LocalMirror {
    public final int revision, baseRevision, depth, branch;
    private Object[] sections;

    LocalMirror(int revision, int baseRevision, int depth, int branch, Object[] sections) {
        this.revision = revision;
        this.baseRevision = baseRevision;
        this.depth = depth;
        this.branch = branch;
        this.sections = sections;
    }

    /** Transfers the detached binary sections and references to immutable text to the sole receiver. */
    public Object[] takeSections() {
        Object[] received = sections;
        sections = null;
        return received;
    }

    /** Immutable JSON plus its exact charge, equivalent to the former UTF-8 byte array length. */
    public static final class Text {
        public final String value;
        public final long utf8Bytes;

        Text(String text) {
            long bytes = 0;
            StringBuilder repaired = null;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c < 0x80) bytes++;
                else if (c < 0x800) bytes += 2;
                else if (!Character.isSurrogate(c)) bytes += 3;
                else if (Character.isHighSurrogate(c) && i + 1 < text.length()
                        && Character.isLowSurrogate(text.charAt(i + 1))) {
                    bytes += 4;
                    i++;
                } else {
                    // Match String.getBytes(UTF_8)'s replacement for an isolated surrogate.
                    if (repaired == null) repaired = new StringBuilder(text);
                    repaired.setCharAt(i, '?');
                    bytes++;
                }
            }
            this.value = repaired == null ? text : repaired.toString();
            this.utf8Bytes = bytes;
        }
    }
}
