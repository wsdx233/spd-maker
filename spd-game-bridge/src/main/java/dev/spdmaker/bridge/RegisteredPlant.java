package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.level.PlantSpec;

public final class RegisteredPlant extends Plant implements ContentBundles.Content {
    private final FeatureContent content;

    public RegisteredPlant() { this(null); }
    public RegisteredPlant(String id) {
        content = new FeatureContent("plant", id);
        configure();
    }

    public PlantSpec spec() { return content.id == null || content.remote ? null : ModRuntime.plant(content.id); }
    String roomTexture() { return content.roomTexture; }
    boolean remote() { return content.remote; }
    @Override public String contentId() { return content.id; }
    @Override public ModState state() { return content.exposedState(); }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(bundle);
        if (MirrorBundles.capturing()) {
            PlantSpec spec = spec();
            content.present(bundle, name(), desc(), spec == null ? null : spec.plantTexture);
            bundle.put(MirrorMapArt.FRAME, image);
        }
    }

    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content.restore(bundle);
        if (content.remote) image = bundle.getInt(MirrorMapArt.FRAME);
        else configure();
    }

    private void configure() {
        PlantSpec spec = spec();
        image = spec == null ? 0 : spec.image;
        seedClass = spec == null ? null : RegisteredSeed.class;
    }

    @Override public void activate(com.shatteredpixel.shatteredpixeldungeon.actors.Char actor) {
        PlantSpec spec = spec();
        if (spec == null || spec.onTrigger == null) return;
        dev.spdmaker.api.world.ActionContext ctx = content.context(actor);
        if (ctx != null) ConsumableUse.run(() -> spec.onTrigger.run(ctx, pos, GameWorld.actor(actor)));
    }

    @Override public String name() { return content.name(spec() == null ? null : spec().name); }
    @Override public String desc() { return content.description(spec() == null ? null : spec().description); }
}
