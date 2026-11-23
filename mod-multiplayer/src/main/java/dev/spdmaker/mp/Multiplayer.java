package dev.spdmaker.mp;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.mp.client.RoomScene;

/** Registers the built-in native room scene before the instance registry freezes. */
public final class Multiplayer {
    public static final String ID = "spd_multiplayer";

    private Multiplayer() { }

    public static void register() {
        ModRuntime.load(ID, RoomScene::register, path -> Multiplayer.class.getResourceAsStream('/' + path));
    }
}
