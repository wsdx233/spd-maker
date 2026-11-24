#!/usr/bin/env python3
"""Two-seat TCP smoke for a clean split-floor server launched with --seed 1 --mode split."""
import argparse
from collections import deque
from contextlib import ExitStack
import gzip
import json
from dataclasses import dataclass
import socket
import struct
from time import monotonic

PROTOCOL = 29
MOVE, ATTACK, WAIT, DESCEND, ASCEND, NATIVE_CELL = 0, 1, 2, 6, 8, 10
WALKABLE = {1, 2, 3, 5, 6, 7, 8, 9, 11, 14, 15, 19, 20, 22, 29, 30, 32, 37}
MARK_CELL, MAP_MARK, PING, PONG = 20, 21, 12, 13


def uint(n):
    output = bytearray()
    while n > 127:
        output.append((n & 127) | 128)
        n >>= 7
    output.append(n)
    return bytes(output)


def string(text):
    data = text.encode()
    return uint(len(data)) + data


class Reader:
    def __init__(self, data):
        self.data = data
        self.index = 0

    def take(self, size):
        end = self.index + size
        if end > len(self.data):
            raise EOFError("Truncated packet")
        data = self.data[self.index:end]
        self.index = end
        return data

    def uint(self):
        result = 0
        for bits in range(0, 35, 7):
            byte = self.take(1)[0]
            result |= (byte & 127) << bits
            if byte < 128:
                return result
        raise ValueError("Invalid varint")

    def string(self):
        return self.take(self.uint()).decode()


@dataclass
class Snapshot:
    revision: int
    round: int
    depth: int
    branch: int
    mode: int
    stair: int
    width: int
    height: int
    combat: bool
    tiles: bytes
    entities: list
    inventory: list
    members: dict
    remaining_millis: int
    colors: dict
    intents: dict
    visible: bytes

    @classmethod
    def decode(cls, r):
        integers = [r.uint() for _ in range(9)]
        remaining_millis = r.uint()
        tiles = r.take(integers[6] * integers[7])
        entities = [(r.uint(), r.uint(), r.string(), r.uint(), r.uint(), r.uint(), r.string(), r.uint())
                    for _ in range(r.uint())]
        inventory = [(r.uint(), r.string(), r.uint(), r.uint(), r.string(), r.uint()) for _ in range(r.uint())]
        r.uint()  # theme
        visible = r.take(len(tiles))
        members, colors, intents = {}, {}, {}
        for _ in range(r.uint()):
            seat = r.uint()
            r.string()  # name
            depth, branch, cell, hp, max_hp, level, hero_class, armor = [r.uint() for _ in range(8)]
            for _ in range(r.uint()):
                r.uint()
                r.string()
            members[seat] = (depth, cell - 1, r.uint(), r.uint())  # depth, cell, decision, lock
            colors[seat] = r.uint()
            kind = r.uint()
            if kind:
                cell, detail, turns = r.uint() - 1, r.string(), r.uint()
                intents[seat] = (kind, cell, detail, turns, [r.uint() for _ in range(r.uint())])
        assert r.index == len(r.data), "Trailing snapshot data"
        return cls(*integers, tiles, entities, inventory, members, remaining_millis, colors, intents, visible)

    def hero(self, seat):
        return next(e for e in self.entities if e[:2] == (seat, 0))

    def state(self):
        return (self.depth, self.branch, self.width, self.height, self.tiles, self.entities, self.inventory)


GRID_FOV, GRID_VISITED, GRID_MAPPED = 1, 2, 4
JSON_SECTIONS = {1, 2, 3, 6, 7, 8, 9}


class Mirror:
    def __init__(self):
        self.revision = 0
        self.floor = None
        self.sections = {}
        self.effects_seen = False

    def accept(self, r):
        revision, base, depth, branch, count = (r.uint() for _ in range(5))
        assert revision > self.revision
        if base:
            assert self.revision == base and self.floor == (depth, branch), "Wrong native delta baseline"
        else:
            self.sections.clear()
        self.revision, self.floor = revision, (depth, branch)
        seen = set()
        for _ in range(count):
            segment, plain, zipped = (r.uint() for _ in range(3))
            assert segment not in seen
            seen.add(segment)
            data = gzip.decompress(r.take(zipped))
            assert len(data) == plain
            if segment == 4:
                assert base and 31 <= plain <= 8192, "Effects must not appear on a full baseline"
                self.effects_seen = True
            elif segment == 5:
                width, height = struct.unpack_from(">HH", data)
                assert 3 <= width <= 160 and 3 <= height <= 160 and width * height <= 16384
                assert plain == 4 + 2 * width * height
                terrain, flags = data[4::2], data[5::2]
                assert all(bits < 8 for bits in flags)
                self.sections[5] = (width, height, terrain, flags)
            else:
                assert segment in JSON_SECTIONS
                self.sections[segment] = json.loads(data)
        assert r.index == len(r.data) and set(self.sections) == JSON_SECTIONS | {5}

    def check_view(self, view, seat):
        assert self.floor == (view.depth, view.branch)
        level, entities, self_data = (self.sections[i] for i in (1, 2, 3))
        width, height, terrain, flags = self.sections[5]
        assert not {'map', 'visited', 'mapped', 'fov'}.intersection(level)
        assert (width, height) == (view.width, view.height)
        assert (level['width'], level['height']) == (view.width, view.height)
        assert self_data['hero']['pos'] == view.hero(seat)[3]
        assert self.sections[6]['itemIds'] == [item[0] for item in view.inventory]
        assert all((tile == 255) == (legacy == 255) for legacy, tile in zip(view.tiles, terrain)), "Native map leaks fog"
        for key in ('mobs', 'targeted_cells'):
            assert all(flags[obj['pos']] & GRID_FOV for obj in entities[key]), f"{key} outside native FOV"
        for segment, key in ((8, 'heaps'), (9, 'plants'), (9, 'traps')):
            assert all(terrain[obj['pos']] != 255 and flags[obj['pos']] & (GRID_FOV | GRID_VISITED)
                       for obj in self.sections[segment][key]), f"{key} outside observed terrain"
        for key, ally in entities.items():
            if key.startswith('ally'):
                assert flags[ally['pos']] & GRID_FOV and 'inventory' not in ally


class Seat:
    def __init__(self, stack, address, version, name, token=""):
        self.socket = stack.enter_context(socket.create_connection(address, timeout=10))
        self.reader = stack.enter_context(self.socket.makefile("rb"))
        self.mirror = Mirror()
        self.send(1, uint(PROTOCOL) + string(version) + string(name) + string(token) + uint(0))
        kind, response = self.packet()
        assert kind == 2, (kind, response.string() if kind == 14 else "Expected Welcome")
        self.id, self.token = response.uint(), response.string()
        kind, _ = self.packet()
        assert kind == 6, "Use a clean server instance with no room packs"
        self.send(5)
        self.view = self.snapshot()

    def close(self):
        self.socket.shutdown(socket.SHUT_RDWR)
        self.reader.close()
        self.socket.close()

    def send(self, kind, payload=b""):
        data = uint(kind) + payload
        self.socket.sendall(struct.pack(">I", len(data)) + data)

    def packet(self):
        header = self.reader.read(4)
        if not header:
            raise EOFError("Server disconnected")
        frame = Reader(self.reader.read(struct.unpack(">I", header)[0]))
        return frame.uint(), frame

    def snapshot(self, predicate=lambda _: True):
        while True:
            kind, frame = self.packet()
            if kind == 14:
                raise RuntimeError(frame.string())
            if kind == 9:
                value = Snapshot.decode(frame)
                if predicate(value):
                    self.view = value
                    return value
            elif kind == 17:
                self.mirror.accept(frame)

    def native(self):
        """Snapshot precedes its optional delta on the same ordered connection."""
        kind, frame = self.packet()
        assert kind == 17, f"Expected native mirror after state change, got {kind}"
        self.mirror.accept(frame)
        assert self.mirror.revision == self.view.revision
        self.mirror.check_view(self.view, self.id)

    def act(self, command, target=0):
        view = self.view
        self.send(8, b"".join(map(uint, (view.round, view.depth, view.branch, command, target))))

    def stone(self):
        return next(item for item in self.mirror.sections[6]['inventory']
                    if item['__className'].endswith('.ThrowingStone'))

    def bind_stone(self, slot):
        # Both test seats start as warriors with weapon, armor and a flat starting backpack.
        state = self.mirror.sections[6]
        item_id = state['itemIds'][2 + state['inventory'].index(self.stone())]
        view = self.view
        self.send(19, b"".join(map(uint, (view.round, view.depth, view.branch, slot, item_id))))
        # The snapshot precedes the binding's inventory delta. An idle floor sends no
        # subsequent snapshot: acknowledge the binding from the actual mirror.
        while True:
            kind, frame = self.packet()
            if kind == 14:
                raise RuntimeError(frame.string())
            if kind == 9:
                self.view = Snapshot.decode(frame)
            elif kind == 17:
                self.mirror.accept(frame)
                if self.stone().get('quickslotpos') == slot:
                    assert self.view.revision == self.mirror.revision
                    break
        assert self.view.round == view.round and self.view.hero(self.id) == view.hero(self.id)
        assert self.view.inventory == view.inventory

    def wait_me(self, lock=False):
        view = self.view
        self.send(16, b"".join(map(uint, (view.round, view.depth, view.branch, int(lock)))))
        self.snapshot(lambda s: s.round == view.round and s.members[self.id][2:] == (2, 5 if lock else 0))

    def mark(self, cell, depth=None):
        view = self.view
        self.send(MARK_CELL, b"".join(map(uint, (view.depth if depth is None else depth, view.branch, cell))))

    def marks_before_pong(self):
        token = struct.pack(">q", 0x535044)
        self.send(PING, token)
        result = []
        while True:
            kind, frame = self.packet()
            if kind == PONG:
                assert frame.take(8) == token
                return result
            if kind == MAP_MARK:
                result.append(tuple(frame.uint() for _ in range(4)))
                assert frame.index == len(frame.data)
            elif kind == 17:
                self.mirror.accept(frame)
            elif kind == 14:
                raise RuntimeError(frame.string())



def walk_from_spawn(a, b):
    start = a.view
    cell = start.hero(a.id)[3]
    peer = b.view.hero(b.id)
    peer_round = b.view.round
    occupied = {e[3] for e in start.entities}
    adjacent = set(neighbors(start, cell))
    destination = next(target for step in sorted(adjacent) if start.tiles[step] == 1 and step not in occupied
                       for target in neighbors(start, step) if start.tiles[target] == 1
                       and target not in occupied and target not in adjacent)
    t0 = monotonic()
    a.act(NATIVE_CELL, destination)
    first = a.snapshot(lambda s: s.round != start.round)
    assert first.hero(a.id)[3] in adjacent, 'A native walk must resolve one tile at a time'
    assert not first.combat and first.remaining_millis == 0
    second = a.snapshot(lambda s: s.round != first.round)
    assert second.hero(a.id)[3] == destination, 'One click must continue without ally input'
    assert monotonic() - t0 < 2, 'Peaceful auto-route waited for the shared decision timer'
    # Use B's last observed token, rather than waiting for any of A's new snapshots.
    b.act(WAIT)
    independent = b.snapshot(lambda s: s.round != peer_round)
    assert independent.hero(b.id) == peer, 'An idle ally moved during an independent route'
    a.snapshot(lambda s: s.revision >= independent.revision)
    assert a.view.round == second.round and a.view.hero(a.id)[3] == destination


def neighbors(s, cell):
    x, y = cell % s.width, cell // s.width
    for dy, dx in ((-1, 0), (0, -1), (0, 1), (1, 0), (-1, -1), (-1, 1), (1, -1), (1, 1)):
        if 0 <= x + dx < s.width and 0 <= y + dy < s.height:
            yield (y + dy) * s.width + x + dx


def enemy_adjacent(seat):
    s = seat.view
    adjacent = set(neighbors(s, s.hero(seat.id)[3]))
    return next((e[0] for e in s.entities if e[1] == 1 and e[3] in adjacent
                 and e[2].lower() not in ("sad ghost", "ghost", "rat king")), None)


def step_toward_exit(seat, visited):
    s = seat.view
    start = s.hero(seat.id)[3]
    blocked = {e[3] for e in s.entities if e[1] in (0, 1)}
    seen, queue = {start}, deque([(start, None)])
    frontier = None
    while queue:
        cell, first = queue.popleft()
        if first is not None and s.tiles[cell] in (8, 22):
            return first
        if first is not None and cell not in visited and frontier is None:
            if any(s.tiles[n] == 255 for n in neighbors(s, cell)):
                frontier = first
        for n in neighbors(s, cell):
            if n not in seen and n not in blocked and s.tiles[n] in WALKABLE:
                seen.add(n)
                queue.append((n, n if first is None else first))
    if frontier is not None:
        return frontier
    raise AssertionError("No reachable exit or unexplored frontier; use the documented clean seed")


def support_step(seat, leader):
    s = seat.view
    start, target = s.hero(seat.id)[3], s.members[leader.id][1]
    if target < 0:
        return None
    blocked = {e[3] for e in s.entities if e[1] in (0, 1)}
    blocked.add(target)
    seen, queue = {start}, deque([(start, None)])
    adjacent = set(neighbors(s, target))
    while queue:
        cell, first = queue.popleft()
        if cell in adjacent:
            return first
        for n in neighbors(s, cell):
            if n not in seen and n not in blocked and s.tiles[n] in WALKABLE:
                seen.add(n)
                queue.append((n, n if first is None else first))
    return None


def turn(seat, command, target=0, same_floor_peer=None, other_floor_peer=None):
    previous = seat.view
    seat.act(command, target)
    if same_floor_peer is not None and previous.combat:
        enemy = enemy_adjacent(same_floor_peer)
        step = support_step(same_floor_peer, seat) if enemy is None else None
        if enemy is not None:
            same_floor_peer.act(ATTACK, enemy)
        elif step is not None and (command != MOVE or step != target):
            same_floor_peer.act(MOVE, step)
        else:
            same_floor_peer.act(WAIT)
    value = seat.snapshot(lambda s: s.round != previous.round or s.depth != previous.depth)
    assert value.hero(seat.id)[4] > 0, "Active hero died in the smoke expedition"
    observer = same_floor_peer or other_floor_peer
    if observer is not None:
        observer.snapshot(lambda s: s.revision >= value.revision)
    return value


def smoke(args):
    with ExitStack() as stack:
        address = (args.host, args.port)
        a = Seat(stack, address, args.game_version, "Split-A")
        b = Seat(stack, address, args.game_version, "Split-B")
        a.snapshot(lambda s: len(s.entities) == 2)
        assert a.view.mode == b.view.mode == 1
        a.send(7)
        a.snapshot(lambda s: s.depth == 1)
        b.snapshot(lambda s: s.depth == 1)
        a.native()
        b.native()
        first_actors = (a.mirror.sections[3]['hero']['id'], b.mirror.sections[3]['hero']['id'])
        cell = next(i for i, (seen_a, seen_b) in enumerate(zip(a.view.visible, b.view.visible)) if seen_a and seen_b)
        unseen = next(i for i, seen in enumerate(a.view.visible) if not seen)
        a.mark(cell, depth=2)  # stale floor
        a.mark(unseen)
        a.mark(cell)
        a.mark(cell)  # same-seat rate limit
        expected = [(a.id, 1, 0, cell)]
        assert a.marks_before_pong() == expected
        assert b.marks_before_pong() == expected
        assert first_actors[0] != first_actors[1], 'Authority used the same Hero for two seats'
        first_variance = a.mirror.sections[1]['varianceSeed']
        assert first_variance == b.mirror.sections[1]['varianceSeed'], 'Inconsistent cosmetic variance between seats'
        # No shared deadline in ordinary peace; Wait Me can still hold the floor for a decision.
        assert not a.view.combat and a.view.remaining_millis == b.view.remaining_millis == 0
        a.bind_stone(2)
        b.bind_stone(3)
        a.snapshot(lambda s: s.revision >= b.view.revision)
        assert a.stone()['quickslotpos'] == 2 and b.stone()['quickslotpos'] == 3
        colors = a.view.colors
        assert colors == b.view.colors and len(set(colors.values())) == 2
        first = a.view
        destination = next(cell for cell in neighbors(first, first.hero(a.id)[3])
                           if first.tiles[cell] == 1 and all(e[3] != cell for e in first.entities))
        b.wait_me()
        waiting_round = b.view.round
        a.act(MOVE, destination)
        submitted = b.snapshot(lambda s: s.intents.get(a.id, (0,))[0] == 1)
        assert submitted.round == waiting_round and submitted.members[b.id][2] == 2
        assert submitted.members[a.id][1] == first.hero(a.id)[3] and submitted.remaining_millis > 0
        assert submitted.intents[a.id][1] == destination
        a.act(WAIT, 0)
        changed = b.snapshot(lambda s: s.intents.get(a.id, (0,))[0] == 6)
        assert changed.round == submitted.round and changed.remaining_millis <= submitted.remaining_millis
        b.act(WAIT)
        settled = a.snapshot(lambda s: s.round != first.round)
        b.snapshot(lambda s: s.revision >= settled.revision)
        assert settled.hero(a.id)[3] == first.hero(a.id)[3], 'Replaced move still executed'
        assert settled.colors == colors
        walk_from_spawn(a, b)
        visited = set()
        for _ in range(128):
            if a.view.stair == 2:
                break
            visited.add(a.view.hero(a.id)[3])
            enemy = enemy_adjacent(a)
            if enemy is not None:
                turn(a, ATTACK, enemy, same_floor_peer=b)
            else:
                turn(a, MOVE, step_toward_exit(a, visited), same_floor_peer=b)
            # Unlike the independent movement checks above, route the party to the exit together:
            # a lone starting hero is not expected to clear two-seat encounters.
            if not a.view.combat and not b.view.combat:
                step = support_step(b, a)
                if step is not None:
                    turn(b, MOVE, step, same_floor_peer=a)
        else:
            raise AssertionError("Floor-one exit not reached")

        assert a.mirror.effects_seen, 'Expected at least one action effect delta during the expedition'
        before = a.view
        a.wait_me(lock=True)
        floor_two = turn(a, DESCEND, same_floor_peer=b)
        assert floor_two.depth == 2 and floor_two.branch == 0 and floor_two.stair == 1
        a.native()
        second_variance = a.mirror.sections[1]['varianceSeed']
        assert not any(key.startswith('ally') for key in a.mirror.sections[2]), 'Native mirror leaked a split peer'
        assert floor_two.members[a.id][2:] == (2, 4), "Lock lost on descent"
        assert floor_two.remaining_millis > 26000 if floor_two.combat else floor_two.remaining_millis == 0
        assert b.view.depth == 1 and before.inventory == floor_two.inventory
        assert [e[0] for e in floor_two.entities if e[1] == 0] == [a.id]
        assert a.id not in [e[0] for e in b.view.entities if e[1] == 0]
        assert floor_two.members[b.id][:2] == (1, -1) and b.view.members[a.id][:2] == (2, -1)
        cell = b.view.hero(b.id)[3]
        b.mark(cell)
        assert b.marks_before_pong() == [(b.id, 1, 0, cell)]
        assert a.marks_before_pong() == [], 'Split peer received another floor’s mark'
        assert floor_two.colors == b.view.colors == colors
        first_floor, first_round = b.view.state(), b.view.round
        frozen = turn(a, WAIT, other_floor_peer=b)
        assert b.view.state() == first_floor and b.view.round == first_round
        assert frozen.members[a.id][3] == 3

        token, player_id = a.token, a.id
        a.close()
        turn(b, WAIT)  # time/input advances on floor one while no online hero occupies floor two
        a = Seat(stack, address, args.game_version, "Split-A", token)
        assert a.id == player_id and a.view.state() == frozen.state()
        a.native()
        assert a.mirror.sections[3]['hero']['id'] == first_actors[0]
        assert a.mirror.sections[1]['varianceSeed'] == second_variance, 'Reconnect changed cosmetic variance'
        assert a.stone()['quickslotpos'] == 2, 'Reconnect lost the room quickslot binding'
        assert not a.mirror.effects_seen, 'Reconnect replayed stale effects'
        assert a.view.members[a.id][3] == 0, "Disconnect must clear the lock"
        assert a.view.round != frozen.round, "Dormant floor should reopen with a fresh action token"
        rejoined = turn(a, ASCEND, other_floor_peer=b)
        assert rejoined.depth == b.view.depth == 1
        a.native()
        assert a.mirror.sections[3]['hero']['id'] == first_actors[0]
        assert a.mirror.sections[1]['varianceSeed'] == first_variance, 'Revisited floor changed cosmetic variance'
        assert rejoined.hero(a.id)[3] == before.hero(a.id)[3], "Ascend did not land on the return stairs"
        assert rejoined.inventory == before.inventory
        assert all(new != 255 for old, new in zip(before.tiles, rejoined.tiles) if old != 255), "Lost fog memory"
        print("PASS: independent peaceful movement and routes, Wait Me replacement, map marks, split floors, effects, lock and resume")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", default=8766, type=int)
    parser.add_argument("--game-version", default="4.0.2")
    smoke(parser.parse_args())
