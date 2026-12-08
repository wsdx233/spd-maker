package dev.spdmaker.mp.client;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.backends.headless.HeadlessPreferences;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Torch;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.PlateArmor;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.AntiMagic;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfMight;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfMagicMapping;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Whip;
import com.watabou.noosa.Game;
import com.watabou.utils.FileUtils;
import com.watabou.utils.GameSettings;
import dev.spdmaker.api.Events;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.bridge.Authority;
import dev.spdmaker.bridge.HeroArchetypes;
import dev.spdmaker.mp.Multiplayer;
import dev.spdmaker.mp.protocol.Wire;
import dev.spdmaker.mp.server.DungeonWorld;
import dev.spdmaker.mp.server.RoomServer;
import org.json.JSONObject;

import java.io.BufferedWriter;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/** Standalone, opt-in campaign runner: one real authority and four loopback TCP RoomClients. */
public final class CampaignProbe {
    private static final HeroClass[] PARTY = {HeroClass.WARRIOR, HeroClass.ROGUE, HeroClass.MAGE, HeroClass.CLERIC};
    private static final long IDLE = TimeUnit.SECONDS.toNanos(12);

    public static void main(String[] args) throws Exception {
        Options options = new Options(args);
        Files.createDirectories(options.output);
        Path run = Files.createTempDirectory(options.output, "batch-");
        System.out.println("Campaign traces: " + run.toAbsolutePath());
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        new HeadlessApplication(new ApplicationAdapter() {
            @Override public void create() {
                try { done.complete(runBatch(options, run)); }
                catch (Throwable failure) { done.completeExceptionally(failure); }
                finally { Gdx.app.exit(); }
            }
        }, new HeadlessApplicationConfiguration());
        try {
            if (!done.get((long) (options.seconds + 25) * options.seeds.size(), TimeUnit.SECONDS)) System.exit(1);
        } catch (Exception failure) {
            // Also bound the command if an indivisible native turn never returns.
            failure.printStackTrace(System.err);
            System.exit(2);
        }
    }

    private static boolean runBatch(Options options, Path run) throws Exception {
        Game.version = "4.0.3";
        Game.versionCode = 922;
        GameSettings.set(new HeadlessPreferences(new FileHandle(run.resolve("preferences").toFile())));
        Game game = new Game(null, null) {{ requestedReset = false; }};
        Authority.markRenderThread(game);
        Multiplayer.register();
        if (options.supplied) {
            ModRuntime.load("campaign_supplies", ctx -> ctx.on(Events.DungeonReady.class, 0, event -> {
                // Test-only setup. No floor edits, stat edits, damage hooks, teleports or scripted progression.
                if (!Authority.active() || event.restored) return;
                give(new Whip().level(18));
                PlateArmor armor = new PlateArmor();
                armor.inscribe(new AntiMagic());
                give(armor.level(15));
                give(new RingOfMight().level(15));
                give(new Food().quantity(35));
                give(new PotionOfHealing().quantity(60));
                give(new ScrollOfMagicMapping().quantity(12));
                give(new Torch().quantity(10));
            }), path -> null);
        }
        ModRuntime.freeze();
        boolean success = true;
        try (Log summary = new Log(run.resolve("summary.jsonl"))) {
            for (long seed : options.seeds) {
                Path sandbox = Files.createDirectory(run.resolve(Long.toString(seed)));
                FileUtils.setDefaultFileProperties(FileType.Absolute, Files.createDirectory(sandbox.resolve("saves")) + "/");
                SPDSettings.supportNagged(true);
                SPDSettings.intro(false);
                SPDSettings.challenges(0);
                Run expedition = new Run(options, seed);
                String[] result;
                try (Log trace = new Log(sandbox.resolve("actions.jsonl"))) {
                    trace.record("start", "seed", seed, "combat", options.combat, "loadout", options.loadout(),
                            "ending", options.surface ? "surface" : "amulet", "mode", Wire.Mode.GROUP);
                    try {
                        result = expedition.play(trace);
                    } catch (Exception | LinkageError | AssertionError | StackOverflowError failure) {
                        failure.printStackTrace(System.err);
                        result = new String[]{"ERROR", causes(failure) + " | " + expedition.position()};
                    }
                    JSONObject row = trace.record("result", "seed", seed, "combat", options.combat,
                            "loadout", options.loadout(), "result", result[0], "maxDepth", expedition.maxDepth,
                            "ascendedFloors", expedition.ascent, "actions", expedition.actions,
                            "rejections", expedition.rejections, "downs", expedition.downs, "detail", result[1]);
                    summary.line(row);
                    summary.flush();
                    System.out.println(row);
                    success &= !result[0].equals("ERROR") && (!options.requireWin || result[0].startsWith("WON_"));
                }
            }
        } finally {
            Game.instance = null;
        }
        return success;
    }

    private static String causes(Throwable failure) {
        StringBuilder message = new StringBuilder(failure.toString());
        for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
            message.append(" <- ").append(cause);
        }
        return message.toString();
    }

    private static void give(Item item) {
        item.identify(false);
        if (!item.collect(Dungeon.hero.belongings.backpack)) throw new IllegalStateException("Supplies did not fit");
    }

    private static final class Run {
        final Options options;
        final long seed;
        final List<CampaignPolicy.Bot> bots = new ArrayList<>(PARTY.length);
        int actions, rejections, downs, maxDepth, ascent, lastDepth;
        String ending;
        long updated = System.nanoTime();

        Run(Options options, long seed) { this.options = options; this.seed = seed; }

        String[] play(Log log) throws Exception {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(options.seconds);
            CampaignPolicy policy = new CampaignPolicy(options.surface);
            try (RoomServer room = RoomServer.listen(new InetSocketAddress("127.0.0.1", 0), false,
                    Game.version, seed, Wire.Mode.GROUP, options.combat)) {
                URI address = URI.create("tcp://127.0.0.1:" + room.address().getPort());
                for (HeroClass cls : PARTY) {
                    RoomClient client = new RoomClient(address, Game.version, cls.name(), HeroArchetypes.roomSlot(cls));
                    bots.add(new CampaignPolicy.Bot(client));
                    long joinBy = System.nanoTime() + IDLE;
                    while (!client.joined() && System.nanoTime() < joinBy) {
                        pump(room, log);
                        pause();
                    }
                    if (!client.joined()) throw new IOException("Seat did not join: " + cls + ": " + client.status());
                }
                bots.get(0).client.start();
                updated = System.nanoTime();
                while (System.nanoTime() < end && actions < options.maxActions) {
                    pump(room, log);
                    if (ending != null) return new String[]{ending, position()};
                    if (bots.get(0).client.defeated()) return new String[]{"DEFEATED", position()};
                    if (samePublication()) {
                        for (CampaignPolicy.Bot bot : bots) bot.observe(actions);
                        CampaignPolicy.Bot lead = CampaignPolicy.livingSeat(bots);
                        int depth = lead != null ? lead.snapshot.depth : lastDepth;
                        if (depth != lastDepth) {
                            if (depth < lastDepth) ascent++;
                            maxDepth = Math.max(maxDepth, depth);
                            lastDepth = depth;
                            log.record("floor", "depth", depth, "actions", actions, "party", position());
                            log.flush();
                        }
                        List<CampaignPolicy.Move> moves = policy.choose(bots, actions);
                        for (CampaignPolicy.Move move : moves) {
                            if (actions >= options.maxActions) break;
                            log.record("input", "n", ++actions, "seat", move.bot.member.id,
                                    "depth", move.bot.snapshot.depth, "branch", move.bot.snapshot.branch,
                                    "revision", move.bot.snapshot.revision, "round", move.bot.snapshot.round,
                                    "cell", move.bot.member.cell, "hp", move.bot.member.hp, "command", move.command, "target", move.target,
                                    "token", move.token, "why", move.why);
                            move.send(actions);
                        }
                        if (!moves.isEmpty() && (actions & 63) < moves.size()) log.flush();
                        if (policy.stalled(actions)) return new String[]{"POLICY_STALLED", position() + " | " + policy.state()};
                    }
                    if (System.nanoTime() - updated >= IDLE) {
                        return new String[]{"NO_PROGRESS", position() + " | " + policy.state()};
                    }
                    pause();
                }
                return new String[]{"LIMIT", position() + " | " + policy.state()};
            } finally {
                for (CampaignPolicy.Bot bot : bots) bot.client.close();
            }
        }

        private void pump(RoomServer room, Log log) throws IOException {
            for (CampaignPolicy.Bot bot : bots) bot.client.tick();
            room.tick();
            if (room.failure() != null) throw new IOException(room.failure());
            for (CampaignPolicy.Bot bot : bots) {
                RoomClient client = bot.client;
                client.tick();
                if (client.stopped()) {
                    throw new IOException("Seat " + client.playerId() + ": " + client.status(), client.protocolFailure());
                }
                Wire.Member current = client.member();
                if (current != null && current.decision == Wire.Decision.DOWN && !bot.downed) {
                    downs++;
                    log.record("down", "seat", current.id, "depth", current.depth, "cell", current.cell, "n", actions);
                }
                bot.downed = current != null && current.decision == Wire.Decision.DOWN;
                if (bot.settled()) updated = System.nanoTime();
                List<Wire.Message> messages = client.messages();
                long sequence = client.messageSequence();
                for (int i = Math.max(0, messages.size() - (int) (sequence - bot.messages)); i < messages.size(); i++) {
                    Wire.Message message = messages.get(i);
                    if (message.text.endsWith(" brought the Amulet to the surface!")) ending = "WON_SURFACE";
                    if (message.text.endsWith(" claimed victory with the Amulet!")) ending = "WON_AMULET";
                    if (message.text.equals(client.status()) && message.playerId == 0) {
                        rejections++;
                        bot.rejected(actions);
                        log.record("rejected", "seat", client.playerId(), "n", bot.lastInput, "detail", message.text);
                    } else if (bot == bots.get(0)) {
                        log.record("notice", "n", actions, "text", message.text);
                    }
                }
                bot.messages = sequence;
            }
        }

        private boolean samePublication() {
            int revision = 0;
            for (CampaignPolicy.Bot bot : bots) {
                Wire.Snapshot view = bot.client.snapshot();
                MirrorState mirror = bot.client.mirror();
                if (!bot.client.joined() || view == null || view.depth == 0 || mirror == null
                        || mirror.depth != view.depth || mirror.branch != view.branch
                        || bot.client.presentationPending() || revision != 0 && revision != view.revision) return false;
                revision = view.revision;
            }
            return true;
        }

        private String position() {
            StringBuilder result = new StringBuilder();
            for (CampaignPolicy.Bot bot : bots) {
                Wire.Member seat = bot.client.member();
                if (seat == null) seat = bot.member; // close() clears the client snapshot before an error is reported.
                if (seat == null) continue;
                if (result.length() > 0) result.append("; ");
                result.append(seat.name).append('@').append(seat.depth).append(':').append(seat.branch)
                        .append('/').append(seat.cell).append(" HP=").append(seat.hp).append('/').append(seat.maxHp)
                        .append(' ').append(seat.decision);
                if (bot.client.prompt() != null) result.append(' ').append(bot.client.prompt().kind);
            }
            return result.toString();
        }
    }

    private static void pause() { LockSupport.parkNanos(500_000L); }

    private static final class Log implements AutoCloseable {
        final BufferedWriter writer;
        Log(Path path) throws IOException { writer = Files.newBufferedWriter(path); }
        JSONObject record(String event, Object... fields) throws IOException {
            JSONObject row = new JSONObject().put("event", event);
            for (int i = 0; i < fields.length; i += 2) row.put((String) fields[i], fields[i + 1]);
            line(row);
            return row;
        }
        void line(JSONObject row) throws IOException { writer.write(row.toString()); writer.newLine(); }
        void flush() throws IOException { writer.flush(); }
        @Override public void close() throws IOException { writer.close(); }
    }

    private static final class Options {
        List<Long> seeds = List.of(1L, 2L, 3L);
        DungeonWorld.CombatMode combat = DungeonWorld.CombatMode.FLOW;
        Path output = Path.of(System.getProperty("spd.campaign.output", "build/reports/campaign"));
        boolean supplied = true, surface, requireWin;
        int maxActions = 16000, seconds = 150;

        Options(String[] args) {
            for (int i = 0; i < args.length; i++) {
                if (args[i].equals("--require-win")) { requireWin = true; continue; }
                String flag = args[i];
                if (++i == args.length) throw new IllegalArgumentException("Missing value for " + flag);
                String value = args[i];
                switch (flag) {
                    case "--seeds":
                        List<Long> parsed = new ArrayList<>();
                        Set<Long> distinct = new HashSet<>();
                        for (String part : value.split(",")) {
                            long seed = Long.parseLong(part);
                            if (!distinct.add(seed)) throw new IllegalArgumentException("Duplicate seed " + seed);
                            parsed.add(seed);
                        }
                        if (parsed.isEmpty() || parsed.size() > 32) throw new IllegalArgumentException("Expected 1–32 seeds");
                        seeds = parsed;
                        break;
                    case "--combat": combat = DungeonWorld.CombatMode.valueOf(value.toUpperCase(Locale.ROOT)); break;
                    case "--loadout": supplied = choice(value, "supplied", "vanilla"); break;
                    case "--ending": surface = choice(value, "surface", "amulet"); break;
                    case "--seconds": seconds = positive(value); break;
                    case "--max-actions": maxActions = positive(value); break;
                    case "--output": output = Path.of(value); break;
                    default: throw new IllegalArgumentException("Unknown campaign argument: " + flag);
                }
            }
        }

        String loadout() { return supplied ? "supplied" : "vanilla"; }
        static boolean choice(String text, String yes, String no) {
            if (yes.equals(text)) return true;
            if (no.equals(text)) return false;
            throw new IllegalArgumentException("Expected " + yes + " or " + no);
        }
        static int positive(String value) {
            int number = Integer.parseInt(value);
            if (number <= 0) throw new IllegalArgumentException("Expected positive limit");
            return number;
        }
    }
}
