package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Regeneration;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.sun.management.ThreadMXBean;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.noosa.Scene;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.protocol.MirrorGrid;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Locale;

/** Fixed 60 Hz headless host: measure authority + wire + native replay/commit CPU work, not GL or sleep. */
public final class HostFrameProbe {
    private static final int WARMUP = 8, WALK_STEPS = 40;
    public static final int GRASS = WARMUP + WALK_STEPS, BACK = GRASS + 1, APPROACH = BACK + 1,
            ARRIVE = APPROACH + 1, PICKUP = ARRIVE + 1, FEATURE = PICKUP + 1;

    public interface Tick { Wire.Mirror run(int step) throws Exception; } // -1 = no input this frame

    public static void run(Wire.Mirror initial, Tick tick, int grass, int pickup, int stable, int changed) throws Exception {
        Game oldGame = Game.instance;
        Camera oldCamera = Camera.main;
        float elapsed = Game.elapsed, time = Game.timeTotal;
        boolean itemDisplays = GameScene.updateItemDisplays;
        BitSet terrain = new BitSet(), fog = new BitSet(), features = new BitSet();
        int[] updates = new int[3];
        Group art = new Group();
        NativePlay.SceneAccess scene = (NativePlay.SceneAccess) Proxy.newProxyInstance(HostFrameProbe.class.getClassLoader(),
                new Class<?>[]{NativePlay.SceneAccess.class}, (api, method, args) -> {
                    if (method.getName().equals("addHeap")) {
                        Heap heap = (Heap) args[0];
                        art.add(heap.sprite = new ItemSprite());
                        heap.sprite.link(heap);
                    } else if (method.getName().equals("addMob")) {
                        Mob mob = (Mob) args[0];
                        art.add(mob.sprite = mob.sprite());
                        mob.sprite.link(mob);
                    } else switch (method.getName()) {
                        case "updateTerrainCells": record(terrain, updates, 0, args); break;
                        case "updateFogCells": record(fog, updates, 1, args); break;
                        case "updateFeatureCells": record(features, updates, 2, args); break;
                        default: throw new AssertionError("Unexpected loaded scene call: " + method.getName());
                    }
                    return null;
                });
        NativePlay.begin((NativePlay.Controller) Proxy.newProxyInstance(HostFrameProbe.class.getClassLoader(),
                new Class<?>[]{NativePlay.Controller.class}, (api, method, args) -> {
                    if (method.getName().equals("releaseAssets")) return null;
                    throw new AssertionError(method.getName());
                }));
        try {
            dev.spdmaker.bridge.Authority.markRenderThread(new Game(null, null));
            art.camera = Camera.main = new Camera(0, 0, 320, 240, 1f);
            MirrorState state = MirrorState.apply(null, initial);
            NativeMirror mirror = new NativeMirror();
            NativeEffects effects = new NativeEffects();
            mirror.install(state);
            check(Dungeon.level.heaps.size >= 25 && Dungeon.level.traps.size >= 25,
                    "loaded baseline did not remember enough statics");
            for (Heap heap : Dungeon.level.heaps.values()) scene.addHeap(heap);
            Heap stableHeap = Dungeon.level.heaps.get(stable);
            Trap stableTrap = Dungeon.level.traps.get(stable);
            check(stableHeap != null && stableTrap != null, "missing untouched heap and trap witnesses");
            art.add(new HeroSprite());
            effects.skipThrough(state.revision);
            NativeMirror.Frame active = null;
            final int framesPerStep = 6;
            long[] frameTimes = new long[WALK_STEPS * framesPerStep], stepTimes = new long[WALK_STEPS];
            long[] peak = new long[FEATURE + 1], peakBytes = new long[FEATURE + 1];
            int[] reveal = new int[3];
            ThreadMXBean mx = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
            final long thread = Thread.currentThread().getId();
            long alloc = 0;
            for (int i = 0; i < (FEATURE + 1) * framesPerStep; i++) {
                Game.elapsed = 1f / 60f;
                Game.timeTotal += Game.elapsed;
                int step = i / framesPerStep;
                boolean boundary = i % framesPerStep == 0;
                boolean walking = step < GRASS;
                long bytes = mx.getThreadAllocatedBytes(thread), start = System.nanoTime();
                Wire.Mirror packet = tick.run(boundary ? step : -1);
                long serverTime = System.nanoTime() - start;
                effects.update(mirror::actor, active != null);
                if (active != null) {
                    effects.replay(active, scene, 1f);
                    if (!effects.playing()) {
                        mirror.commit(active, scene, effects);
                        effects.committed();
                        active = null;
                    }
                }
                if (boundary) {
                    check(active == null && packet != null, "Previous stride did not finish on the next beat");
                    terrain.clear(); fog.clear(); features.clear(); Arrays.fill(updates, 0);
                    GameScene.updateItemDisplays = false;
                    MirrorState next = MirrorState.apply(state, packet);
                    check(!next.changed(state, MirrorSections.JOURNAL), "unrelated journal replacement");
                    check(next.changed(state, MirrorSections.INVENTORY) == (step == PICKUP), "unexpected inventory replacement");
                    check(next.changed(state, MirrorSections.FEATURES) == (step == FEATURE), "unexpected feature replacement");
                    if (walking) check(!next.changed(state, MirrorSections.HEAPS), "walk republished remembered heaps");
                    if (step == PICKUP) check(next.changed(state, MirrorSections.HEAPS), "pickup did not replace heaps");
                    boolean pickupStep = step == PICKUP;
                    Regeneration buff = pickupStep ? Dungeon.hero.buff(Regeneration.class) : null;
                    active = mirror.frame(next);
                    effects.prepare(active);
                    effects.replay(active, scene, 1f);
                    if (step < PICKUP) {
                        if (!effects.playing() || !Dungeon.hero.sprite.isMoving) throw new AssertionError("missing native walk at step " + step);
                    } else {
                        check(!effects.playing(), "an instantaneous change waited past the frame boundary");
                        mirror.commit(active, scene, effects);
                        effects.committed();
                        active = null;
                    }
                    if (walking) check(features.isEmpty(), "walking redrew static features");
                    if (step == PICKUP) {
                        check(Dungeon.level.heaps.get(pickup) == null && GameScene.updateItemDisplays, "pickup did not update the heap and inventory in the landing update");
                        check(buff != null && buff == Dungeon.hero.buff(Regeneration.class), "ordinary pickup detached a retained buff");
                        check(terrain.isEmpty() && features.isEmpty() && fog.isEmpty(), "pickup redrew unchanged map layers");
                    }
                    if (step == GRASS) {
                        byte[] prev = state.section(MirrorGrid.SEGMENT), grid = next.section(MirrorGrid.SEGMENT);
                        int discovered = 0;
                        for (int bit = terrain.nextSetBit(0); bit >= 0; bit = terrain.nextSetBit(bit + 1)) {
                            if (MirrorGrid.terrain(prev, bit) == 255 && (MirrorGrid.flags(grid, bit) & MirrorGrid.FOV) != 0) discovered++;
                        }
                        if (discovered < 20 || !terrain.get(grass) || updates[0] != 1 || updates[1] != 1 || updates[2] != 0) {
                            throw new AssertionError("grass reveal did not batch actual changes: new=" + discovered + ", updates=" + Arrays.toString(updates));
                        }
                        reveal[0] = discovered;
                        reveal[1] = terrain.cardinality();
                        reveal[2] = fog.cardinality();
                    }
                    if (step == FEATURE) {
                        check(Dungeon.level.traps.get(changed) == null && features.cardinality() == 1 && features.get(changed)
                                && updates[2] == 1 && terrain.isEmpty() && fog.isEmpty(), "feature-only change exceeded its one cell");
                    }
                    check(Dungeon.level.heaps.get(stable) == stableHeap && Dungeon.level.traps.get(stable) == stableTrap,
                            "unrelated change replaced a known heap or trap");
                    state = next;
                } else if (packet != null) throw new AssertionError("Unexpected mirror between beats");
                art.update();
                long nanos = System.nanoTime() - start, allocated = mx.getThreadAllocatedBytes(thread) - bytes;
                if (walking && step >= WARMUP) {
                    frameTimes[i - WARMUP * framesPerStep] = nanos;
                    if (boundary) stepTimes[step - WARMUP] = serverTime;
                    alloc += allocated;
                }
                peak[step] = Math.max(peak[step], nanos);
                peakBytes[step] = Math.max(peakBytes[step], allocated);
            }
            Arrays.sort(frameTimes);
            Arrays.sort(stepTimes);
            System.out.printf(Locale.ROOT, "Loaded solo walk: %d frames p50=%.3f p99=%.3f ms, %.0f allocated B/frame; %d server steps p50=%.3f p99=%.3f ms%n",
                    frameTimes.length, frameTimes[119] / 1e6, frameTimes[237] / 1e6, (double) alloc / frameTimes.length,
                    WALK_STEPS, stepTimes[19] / 1e6, stepTimes[39] / 1e6);
            System.out.printf("Grass reveal: %d new cells, %d terrain cells in one batch, %d fog cells in one batch, no feature refresh%n",
                    reveal[0], reveal[1], reveal[2]);
            System.out.printf(Locale.ROOT, "Loaded grass/pickup peak frame: %.3f / %.3f ms, %d / %d allocated B; feature-only mutation touched one cell%n",
                    peak[GRASS] / 1e6, peak[PICKUP] / 1e6, peakBytes[GRASS], peakBytes[PICKUP]);
        } finally {
            NativePlay.beforeSceneCreate(new Scene());
            Camera.main = oldCamera;
            Game.instance = oldGame;
            Game.elapsed = elapsed;
            Game.timeTotal = time;
            GameScene.updateItemDisplays = itemDisplays;
        }
    }

    private static void record(BitSet cells, int[] updates, int layer, Object[] args) {
        BitSet next = (BitSet) args[0];
        if (cells.intersects(next)) throw new AssertionError("same cell was refreshed twice by layer " + layer);
        updates[layer]++;
        cells.or(next);
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
