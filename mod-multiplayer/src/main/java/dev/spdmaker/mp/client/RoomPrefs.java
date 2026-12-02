package dev.spdmaker.mp.client;

import com.badlogic.gdx.Gdx;
import com.watabou.utils.GameSettings;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.mp.RoomRules;
import dev.spdmaker.mp.discovery.DiscoveryOptions;
import dev.spdmaker.mp.discovery.PublicRoomOptions;
import dev.spdmaker.mp.protocol.Wire;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/** Local identity and opt-in network configuration; discovery keys never belong here. */
final class RoomPrefs {
    private static final String KEY_NAME = "mp_player_name";
    private static final String KEY_HERO = "mp_hero_class";
    private static final String KEY_ARCHETYPE = "mp_hero_archetype";

    private RoomPrefs() { }

    static String defaultName(String prefix) {
        int digits = ThreadLocalRandom.current().nextInt(10000);
        return prefix + String.format(Locale.ROOT, "%04d", digits);
    }

    static String loadOrCreateName(String defaultPrefix) {
        if (Gdx.app != null) {
            try {
                String saved = GameSettings.getString(KEY_NAME, "", 96);
                if (saved != null) {
                    String trimmed = saved.trim();
                    if (RoomRules.name(trimmed)) return trimmed;
                }
            } catch (RuntimeException ignored) {
                // Fall back to a fresh random default if preferences are unavailable.
            }
        }
        String generated = defaultName(defaultPrefix);
        saveName(generated);
        return generated;
    }

    static void saveName(String name) {
        if (Gdx.app == null || name == null) return;
        String trimmed = name.trim();
        if (!RoomRules.name(trimmed)) return;
        try {
            GameSettings.put(KEY_NAME, trimmed);
        } catch (RuntimeException ignored) { }
    }

    static int loadHero() {
        if (Gdx.app == null) return 0;
        try {
            int saved = GameSettings.getInt(KEY_HERO, 0, 0, Wire.MODDED_HERO);
            if (HeroArchetypes.roomClass(saved) == null) return 0;
            if (saved == Wire.MODDED_HERO) {
                String expected = GameSettings.getString(KEY_ARCHETYPE, "", 128);
                if (expected == null || !expected.equals(HeroArchetypes.configuredId())) return 0;
            }
            return saved;
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    static void saveHero(int heroClass) {
        if (Gdx.app == null || HeroArchetypes.roomClass(heroClass) == null) return;
        try {
            GameSettings.put(KEY_HERO, heroClass);
            GameSettings.put(KEY_ARCHETYPE, heroClass == Wire.MODDED_HERO ? HeroArchetypes.configuredId() : "");
        } catch (RuntimeException ignored) { }
    }

    static final class Network {
        private static final String PREFIX = "mp_network_";
        boolean listed = flag("listed", false);
        boolean p2p = flag("p2p", true);
        boolean bt = flag("bt", true);
        boolean split = flag("split", false);
        int localPort = number("local_port", 0);
        int publicPort = number("public_port", 0);
        String name = setting("name", 96);
        String host = setting("public_host", 253);
        String relays = setting("relays", 1024);
        String trackers = setting("trackers", 1024);
        String stun = setting("stun", 1024);
        String udpRelay = setting("udp_relay", 253);

        DiscoveryOptions discovery() {
            return DiscoveryOptions.parse(relays, trackers, stun, udpRelay);
        }

        PublicRoomOptions publication(String fallbackName) {
            return new PublicRoomOptions(name.isEmpty() ? fallbackName : name, host, publicPort, p2p, bt, discovery());
        }

        void put(String key, String value) {
            if (Gdx.app != null) GameSettings.put(PREFIX + key, value);
        }

        void put(String key, int value) {
            if (Gdx.app != null) GameSettings.put(PREFIX + key, value);
        }

        void put(String key, boolean value) {
            if (Gdx.app != null) GameSettings.put(PREFIX + key, value);
        }

        private static boolean flag(String key, boolean fallback) {
            return Gdx.app == null ? fallback : GameSettings.getBoolean(PREFIX + key, fallback);
        }

        private static int number(String key, int fallback) {
            return Gdx.app == null ? fallback : GameSettings.getInt(PREFIX + key, fallback, 0, 65535);
        }

        private static String setting(String key, int maxLength) {
            return Gdx.app == null ? "" : GameSettings.getString(PREFIX + key, "", maxLength);
        }
    }
}
