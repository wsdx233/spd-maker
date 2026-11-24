package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.level.TrapSpec;

public final class RegisteredTrap extends Trap implements ContentBundles.Content {
    private final FeatureContent content;

    public RegisteredTrap() { this(null); }
    public RegisteredTrap(String id) {
        content = new FeatureContent("trap", id);
        configure();
        visible = !canBeHidden;
    }

    public TrapSpec spec() { return content.id == null || content.remote ? null : ModRuntime.trap(content.id); }
    String roomTexture() { return content.roomTexture; }
    boolean remote() { return content.remote; }
    @Override public String contentId() { return content.id; }
    @Override public ModState state() { return content.exposedState(); }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(bundle);
        if (MirrorBundles.capturing()) {
            TrapSpec spec = spec();
            content.present(bundle, name(), desc(), spec == null ? null : spec.texture);
            bundle.put(MirrorMapArt.FRAME, color);
            bundle.put(MirrorMapArt.SHAPE, shape);
        }
    }

    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content.restore(bundle);
        if (content.remote) {
            color = bundle.getInt(MirrorMapArt.FRAME);
            shape = bundle.getInt(MirrorMapArt.SHAPE);
        } else configure();
    }

    private void configure() {
        TrapSpec spec = spec();
        if (spec == null) return;
        color = spec.color;
        shape = spec.shape;
        canBeHidden = !spec.visible;
        canBeSearched = spec.searchable;
    }

    @Override public void activate() {
        TrapSpec spec = spec();
        if (spec == null || spec.onTrigger == null) return;
        Char actor = Actor.findChar(pos);
        ActionContext ctx = content.context(actor);
        if (ctx != null) ConsumableUse.run(() -> spec.onTrigger.run(ctx, pos, GameWorld.actor(actor)));
    }

    @Override public String name() { return content.name(spec() == null ? null : spec().name); }
    @Override public String desc() { return content.description(spec() == null ? null : spec().description); }
}
