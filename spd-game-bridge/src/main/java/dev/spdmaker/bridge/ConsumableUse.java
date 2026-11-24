package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.world.ActionContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.function.Consumer;

/** Native inventory guards and display-only mirror metadata shared by consumable proxies. */
final class ConsumableUse {
    private ConsumableUse() { }

    static boolean held(Hero hero, Item item) {
        return ItemRoomConfirmations.owned(hero, item) && hero.belongings.backpack.contains(item);
    }

    static boolean forward(ItemContent content, Item item, Hero hero, String action) {
        if (!content.mirrored()) return false;
        if (MirrorBundles.active() == null && NativePlay.active()) NativePlay.useItem(item, hero, action);
        return true;
    }

    static void effect(ItemContent content, Hero hero, Item item, ItemSpec.Effect callback) {
        if (callback == null) return;
        ActionContext ctx = content.context(hero);
        if (ctx != null) run(() -> callback.run(ctx, ctx.hero(), GameWorld.item(item)));
    }

    static void run(Runnable callback) {
        try { callback.run(); }
        catch (RuntimeException ex) { ShatteredPixelDungeon.reportException(ex); }
    }

    static int total(int unit, int quantity) {
        return (int) Math.min(Integer.MAX_VALUE, (long) unit * quantity);
    }

    static void discover(String kind, String id) {
        if (Dungeon.hero != null && Dungeon.hero.isAlive() && id != null) ModJournal.discover(kind, id);
    }

    static void options(Hero hero, Item item, String title, String message, String[] choices, Consumer<Integer> selected) {
        options(hero, item, false, title, message, choices, selected);
    }

    static void options(Hero hero, Item item, boolean anonymous, String title, String message, String[] choices,
                        Consumer<Integer> selected) {
        Consumer<Integer> guarded = choice -> {
            if (choice != null && choice >= 0 && choice < choices.length
                    && (anonymous ? Dungeon.hero == hero && hero.isAlive() : held(hero, item))) {
                item.setCurrent(hero);
                selected.accept(choice);
            }
        };
        if (Authority.active()) ItemRoomConfirmations.options(hero, anonymous ? null : item, title, message, choices, guarded);
        else GameScene.show(new WndOptions(new ItemSprite(item), title, message, choices) {
            @Override protected void onSelect(int index) { guarded.accept(index); }
        });
    }

    static final class Presentation {
        private static final String ACTIONS = "spd_bridge.item_actions";
        private static final String DEFAULT = "spd_bridge.item_default";
        private static final String KNOWN = "spd_bridge.item_known";
        private static final String TARGETING = "spd_bridge.item_targeting";

        final String defaultAction;
        final boolean known;
        final String[] actions;

        private Presentation(Bundle bundle) {
            String action = bundle.getString(DEFAULT);
            defaultAction = action.isEmpty() ? null : action;
            known = bundle.getBoolean(KNOWN);
            actions = bundle.contains(ACTIONS) ? bundle.getStringArray(ACTIONS) : new String[0];
        }

        ArrayList<String> actions() { return new ArrayList<>(Arrays.asList(actions)); }

        static void store(Item item, Bundle bundle) {
            if (!MirrorBundles.capturing()) return;
            bundle.put(ACTIONS, item.actions(Dungeon.hero).toArray(new String[0]));
            if (item.defaultAction() != null) bundle.put(DEFAULT, item.defaultAction());
            bundle.put(KNOWN, item.isIdentified());
            bundle.put(TARGETING, item.usesTargeting);
        }

        static Presentation restore(Item item, Bundle bundle) {
            if (MirrorBundles.active() == null) return null;
            item.usesTargeting = bundle.getBoolean(TARGETING);
            return new Presentation(bundle);
        }
    }
}
