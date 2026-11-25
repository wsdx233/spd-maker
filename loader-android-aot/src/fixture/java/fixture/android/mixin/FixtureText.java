package fixture.android.mixin;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** An ordinary helper deliberately located in the Mixin config's package. */
public final class FixtureText {
    private FixtureText() { }

    public static String caption() {
        try (InputStream input = FixtureText.class.getResourceAsStream("/fixture/tier3-caption.txt")) {
            if (input == null) throw new IllegalStateException("Missing Tier 3 classpath resource");
            byte[] contents = new byte[64];
            int size = 0;
            int count;
            while (size < contents.length && (count = input.read(contents, size, contents.length - size)) != -1) size += count;
            return new String(contents, 0, size, StandardCharsets.UTF_8).trim();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
}
