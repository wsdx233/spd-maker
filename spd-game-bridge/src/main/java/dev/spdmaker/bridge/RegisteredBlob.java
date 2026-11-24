package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.level.BlobSpec;

public final class RegisteredBlob extends Blob implements ContentBundles.Content {
    public static final String ROOM_COLOR = "spd_bridge.room_blob_color";
    public static final String ROOM_STYLE = "spd_bridge.room_blob_style";
    private int roomColor;
    private String roomStyle;
    private final FeatureContent content;
    private int[] turnSnapshot;

    public RegisteredBlob() { this(null); }
    public RegisteredBlob(String id) {
        content = new FeatureContent("blob", id);
    }

    public BlobSpec spec() { return content.id == null || content.remote ? null : ModRuntime.blob(content.id); }
    @Override public String contentId() { return content.id; }
    @Override public ModState state() { return content.exposedState(); }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        content.store(bundle);
    }

    @Override public void restoreFromBundle(Bundle bundle) {
        super.restoreFromBundle(bundle);
        content.restore(bundle);
    }

    public void writeRoomArt(Bundle bundle) {
        BlobSpec spec = spec();
        content.store(bundle);
        content.present(bundle, spec == null ? null : spec.name, tileDesc(), null);
        bundle.put(ROOM_COLOR, spec == null ? 0xAAAAAA : spec.color);
        bundle.put(ROOM_STYLE, spec == null ? "mist" : spec.particleStyle);
    }

    public static final class RoomArt {
        public final String id, name, description, style;
        public final int color;

        public RoomArt(String id, String name, String description, int color, String style) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.color = color;
            this.style = style;
        }
    }

    public RoomArt roomArt() {
        return new RoomArt(content.id, content.roomName, content.roomDescription, roomColor, roomStyle);
    }

    public boolean matchesRoomArt(RoomArt art) {
        return content.remote && art.color == roomColor && art.style.equals(roomStyle)
                && art.name.equals(content.roomName) && art.description.equals(content.roomDescription);
    }

    public static RegisteredBlob mirror(RoomArt art) {
        RegisteredBlob blob = new RegisteredBlob(art.id);
        blob.content.remote = true;
        blob.content.roomName = art.name;
        blob.content.roomDescription = art.description;
        blob.roomColor = art.color;
        blob.roomStyle = art.style;
        return blob;
    }


    void deferNewActor() {
        if (com.shatteredpixel.shatteredpixeldungeon.actors.Actor.curActorPriority() < actPriority) spend(TICK);
    }

    @Override protected void evolve() {
        BlobSpec spec = spec();
        int decay = spec == null ? 1 : spec.decay;
        for (int cell = 0; cell < cur.length; cell++) {
            off[cell] = Math.max(0, cur[cell] - decay);
            volume += off[cell];
        }
    }

    @Override public boolean act() {
        BlobSpec spec = spec();
        if (volume > 0 && spec != null && spec.onCellTurn != null) {
            if (turnSnapshot == null || turnSnapshot.length != cur.length) turnSnapshot = new int[cur.length];
            int[] before = turnSnapshot;
            System.arraycopy(cur, 0, before, 0, before.length);
            for (int cell = 0; cell < before.length; cell++) {
                if (before[cell] <= 0) continue;
                com.shatteredpixel.shatteredpixeldungeon.actors.Char actor =
                        com.shatteredpixel.shatteredpixeldungeon.actors.Actor.findChar(cell);
                dev.spdmaker.api.world.ActionContext ctx = content.context(actor);
                final int at = cell;
                if (ctx != null) ConsumableUse.run(() -> spec.onCellTurn.run(ctx, at, before[at], GameWorld.actor(actor)));
            }
        }
        return super.act();
    }

    @Override public void use(com.shatteredpixel.shatteredpixeldungeon.effects.BlobEmitter emitter) {
        super.use(emitter);
        BlobSpec spec = spec();
        if (!content.remote && spec == null) return;
        String style = content.remote ? roomStyle : spec.particleStyle;
        int color = content.remote ? roomColor : spec.color;
        boolean spark = "spark".equals(style);
        boolean smoke = "smoke".equals(style);
        emitter.pour(new com.watabou.noosa.particles.Emitter.Factory() {
            @Override public void emit(com.watabou.noosa.particles.Emitter source, int index, float x, float y) {
                com.watabou.noosa.particles.PixelParticle particle =
                        (com.watabou.noosa.particles.PixelParticle) source.recycle(com.watabou.noosa.particles.PixelParticle.class);
                particle.reset(x, y, color, spark ? 1 : smoke ? 5 : 3, smoke ? 1.2f : 0.6f);
                particle.speed.set(0, spark ? -14 : smoke ? -8 : -3);
            }
        }, spark ? 0.1f : 0.24f);
    }

    @Override public String tileDesc() { return content.description(spec() == null ? null : spec().description); }
}
