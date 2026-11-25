package dev.spdmaker.mp.server;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.enchantments.Blazing;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.ThrowingKnife;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.SewerLevel;
import com.shatteredpixel.shatteredpixeldungeon.sprites.DiscardedItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.sprites.MissileSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.Toolbar;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.utils.PointF;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.bridge.RegisteredWeapon;
import dev.spdmaker.bridge.RoomEffects;
import dev.spdmaker.bridge.RoomEffects.Event;
import dev.spdmaker.bridge.RoomEffects.Kind;
import dev.spdmaker.bridge.RoomItemArt;
import dev.spdmaker.bridge.RoomProjectile;
import dev.spdmaker.lua.LuaMods;
import dev.spdmaker.bridge.RoomEffects.ItemAppearance;
import dev.spdmaker.mp.client.RoomClient;
import dev.spdmaker.mp.protocol.Wire;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Drives authority capture and actual room asset delivery, without drawing or installing a scene. */
final class RoomItemArtProbe {
    private static final String JAVA_ID = "room_probe:blade";
    private static final String LUA_ID = "item_art_probe:blade";
    private static final String MISSING_ID = "room_probe:missing";
    private static final int FALLBACK = ItemSpriteSheet.SOMETHING;

    private RoomItemArtProbe() { }

    static void installLuaFixture(Path root) throws IOException {
        Path pack = Files.createDirectories(root.resolve("item-art-fixtures/item-art-probe"));
        Files.writeString(pack.resolve("spd.mod.json"), "{\"id\":\"item_art_probe\",\"version\":\"1.0.0\","
                + "\"platform\":\"universal\",\"environment\":\"client\",\"lua_entry\":\"main.lua\"}");
        Files.writeString(pack.resolve("main.lua"), "spd.weapon('blade', 1, 'blade.png')\n"
                + "spd.weapon_damage('blade', function(base, state) return base + 1 end)\n");
        BufferedImage blade = new BufferedImage(7, 11, BufferedImage.TYPE_INT_ARGB);
        blade.setRGB(3, 5, 0xFFFF0055);
        check(ImageIO.write(blade, "png", pack.resolve("blade.png").toFile()), "could not write fixture PNG");
        LuaMods.load(pack.getParent().toFile(), true, false, id -> false, Map.of(), List.of(), Map.of());
    }

    static void run() throws Exception {
        List<Event> cues = capture();
        replay(cues.get(0), cues.get(1), cues.get(3), cues.get(6), cues.get(7));
        System.out.println("PASS room item art: native drops, chasm falls, exact pickup reveal, FOV routing, wire bounds and remote textures");
    }

    private static List<Event> capture() throws Exception {
        try (DungeonWorld world = new DungeonWorld(List.of(new DungeonWorld.Seat(1, "Thrower", 0),
                new DungeonWorld.Seat(2, "Observer", 1)), 1, Wire.Mode.SPLIT)) {
            Authority authority = (Authority) field(DungeonWorld.class, "authority").get(world);
            LevelWorldContext floor = world.currentFloor(1);
            DungeonWorld.Player owner = floor.members.stream().filter(p -> p.seat.id == 1).findFirst().orElseThrow();
            DungeonWorld.Player other = floor.members.stream().filter(p -> p.seat.id == 2).findFirst().orElseThrow();
            try (Authority.Scope entered = authority.enter();
                 Authority.Scope mounted = floor.mount(authority, (Authority.ActorAccess) owner.hero, true);
                 Authority.Scope routed = authority.route(owner)) {
                RoomEffects room = Authority.effects();
                room.drain(owner);
                room.drain(other);
                Arrays.fill(owner.fov(), true);
                Arrays.fill(other.fov(), true);
                RegisteredWeapon blade = new RegisteredWeapon(JAVA_ID);
                RegisteredWeapon lua = new RegisteredWeapon(LUA_ID);
                check(blade.available() && lua.available() && blade.image() != lua.image(), "missing registered fixtures");
                int source = owner.hero.pos, cells = Dungeon.level.length();
                int dest = IntStream.range(0, cells).filter(i -> i != source && Dungeon.level.passable[i]
                        && !Dungeon.level.heaps.containsKey(i) && Actor.findChar(i) == null && blade.throwPos(owner.hero, i) == i)
                        .findFirst().orElseThrow();
                check(blade.doPickUp(owner.hero, source), "native pickup failed");
                check(lua.collect(owner.hero.belongings.backpack), "could not grant Lua blade");
                GameScene.pickUpJournal(lua, source);
                lua.enchant(new Blazing());
                blade.cast(owner.hero, dest);
                lua.cast(owner.hero, dest);
                check(Dungeon.level.heaps.get(dest).items.containsAll(List.of(blade, lua)), "the native throw did not resolve");

                ThrowingKnife knife = new ThrowingKnife();
                GameScene.pickUp(knife, source);
                RoomEffects.projectile(owner.hero, dest, null, knife);
                GameScene.pickUp(new Item() { }, source); // Unsupported, unregistered subclass.
                RoomEffects.projectile(owner.hero, dest, null, new RegisteredWeapon("bad/not:an-id"));
                GameScene.pickUp(new RegisteredWeapon(MISSING_ID), source);

                byte[] payload = room.drain(owner);
                List<Event> own = itemCues(payload, cells);
                List<Event> observed = itemCues(room.drain(other), cells);
                check(own.size() == 7 && observed.size() == 3, "cues dropped, unsupported art captured, or pickup leaked");
                checkCue(own.get(0), Kind.PICKUP, JAVA_ID, FALLBACK, 0);
                checkCue(own.get(1), Kind.PICKUP, LUA_ID, FALLBACK, 1);
                checkCue(own.get(2), Kind.PROJECTILE, JAVA_ID, FALLBACK, 0);
                checkCue(own.get(3), Kind.PROJECTILE, LUA_ID, FALLBACK, 0);
                check(own.get(3).first == 0xFF4400 && own.get(3).second > 0, "registered throw glow lost at capture");
                checkCue(own.get(4), Kind.PICKUP, "", knife.image(), 0);
                check(own.get(5).kind == Kind.PROJECTILE && own.get(5).itemId().isEmpty()
                        && RoomProjectile.art(own.get(5)) instanceof ThrowingKnife, "vanilla projectile profile lost");
                checkCue(own.get(6), Kind.PICKUP, MISSING_ID, FALLBACK, 0);
                check(observed.get(0).itemId().equals(JAVA_ID) && observed.get(1).itemId().equals(LUA_ID)
                        && observed.get(2).itemId().isEmpty(), "observer projectile art mismatched");

                RoomEffects.projectile(owner.hero, dest, null, lua);
                other.fov()[dest] = false;
                check(itemCues(room.drain(owner), cells).size() == 1 && itemCues(room.drain(other), cells).isEmpty(),
                        "projectile art leaked after the observer lost vision");
                checkCodec(payload[0], owner.hero.id(), source, dest, cells, knife.image(), own.get(5).icon);
                Arrays.fill(other.fov(), true);
                checkHeapCues(room, owner, other, source, dest, cells, lua, blade);
                List<Event> result = new java.util.ArrayList<>(own);
                result.addAll(RoomEffects.decode(room.drain(owner), cells));
                check(result.size() == 8 && result.get(7).kind == Kind.ITEM_FALL, "discard produced duplicate drop or missing fall");
                return result;
            }
        }
    }

    private static void checkHeapCues(RoomEffects room, DungeonWorld.Player owner, DungeonWorld.Player other,
                                      int source, int dest, int cells, RegisteredWeapon top, RegisteredWeapon next) throws IOException {
        Level level = Dungeon.level;
        Heap heap = level.heaps.get(dest);
        check(heap.peek() == top && heap.size() == 2, "expected stacked throw art witness");
        RoomEffects.projectile(owner.hero, dest, null, top);
        heap.sprite.drop(source);
        heap.sprite.drop(dest);
        GameScene.pickUp(top, dest); // Art UI alone must not consume even an identical real heap top.
        List<Event> before = RoomEffects.decode(room.drain(owner), cells);
        List<Event> observed = RoomEffects.decode(room.drain(other), cells);
        check(before.size() == 4 && observed.size() == 3, "synthetic pickup altered the observed heap");
        check(before.get(0).kind == Kind.PROJECTILE && before.get(1).kind == Kind.DROP && before.get(2).kind == Kind.DROP,
                "drop was not ordered behind projectile impact");
        check(before.get(1).from == source && before.get(2).from == dest && before.get(1).to == dest
                && before.get(2).to == dest && before.get(1).icon == RoomEffects.DROP_STACKED
                && new RoomItemArt(before.get(1)).glowing() != null, "stacked or from-cell drop lost its native art");

        GameScene.pickUp(top, dest);
        check(heap.pickUp() == top, "did not pop the original item");
        level.drop(new ThrowingKnife(), dest).sprite.drop(); // Must not appear as the pickup's immediate reveal.
        List<Event> picks = itemCues(room.drain(owner), cells);
        List<Event> teammate = itemCues(room.drain(other), cells);
        check(picks.size() == 2 && teammate.size() == 1 && picks.get(0).icon == 0,
                "local UI and public verified heap pickup were not separated");
        Event mutation = teammate.get(0);
        ItemAppearance reveal = mutation.reveal;
        check(mutation.kind == Kind.PICKUP && (mutation.icon & RoomEffects.PICKUP_HEAP) != 0
                && reveal != null && reveal.id.equals(JAVA_ID) && heap.items.contains(next)
                && new RoomItemArt(mutation).glowing() != null, "pickup incorporated a later same-cell item or lost glow");

        int invis = owner.hero.invisible;
        try {
            owner.hero.invisible++;
            GameScene.pickUp(heap.peek(), dest);
            heap.pickUp();
            check(itemCues(room.drain(owner), cells).size() == 2 && itemCues(room.drain(other), cells).isEmpty(),
                    "concealed collector leaked pickup art");
        } finally {
            owner.hero.invisible = invis;
        }

        Heap discarded = new Heap();
        discarded.pos = dest;
        discarded.items.add(top);
        GameScene.discard(discarded);
        discarded.sprite.drop(source);
        other.fov()[dest] = false;
        check(RoomEffects.decode(room.drain(other), cells).isEmpty(), "discard art leaked after cell left FOV");
    }

    private static void checkCodec(int version, int actor, int source, int dest, int cells, int vanilla, int profile)
            throws IOException {
        String maxId = "a:" + "b".repeat(Wire.MAX_CONTENT_ID - 2);
        byte[] limit = section(version, Kind.PICKUP, actor, source, source, FALLBACK, 0, maxId);
        check(RoomEffects.decode(limit, cells).get(0).itemId().equals(maxId), "longest qualified ID did not round-trip");
        for (String invalid : List.of(maxId + "b", "no_namespace", "A:blade", "a:../blade", "a:bad\u0000id", "a:非")) {
            reject(section(version, Kind.PICKUP, actor, source, source, FALLBACK, 0, invalid), cells);
            reject(section(version, Kind.PROJECTILE, actor, source, dest, FALLBACK, 0, invalid), cells);
        }
        reject(section(version, Kind.PICKUP, actor, source, source, vanilla, 0, LUA_ID), cells);
        reject(section(version, Kind.PROJECTILE, actor, source, dest, FALLBACK, profile, LUA_ID), cells);
        reject(section(version, Kind.PICKUP, actor, source, source, ModRuntime.FIRST_MOD_IMAGE, 0, ""), cells);
        reject(section(version, Kind.FLASH, actor, source, source, 0, 0, LUA_ID), cells);
        reject(Arrays.copyOf(limit, limit.length - 1), cells);
    }

    private static byte[] section(int version, Kind kind, int actor, int from, int to, int image, int icon, String key)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(version);
            out.writeByte(1);
            out.writeByte(kind.ordinal());
            out.writeInt(actor);
            out.writeInt(from);
            out.writeInt(to);
            out.writeInt(image);
            out.writeShort(icon);
            out.writeFloat(0);
            out.writeFloat(0);
            out.writeUTF(key);
        }
        return bytes.toByteArray();
    }

    private static void reject(byte[] bytes, int cells) throws IOException {
        try {
            RoomEffects.decode(bytes, cells);
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError("malformed item art was accepted");
    }

    private static void replay(Event javaPickup, Event pickup, Event projectile, Event missing, Event itemFall) throws Exception {
        RoomItemArt pickupArt = new RoomItemArt(pickup);
        Item projectileArt = RoomProjectile.art(projectile);
        check(pickupArt.image() == FALLBACK && projectileArt instanceof RoomItemArt
                && projectileArt.image() == FALLBACK && ((RoomItemArt) projectileArt).textureId().equals(LUA_ID),
                "replay bound a gameplay definition rather than inert item art");
        check(projectileArt.glowing() != null && projectileArt.glowing().color == 0xFF4400, "registered glow lost in replay art");
        Toolbar.PickedUpItem pickedUp = new Toolbar.PickedUpItem();
        pickedUp.view(pickupArt);
        check(pickedUp.texture == TextureCache.get(Assets.Sprites.ITEMS), "unavailable room asset used the local Lua definition");

        try (RoomServer server = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false, Game.version, 1, Wire.Mode.SPLIT);
             RoomClient client = new RoomClient(URI.create("tcp://127.0.0.1:" + server.address().getPort()),
                     Game.version, "Art viewer", 0)) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!client.joined() && System.nanoTime() < deadline && server.failure() == null) {
                server.tick();
                client.tick();
                if (!client.joined()) Thread.sleep(5);
            }
            check(client.joined(), "fixture client failed to download room assets: " + client.status());
            var constructor = Class.forName("dev.spdmaker.mp.client.NativeRoom").getDeclaredConstructor(RoomClient.class, IntConsumer.class);
            constructor.setAccessible(true);
            NativePlay.Controller room = (NativePlay.Controller) constructor.newInstance(client, (IntConsumer) revision -> client.tick());
            NativePlay.begin(room);
            try {
                pickedUp.view(new RoomItemArt(javaPickup));
                check(pickedUp.texture == room.weaponTexture(JAVA_ID) && pickedUp.texture != TextureCache.get(Assets.Sprites.ITEMS),
                        "native pickup art did not bind the Java pack texture");
                pickedUp.view(pickupArt);
                check(pickedUp.texture == room.weaponTexture(LUA_ID) && pickedUp.width() == 7 && pickedUp.height() == 11,
                        "native pickup art did not bind the Lua pack texture");
                checkFlight(projectile, pickedUp);
                checkNativeDrops(itemFall, room);
                pickedUp.view(new RoomItemArt(missing));
                check(pickedUp.texture == TextureCache.get(Assets.Sprites.ITEMS), "missing pack art retained a pooled room texture");
            } finally {
                // Pixmaps were decoded, but their textures were never uploaded in this probe.
                GL20 previous = Gdx.gl;
                Gdx.gl = (GL20) Proxy.newProxyInstance(GL20.class.getClassLoader(), new Class<?>[]{GL20.class},
                        (api, method, args) -> {
                            if (method.getName().equals("glDeleteTexture")) return null;
                            throw new AssertionError("unexpected GL call in probe: " + method.getName());
                        });
                try {
                    NativePlay.beforeSceneCreate(new TitleScene());
                } finally {
                    Gdx.gl = previous;
                }
            }
        }
    }

    private static void checkFlight(Event projectile, Toolbar.PickedUpItem pickedUp) throws Exception {
        GameScene scene = new GameScene();
        Group sprites = new Group();
        field(GameScene.class, "effects").set(scene, sprites);
        Field sceneField = field(GameScene.class, "scene");
        Object previous = sceneField.get(null);
        sceneField.set(null, scene);
        try {
            Class<?> type = Class.forName("dev.spdmaker.mp.client.NativeEffects");
            var ctor = type.getDeclaredConstructor();
            ctor.setAccessible(true);
            var replay = type.getDeclaredMethod("replayProjectile", Event.class, PointF.class, PointF.class, float.class);
            replay.setAccessible(true);
            replay.invoke(ctor.newInstance(), projectile, new PointF(24, 40), new PointF(56, 40), 1f);
            Field members = field(Group.class, "members");
            Group flight = (Group) ((List<?>) members.get(sprites)).stream().filter(Group.class::isInstance)
                    .findFirst().orElseThrow();
            MissileSprite missile = (MissileSprite) ((List<?>) members.get(flight)).get(0);
            check(missile.texture == pickedUp.texture && missile.width() == 7 && missile.height() == 11,
                    "native projectile lost its room texture");
            check(missile.center().x == 24 && missile.center().y == 40, "flight was centered on the atlas fallback");
        } finally {
            sceneField.set(null, previous);
            sprites.destroy();
        }
    }

    private static void checkNativeDrops(Event itemFall, NativePlay.Controller room) throws Exception {
        GameScene scene = new GameScene();
        Group sprites = new Group(), ripples = new Group();
        field(GameScene.class, "heaps").set(scene, sprites);
        field(GameScene.class, "ripples").set(scene, ripples);
        Field sceneField = field(GameScene.class, "scene"), members = field(Group.class, "members");
        Object previous = sceneField.get(null);
        Camera previousCamera = Camera.main;
        Level previousLevel = Dungeon.level;
        float previousElapsed = Game.elapsed;
        sceneField.set(null, scene);
        try {
            Camera.main = new Camera(0, 0, 320, 240, 1f);
            Level level = Dungeon.level = new SewerLevel();
            level.setSize(8, Math.max(3, itemFall.to / 8 + 2));
            level.water[itemFall.to] = true;
            Game.elapsed = .05f;

            Heap heap = new Heap();
            heap.pos = itemFall.to;
            heap.seen = true;
            heap.items.add(new RoomItemArt(itemFall));
            ItemSprite bounce = new ItemSprite();
            sprites.add(bounce);
            bounce.link(heap);
            int source = itemFall.to + 1;
            int[] landings = {0};
            var presentation = (RoomItemArt.SpritePresentation) bounce;
            presentation.spdBridge$roomDrop(source, () -> landings[0]++);
            check(bounce.x == bounce.worldToCamera(source).x && bounce.texture == room.weaponTexture(LUA_ID),
                    "native drop did not start at the requested cell with its remote texture");
            for (int i = 0; i < 20; i++) bounce.update();
            check(landings[0] == 1 && bounce.x == bounce.worldToCamera(heap.pos).x
                    && bounce.y == bounce.worldToCamera(heap.pos).y && ((List<?>) members.get(ripples)).size() == 1,
                    "native drop did not land once with one water ripple");
            presentation.spdBridge$roomDrop(heap.pos, () -> landings[0]++);
            for (int i = 0; i < 20; i++) bounce.update();
            check(landings[0] == 2 && ((List<?>) members.get(ripples)).size() == 2,
                    "same-cell bounce replayed its landing more than once");

            Class<?> type = Class.forName("dev.spdmaker.mp.client.NativeEffects");
            var ctor = type.getDeclaredConstructor();
            ctor.setAccessible(true);
            var fall = type.getDeclaredMethod("replayItemFall", Event.class);
            fall.setAccessible(true);
            fall.invoke(ctor.newInstance(), itemFall);
            DiscardedItemSprite fallen = (DiscardedItemSprite) ((List<?>) members.get(sprites)).stream()
                    .filter(DiscardedItemSprite.class::isInstance).findFirst().orElseThrow();
            float y = fallen.y;
            fallen.update();
            check(fallen.texture == room.weaponTexture(LUA_ID) && fallen.y > y && fallen.scale.x < 1f && fallen.angle != 0,
                    "native chasm art did not descend, shrink, and spin");
        } finally {
            sceneField.set(null, previous);
            Camera.main = previousCamera;
            Dungeon.level = previousLevel;
            if (previousLevel != null) com.watabou.utils.PathFinder.setMapSize(previousLevel.width(), previousLevel.height());
            Game.elapsed = previousElapsed;
            sprites.destroy();
            ripples.destroy();
        }
    }

    private static List<Event> itemCues(byte[] section, int cells) throws IOException {
        return RoomEffects.decode(section, cells).stream().filter(e -> e.kind == Kind.PICKUP || e.kind == Kind.PROJECTILE)
                .collect(Collectors.toList());
    }

    private static void checkCue(Event event, Kind kind, String id, int image, int icon) {
        check(event.kind == kind && event.itemId().equals(id) && event.value == image && event.icon == icon,
                "incorrect item cue for " + id);
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
