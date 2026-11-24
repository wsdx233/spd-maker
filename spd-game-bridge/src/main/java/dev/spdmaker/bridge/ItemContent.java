package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.SpriteRegistry;
import dev.spdmaker.api.item.ItemSpec;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.ItemHandle;
import dev.spdmaker.api.world.Targeting;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** Shared durable identity, callback context and presentation for fixed item subclasses. */
final class ItemContent {
    private final String kind;
    private final ContentScriptState state = new ContentScriptState();
    private String id;
    private Item owner;
    private Bundle unbound;
    private boolean remote;
    private String roomName, roomDescription;

    ItemContent(String kind) { this.kind = kind; }

    void bind(Item item, String id, int fallbackImage) {
        this.id = Names.isQualifiedId(id) ? id : null;
        owner = item;
        item.image = fallbackImage;
        if (definition() != null) {
            SpriteRegistry.ItemImage image = ModRuntime.sprites().item(id);
            if (image != null) item.image = image.imageId;
        }
    }

    private ItemSpec definition() {
        if (remote || id == null) return null;
        ItemSpec spec = ModRuntime.itemSpec(id);
        return spec != null && spec.kind.name().equalsIgnoreCase(kind) ? spec : null;
    }

    <T extends ItemSpec> T spec(Class<T> type) {
        ItemSpec spec = definition();
        return type.isInstance(spec) ? type.cast(spec) : null;
    }

    String id() { return id; }
    ModState state() { return remote ? null : state; }
    boolean mirrored() { return remote || MirrorBundles.active() != null || !Authority.active() && NativePlay.active(); }

    void restore(Item item, Bundle bundle, int fallbackImage) {
        remote = MirrorBundles.active() != null;
        bind(item, ContentBundles.readId(bundle), fallbackImage);
        if (remote) {
            unbound = null;
            roomName = bundle.getString(ContentBundles.ROOM_NAME);
            roomDescription = bundle.getString(ContentBundles.ROOM_DESCRIPTION);
        } else {
            roomName = roomDescription = null;
            unbound = definition() == null ? bundle : null;
            state.restore(bundle);
        }
    }

    void store(Item item, Bundle bundle) {
        state.store(bundle);
        ContentBundles.store(bundle, kind, id, unbound);
        if (id != null && MirrorBundles.capturing()) ContentBundles.roomPresentation(bundle, item.name(), item.desc());
    }

    boolean similar(Item other) {
        if (owner == other && owner != null) return true;
        if (owner == null || other == null || unbound != null || other.getClass() != owner.getClass()
                || id == null || !Objects.equals(id, ContentBundles.id(other))
                || owner.trueLevel() != other.trueLevel() || owner.cursed != other.cursed
                || owner.cursedKnown != other.cursedKnown || owner.levelKnown != other.levelKnown) return false;
        ModState otherState = ((ContentBundles.Content) other).state();
        if (otherState == null) return state.keys().isEmpty();
        if (!state.keys().equals(otherState.keys())) return false;
        for (String key : state.keys()) if (!Objects.equals(state.get(key), otherState.get(key))) return false;
        return true;
    }

    String name(String fallback) {
        if (remote && roomName != null && !roomName.isEmpty()) return roomName;
        if (id == null) return fallback;
        return definition() == null ? id : text(".name", id);
    }

    String desc(String fallback) {
        if (remote && roomDescription != null && !roomDescription.isEmpty()) return roomDescription;
        return id == null || definition() == null ? fallback : text(".desc", fallback);
    }

    String actionName(String action) {
        return definition() == null ? action : text(".action." + action.toLowerCase(java.util.Locale.ROOT), action);
    }

    private String text(String suffix, String fallback) {
        String key = id + suffix;
        String translated = ModRuntime.text(key, Messages.lang().code());
        return key.equals(translated) ? fallback : translated;
    }

    ActionContext context(Hero hero) { return context(hero, hero); }

    ActionContext context(Char actor, Hero hero) {
        if (mirrored() || definition() == null || Dungeon.level == null || hero != null && hero != Dungeon.hero) return null;
        return GameWorld.context(id.substring(0, id.indexOf(':')), actor, state);
    }

    void target(Hero hero, String prompt, BiConsumer<ActionContext, Object> callback) {
        ItemSpec spec = definition();
        if (spec != null) target(hero, spec.targeting, spec.itemFilter, prompt, callback);
    }

    void target(Hero hero, Targeting targeting, Predicate<ItemHandle> filter, String prompt,
                BiConsumer<ActionContext, Object> callback) {
        ActionContext ctx = context(hero);
        if (ctx == null || hero == null || !hero.isAlive()) return;
        switch (targeting) {
            case NONE: callback.accept(ctx, null); break;
            case SELF: callback.accept(ctx, ctx.hero()); break;
            case CELL: ctx.world().chooseCell(prompt, cell -> callback.accept(ctx, cell)); break;
            case ITEM: ctx.world().chooseItem(prompt, filter == null ? item -> true : filter,
                    item -> callback.accept(ctx, item)); break;
            default: throw new AssertionError(targeting);
        }
    }
}
