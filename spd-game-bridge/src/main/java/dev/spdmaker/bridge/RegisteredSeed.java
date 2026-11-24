package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.plants.Plant;
import com.watabou.utils.Bundle;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.level.PlantSpec;

public final class RegisteredSeed extends Plant.Seed implements ContentBundles.Content {
    private final FeatureContent content;

    public RegisteredSeed() { this(null); }
    public RegisteredSeed(String id) {
        content = new FeatureContent("seed", id);
        configure();
    }

    public PlantSpec spec() { return content.id == null || content.remote ? null : ModRuntime.plant(content.id); }
    @Override public String contentId() { return content.id; }
    @Override public ModState state() { return content.exposedState(); }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(bundle);
        content.present(bundle, name(), desc(), null);
        if (MirrorBundles.capturing()) {
            bundle.put(MirrorMapArt.FRAME, RoomEffects.vanillaItemImage(image) ? image : ItemSpriteSheet.SEED_HOLDER);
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
        image = spec == null || spec.seedImage < 0
                ? com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.SEED_HOLDER : spec.seedImage;
        if (spec != null && spec.seedTexture != null) {
            dev.spdmaker.api.SpriteRegistry.ItemImage art = ModRuntime.sprites().item(contentId());
            if (art != null) image = art.imageId;
        }
    }

    @Override public Plant couch(int pos, com.shatteredpixel.shatteredpixeldungeon.levels.Level level) {
        if (level != null && level.heroFOV != null && level.heroFOV[pos]) {
            com.watabou.noosa.audio.Sample.INSTANCE.play(com.shatteredpixel.shatteredpixeldungeon.Assets.Sounds.PLANT);
        }
        RegisteredPlant plant = new RegisteredPlant(contentId());
        plant.pos = pos;
        return plant;
    }

    @Override public boolean isSimilar(com.shatteredpixel.shatteredpixeldungeon.items.Item item) {
        return item == this || item instanceof RegisteredSeed && contentId() != null
                && contentId().equals(((RegisteredSeed) item).contentId());
    }

    @Override public String name() {
        return content.name(spec() == null || spec().name == null ? null : spec().name + " seed");
    }
    @Override public String desc() { return content.description(spec() == null ? null : spec().description); }
}
