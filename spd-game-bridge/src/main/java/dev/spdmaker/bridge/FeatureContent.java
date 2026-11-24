package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.world.ActionContext;

final class FeatureContent {
    final ContentScriptState state = new ContentScriptState();
    final String kind;
    String id;
    Bundle original;
    boolean remote;
    String roomName, roomDescription, roomTexture;

    FeatureContent(String kind, String id) {
        this.kind = kind;
        this.id = Names.isQualifiedId(id) ? id : null;
    }

    void restore(Bundle bundle) {
        String saved = ContentBundles.readId(bundle);
        id = Names.isQualifiedId(saved) ? saved : null;
        remote = MirrorBundles.active() != null;
        original = remote ? null : bundle;
        if (remote) {
            roomName = bundle.getString(ContentBundles.ROOM_NAME);
            roomDescription = bundle.getString(ContentBundles.ROOM_DESCRIPTION);
            roomTexture = bundle.getString(MirrorMapArt.FEATURE);
        }
        if (!remote) state.restore(bundle);
    }

    void store(Bundle bundle) {
        if (!remote) state.store(bundle);
        ContentBundles.store(bundle, kind, id, original);
    }

    void present(Bundle bundle, String name, String description, String texture) {
        if (!MirrorBundles.capturing()) return;
        ContentBundles.roomPresentation(bundle, name(name), description(description));
        String reference = MirrorMapArt.reference(id, texture);
        if (reference != null) bundle.put(MirrorMapArt.FEATURE, reference);
    }

    ModState exposedState() { return remote ? null : state; }
    ActionContext context(Char actor) {
        if (id == null || remote || MirrorBundles.active() != null || Dungeon.level == null
                || (!Authority.active() && NativePlay.active())) return null;
        return GameWorld.context(id.substring(0, id.indexOf(':')), actor, state);
    }

    String name(String fallback) { return remote ? roomName : fallback != null ? fallback : id != null ? id : kind; }
    String description(String fallback) { return remote ? roomDescription : fallback != null ? fallback : ""; }
}
