package dev.spdmaker.api;

import org.junit.Test;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class TitleMenuTest {
    @Test public void patchesEarlyDeclarationsAndProtectsGameEntry() {
        AtomicInteger attempts = new AtomicInteger();
        ModContext editor = ModRuntime.prepareMod("alpha", ctx -> {
            ctx.titleMenu().hide("vanilla:play");
            ctx.titleMenu().replace("vanilla:play", TitleMenuItemSpec.builder("play", () -> fail("Play replaced"))
                    .label("Adventure").section(TitleMenuItemSpec.Section.CORNER).enabledWhen(() -> false).build());
            ctx.titleMenu().hide("spd_bridge:mods");
            ctx.titleMenu().hide("vanilla:support");
            ctx.titleMenu().modify("zeta:entry", b -> b.label("Patched").icon(TitleMenuItemSpec.Icon.png("patched.png")));
            ctx.titleMenu().add(TitleMenuItemSpec.builder("entry", () -> { }).before("zeta:entry").build());
        }, path -> null);
        ModContext mod = ModRuntime.prepareMod("zeta", ctx -> ctx.titleMenu().add(TitleMenuItemSpec.builder("entry", () -> { })
                .label("Original").priority(20).build()), path -> null);
        List<TitleMenuItemSpec> menu = TitleMenu.resolve(List.of(
                TitleMenuItemSpec.builder("vanilla:play", attempts::incrementAndGet).section(TitleMenuItemSpec.Section.PRIMARY).build(),
                TitleMenuItemSpec.builder("vanilla:support", () -> { }).build(),
                TitleMenuItemSpec.builder("spd_bridge:mods", () -> { }).build()), List.of(editor.titleMenu, mod.titleMenu));
        assertEquals("vanilla:play", menu.get(0).id);
        assertEquals("Adventure", menu.get(0).label.get());
        assertNull(menu.get(0).enabledWhen);
        menu.get(0).onClick.run();
        assertEquals(1, attempts.get());
        assertFalse(menu.stream().anyMatch(item -> item.id.equals("vanilla:support")));
        assertTrue(menu.stream().anyMatch(item -> item.id.equals("spd_bridge:mods")));
        TitleMenuItemSpec patched = menu.stream().filter(item -> item.id.equals("zeta:entry")).findFirst().orElseThrow();
        assertEquals("Patched", patched.label.get());
        assertEquals("alpha", patched.iconOwner);
        assertEquals("alpha:entry", menu.get(menu.indexOf(patched) - 1).id);
        assertThrows(IllegalStateException.class, () -> mod.titleMenu.hide("alpha:entry"));
    }
}
