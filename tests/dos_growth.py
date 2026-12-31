"""Differential tests for the supplied DOS edition and the release JAR.

Run: python3 tests/dos_growth.py PAL_DOS.zip dosbox_pure_libretro.so
Each guest uses an isolated disposable copy. Neither EXE nor game data
is distributed. The DOS rows contain measured values, not a Java model.
"""
from concurrent.futures import ThreadPoolExecutor
import ctypes as c
import os
from pathlib import Path
import random
from struct import pack_into, unpack_from
import subprocess
import sys
import tempfile

import dos_capture as dos

HERE = Path(__file__).resolve().parent
FIELDS = (6, 7, 8, 9, 10, 17, 18, 19, 20, 21)
DICE = 0x642f
TOTAL = 0x6c36
LEADER = 0x3590


class State:
    audio = dos.audio

    def configure(self, keys):
        pass

    def attach(self, core):
        self.core = core
        core.retro_serialize_size.restype = dos.S
        core.retro_serialize.restype = core.retro_unserialize.restype = dos.B
        self.buf = []

    def read(self):
        size = self.core.retro_serialize_size()
        if len(self.buf) != size:
            self.buf = c.create_string_buffer(size)
        if not self.core.retro_serialize(self.buf, size):
            raise RuntimeError('DOS snapshot failed')
        return self.buf

    def load(self, raw):
        if not self.core.retro_unserialize(bytes(raw), len(raw)):
            raise RuntimeError('DOS restore failed')

    def tick(self, frames):
        for j in range(frames):
            if j % 11 in (0, 5):
                dos.press(13, j % 11 == 0)
            self.core.retro_run()
        if dos.held:
            dos.press(13, False)

    def write(self, *values):
        print(*values, file=self.out)

    def locate(self, z):
        return dos.dice_position(z[:850000]) + DICE

    def seed(self, z):
        return int.from_bytes(z[self.b-DICE:self.b-DICE+3], 'little')

    def set_seed(self, z, q):
        z[self.b-DICE:self.b-DICE+3] = q.to_bytes(3, 'little')

    def values(self, z, role):
        b = self.b
        stats = [unpack_from('<H', z, b + 12*k + 2*role)[0] for k in FIELDS]
        for k in range(8):
            xp, level = unpack_from('<IH', z, b - 384 + 48*k + role*8)
            stats.extend((xp, level))
        return stats

    def counters(self, z, role=0):
        return [unpack_from('<H', z, self.b - 384 + 48*k + 8*role + 6)[0] for k in range(1, 8)]


class Awards(State):
    def __init__(self, size):
        self.size = size

    def configure(self, keys):
        if self.size == 1:
            return
        # Set up a real two/three-member party before the battle. Have
        # the additional members defend so the same victory is reached.
        path = Path('game/SSS.MKF')
        z = bytearray(path.read_bytes())
        at = unpack_from('<I', z, 16)[0] + 7952*8
        assert unpack_from('<H', z, at+16)[0] == 0x75
        pack_into('<4H', z, at+16, 0x75, 1, 2, 3 if self.size == 3 else 0)
        at += 6*8
        assert unpack_from('<H', z, at)[0] == 0x4a
        z[at+16:at+40] = z[at:at+24]
        pack_into('<8H', z, at, 0x1a, 20, 1, 2, 0x1a, 20, 1, 3)
        path.write_bytes(z)
        keys[1010] = 100
        if self.size == 3:
            keys[1040] = 100

    def init_cases(self):
        # One frame before the game's new-party initialization.
        snap = bytearray(self.read().raw)
        self.b = self.locate(snap)
        assert self.values(snap, 0)[11:] == [0]*15
        # Select exact quarter/half draws in addition to ordinary seeds.
        inv = pow(0xfd43fd, -1, 1 << 24)
        def back(x):
            return ((x - 0xc39ec3)*inv) & 0xffffff
        for q in [self.seed(snap), 0, 1, 0xffffff, back(1 << 22), back(3 << 22),
                  back(back(1 << 21)), back(back(3 << 21))] + [self.rng.getrandbits(24) for _ in range(24)]:
            self.set_seed(snap, q)
            self.load(snap)
            dos.press(13, True)
            for _ in range(8):
                self.core.retro_run()
            dos.press(13, False)
            z = self.read()
            assert self.values(z, 0)[11] == 1
            assert self.b == self.locate(z)
            self.write('init', q, self.seed(z), *(x for r in range(5) for x in self.values(z, r)[12:]))
        self.load(snap)

    def set_role(self, z, r, before, counts):
        b = self.b
        for k, stat in zip(FIELDS, before):
            pack_into('<H', z, b + k*12 + r*2, stat)
        for i, weight in enumerate([0]+counts):
            pack_into('<IHH', z, b-384+48*i+r*8, *before[10+2*i:12+2*i], weight)
        # Mark the spell table as known, so no learn prompts hold up the
        # samples. The regular dos_compare fixture checks actual learning.
        for row, ident in enumerate(self.known[r]):
            pack_into('<H', z, b + (32+row)*12 + r*2, ident)
    def teams(self, costs):
        for lead in range(5):
            for size, dead in ((2, -1), (3, -1), (3, 1), (3, 0)):
                if size != self.size:
                    continue
                z = bytearray(self.snapshot)
                q, points = self.rng.getrandbits(24), 200
                self.set_seed(z, q)
                pack_into('<H', z, self.b - TOTAL, points)
                roles = [(lead + 3*i) % 5 for i in range(size)]
                inputs = []
                for i, r in enumerate(roles):
                    pack_into('<H', z, self.b + LEADER + 10*i, r)
                    lv = 30 + i
                    before = [lv, 210, 187, 0 if dead == i else 150, 135] + [80]*5
                    before += [costs[lv] - (1 if i != 1 else 350), lv] + [41, 4]*7
                    counts = [int(k == (r + i) % 7) for k in range(7)]
                    self.set_role(z, r, before, counts)
                    inputs.extend([r, *before, *counts])
                self.load(z)
                self.tick(11*13 + 10)
                final = self.read()
                assert self.locate(final) == self.b
                after = [v for r in roles for v in self.values(final, r)]
                self.write('team', q, points, size, *inputs, self.seed(final), *after)

    def one(self, tag, r, q, points, before, counts, pages):
        z = bytearray(self.snapshot)
        b = self.b
        self.set_seed(z, q)
        pack_into('<H', z, b - TOTAL, points)
        pack_into('<H', z, b + LEADER, r)
        self.set_role(z, r, before, counts)
        self.load(z)
        self.tick(11*pages+10)
        final = self.read()
        if self.b != self.locate(final):
            raise ValueError('DOS layout changed')
        after = self.values(final, r)
        if after[0] != after[11]:
            raise ValueError(('DOS still on an award page', tag, r, before, after))
        self.write(tag, r, q, points, *before, *counts, self.seed(final), *after)
        return self.seed(final), after

    def suite(self):
        table = Path('game/DATA.MKF').read_bytes()
        start = unpack_from('<I', table, 6*4)[0]
        costs = unpack_from('<100H', table, unpack_from('<I', table, 14*4)[0])
        self.known = [[v for (v,) in (unpack_from('<H', table, start+i*20+4*r+2)
                                       for i in range(20)) if v] for r in range(5)]
        if self.size > 1:
            self.teams(costs)
            return

        def fresh(level=8, xp=0, hidden=8, old=416, stat=50):
            return [level, stat, stat, stat-10, stat-19]+[stat]*5+[xp, level, old, hidden]+[4, hidden]*6
        for r in range(5):
            for lv in range(1, 100):
                q = self.rng.getrandbits(24)
                self.one('level', r, q, 1, fresh(lv, costs[lv]-1), [0]*7, 1)
        # Half ties on both sides of the 715 threshold, odd divisors,
        # unused categories, all seven stats, HP/MP and both level caps.
        weights = [1, 0, 3, 0, 4, 0, 0]
        for old in (2, 3, 415, 416, 417, 418):
            self.one('tie', 0, 8530266, 1194, fresh(1, 0, 8, old), weights, 11)
        for points in (1, 10, 1194, 1196, 1198, 1200, 1202, 1204):
            for counts in (weights, [3,0,1,0,4,0,0], [1]*7, [0,2,0,1,0,0,0], [0,0,4,1,0,0,3]):
                self.one('split', 0, 8530266, points, fresh(30), counts, 5)
        for r in range(5):
            for i in range(7):
                self.one('bonus', r, self.rng.getrandbits(24), 200, fresh(30, 0, 4, 41),
                         [int(i==j) for j in range(7)], 3)
            for stat in (998, 999):
                for cap in (98, 99):
                    self.one('cap', r, 8530266, 1194, fresh(cap, 31800, cap, 31900, stat), weights, 4)
            self.one('capped', r, 8530266, 200, fresh(30, 0, 4, 41, 999), weights, 3)
        # Carry the complete previous result and random state, without
        # resetting either side to a reference row between settlements.
        r = 0
        q, stats = 735287, fresh(1, 0, 3, 7)
        for i in range(300):
            points = self.rng.randrange(1, 1500)
            counts = [self.rng.randrange(6) for _ in range(7)]
            q, stats = self.one('begin' if i == 0 else 'chain', r, q, points, stats, counts,
                                24 if i < 5 else 10 if i < 30 else 6)

    def observe(self, core, tick):
        if tick == 650:
            self.attach(core)
            self.rng = random.Random(199507)
            if self.size == 1:
                self.init_cases()
        if tick != 1350:
            return False
        self.snapshot = self.read().raw
        self.b = self.locate(self.snapshot)
        if unpack_from('<H', self.snapshot, self.b-TOTAL)[0] != 1200 or self.counters(self.snapshot)[3] != 1:
            raise ValueError('Not at spell victory')
        self.suite()
        return True



# Case, last key tick, action, spell, measured distance from the end of
# scheduling to the practice credit. Verify distances against each DOS run.
ACTIONS = {
    'hit': ('idle', 946, 1, 0, 14),
    'guard': ('guard', 930, 4, 0, 0),
    'flee': ('idle', 930, 5, 0, 6),
    'cure': ('cure', 976, 2, 296, 38),
    'spell': ('spell', 1008, 2, 312, 36),
    'bolt': ('bolt', 1008, 2, 316, 35),
    'rain': ('rain', 976, 2, 322, 60),
    'win': ('win', 976, 2, 313, 68),
    'summon': ('summon', 976, 2, 315, 67),
}


def draws(q, n):
    for _ in range(n):
        q = (q*0xfd43fd+0xc39ec3) & 0xffffff
    return q


class Actions(State):
    def __init__(self, mode):
        self.mode = mode
        _, self.act, self.kind, self.ref, self.distance = ACTIONS[mode]

    def configure(self, keys):
        if self.mode == 'hit':
            keys.update({920: 13, 946: 13})
        if self.mode == 'flee':
            keys[930] = 113
            # Force the failed escape to be the first actor.
            p = Path('game/DATA.MKF')
            z = bytearray(p.read_bytes())
            pack_into('<H', z, unpack_from('<I', z, 12)[0]+240, 500)
            p.write_bytes(z)

    def observe(self, core, t):
        if t < self.act-1:
            return False
        if t == self.act-1:
            self.attach(core)
            z = self.read()
            self.b = self.locate(z)
            self.old = self.seed(z)
        z = self.read()
        if t >= self.act+25:
            raise ValueError('Could not isolate DOS turn order')
        prior, self.old = self.old, self.seed(z)
        # The fast flee fixture can include the final selection draw.
        if self.old != draws(prior, 6) and not (self.kind == 5 and self.old == draws(prior, 7)):
            return False
        snap = bytearray(z.raw)
        rng = random.Random(8030)
        cases = [(rng.getrandbits(24), 0) for _ in range(12)]
        if self.mode in ('hit', 'win'):
            for old in (0, 1):
                for q in (1 << 22, 3 << 22, (1 << 22)+1, (3 << 22)-1):
                    for _ in range(self.distance):
                        q = ((q-0xc39ec3)*pow(0xfd43fd, -1, 1 << 24)) & 0xffffff
                    cases.append((q, old))
        first = 1
        for q, old in cases:
            self.set_seed(snap, q)
            pack_into('<H', snap, self.b-384+self.kind*48+6, old)
            self.load(snap)
            for frame in range(1, 465):
                if frame == self.act+7-t:
                    dos.press({5: 113, 4: 100}.get(self.kind, 13), False)
                core.retro_run()
                if frame < first:
                    continue
                z = self.read()
                counts = self.counters(z)
                if not any(counts[2:]):
                    continue
                # At 70 Hz the following enemy may already have taken
                # its four opening rolls in the same CPU slice. Verify
                # that exact endpoint separately from the player's.
                end = self.seed(z)
                player = draws(q, self.distance)
                if end != player:
                    if self.mode not in ('hit', 'guard', 'flee', 'cure'):
                        raise AssertionError((self.mode, q, frame, player, end, counts))
                    # A slice may also end *during* the enemy's first
                    # four draws. Follow it to that exact boundary and
                    # require unchanged training counters throughout.
                    opening = [draws(player, n) for n in range(1, 5)]
                    for _ in range(12):
                        if end == opening[-1] or end not in opening:
                            break
                        opening = opening[opening.index(end):]
                        core.retro_run()
                        z = self.read()
                        if self.counters(z) != counts:
                            raise AssertionError('Enemy changed practice before impact')
                        end = self.seed(z)
                    if end != opening[-1]:
                        raise AssertionError((self.mode, q, frame, player, end, counts))
                self.write('action', self.kind, self.ref, q, old, player, *counts)
                first = max(1, frame-5)
                break
            else:
                raise ValueError(('No practice event', self.mode, q))
        return True


def record(archive, core, mode, output):
    party = {'awards': 1, 'pair': 2, 'trio': 3}.get(mode)
    probe = Awards(party) if party else Actions(mode)
    case = 'level' if party else ACTIONS[mode][0]
    with open(output, 'w') as probe.out:
        dos.capture(core, archive, case, probe)


def main():
    archive, core = (Path(p).resolve(strict=True) for p in sys.argv[1:3])
    with tempfile.TemporaryDirectory(prefix='pb-growth-') as work:
        path = Path(work)/'dos.txt'
        def capture(mode):
            with tempfile.TemporaryDirectory(dir=work) as guest:
                out = Path(guest)/'rows'
                subprocess.run([sys.executable, Path(__file__).resolve(), archive, core, mode, out],
                               cwd=guest, check=True, timeout=600)
                return out.read_text()
        with ThreadPoolExecutor(max_workers=3) as pool:
            path.write_text(''.join(pool.map(capture, ['awards', 'pair', 'trio', *ACTIONS])))
        subprocess.run([sys.executable, HERE/'field.py', archive, '--vm', '--duel'],
                       cwd=HERE.parent, check=True, env=dict(os.environ, PB_GROWTH=str(path)))


if __name__ == '__main__':
    if len(sys.argv) == 5:
        record(*sys.argv[1:])
    else:
        main()
