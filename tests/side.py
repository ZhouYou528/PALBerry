"""Generate event expectations from the private DOS copy, never from JAR tables.
Usage: python3 tests/side.py phone.zip dos.zip [dosbox_pure_libretro]
"""
from collections import Counter
import os
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import zipfile


class Edition:
    def __init__(self, phone, dos):
        with zipfile.ZipFile(phone) as pack, zipfile.ZipFile(dos) as game:
            for name in ('SSS.MKF', 'M.MSG', 'WORD.DAT', 'DATA.MKF', 'MAP.MKF', 'GOP.MKF'):
                raw = game.read('PAL_DOS/' + name)
                assert pack.read(name) == raw, 'edition mismatch ' + name
                if name == 'SSS.MKF':
                    self.sss = raw
        p = struct.unpack_from('<6I', self.sss)
        self.start = p[4]
        self.code = list(struct.iter_unpack('<4H', self.sss[p[4]:p[5]]))
        self.events = [None] + list(struct.iter_unpack('<16H', self.sss[p[0]:p[1]]))
        self.entries = list(struct.iter_unpack('<4H', self.sss[p[1]:p[2]]))[:-1]
        self.scenes = {}
        last = 0
        for scene, row in enumerate(struct.iter_unpack('<4H', self.sss[p[1]:p[2]])):
            for i in range(last + 1, row[3] + 1):
                self.scenes[i] = scene
            last = row[3]

    def continuations(self):
        """Expand later visits from interaction and scene-entry cursors.
        Include explicit changes to other actors, branches, and resume opcodes.
        Calls use a separate return stack, so their resumes never escape."""
        owners = {(i, row[4]) for i, row in enumerate(self.events[1:], 1) if row[4]}
        for scene, row in enumerate(self.entries, 1):
            if row[1]:
                owners.add((-scene, row[1]))
        more = {(a if op == 37 else -a, b) for op, a, b, c in self.code
                if op in (37, 109) and a not in (0, 65535) and b}
        work = list(owners | more)
        seen = set()
        while work:
            i, k = work.pop()
            if not k or (i, k) in seen:
                continue
            seen.add((i, k))
            op, a, b, c = self.code[k]
            if op in (1, 2, 8) or op == 37 and a == 65535:
                cursor = a if op == 2 else b if op == 37 else k + 1
                if cursor:
                    more.add((i, cursor))
                    work.append((i, cursor))
            if op == 3:
                work.append((i, a))
            if op in (10, 0x38, 0x74):
                work.append((i, a))
            if op in (6, 7, 0x1e, 0x79, 0x95):
                work.append((i, b))
            if op in (7, 0x20, 0x58, 0x81, 0x83, 0x84, 0x86, 0x94):
                work.append((i, c))
            if op > 3 or op in (2, 3) and b:
                work.append((i, k+1))
        for i, k in sorted(more - owners):
            if self.code[k][0] == 0:
                continue
            yield i, self.scenes[i] if i > 0 else -i, k

    def pickup(self, start):
        money = 0
        items = Counter()
        hide = False
        for pc in range(start, len(self.code)):
            op, a, b, c = self.code[pc]
            if op <= 2:
                resume = (start, pc + 1, a)[op]
                return resume, hide, money, items
            if op == 0x1f and b < 32768:
                if a:
                    items[a] += b or 1
            elif op == 0x1e and a < 32768:
                money += a
            elif op == 0x49 and b == 0:
                hide |= a == 65535
            elif op == 4 and a == 883 or op == 0x16 and a == 1985:
                continue
            elif op not in (5, 9, 0x14, 0x3b, 0x3c, 0x3d, 0x3e, 0x47, 65535):
                return None

    def rows(self):
        roots = set()
        for i, event in enumerate(self.events[1:], 1):
            pc = event[4]
            result = self.pickup(pc) if pc else None
            if i==2078 or not result or not event[7]:
                continue  # Liu's allowance is a conversation, not scenery
            if not any(result[2:]) and self.code[pc][:2] != (4, 883):
                continue
            roots.add(i)
            # First search, all follow-ups (including empty intermediate pages)
            # and a second search for the repeatable herb.
            seen = set()
            while result:
                resume, hide, money, items = result
                yield i, self.scenes[i], pc, resume, int(hide), money, items
                if hide or pc in seen or (resume == pc and not any(result[2:])):
                    break
                seen.add(pc)
                pc = resume
                result = self.pickup(pc)
        print('Reward events', len(roots), 'scenes', len({self.scenes[i] for i in roots}))

    def fixtures(self, path, rows):
        with path.open('w') as output:
            for i, scene, pc, resume, hide, cash, items in rows:
                print('P', i, scene, pc, resume, hide, cash,
                      *[str(k)+'='+str(v) for k,v in sorted(items.items())], file=output)
            for i, scene, k in self.continuations():
                end = k
                while self.code[end][0] in (5, 9, 0x3b, 0x3c, 0x3d, 0x3e, 0x47, 0x8e, 65535):
                    end += 1
                op, a, b, c = self.code[end]
                cursor = (k, end+1, a)[op] if op <= 2 and not b else -1
                print('R', i, scene, k, cursor, file=output)
            for pc, (op, a, b, c) in enumerate(self.code):
                if op == 10:
                    print('Q', pc, a, file=output)


def dos_rewards(game, rows, archive, core):
    """Use the original EXE under DOSBox Pure. A disposable caller in place
    of the intro invokes an unchanged reward script or an isolated menu per
    restore. Owner, visibility and resume are checked separately."""
    import dos_capture as dos
    import dos_growth

    class Rewards(dos_growth.State):
        done = False

        def configure(self, keys):
            path = Path('game/SSS.MKF')
            data = bytearray(game.sss)
            at = game.start + 7952 * 8
            setup = [(0x43, 0), (30, 12345), (31, 92, 7), (73, 210, 19),
                     (9, 10), (4, 6336), (30, 1000), (9, 9999), (0,)]
            for n, row in enumerate(setup):
                struct.pack_into('<4H', data, at+8*n, *(row+(0,0,0))[:4])
            self.marker = data[at:at+40]
            path.write_bytes(data)

        def observe(self, core, t):
            if t != 795:
                return False
            self.attach(core)
            base = self.read().raw
            at = base.index(self.marker) + 40
            bag = base.index(struct.pack('<HHH', 92, 7, 0), 200000, 400000)
            cash = base.index(struct.pack('<I', 12345), 200000, 400000)
            assert base[bag+6:bag+42] == bytes(36)
            for n, (i, _, pc, _, _, money, items) in enumerate(rows, 1):
                probe = bytearray(base)
                struct.pack_into('<H', probe, at+2, pc)
                self.load(probe)
                self.tick(180)
                data = self.read().raw
                result = struct.unpack_from('<I', data, cash)[0] - 13345
                actual = Counter()
                for k in range(bag, bag+60, 6):
                    item, count = struct.unpack_from('<HH', data, k)
                    if not item:
                        break
                    actual[item] += count
                actual[92] -= 7
                if not actual[92]:
                    del actual[92]
                assert (result, actual) == (money, items), (i, pc, result, actual, money, items)
                if n % 100 == 0:
                    print('DOS reward rows', n, flush=True)
            # Original decision instruction in situ. Instrument only its two
            # successors, with distinct balance markers, to isolate the menu
            # from the rest of the scene. DOS starts on No.
            decisions = 0
            for pc, (op, a, b, c) in enumerate(game.code):
                if op != 10 and not (op == 30 and a > 32767 and b == 0):
                    continue
                probe = bytearray(base)
                def emit(q, code, x=0):
                    struct.pack_into('<4H', probe, at+(q-7957)*8, code, x, 0, 0)
                emit(7957, 4, pc)
                emit(pc+1, 30, 41)
                emit(pc+2, 0)
                if op == 10:
                    emit(a, 30, 52)
                    emit(a+1, 0)
                    cases = [(None, 13397), (276, 13386), (27, 13397)]
                else:
                    struct.pack_into('<I', probe, cash, 0)
                    cases = [(None, 1000)]
                for key, expected in cases:
                    self.load(probe)
                    for f in range(185):
                        if key and f in (135, 143):
                            dos.press(key, f == 135)
                        if f in (158, 164):
                            dos.press(13, f == 158)
                        core.retro_run()
                    value = struct.unpack_from('<I', self.read().raw, cash)[0]
                    assert value == expected, (pc, key, value, expected)
                    decisions += 1
            assert decisions == 80
            print('PASS DOS EXE menu and zero-target costs', decisions)
            self.done = True
            return True

    previous = Path.cwd()
    try:
        with tempfile.TemporaryDirectory() as tmp:
            os.chdir(tmp)
            probe = Rewards()
            dos.capture(str(core), str(archive), 'side', probe)
            assert probe.done
            print('PASS DOS EXE rewards', len(rows))
    finally:
        os.chdir(previous)


if __name__ == '__main__':
    phone, archive = [Path(x).resolve() for x in sys.argv[1:3]]
    game = Edition(phone, archive)
    rows = list(game.rows())
    if len(sys.argv) > 3:
        dos_rewards(game, rows, archive, Path(sys.argv[3]).resolve())
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp)/'side.txt'
        game.fixtures(path, rows)
        subprocess.run([sys.executable, 'tests/field.py', str(phone), '--campaign'],
                       env=dict(os.environ, PB_SIDE_FILE=str(path)), check=True, timeout=900)
