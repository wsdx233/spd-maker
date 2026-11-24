package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.stones.StoneOfIntuition;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.item.ItemSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The native intuition UI uses Class as identity; registered candidates need a separate ID list. */
public final class RegisteredIntuition {
    private static final int PAGE = 5;
    private RegisteredIntuition() { }

    public static boolean registered(Item item) {
        return item instanceof RegisteredPotion || item instanceof RegisteredScroll;
    }

    public static boolean selectable(Item item) {
        String id = ContentBundles.id(item);
        return id != null && ModRuntime.itemSpec(id) != null && !item.isIdentified();
    }

    public static void guess(Hero hero, StoneOfIntuition stone, Item item, boolean anonymous, Consumer<Boolean> consume) {
        String id = ContentBundles.id(item);
        ItemSpec definition = id == null ? null : ModRuntime.itemSpec(id);
        if (definition == null) return;
        List<String> choices = new ArrayList<>();
        for (String candidate : ModRuntime.itemSpecs().keySet()) {
            if (ModRuntime.itemSpec(candidate).kind != definition.kind) continue;
            Item probe = ContentBundles.newItem(candidate);
            if (registered(probe) && !probe.isIdentified()) choices.add(candidate);
        }
        choices.sort(String::compareTo);
        if (!choices.isEmpty()) page(hero, stone, item, anonymous, choices, 0, consume);
    }

    private static void page(Hero hero, StoneOfIntuition stone, Item item, boolean anonymous,
                             List<String> choices, int start, Consumer<Boolean> consume) {
        if (!ItemRoomConfirmations.owned(hero, item) || !selectable(item)) return;
        int limit = Math.min(choices.size(), start + PAGE);
        List<String> labels = new ArrayList<>();
        for (int i = start; i < limit; i++) {
            String id = choices.get(i);
            String key = id + ".name";
            String name = ModRuntime.text(key, Messages.lang().code());
            labels.add(Messages.titleCase(key.equals(name) ? id : name));
        }
        if (limit < choices.size()) labels.add(Messages.get(com.shatteredpixel.shatteredpixeldungeon.windows.WndGameInProgress.class, "continue"));
        ConsumableUse.options(hero, stone, anonymous, Messages.titleCase(item.name()),
                Messages.get("items.stones.stoneofintuition$wndguess.text"), labels.toArray(new String[0]), choice -> {
                    if (!ItemRoomConfirmations.owned(hero, item) || !selectable(item)) return;
                    if (start + choice >= limit) page(hero, stone, item, anonymous, choices, limit, consume);
                    else consume.accept(choices.get(start + choice).equals(ContentBundles.id(item)));
                });
    }
}
