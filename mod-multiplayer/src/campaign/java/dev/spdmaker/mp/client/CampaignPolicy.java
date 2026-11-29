package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Torch;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfHealing;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.PotionOfStrength;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.RingOfMight;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfMagicMapping;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfUpgrade;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import dev.spdmaker.mp.protocol.MirrorSections;
import dev.spdmaker.mp.protocol.Wire;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

import static com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet.*;
import static dev.spdmaker.mp.protocol.Wire.Command.*;

/** Cooperative frontier search. Its entire input is each seat's client-visible publication. */
final class CampaignPolicy {
    private static final int UNKNOWN = 255;
    private static final int UNREACHABLE = Integer.MAX_VALUE / 2;
    private static final int PLATEAU = 650;
    private final boolean surface;
    private Floor floor;
    private boolean ascending;
    private int lastProgress, revision, evaluated, signal;

    CampaignPolicy(boolean surface) { this.surface = surface; }

    List<Move> choose(List<Bot> bots, int n) {
        Bot lead = livingSeat(bots);
        if (lead == null) return List.of();
        Wire.Snapshot view = lead.snapshot;
        int changes = 0;
        for (Bot bot : bots) changes += bot.signal;
        if (revision == view.revision && evaluated == n && signal == changes) return List.of();
        revision = view.revision;
        evaluated = n;
        signal = changes;
        boolean hasAmulet = bots.stream().anyMatch(b -> b.member.hp > 0 && b.carries(AMULET));
        boolean returning = surface && hasAmulet;
        if (floor == null || floor.depth != view.depth || floor.branch != view.branch || returning != ascending) {
            floor = new Floor(view);
            lastProgress = n;
        }
        ascending = returning;
        Board board = new Board(bots, lead, floor.neighbors, floor.yog);
        floor.yog = board.yog;
        if (floor.observe(board, bots)) lastProgress = n;

        boolean hasPrompt = bots.stream().anyMatch(b -> b.client.prompt() != null);
        boolean busy = bots.stream().anyMatch(b -> b.pending != null);
        boolean incapacitated = bots.stream().anyMatch(b -> b.member.hp > 0 && b.member.decision == Wire.Decision.AUTO_WAIT);
        if (busy && !view.combat && !hasPrompt) return List.of();
        Stair stair = board.stair(ascending);
        boolean huntingSpawner = !ascending && floor.huntSpawner(board, view.visible, stair != null, n);
        if (huntingSpawner) stair = null;
        List<Bot> living = new ArrayList<>(bots.size());
        for (Bot bot : bots) if (bot.member.hp > 0) living.add(bot);
        Wire.Stair direction = ascending ? Wire.Stair.UP : Wire.Stair.DOWN;
        boolean readyToTravel = stair != null && !board.locked && stair.gathered(living, board)
                && living.stream().anyMatch(bot -> bot.snapshot.stair == direction);
        Map<Bot, Integer> formation = Map.of();
        if (stair != null && !board.locked && !readyToTravel) {
            if (!hasPrompt && !busy && floor.stairPlan != null) {
                Move next = floor.stairPlan.take(living, stair, board, n);
                if (next != null) return stairMoves(next, living, view.combat);
                floor.stairPlan = null;
            }
            formation = formation(living, stair, board, false, n);
            if (formation.isEmpty() && !hasPrompt && !busy) {
                floor.stairPlan = gatherTogether(living, stair, board, n);
                if (floor.stairPlan != null) {
                    Move next = floor.stairPlan.take(living, stair, board, n);
                    if (next != null) return stairMoves(next, living, view.combat);
                    floor.stairPlan = null;
                }
                formation = formation(living, stair, board, true, n);
            }
        }
        else floor.stairPlan = null;
        boolean shared = view.combat || readyToTravel || hasPrompt;
        boolean travelSent = false;
        List<Move> moves = new ArrayList<>(bots.size());
        for (int i = 0; i < bots.size(); i++) {
            Bot bot = bots.get((i + n) % bots.size());
            if (!bot.client.deciding() || bot.member.decision != Wire.Decision.THINKING || bot.pending != null) continue;
            Wire.Prompt prompt = bot.client.prompt();
            Move move;
            if (prompt != null) {
                int answer = answer(bot, prompt);
                move = new Move(bot, PROMPT_RESPONSE, answer, Integer.toString(prompt.id), prompt.kind + ": " + prompt.title);
                if (!bot.allows(move, n) && answer != 0) {
                    move = new Move(bot, PROMPT_RESPONSE, 0, Integer.toString(prompt.id), "dismiss rejected prompt");
                }
            } else if (bot.member.autoActing) {
                continue;
            } else if (hasAmulet && !surface && bot.carries(AMULET)) {
                move = item(bot, bot.item(AMULET), "END", "claim the Amulet");
            } else if (readyToTravel && !travelSent && !hasPrompt && bot.snapshot.stair == direction) {
                move = simple(bot, ascending ? ASCEND : DESCEND, 0, "gathered at main stairs");
                travelSent = bot.allows(move, n);
            } else if (readyToTravel || hasPrompt && !view.combat) {
                move = simple(bot, WAIT, 0, "hold for party decision");
            } else {
                move = decide(bot, board, formation.getOrDefault(bot, -1), n);
            }
            if (move == null || !bot.allows(move, n)) {
                move = shared ? simple(bot, WAIT, 0, "pass turn") : null;
            }
            if (move == null) continue;
            if (move.command == MOVE || move.command == NATIVE_CELL) board.reserved[move.target] = true;
            moves.add(move);
            if (!shared) break; // Keep independent peaceful decisions in a stable order.
        }
        if (moves.isEmpty() && incapacitated) {
            // In FLOW, one capable hero must spend time to let stunned teammates recover.
            for (Bot bot : living) {
                if (bot.client.deciding() && bot.member.decision == Wire.Decision.THINKING
                        && bot.pending == null && !bot.member.autoActing) {
                    return List.of(simple(bot, WAIT, 0, "wait for incapacitated teammates"));
                }
            }
        }
        if (moves.isEmpty() && huntingSpawner && !busy && !hasPrompt) {
            floor.spawnerDeadline = n;
            evaluated = -1;
            return choose(bots, n);
        }
        return moves;
    }

    static Bot livingSeat(List<Bot> bots) {
        for (Bot bot : bots) if (bot.member.hp > 0) return bot;
        return null;
    }

    boolean stalled(int actions) { return actions - lastProgress >= PLATEAU; }

    String state() { return floor == null ? "no floor" : floor.diagnostics; }

    private Move decide(Bot bot, Board board, int destination, int n) {
        int here = bot.member.cell;
        if (here < 0 || here >= board.tiles.length) return null;
        boolean rooted = bot.effect(BuffIndicator.ROOTS);
        boolean wounded = bot.member.hp * 2 <= bot.member.maxHp;
        Move heal = needsTreatment(bot) ? item(bot, bot.named(PotionOfHealing.class), Potion.AC_DRINK, "recover HP") : null;
        if (bot.member.hp * 3 <= bot.member.maxHp && bot.allows(heal, n)) return heal;
        if (!rooted && (board.danger[here] || wounded && board.pylonEnergy[here])) {
            Route escape = new Route(bot, board, here, false, true, n);
            int safe = escape.best(cell -> board.danger[cell] || board.pylonEnergy[cell] ? UNREACHABLE : escape.distance[cell]);
            if (safe >= 0) return escape.step(safe, "escape marked hazard");
        }
        if (bot.effect(BuffIndicator.FIRE) && !rooted && (board.tiles[here] & 255) != Terrain.WATER) {
            for (int cell : board.neighbors(here)) {
                if ((board.tiles[cell] & 255) == Terrain.WATER && board.occupied[cell] == 0
                        && !board.danger[cell] && !board.pylonEnergy[cell] && !board.reserved[cell] && bot.allows(MOVE, cell, n)) {
                    return simple(bot, MOVE, cell, "extinguish burning in water");
                }
            }
        }
        if (bot.allows(heal, n)) return heal;
        if (wounded && !rooted && bot.effect(BuffIndicator.HEALING)) {
            Move retreat = retreat(bot, board, n);
            if (retreat != null) return retreat;
            if (!board.danger[here] && board.pressure(here) == 0 && !bot.effect(BuffIndicator.FIRE)
                    && !bot.effect(BuffIndicator.OOZE) && !bot.effect(BuffIndicator.POISON)
                    && !bot.effect(BuffIndicator.BLEEDING) && !bot.effect(BuffIndicator.DEFERRED)) {
                return simple(bot, WAIT, 0, "let healing take effect");
            }
        }
        if (bot.effect(BuffIndicator.HUNGER) || bot.effect(BuffIndicator.STARVATION)) {
            Wire.Stack food = bot.snapshot.inventory.stream().filter(s -> food(s.image)).findFirst().orElse(null);
            Move eat = item(bot, food, Food.AC_EAT, "eat ration");
            if (bot.allows(eat, n)) return eat;
        }
        if (floor.depth >= 21 && !bot.effect(BuffIndicator.LIGHT)) {
            Move light = item(bot, bot.item(TORCH), Torch.AC_LIGHT, "light a torch");
            if (bot.allows(light, n)) return light;
        }

        // Attacks require this seat's visibility even though paths use party map knowledge.
        int reach = bot.weaponReach();
        Wire.Entity target = null;
        for (Wire.Entity entity : bot.snapshot.entities) {
            if (entity.kind != Wire.Kind.MOB || !board.attackable(entity) || !bot.allows(ATTACK, entity.id, n)
                    || !board.canStrike(here, entity.cell, reach)) continue;
            if (target == null || enemyPriority(entity) < enemyPriority(target)) target = entity;
        }
        if (target != null && !board.renewableSummon(target)) return simple(bot, ATTACK, target.id, "melee " + target.name);
        if (rooted) return target == null ? simple(bot, WAIT, 0, "wait out roots")
                : simple(bot, ATTACK, target.id, "defend while rooted");
        Move gear = gear(bot, n);
        if (gear != null) return gear;
        Route path = new Route(bot, board, here, false, false, n);
        if (board.locked && board.energized) {
            // A pylon can cut off every safe route. Prefer dry ground, but cross power when
            // it is the only way to reach the active pylon or discover where it is.
            Move approach = approachPylon(path, board.activePylon, reach);
            if (approach != null) return approach;
            if (!wounded && bot.member.hp > 24 && (board.activePylon != null || n - lastProgress >= 24)) {
                Route acrossPower = new Route(bot, board, here, false, false, true, n);
                approach = approachPylon(acrossPower, board.activePylon, reach);
                if (approach != null) return approach;
                if (n - lastProgress >= 24) path = acrossPower;
            }
        }
        Route route = path;
        for (Wire.Entity grave : bot.snapshot.entities) {
            if (grave.kind == Wire.Kind.TOMB && board.safeToRevive(grave.cell) && board.distance(here, grave.cell) == 1
                    && bot.allows(REVIVE, grave.id, n)) {
                return simple(bot, REVIVE, grave.id, "revive " + grave.name);
            }
        }
        if (board.locked && board.yog >= 0) {
            if (board.shieldedFist()) {
                // The shield persists when fog hides Yog. Draw the fist out before fighting it.
                if (board.distance(here, board.yog) < 7) {
                    int lure = route.best(cell -> board.distance(cell, board.yog) >= 7 ? route.distance[cell] : UNREACHABLE);
                    if (lure >= 0) return route.step(lure, "draw fist away from Yog");
                }
            } else {
                // Summons replenish until Yog dies. Close on the boss whenever a lane is open.
                int boss = approachEnemy(bot, board, route, n, UNREACHABLE, false);
                if (boss >= 0) return route.step(boss, "close on the boss");
                if (!board.fist) {
                    int gap = board.distance(here, board.yog);
                    int advance = route.best(cell -> {
                        int distance = board.distance(cell, board.yog);
                        return distance == 0 || distance >= gap ? UNREACHABLE
                                : distance * board.tiles.length + route.distance[cell];
                    });
                    if (advance >= 0) return route.step(advance, "regain sight of Yog");
                }
            }
        }
        if (board.spawner != null) {
            Move spawner = route.step(route.attackPosition(board.spawner.cell, reach), "approach demon spawner");
            if (bot.allows(spawner, n)) return spawner;
        }
        // Kill the summoner or reach the stairs instead of farming a skeleton that will spawn again.
        Move travel = destination < 0 ? null : route.step(destination, "gather at stairs");
        // Once there is a clear path to an assigned tile, don't undo the joint formation
        // to chase a mob seen by a different seat. Immediate attacks and hazards were handled above.
        if (bot.allows(travel, n)) return travel;
        if (destination == here) return target == null ? null : simple(bot, ATTACK, target.id, "defend stair formation");
        int summoner = approachEnemy(bot, board, route, n, 6, true);
        if (summoner >= 0) return route.step(summoner, "approach necromancer");
        if (target != null) {
            return simple(bot, ATTACK, target.id, "melee " + target.name);
        }
        // Clear ranged threats before retrying a formation that they can keep blocking.
        if (board.yog < 0 || !board.locked) {
            int pursue = approachEnemy(bot, board, route, n, board.locked ? UNREACHABLE : 6, false);
            if (pursue >= 0) return route.step(pursue, "approach enemy");
        }
        for (Wire.Entity grave : bot.snapshot.entities) {
            if (grave.kind != Wire.Kind.TOMB || !board.safeToRevive(grave.cell)) continue;
            Move rescue = route.step(route.near(grave.cell), "approach fallen teammate");
            if (bot.allows(rescue, n)) return rescue;
        }
        if (destination >= 0) return null;
        if (bot.keys.contains("WornKey")) {
            int exitLock = route.best(cell -> (board.tiles[cell] & 255) == Terrain.LOCKED_EXIT
                    ? route.distance[cell] : UNREACHABLE);
            if (exitLock >= 0) return route.step(exitLock, "unlock exit with worn key");
        }
        Wire.Entity loot = null;
        int lootScore = UNREACHABLE;
        for (Wire.Entity entity : board.heaps.values()) {
            int priority = lootPriority(entity);
            if (priority == UNREACHABLE || board.reserved[entity.cell]) continue;
            int dist = route.distance[entity.cell];
            int score = dist * 4 + priority;
            if (dist >= UNREACHABLE || score >= lootScore || dist > (priority < 0 ? 100 : 5)) continue;
            if (dist <= 1 && (bot.snapshot.visible[entity.cell] == 0 || !bot.allows(NATIVE_CELL, entity.cell, n))) continue;
            loot = entity;
            lootScore = score;
        }
        if (loot != null) {
            if (route.distance[loot.cell] <= 1) return simple(bot, NATIVE_CELL, loot.cell, "collect " + loot.name);
            return route.step(loot.cell, "approach " + loot.name);
        }
        int explore = route.best(cell -> {
            int frontier = board.frontier(cell);
            if (frontier == 0) return UNREACHABLE;
            return route.distance[cell] * 4 + 9 * Math.min(20, floor.visits[cell]) - frontier;
        });
        if (!floor.mapped && (explore < 0 || n - lastProgress >= 32)) {
            Move mapping = item(bot, bot.named(ScrollOfMagicMapping.class), Scroll.AC_READ, "find unseen routes");
            if (bot.allows(mapping, n)) { floor.mapped = true; return mapping; }
        }
        if (explore >= 0) return route.step(explore, "reveal frontier");
        // A known floor can still have an unvisited trigger (e.g. after a boss rebuilds its arena).
        int unvisited = route.best(cell -> floor.visits[cell] == 0 ? route.distance[cell] : UNREACHABLE);
        if (unvisited >= 0) return route.step(unvisited, "explore unvisited floor");
        int search = route.best(cell -> floor.searched[cell] < 2 && board.wallNeighbors(cell) > 0
                ? route.distance[cell] * 4 + 12 * floor.searched[cell] - board.wallNeighbors(cell) : UNREACHABLE);
        if (board.wallNeighbors(here) > 0 && floor.searched[here] < 2 && bot.allows(SEARCH, 0, n)) {
            floor.searched[here]++;
            return simple(bot, SEARCH, 0, "check walls for a hidden route");
        }
        if (search >= 0) return route.step(search, "approach unsearched wall");
        if (board.locked || bot.member.hp < bot.member.maxHp && !bot.effect(BuffIndicator.STARVATION)) {
            return simple(bot, WAIT, 0, "advance boss phase or recover");
        }
        return null;
    }

    private static boolean needsTreatment(Bot bot) {
        return bot.effect(BuffIndicator.POISON) || bot.effect(BuffIndicator.BLEEDING)
                || bot.member.hp * 3 <= bot.member.maxHp * 2
                && (!bot.effect(BuffIndicator.HEALING) || bot.member.hp * 3 <= bot.member.maxHp);
    }

    private static Move retreat(Bot bot, Board board, int n) {
        int here = bot.member.cell;
        int pressure = board.pressure(here), escape = -1;
        if (pressure == 0) return null;
        for (int next : board.neighbors(here)) {
            if (board.occupied[next] != 0 || board.reserved[next] || board.danger[next] || board.pylonEnergy[next]
                    || !board.walkable(bot, next) || (board.tiles[next] & 255) == Terrain.TRAP
                    || !bot.allows(MOVE, next, n)) continue;
            int remaining = board.pressure(next);
            if (remaining < pressure) {
                pressure = remaining;
                escape = next;
            }
        }
        return escape < 0 ? null : simple(bot, MOVE, escape, "disengage to recover");
    }

    private static Move approachPylon(Route route, Wire.Entity pylon, int reach) {
        return pylon == null ? null : route.step(route.attackPosition(pylon.cell, reach), "approach active pylon");
    }

    private static int approachEnemy(Bot bot, Board board, Route route, int n, int range, boolean summonersOnly) {
        int pursue = -1, enemyScore = UNREACHABLE;
        int reach = bot.weaponReach();
        for (Wire.Entity enemy : board.mobs.values()) {
            if (board.renewableSummon(enemy) || summonersOnly && !board.summoner(enemy)
                    || !board.attackable(enemy) || !bot.allows(ATTACK, enemy.id, n)) continue;
            int next = route.attackPosition(enemy.cell, reach);
            int distance = next < 0 ? UNREACHABLE : route.distance[next];
            if (distance == 0 || distance >= range || !bot.allows(MOVE, route.hop[next], n)) continue;
            int score = distance * 6 + enemyPriority(enemy);
            if (score < enemyScore) { pursue = next; enemyScore = score; }
        }
        return pursue;
    }

    private static Map<Bot, Integer> formation(List<Bot> party, Stair stairs, Board board, boolean ignoreParty, int n) {
        List<List<Integer>> choices = new ArrayList<>(party.size());
        List<Route> paths = new ArrayList<>(party.size());
        // Only a handful of slots around a stair rectangle are needed (one distinct slot per living hero).
        for (Bot bot : party) {
            Route path = new Route(bot, board, bot.member.cell, ignoreParty, false, n);
            paths.add(path);
            List<Integer> cells = new ArrayList<>();
            for (int y = Math.max(0, stairs.top - 1); y <= Math.min(board.height - 1, stairs.bottom + 1); y++) {
                for (int x = Math.max(0, stairs.left - 1); x <= Math.min(board.width - 1, stairs.right + 1); x++) {
                    int cell = x + y * board.width;
                    if (path.distance[cell] < UNREACHABLE && board.walkable(bot, cell)
                            && (board.tiles[cell] & 255) != Terrain.TRAP) cells.add(cell);
                }
            }
            cells.sort(Comparator.comparingInt((Integer c) -> path.distance[c] * 2 + (stairs.inside(c, board, 0) ? 0 : 1))
                    .thenComparingInt(c -> c));
            if (cells.isEmpty()) return Map.of();
            List<Integer> best = new ArrayList<>(cells.subList(0, Math.min(cells.size(), party.size() + 1)));
            for (int cell : cells) {
                if (!stairs.inside(cell, board, 0)) continue;
                if (!best.contains(cell)) best.add(cell);
                break;
            }
            choices.add(best);
        }
        int[] layout = new int[party.size()];
        int[] best = new int[party.size()];
        if (assign(0, 0, false, layout, best, UNREACHABLE, choices, paths, stairs, board) == UNREACHABLE) return Map.of();
        Map<Bot, Integer> result = new HashMap<>();
        for (int i = 0; i < party.size(); i++) result.put(party.get(i), best[i]);
        return result;
    }

    private static int assign(int i, int cost, boolean onStairs, int[] layout, int[] best, int limit,
                              List<List<Integer>> choices, List<Route> paths, Stair stairs, Board board) {
        if (cost >= limit) return limit;
        if (i == choices.size()) {
            if (!onStairs) return limit;
            System.arraycopy(layout, 0, best, 0, layout.length);
            return cost;
        }
        for (int cell : choices.get(i)) {
            boolean used = false;
            for (int j = 0; j < i; j++) used |= layout[j] == cell;
            if (used) continue;
            layout[i] = cell;
            limit = assign(i + 1, cost + paths.get(i).distance[cell], onStairs || stairs.inside(cell, board, 0),
                    layout, best, limit, choices, paths, stairs, board);
        }
        return limit;
    }

    private static List<Move> stairMoves(Move step, List<Bot> party, boolean synchronizedCombat) {
        if (!synchronizedCombat) return List.of(step);
        List<Move> moves = new ArrayList<>(party.size());
        moves.add(step);
        for (Bot other : party) if (other != step.bot) moves.add(simple(other, WAIT, 0, "hold stair formation"));
        return moves;
    }

    // If the normal shortest-path assignment is blocked by teammates in an approach corridor,
    // search a small joint position space and keep that plan until a publication invalidates it.
    private static StairPlan gatherTogether(List<Bot> party, Stair stair, Board board, int n) {
        int limit = 1500;
        long positions = 0;
        int[][] approach = new int[party.size()][], platform = new int[party.size()][];
        for (int i = 0; i < party.size(); i++) {
            Bot bot = party.get(i);
            int cell = bot.member.cell;
            if (!canForm(bot, board)) return null;
            approach[i] = stairDistances(bot, board, stair, 1);
            platform[i] = stairDistances(bot, board, stair, 0);
            positions |= (long) cell << (i * 16);
        }
        int initialGap = formationGap(positions, approach, platform);
        if (initialGap == 0 || initialGap >= UNREACHABLE) return null;
        PriorityQueue<FormationStep> queue = new PriorityQueue<>(Comparator
                .comparingInt((FormationStep step) -> step.cost + 2 * step.estimate)
                .thenComparingInt(step -> step.estimate).thenComparingLong(step -> step.positions));
        Map<Long, Integer> seen = new HashMap<>();
        queue.add(new FormationStep(positions, 0, initialGap, -1, -1, null));
        seen.put(positions, 0);
        for (int tried = 0; tried < limit && !queue.isEmpty(); tried++) {
            FormationStep state = queue.remove();
            if (state.cost != seen.get(state.positions)) continue;
            if (state.estimate == 0) return new StairPlan(stair.center, party, state);
            for (int i = 0; i < party.size(); i++) {
                Bot bot = party.get(i);
                int shift = i * 16;
                int from = (int) (state.positions >>> shift & 65535);
                for (int to : board.neighbors(from)) {
                    if (approach[i][to] == UNREACHABLE || state.cost == 0 && !bot.allows(MOVE, to, n)) continue;
                    boolean occupied = false;
                    for (int j = 0; j < party.size(); j++) occupied |= (state.positions >>> (j * 16) & 65535) == to;
                    if (occupied) continue;
                    long next = state.positions & ~(65535L << shift) | (long) to << shift;
                    int cost = state.cost + 1;
                    if (cost >= seen.getOrDefault(next, UNREACHABLE)) continue;
                    int gap = formationGap(next, approach, platform);
                    if (gap >= UNREACHABLE) continue;
                    seen.put(next, cost);
                    queue.add(new FormationStep(next, cost, gap, i, to, state));
                }
            }
        }
        return null;
    }

    private static boolean canForm(Bot bot, Board board) {
        int cell = bot.member.cell;
        return cell >= 0 && cell < board.tiles.length && !board.danger[cell] && bot.client.deciding()
                && bot.member.decision == Wire.Decision.THINKING && !bot.member.autoActing
                && !bot.effect(BuffIndicator.ROOTS) && !bot.effect(BuffIndicator.FIRE)
                && (!needsTreatment(bot) || bot.named(PotionOfHealing.class) == null);
    }

    // Distances ignore teammates but respect walls and locked doors so a distant seat
    // doesn't make the joint search give up or look for a straight line through a wall.
    private static int[] stairDistances(Bot bot, Board board, Stair stair, int margin) {
        int[] distance = new int[board.tiles.length], queue = new int[distance.length];
        Arrays.fill(distance, UNREACHABLE);
        int head = 0, tail = 0;
        for (int cell = 0; cell < distance.length; cell++) {
            if (stair.inside(cell, board, margin) && board.occupied[cell] >= 0 && !board.danger[cell]
                    && board.walkable(bot, cell) && (board.tiles[cell] & 255) != Terrain.TRAP) {
                distance[cell] = 0;
                queue[tail++] = cell;
            }
        }
        while (head < tail) {
            int cell = queue[head++];
            for (int next : board.neighbors(cell)) {
                if (distance[next] != UNREACHABLE || board.occupied[next] < 0 || board.danger[next]
                        || !board.walkable(bot, next)) continue;
                distance[next] = distance[cell] + 1;
                queue[tail++] = next;
            }
        }
        return distance;
    }

    private static int formationGap(long positions, int[][] approach, int[][] platform) {
        int gap = 0, extraToPlatform = UNREACHABLE;
        for (int i = 0; i < approach.length; i++) {
            int cell = (int) (positions >>> (i * 16) & 65535);
            int dist = approach[i][cell];
            if (dist == UNREACHABLE) return UNREACHABLE;
            gap += dist;
            if (platform[i][cell] != UNREACHABLE) extraToPlatform = Math.min(extraToPlatform, platform[i][cell] - dist);
        }
        return extraToPlatform == UNREACHABLE ? UNREACHABLE : gap + extraToPlatform;
    }

    private static final class FormationStep {
        final long positions;
        final int cost, estimate, seat, next;
        final FormationStep previous;
        FormationStep(long positions, int cost, int estimate, int seat, int next, FormationStep previous) {
            this.positions = positions; this.cost = cost; this.estimate = estimate; this.seat = seat; this.next = next;
            this.previous = previous;
        }
    }

    private static final class StairPlan {
        final int center;
        final List<Bot> party;
        final ArrayDeque<FormationStep> steps = new ArrayDeque<>();

        StairPlan(int center, List<Bot> party, FormationStep last) {
            this.center = center;
            this.party = party;
            for (FormationStep step = last; step.previous != null; step = step.previous) steps.addFirst(step);
        }

        Move take(List<Bot> living, Stair stair, Board board, int n) {
            FormationStep step = steps.peekFirst();
            if (step == null || center != stair.center || !party.equals(living)) return null;
            for (int i = 0; i < party.size(); i++) {
                Bot bot = party.get(i);
                if (!canForm(bot, board) || bot.member.cell != (step.previous.positions >>> (i * 16) & 65535)) return null;
            }
            Bot bot = party.get(step.seat);
            if (board.occupied[step.next] != 0 || board.danger[step.next] || !board.walkable(bot, step.next)
                    || !bot.allows(MOVE, step.next, n)) return null;
            steps.removeFirst();
            return simple(bot, MOVE, step.next, "clear stair bottleneck");
        }
    }

    private static int answer(Bot bot, Wire.Prompt prompt) {
        switch (prompt.kind) {
            case SUBCLASS: case ABILITY: case UPGRADE: return 1;
            case ITEM:
                for (int id : new int[]{bot.weapon, bot.armor}) if (prompt.itemIds.contains(id)) return id;
                return 0;
            case OPTIONS:
                String title = prompt.title.toLowerCase(Locale.ROOT);
                if (title.contains("ascen") || prompt.options.stream().anyMatch(s -> s.equalsIgnoreCase("Revive"))) return 1;
                return 0;
            default: return 0;
        }
    }

    private static Move gear(Bot bot, int n) {
        Move strength = item(bot, bot.named(PotionOfStrength.class), Potion.AC_DRINK, "raise strength");
        if (bot.allows(strength, n)) return strength;
        Wire.Stack might = bot.named(RingOfMight.class);
        if (might != null && !might.equipped && !bot.cursed(might.id)) {
            Move equip = item(bot, might, EquipableItem.AC_EQUIP, "equip " + might.name);
            if (bot.allows(equip, n)) return equip;
        }
        for (Wire.Stack owned : bot.snapshot.inventory) {
            if (owned.equipped) continue;
            int tier = weaponTier(owned.image);
            boolean armor = tier == 0 && owned.image >= ARMOR_CLOTH && owned.image <= ARMOR_PLATE;
            if (armor) tier = owned.image - ARMOR_CLOTH + 1;
            if (tier <= 0 || bot.cursed(owned.id)) continue;
            int level = bot.level(owned.id);
            int requirement = 8 + tier * 2 - (int) ((Math.sqrt(8.0 * Math.max(0, level) + 1) - 1) / 2);
            int currentId = armor ? bot.armor : bot.weapon;
            Wire.Stack equipped = bot.itemById(currentId);
            int currentTier = equipped == null ? 0 : armor ? Math.min(5, equipped.image - ARMOR_CLOTH + 1) : weaponTier(equipped.image);
            Move swap = item(bot, owned, EquipableItem.AC_EQUIP, "equip " + owned.name);
            if (requirement <= bot.member.str && tier + level > currentTier + bot.level(currentId)
                    && bot.allows(swap, n)) return swap;
        }
        Move progress = item(bot, bot.item(MASK), "WEAR", "select subclass");
        if (bot.allows(progress, n)) return progress;
        progress = item(bot, bot.item(CROWN), "WEAR", "select armor ability");
        if (bot.allows(progress, n)) return progress;
        Move upgrade = item(bot, bot.named(ScrollOfUpgrade.class), Scroll.AC_READ, "upgrade gear");
        return bot.allows(upgrade, n) ? upgrade : null;
    }

    private static int weaponTier(int image) {
        if (image < WORN_SHORTSWORD || image >= SPIRIT_BOW) return 0;
        return Math.min(5, 1 + (image - WORN_SHORTSWORD) / 8);
    }

    private static int lootPriority(Wire.Entity heap) {
        if (heap.image == AMULET || heap.image == IRON_KEY || heap.image == WORN_KEY) return -100;
        if (heap.image == MASK || heap.image == CROWN) return -20;
        if (heap.visual.equals("FOR_SALE") || heap.visual.equals("LOCKED_CHEST") || heap.visual.equals("CRYSTAL_CHEST")) {
            return UNREACHABLE;
        }
        if (food(heap.image) || heap.name.equalsIgnoreCase(Messages.get(PotionOfHealing.class, "name"))) return 0;
        if (heap.image == GOLD || heap.image == CHEST || heap.image == BONES || weaponTier(heap.image) > 0
                || heap.image >= ARMOR_CLOTH && heap.image <= ARMOR_PLATE
                || heap.name.equalsIgnoreCase(Messages.get(ScrollOfUpgrade.class, "name"))) return 9;
        return UNREACHABLE;
    }

    private static boolean food(int image) { return image == RATION || image == PASTY || image == MEAT_PIE; }
    private static int enemyPriority(Wire.Entity e) {
        return e.visual.contains("Pylon") ? -20 : e.visual.contains("Fist") || e.visual.equals("YogSprite") ? -14
                : e.visual.contains("SpawnerSprite") || e.visual.contains("Necromancer") ? -12
                : e.visual.contains("NecroSkeleton") ? 20 : Math.min(10, e.hp / 8);
    }

    private static Move simple(Bot bot, Wire.Command cmd, int target, String why) {
        return new Move(bot, cmd, target, null, why);
    }
    private static Move item(Bot bot, Wire.Stack item, String token, String why) {
        return item == null ? null : new Move(bot, ITEM_ACTION, item.id, token, why);
    }

    static final class Move {
        final Bot bot;
        final Wire.Command command;
        final int target;
        final String token, why;
        Move(Bot bot, Wire.Command command, int target, String token, String why) {
            this.bot = bot; this.command = command; this.target = target; this.token = token; this.why = why;
        }
        String key() { return key(command, target) + (token == null ? "" : ":" + token); }
        static String key(Wire.Command command, int target) { return command.name() + ':' + target; }
        void send(int n) {
            bot.sent(this, n);
            if (command == ITEM_ACTION) bot.client.itemAction(target, token);
            else if (command == PROMPT_RESPONSE) bot.client.respond(bot.client.prompt(), target);
            else bot.client.action(command, target);
        }
    }

    static final class Bot {
        final RoomClient client;
        Wire.Snapshot snapshot;
        Wire.Member member;
        MirrorState observedMirror;
        JSONObject map, entities;
        final Map<Integer, JSONObject> gear = new HashMap<>(), mobs = new HashMap<>();
        final Set<String> keys = new HashSet<>();
        final Map<String, Integer> blocked = new HashMap<>();
        int weapon, armor, signal, lastInput;
        long messages;
        boolean downed;
        Move last, pending;
        int sentRound, sentDepth, sentPrompt;
        Bot(RoomClient client) { this.client = client; }

        void observe(int n) throws IOException {
            Wire.Snapshot next = client.snapshot();
            if (snapshot == null || snapshot.depth != next.depth || snapshot.branch != next.branch) blocked.clear();
            snapshot = next;
            member = client.member();
            MirrorState mirror = client.mirror();
            // RoomClient has already validated the remote mirror on its decoder lane.
            MirrorState before = observedMirror;
            if (before == mirror) return;
            observedMirror = mirror;
            if (mirror.changed(before, MirrorSections.MAP)) map = object(mirror, MirrorSections.MAP);
            if (mirror.changed(before, MirrorSections.ENTITIES)) {
                entities = object(mirror, MirrorSections.ENTITIES);
                mobs.clear();
                for (JSONObject mob : objects(entities, "mobs")) mobs.put(mob.optInt("id"), mob);
            }
            if (mirror.changed(before, MirrorSections.INVENTORY)) {
                gear.clear();
                JSONObject inventory = object(mirror, MirrorSections.INVENTORY);
                JSONArray ids = inventory.optJSONArray("itemIds");
                int i = 0;
                weapon = armor = 0;
                for (String slot : new String[]{"weapon", "armor", "artifact", "misc", "ring", "second_wep"}) {
                    JSONObject equipped = inventory.optJSONObject(slot);
                    if (equipped == null) continue;
                    int id = ids.optInt(i++);
                    if (slot.equals("weapon")) weapon = id;
                    if (slot.equals("armor")) armor = id;
                    gear.put(id, equipped);
                }
                readBag(inventory, ids, i);
            }
            if (mirror.changed(before, MirrorSections.JOURNAL)) {
                keys.clear();
                for (JSONObject record : objects(object(mirror, MirrorSections.JOURNAL), "records")) {
                    JSONObject key = record.optJSONObject("key");
                    if (key != null && key.optInt("depth") == next.depth) keys.add(type(key));
                }
            }
            blocked.values().removeIf(until -> until <= n);
        }

        private int readBag(JSONObject bag, JSONArray ids, int i) {
            for (JSONObject item : objects(bag, "inventory")) {
                gear.put(ids.optInt(i++), item);
                i = readBag(item, ids, i);
            }
            return i;
        }
        boolean settled() {
            if (pending == null) return false;
            Wire.Snapshot seen = client.snapshot();
            if (seen != null && (seen.depth != sentDepth || seen.round != sentRound || promptId() != sentPrompt)) {
                pending = null;
                signal++;
                return true;
            }
            return false;
        }
        void sent(Move move, int n) {
            pending = last = move;
            lastInput = n;
            sentRound = snapshot.round;
            sentDepth = snapshot.depth;
            sentPrompt = promptId();
        }
        void rejected(int n) {
            if (last != null) blocked.put(last.key(), n + 16);
            pending = null;
            signal++;
        }
        int promptId() { return client.prompt() == null ? 0 : client.prompt().id; }
        boolean allows(Wire.Command cmd, int cell, int n) { return blocked.getOrDefault(Move.key(cmd, cell), 0) <= n; }
        boolean allows(Move move, int n) { return move != null && blocked.getOrDefault(move.key(), 0) <= n; }
        boolean effect(int icon) { return member.effects.stream().anyMatch(e -> e.icon == icon); }
        boolean carries(int image) { return item(image) != null; }
        boolean cursed(int id) {
            JSONObject item = gear.get(id);
            return item != null && item.optBoolean("cursedKnown") && item.optBoolean("cursed");
        }
        int level(int id) {
            JSONObject item = gear.get(id);
            return item == null || !item.optBoolean("levelKnown") ? 0 : item.optInt("level");
        }
        Wire.Stack item(int sprite) {
            for (Wire.Stack stack : snapshot.inventory) if (stack.image == sprite) return stack;
            return null;
        }
        Wire.Stack itemById(int id) {
            for (Wire.Stack stack : snapshot.inventory) if (stack.id == id) return stack;
            return null;
        }
        int weaponReach() {
            Wire.Stack equipped = itemById(weapon);
            if (equipped == null) return 1;
            if (equipped.image == WHIP) return 3;
            return equipped.image == SPEAR || equipped.image == GLAIVE ? 2 : 1;
        }
        Wire.Stack named(Class<?> item) {
            String name = Messages.get(item, "name");
            for (Wire.Stack stack : snapshot.inventory) if (stack.name.equalsIgnoreCase(name)) return stack;
            return null;
        }
    }

    private static JSONObject object(MirrorState state, int segment) throws IOException {
        return new JSONObject(state.text(segment));
    }
    private static List<JSONObject> objects(JSONObject parent, String name) {
        JSONArray array = parent.optJSONArray(name);
        if (array == null) return List.of();
        List<JSONObject> entries = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) entries.add(array.optJSONObject(i));
        return entries;
    }
    private static String type(JSONObject record) {
        String name = record.optString("__className");
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private static final class Stair {
        final int center, left, right, top, bottom;
        final String type;
        Stair(JSONObject row) {
            center = row.optInt("center", -1);
            left = row.optInt("left"); right = row.optInt("right"); top = row.optInt("top"); bottom = row.optInt("bottom");
            type = row.optString("type");
        }
        boolean inside(int cell, Board board, int margin) {
            int x = cell % board.width, y = cell / board.width;
            return cell >= 0 && x >= left - margin && x <= right + margin && y >= top - margin && y <= bottom + margin;
        }
        boolean gathered(List<Bot> living, Board board) {
            boolean onStairs = false;
            for (Bot bot : living) {
                if (!inside(bot.member.cell, board, 1) || bot.member.decision == Wire.Decision.AUTO_WAIT
                        || bot.effect(BuffIndicator.ROOTS)) return false;
                onStairs |= inside(bot.member.cell, board, 0);
            }
            return onStairs;
        }
    }

    private static final class Board {
        final byte[] tiles;
        final boolean[] pylonEnergy;
        final boolean[] reserved, danger, barriers;
        final int[] occupied;
        final int width, height;
        final int[][] adjacent;
        final Map<Integer, Wire.Entity> mobs = new LinkedHashMap<>(), heaps = new LinkedHashMap<>();
        final Map<Integer, JSONObject> mobState = new HashMap<>();
        final Map<Integer, Stair> stairs = new LinkedHashMap<>();
        final boolean locked;
        int yog;
        Wire.Entity activePylon, spawner;
        boolean energized;
        boolean fist;
        Board(List<Bot> bots, Bot lead, int[][] adjacent, int observedYog) {
            Wire.Snapshot view = lead.snapshot;
            width = view.width;
            height = view.height;
            this.adjacent = adjacent;
            yog = observedYog;
            tiles = new byte[view.tiles.length];
            Arrays.fill(tiles, (byte) UNKNOWN);
            reserved = new boolean[tiles.length];
            danger = new boolean[tiles.length];
            pylonEnergy = new boolean[tiles.length];
            barriers = new boolean[tiles.length];
            occupied = new int[tiles.length];
            locked = lead.map.optBoolean("locked");
            for (Bot bot : bots) {
                Wire.Snapshot s = bot.snapshot;
                if (bot.member.hp <= 0 || s.depth != view.depth || s.branch != view.branch) continue;
                for (int i = 0; i < tiles.length; i++) {
                    if (s.visible[i] != 0 || (tiles[i] & 255) == UNKNOWN) tiles[i] = s.tiles[i];
                }
                occupied[bot.member.cell] = bot.member.id;
                for (JSONObject row : objects(bot.map, "transitions")) {
                    Stair candidate = new Stair(row);
                    Stair existing = stairs.get(candidate.center);
                    if (candidate.center >= 0 && (existing == null
                            || candidate.right - candidate.left + candidate.bottom - candidate.top
                            > existing.right - existing.left + existing.bottom - existing.top)) stairs.put(candidate.center, candidate);
                }
                for (Wire.Entity e : s.entities) {
                    if (e.kind == Wire.Kind.MOB) {
                        mobs.putIfAbsent(e.id, e);
                        occupied[e.cell] = -1;
                        JSONObject record = bot.mobs.get(e.id);
                        if (record != null) {
                            String kind = type(record);
                            if (kind.equals("YogDzewa")) yog = e.cell;
                            else if (kind.equals("DemonSpawner")) spawner = e;
                            else if (kind.equals("Pylon") && record.optString("alignment").equals("ENEMY")) activePylon = e;
                        }
                        fist |= e.visual.contains("Fist");
                    } else if (e.kind == Wire.Kind.HEAP) {
                        heaps.putIfAbsent(e.cell, e);
                        if (e.image == TENGU_BOMB) markHazard(e.cell, 2);
                        if (e.image == TENGU_SHOCKER) markHazard(e.cell, 1);
                    }
                }
                mobState.putAll(bot.mobs);
                for (JSONObject row : objects(bot.entities, "targeted_cells")) {
                    int cell = row.optInt("pos", -1);
                    if (cell >= 0 && cell < tiles.length) danger[cell] = true;
                }
                for (JSONObject blob : objects(bot.entities, "blobs")) {
                    String kind = type(blob);
                    boolean barrier = kind.equals("MagicalFireRoom$EternalFire");
                    boolean power = kind.equals("CavesBossLevel$PylonEnergy");
                    if (!barrier && !power && !harmfulBlob(kind)) continue;
                    JSONArray density = blob.optJSONArray("cur");
                    int start = blob.optInt("start", -1);
                    if (density == null || start < 0 || start > danger.length - density.length()) continue;
                    for (int i = 0; i < density.length(); i++) {
                        if (density.optInt(i) <= 0) continue;
                        int cell = start + i;
                        if (power) {
                            pylonEnergy[cell] = energized = true;
                            continue;
                        }
                        danger[cell] = true;
                        if (barrier) {
                            barriers[cell] = true;
                            for (int next : neighbors(cell)) {
                                if (next % width == cell % width || next / width == cell / width) danger[next] = true;
                            }
                        }
                    }
                }
            }
        }
        private static boolean harmfulBlob(String type) {
            switch (type) {
                case "Fire": case "CorrosiveGas": case "ToxicGas": case "Electricity": case "Web":
                case "Tengu$FireAbility$FireBlob": case "Tengu$ShockerAbility$ShockerBlob":
                    return true;
                default:
                    return false;
            }
        }
        private void markHazard(int cell, int radius) {
            // Shockers alternate diagonals and cardinals; either can charge next turn.
            int cx = cell % width, cy = cell / width;
            for (int y = Math.max(0, cy - radius); y <= Math.min(height - 1, cy + radius); y++) {
                for (int x = Math.max(0, cx - radius); x <= Math.min(width - 1, cx + radius); x++) danger[x + y * width] = true;
            }
        }
        Stair stair(boolean ascending) {
            for (Stair stair : stairs.values()) {
                if (ascending ? stair.type.equals("REGULAR_ENTRANCE") || stair.type.equals("SURFACE")
                        : stair.type.equals("REGULAR_EXIT")) return stair;
            }
            return null;
        }
        boolean walkable(Bot bot, int cell) {
            if (barriers[cell]) return false;
            int tile = tiles[cell] & 255;
            if (tile == Terrain.LOCKED_DOOR) return bot.keys.contains("IronKey");
            if (tile == Terrain.LOCKED_EXIT) return bot.keys.contains("WornKey");
            if (tile == Terrain.CRYSTAL_DOOR) return bot.keys.contains("CrystalKey");
            return (Terrain.flags[tile] & Terrain.PASSABLE) != 0 || tile == Terrain.WELL || tile == Terrain.TRAP;
        }
        int pressure(int cell) {
            int score = 0;
            for (Wire.Entity enemy : mobs.values()) {
                int gap = distance(enemy.cell, cell);
                if (gap <= 3 && attackable(enemy)) score += (4 - gap) * (4 - gap);
            }
            return score;
        }
        boolean attackable(Wire.Entity enemy) {
            JSONObject state = mobState.get(enemy.id);
            if (state == null || enemy.hp <= 0 || state.optString("__className").contains(".actors.mobs.npcs.")) return false;
            String type = type(state), alignment = state.optString("alignment");
            if (type.equals("Pylon")) return alignment.equals("ENEMY");
            if (type.equals("DM300") && state.optBoolean("supercharged")) return false;
            if (type.equals("DwarfKing") && state.optInt("phase") == 2) return false;
            if (type.equals("YogDzewa")) return !fist && state.optInt("phase") > 0;
            if (enemy.visual.contains("Fist") && yog >= 0 && distance(enemy.cell, yog) <= 4) return false;
            return !alignment.equals("ALLY") && !alignment.equals("NEUTRAL")
                    && (type.equals("DemonSpawner") || !state.optString("state").equals("PASSIVE"));
        }
        boolean summoner(Wire.Entity enemy) {
            JSONObject state = mobState.get(enemy.id);
            return state != null && (type(state).endsWith("Necromancer") || type(state).equals("DemonSpawner"));
        }
        boolean safeToRevive(int cell) {
            // The native ritual requires ten uninterrupted turns. Fight or evade before committing.
            if (locked || danger[cell]) return false;
            for (Wire.Entity enemy : mobs.values()) {
                if (distance(cell, enemy.cell) <= 6 && attackable(enemy)) return false;
            }
            return true;
        }
        boolean canStrike(int from, int to, int reach) {
            int gap = distance(from, to);
            if (gap == 1) return true;
            if (gap == 0 || gap > reach) return false;
            // Reach follows a short clear path, not just the target's grid distance.
            for (int next : neighbors(from)) {
                if (occupied[next] != 0 || (tiles[next] & 255) == UNKNOWN
                        || (Terrain.flags[tiles[next] & 255] & Terrain.SOLID) != 0) continue;
                if (canStrike(next, to, reach - 1)) return true;
            }
            return false;
        }
        boolean renewableSummon(Wire.Entity enemy) {
            JSONObject state = mobState.get(enemy.id);
            if (state == null) return false;
            String kind = type(state);
            return kind.equals("Necromancer$NecroSkeleton") || kind.startsWith("YogDzewa$");
        }
        boolean shieldedFist() {
            if (yog < 0 || !fist) return false;
            for (Wire.Entity enemy : mobs.values()) {
                if (enemy.visual.contains("Fist") && distance(enemy.cell, yog) <= 4) return true;
            }
            return false;
        }
        int frontier(int cell) {
            int score = 0;
            for (int next : neighbors(cell)) if ((tiles[next] & 255) == UNKNOWN) score++;
            return score;
        }
        int wallNeighbors(int cell) {
            int score = 0;
            for (int next : neighbors(cell)) {
                int tile = tiles[next] & 255;
                if (tile == Terrain.WALL || tile == Terrain.WALL_DECO) score++;
            }
            return score;
        }
        int distance(int a, int b) { return Math.max(Math.abs(a % width - b % width), Math.abs(a / width - b / width)); }
        int[] neighbors(int cell) { return adjacent[cell]; }
    }

    private static int[] neighbors(int cell, int width, int height) {
        int[] out = new int[8];
        int n = 0, x = cell % width, y = cell / width;
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            if ((dx != 0 || dy != 0) && x + dx >= 0 && x + dx < width && y + dy >= 0 && y + dy < height) {
                out[n++] = cell + dx + dy * width;
            }
        }
        return n == out.length ? out : Arrays.copyOf(out, n);
    }

    private static final class Route {
        final Bot bot;
        final Board board;
        final int origin;
        final int[] distance, hop;
        Route(Bot bot, Board board, int origin, boolean ignoreParty, boolean throughDanger, int n) {
            this(bot, board, origin, ignoreParty, throughDanger, false, n);
        }

        Route(Bot bot, Board board, int origin, boolean ignoreParty, boolean throughDanger, boolean throughPower, int n) {
            this.bot = bot; this.board = board; this.origin = origin;
            distance = new int[board.tiles.length];
            hop = new int[distance.length];
            Arrays.fill(distance, UNREACHABLE);
            if (origin < 0 || origin >= distance.length) return;
            int[] queue = new int[distance.length];
            int head = 0, tail = 0;
            queue[tail++] = origin;
            distance[origin] = 0;
            while (head < tail) {
                int from = queue[head++];
                for (int next : board.neighbors(from)) {
                    if (distance[next] != UNREACHABLE || board.occupied[next] < 0
                            || !ignoreParty && board.occupied[next] > 0 || board.reserved[next]
                            || !throughDanger && board.danger[next] || !board.walkable(bot, next)
                            || !throughPower && !throughDanger && board.pylonEnergy[next]
                            || from == origin && !bot.allows(MOVE, next, n)) continue;
                    distance[next] = distance[from] + 1;
                    hop[next] = from == origin ? next : hop[from];
                    queue[tail++] = next;
                }
            }
        }
        int near(int cell) {
            int best = -1, shortest = UNREACHABLE;
            for (int next : board.neighbors(cell)) if (distance[next] < shortest) { best = next; shortest = distance[next]; }
            return best;
        }
        int attackPosition(int cell, int reach) {
            if (reach == 1) return near(cell);
            int best = -1, shortest = UNREACHABLE;
            int x = cell % board.width, y = cell / board.width;
            for (int row = Math.max(0, y - reach); row <= Math.min(board.height - 1, y + reach); row++) {
                for (int col = Math.max(0, x - reach); col <= Math.min(board.width - 1, x + reach); col++) {
                    int next = col + row * board.width;
                    if (distance[next] < shortest && board.canStrike(next, cell, reach)) {
                        best = next;
                        shortest = distance[next];
                    }
                }
            }
            return best;
        }
        int best(java.util.function.IntUnaryOperator score) {
            int best = -1, bestScore = UNREACHABLE;
            for (int c = 0; c < distance.length; c++) {
                if (c == origin || distance[c] == UNREACHABLE) continue;
                int value = score.applyAsInt(c);
                if (value < bestScore) { best = c; bestScore = value; }
            }
            return best;
        }
        Move step(int cell, String why) {
            return cell >= 0 && cell != origin && distance[cell] != UNREACHABLE ? simple(bot, MOVE, hop[cell], why) : null;
        }
    }

    private static final class Floor {
        final int depth, branch;
        final int[] visits, searched, lastPositions = {-1, -1, -1, -1};
        final int[][] neighbors;
        byte[] previousTiles;
        final Map<Integer, Integer> lowestHp = new HashMap<>();
        int known, opened, inventory;
        int yog = -1;
        int spawnerCell = -1, spawnerDeadline = -1;
        boolean spawnerCleared;
        boolean mapped, locked;
        StairPlan stairPlan;
        String diagnostics = "";
        Floor(Wire.Snapshot snapshot) {
            depth = snapshot.depth; branch = snapshot.branch;
            visits = new int[snapshot.tiles.length]; searched = new int[visits.length];
            neighbors = new int[visits.length][];
            for (int c = 0; c < visits.length; c++) neighbors[c] = neighbors(c, snapshot.width, snapshot.height);
        }
        boolean huntSpawner(Board board, byte[] visible, boolean foundStairs, int n) {
            if (depth < 21 || depth >= 25 || branch != 0 || spawnerCleared) return false;
            if (board.spawner != null) spawnerCell = board.spawner.cell;
            else if (spawnerCell >= 0 && visible[spawnerCell] != 0) {
                // Demon spawners are stationary. A visible, empty old position means it died.
                spawnerCleared = true;
                return false;
            }
            if (!foundStairs) return false;
            // Find optional spawners before descending, without indefinitely holding the party.
            if (spawnerDeadline < 0) spawnerDeadline = n + 480;
            return n < spawnerDeadline;
        }

        boolean observe(Board board, List<Bot> bots) {
            int currentKnown = 0, currentOpen = 0, bag = 0;
            boolean progress = false;
            int rebuilt = 0;
            for (int i = 0; i < board.tiles.length; i++) {
                int tile = board.tiles[i] & 255;
                if (tile != UNKNOWN) currentKnown++;
                if ((Terrain.flags[tile] & Terrain.PASSABLE) != 0 && tile != Terrain.DOOR) currentOpen++;
                if (previousTiles != null && tile != UNKNOWN) {
                    int before = previousTiles[i] & 255;
                    if (before != UNKNOWN && ((Terrain.flags[before] ^ Terrain.flags[tile]) & Terrain.PASSABLE) != 0) rebuilt++;
                }
            }
            previousTiles = board.tiles;
            if (rebuilt >= 6 && board.locked) {
                Arrays.fill(visits, 0);
                Arrays.fill(searched, 0);
                Arrays.fill(lastPositions, -1);
                progress = true;
            }
            for (int i = 0; i < bots.size(); i++) {
                Bot bot = bots.get(i);
                if (bot.member.hp <= 0 || bot.snapshot.depth != depth || bot.snapshot.branch != branch) continue;
                int cell = bot.member.cell;
                if (cell >= 0 && cell < visits.length && cell != lastPositions[i]) progress |= visits[cell]++ == 0;
                lastPositions[i] = cell;
                bag += bot.snapshot.inventory.size();
            }
            for (Wire.Entity mob : board.mobs.values()) {
                if (board.renewableSummon(mob)) continue;
                Integer hp = lowestHp.putIfAbsent(mob.id, mob.hp);
                if (hp != null && mob.hp < hp) { lowestHp.put(mob.id, mob.hp); progress = true; }
            }
            progress |= currentKnown > known || currentOpen > opened || bag > inventory || locked != board.locked;
            known = Math.max(currentKnown, known); opened = Math.max(currentOpen, opened);
            inventory = Math.max(bag, inventory); locked = board.locked;
            diagnostics = "known=" + currentKnown + "/" + board.tiles.length + " (" + board.width + "x" + board.height
                    + "), locked=" + locked + ", stairs=" + board.stairs.values().stream()
                    .map(s -> s.type + '@' + s.center + "[" + s.left + "," + s.top + "-" + s.right + "," + s.bottom + "]="
                            + (board.tiles[s.center] & 255))
                    .collect(java.util.stream.Collectors.joining(", "))
                    + ", visible mobs=" + board.mobs.values().stream().limit(12)
                    .map(e -> e.name + '@' + e.cell + '=' + e.hp).collect(java.util.stream.Collectors.joining(", "));
            return progress;
        }
    }
}
