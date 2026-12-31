"""Private PAL.EXE vs packaged JAR checks. No game data in the repository."""
from array import array
from bisect import bisect_right
from concurrent.futures import ThreadPoolExecutor
import ctypes as c
import os
from pathlib import Path
import struct
import subprocess
import sys
import tempfile

import dos_capture as dos
from dos_compare import read, HZ

HERE = Path(__file__).resolve().parent
MATRIX = ('boss', 'mixed', 'physical', 'thunder')
SWEEP = ('power', 'armor', 'variation')
CUES = ('hit', 'cure', 'bolt', 'win', 'join', 'summon', 'toss', 'rain', 'spell')
MOVES = ('cover', 'knock', 'protect', 'form', 'arrive', 'revive')


def mark_sounds():
    # Mark only the PCM payload in a scratch copy. Preserve directory,
    # duration, block headers and terminators. The mixer output identifies
    # both the sample requested by the DOS executable and its first tick.
    bank = Path('game/VOC.MKF')
    raw = bytearray(bank.read_bytes())
    offsets = struct.unpack_from('<%dI' % (int.from_bytes(raw[:4], 'little') // 4), raw)
    for ident, (a, b) in enumerate(zip(offsets, offsets[1:])):
        if b - a < 213 or raw[a + 26] != 1:
            continue
        size = int.from_bytes(raw[a + 27:a + 30], 'little') - 2
        if not 180 <= size <= b - a - 32:
            raise ValueError(('VOC layout', ident))
        bits = [1, 0, 1, 0] + [(ident >> j) & 1 for j in range(8)] + [1, 0]
        raw[a + 32:a + 32 + size] = bytes([128]) * size
        raw[a + 72:a + 212] = b''.join(bytes([224 if bit else 32]) * 10 for bit in bits)
    bank.write_bytes(raw)


def configure(case, keys):
    if case in CUES:
        mark_sounds()
        return
    table = Path('game/DATA.MKF')
    d = bytearray(table.read_bytes())
    def word(chunk, index, value):
        struct.pack_into('<H', d, struct.unpack_from('<I', d, 4 * chunk)[0] + index * 2, value)
    for i, monster in enumerate([398, 0 if case == 'arrive' else 65535, 65535, 65535, 65535]):
        word(2, i, monster)
    word(1, 35 + 24, 0 if case == 'revive' else 300)
    word(3, 6 * 31, 1)
    if case in ('mixed', 'physical', 'thunder') + SWEEP:
        word(1, 35 + 15, 316)
        word(1, 35 + 16, {'mixed': 5, 'physical': 0}.get(case, 10))
    script = Path('game/SSS.MKF')
    data = bytearray(script.read_bytes())
    def program(at, rows):
        for index, row in enumerate(rows):
            pos = struct.unpack_from('<I', data, 16)[0] + (at + index) * 8
            struct.pack_into('<4H', data, pos, *(row + (0, 0, 0))[:4])
    def hook(field, entry):
        struct.pack_into('<H', data, struct.unpack_from('<I', data, 8)[0] + 398 * 12 + field, entry)
    rows = [(0x43, 0), (0x45, 0), (0x75, 1, 2), (0x1a, 9, 240, 2),
            (0x1a, 9, 150 if case in MATRIX + SWEEP + ('protect', 'timers') else 1, 1)]
    if case == 'revive':
        rows.extend([(0x1a, 9, 150, 1), (0x1f, 97, 1)])
        word(3, 6 * 20, 300)
        hook(4, 8020)
        program(8020, [(0x1a, 9, 0, 2), (0,)])
        keys.update({920: 274, 946: 13, 980: 274, 1010: 13, 1040: 13,
                     1070: 13, 1100: 275, 1130: 13, 1160: 100})
    else:
        keys.update({920: 13, 950: 13, 985: 13, 1020: 13})
    if case in ('boss', 'programs'):
        hook(8, 41928)  # unmodified ready program of object 547
    if case == 'timers':
        hook(8, 8020)
        program(8020, [(0x2d, i, 231+i) for i in range(9)] + [(0x67, 65535), (1,)])
    if case in ('form', 'arrive'):
        hook(8, 8020)
        program(8020, [(0x9f, 470) if case == 'form' else (0x9e, 433, 1), (0,)])
    program(7952, rows + [(0x4a, 8), (7, 0), (0,)])
    script.write_bytes(data)
    table.write_bytes(d)
    if case in MOVES:
        mark_sounds()


def snapshot(core):
    core.retro_serialize_size.restype = dos.S
    core.retro_serialize.restype = core.retro_unserialize.restype = dos.B
    size = core.retro_serialize_size()
    buf = c.create_string_buffer(size)
    if not core.retro_serialize(buf, size):
        raise RuntimeError('No initial state')
    return buf, dos.dice_position(buf.raw[:850000])


def restore(core, buf, q, seed):
    buf[q:q + 3] = seed.to_bytes(3, 'little')
    if not core.retro_unserialize(buf, len(buf)):
        raise RuntimeError('Could not set DOS test input')


def matrix(core, case):
    initial, q = snapshot(core)
    output = c.create_string_buffer(len(initial) * 2)
    rows = []
    # Exercise defence breakpoints, rounding either side of a field
    # bonus, negative monster modifiers, and automatic guard.
    seeds = [109397,218794,546985,656382,765779,1203367,1312764,1750352,
             1859749,2187940,2297337,2406734,2734925,2844322,3281910,5275809]
    for i in range({'power': 60, 'armor': 80, 'variation': 64}.get(case, 32)):
        seed = i * 109397
        if case == 'power':
            seed, power, defense = 109397, i % 15 * 5 - 15, (0,20,32,80)[i//15]
        elif case == 'armor':
            seed, power, defense = (109397,1312764)[i//20 % 2], i % 20 - 7, (0,32)[i//40]
        elif case == 'variation':
            seed, power, defense = seeds[i%16], (0,1,64,65)[i//16], 0
        if case in SWEEP:
            struct.pack_into('<h', initial, q + 0x642f + 11904 + 44, power)
            struct.pack_into('<HH', initial, q + 0x642f + 228, defense, defense)
        restore(core, initial, q, seed)
        row = [case, seed]
        end = 8 if case == 'boss' else 79
        for _ in range(end + 1):
            core.retro_run()
        size = core.retro_serialize_size()
        if size > len(output) or not core.retro_serialize(output, size):
            raise RuntimeError('Missing combat snapshot')
        field = 11904 + 30 if case == 'boss' else 108
        row.extend(struct.unpack_from('<2H', output, q + 0x642f + field))
        if case in SWEEP:
            row.extend([power, defense])
        rows.append(' '.join(map(str, row)))
    Path('choices.txt').write_text('\n'.join(rows) + '\n')


def timers(core):
    initial, q = snapshot(core)
    base = q+0x642f
    code = b''.join(struct.pack('<4H', 0x2d, i, 231+i, 0) for i in range(9))
    script = initial.raw.find(code)
    if script < 0 or initial.raw.count(code) != 1:
        raise AssertionError('Status fixture absent or ambiguous')
    rows = []
    out = c.create_string_buffer(len(initial)*2)
    for hp in (0, 150):
        for duration in (0, 1, 300, 998, 999, 1000, 1001):
            for op in (0x2d, 0x2f, 0x22):
                struct.pack_into('<H', initial, base+108, hp)
                for i in range(9):
                    struct.pack_into('<H', initial, base+11632+10*i, duration)
                    struct.pack_into('<4H', initial, script+8*i, op, 0 if op == 0x22 else i,
                                     5 if op == 0x22 else 231+i if op == 0x2d else 0, 0)
                restore(core, initial, q, 0)
                # Puppet activation may animate before the remaining
                # statuses run. Wait for the program cursor to advance.
                for step in range(45):
                    core.retro_run()
                    if step < 4:
                        continue
                    size = core.retro_serialize_size()
                    if size > len(out) or not core.retro_serialize(out, size):
                        raise RuntimeError('Missing status snapshot')
                    if struct.unpack_from('<H', out, base+12634)[0] == 8031:
                        break
                else:
                    raise AssertionError(('Unexpected status cursor', hp, duration, op))
                state = [struct.unpack_from('<H', out, base+offset)[0]
                         for offset in [108]+[11632+10*i for i in range(9)]]
                rows.append(' '.join(map(str, [hp, duration, op]+state)))
    Path('timers.txt').write_text('\n'.join(rows)+'\n')


def programs(core):
    # Execute each ready callback in the same isolated combat slot. Restore
    # before each trial so group membership and initiative cannot drift.
    initial, q = snapshot(core)
    output = c.create_string_buffer(len(initial)*2)
    base = q + 0x642f
    cursor, skill = base+12634, base+11904+30
    if struct.unpack_from('<H', initial, cursor)[0] != 41928:
        raise AssertionError('Unrecognized DOS combat slot')
    objects = Path('game/SSS.MKF').read_bytes()
    table = struct.unpack_from('<I', objects, 8)[0]
    stats = Path('game/DATA.MKF').read_bytes()
    first = struct.unpack_from('<I', stats, 4)[0]
    rows = []
    for ident in range(399, 551):  # 398 is the prepared dummy slot
        index, _, _, _, entry, _ = struct.unpack_from('<6H', objects, table+12*ident)
        if not entry or index >= 154:
            continue
        magic, rate = struct.unpack_from('<HH', stats, first+70*index+30)
        entries = [entry]
        if ident == 546:
            entries.extend([entry+2, entry+4, entry+6])
        for address in entries:
            for j in range(64 if address == 41969 else 12 if ident in (421,463,469,486) else 2):
                seed = j * 229337
                struct.pack_into('<H', initial, cursor, address)
                struct.pack_into('<HH', initial, skill, magic, rate)
                restore(core, initial, q, seed)
                for t in range(9):
                    core.retro_run()
                size = core.retro_serialize_size()
                if size > len(output) or not core.retro_serialize(output, size):
                    raise RuntimeError('Missing ready script state')
                chosen, chance = struct.unpack_from('<HH', output, skill)
                resume = struct.unpack_from('<H', output, cursor)[0]
                rows.append(' '.join(map(str, [ident, address, magic, rate, seed, chosen, chance, resume])))
    Path('programs.txt').write_text('\n'.join(rows)+'\n')


class Probe:
    def __init__(self, case):
        self.case = case
        self.stream = array('h')
        self.ends = []
        self.audio = c.CFUNCTYPE(dos.S, dos.P, dos.S)(self.append)

    def configure(self, keys):
        configure(self.case, keys)

    def append(self, data, count):
        if self.case in MOVES + CUES and count:
            self.stream.extend(array('h', c.string_at(data, count * 4))[::2])
        return count

    def observe(self, core, tick):
        self.ends.append(len(self.stream))
        if self.case in CUES:
            return tick >= (1460 if self.case == 'summon' else 1300)
        if tick == 956:
            if self.case == 'timers':
                timers(core)
                return True
            if self.case == 'programs':
                programs(core)
                return True
            if self.case in MATRIX + SWEEP:
                matrix(core, self.case)
                return True
            if self.case in ('cover', 'knock', 'protect'):
                restore(core, *snapshot(core), {'cover': 0, 'knock': 3, 'protect': 2}[self.case])
        return tick >= {'cover': 1015, 'knock': 1015, 'protect': 1015, 'form': 1060, 'arrive': 1110,
                        'revive': 1244}.get(self.case, 960)

    def decode(self):
        signals = []
        prev = -200
        for p in range(self.ends[930], len(self.stream)-110):
            if abs(self.stream[p]) <= 8000:
                continue
            if p - prev > 140:
                # Four alternating cells establish the rate (VOC banks
                # use multiple sample rates). Sample near cell centres.
                edge = next((i for i in range(1, 110) if self.stream[p+i] < 0), None)
                if edge is None:
                    continue
                for width in range(edge-3, edge+4):
                    if width <= 0 or p + 14*width >= len(self.stream):
                        continue
                    bits = [int(self.stream[p+width//2+i*width] > 0) for i in range(14)]
                    if bits[:4] == [1,0,1,0] and bits[-2:] == [1,0]:
                        ident = sum(bits[i+4] << i for i in range(8))
                        signals.append('%d %d' % (bisect_right(self.ends, p), ident))
                        break
            prev = p
        Path('audio.txt').write_text('\n'.join(signals) + '\n')


def record(work, archive, core, cases):
    def child(case):
        dest = work / case
        dest.mkdir()
        result = subprocess.run([sys.executable, __file__, archive, core, case], cwd=dest,
                                timeout=240, capture_output=True)
        if result.returncode:
            raise RuntimeError(result.stderr.decode(errors='replace')[-1400:])
    with ThreadPoolExecutor(max_workers=2) as pool:
        list(pool.map(child, cases))


def planes(rgb):
    # A palette transition updates every sixth pixel, in six passes.
    # Compare a whole pass (all rows and all three channels) at a time.
    return tuple(tuple(rgb[j+c::18] for c in range(3)) for j in range(0, 18, 3))


def records(path):
    return [s.split() for s in path.read_text().splitlines() if s.strip()]


def check_move(work, java, name):
    box = (158, 30, 290, 184) if name == 'revive' else None
    video = {int(p.stem): read(p, box) for p in sorted((work/name).glob('*.png'))}
    frames = sorted(java.glob(name+'-*.png'))
    times = [int(ms) for key, ms in records(java/'time.txt') if key.startswith(name+'-')]
    expected = {'form': 72, 'arrive': 120, 'revive': 29}.get(name, 16)
    if len(frames) != expected or len(times) != expected:
        raise AssertionError((name, 'wrong action length'))
    transition = name in ('form', 'arrive')
    stamps = sorted(video)
    # The recorder emits changes only. A repeated pose is held up to the
    # next scanout. Anchor the clock to one known picture, never to audio.
    begin = 1136 if name == 'revive' else 956
    # A scanout can land inside a dissolve pass. Take the median origin
    # implied by the exact whole pictures, ignoring repeats and torn images.
    if transition:
        candidates = []
        index = {pixels: tick for tick, pixels in video.items()}
        for k, path in enumerate(frames):
            tick = index.get(read(path))
            if tick is not None and (name != 'arrive' or not 77 <= k <= 83):
                candidates.append(tick - (times[k]-times[0])*HZ/1000)
        if len(candidates) < expected//2:
            raise AssertionError((name, 'insufficient complete scanouts'))
        origin = sorted(candidates)[len(candidates)//2]
    else:
        key = read(frames[0], box)
        origin = next(t for t in stamps if t >= begin and video[t] == key)
    samples = {}
    partial = 0
    peak = 0
    last = -1
    for k, path in enumerate(frames):
        pixels = read(path, box)
        when = origin + (times[k]-times[0])*HZ/1000
        ticks = range(max(last+1, round(when)-3), round(when)+4)
        # Find a strictly later scan at the nominal presentation time.
        options = [(abs(i-when), i, stamps[bisect_right(stamps, i)-1]) for i in ticks
                   if stamps[0] <= i <= stamps[-1]+3 and abs(i-when)*1000/HZ <= 45]
        full = [row for row in options if video[row[2]] == pixels]
        if full:
            error, last, _ = min(full)
        elif transition and options:
            # The DOS game rewrites the VGA image during scanning. A
            # partial match requires six exact planes within the same
            # fixed timing window. No colour tolerance or per-pixel voting.
            desired = planes(pixels)
            window = [t for t in range(round(when)-3, round(when)+4)
                      if stamps[0] <= t <= stamps[-1] and abs(t-when)*1000/HZ <= 45]
            slots = [(abs(t-when), stamps[bisect_right(stamps, t)-1]) for t in window]
            for _, stamp in slots:
                if stamp not in samples:
                    samples[stamp] = planes(video[stamp])
            error, last, _ = min(options)
            for lane in range(6):
                hits = [e for e, stamp in slots if samples[stamp][lane] == desired[lane]]
                if not hits:
                    raise AssertionError((name, k, 'missing palette pass', lane, when))
                error = max(error, min(hits))
            partial += 1
        else:
            raise AssertionError((name, k, 'missing exact scanout', when, last))
        peak = max(peak, error*1000/HZ)
    print('PASS', name, expected-partial, 'complete', box or '320x200',
          partial, 'checked by palette pass, max error %.1f ms' % peak)
    return origin


def check_audio(work, java, case, origin=None):
    # Compare the first action, excluding the next turn's counterattack.
    counts = dict(cover=2, protect=2, knock=3, form=1, arrive=1, revive=2, hit=2, cure=2,
                  bolt=3, spell=3, join=3, win=4, rain=4, summon=5, toss=3)
    count = counts[case]
    dos_cues = [(int(tick), int(ident)) for tick, ident in records(work/case/'audio.txt')]
    cues = [(int(ms), int(ident)) for name, k, ms, ident in records(java/'cues.txt') if name == case]
    if len(cues) < count or len(dos_cues) < count or [x[1] for x in cues[:count]] != [
            x[1] for x in dos_cues[:count]]:
        raise AssertionError((case, 'wrong cue sequence', cues, dos_cues))
    # Measure against actual animation frames. Loading a new effect on
    # DOS can hold the final winding-up pose while its image is decoded.
    peak = 0
    if origin is None:
        # First verify the lead cue against the matching movement. Then
        # compare subsequent dispatch intervals to the DOS audio clock.
        anchor = {'hit': 4, 'join': 2}.get(case, 6)
        marker = next(java.glob(f'{case}-{anchor:03d}-*.png'))
        key = read(marker)
        first = min(int(p.stem) for p in (work/case).glob('*.png') if read(p) == key)
        peak = abs(dos_cues[0][0]-first)*1000/HZ
        if peak > 60:
            raise AssertionError((case, 'initial cue drift ms', peak))
        origin = dos_cues[0][0] - cues[0][0]*HZ/1000
    for i in range(count):
        if i == 1 and case in ('win', 'rain'):
            marker = case+'-020-2-20'
            pix = read(java/(marker+'.png'))
            tick = min(int(p.stem) for p in (work/case).glob('*.png') if read(p) == pix)
            times = dict(records(java/'time.txt'))
            origin = tick - (int(times[marker])-int(times[case+'-000-2-00']))*HZ/1000
        error = abs((dos_cues[i][0]-origin)*1000/HZ - cues[i][0])
        if error > 60:
            raise AssertionError((case, i, 'cue drift ms', error))
        peak = max(peak, error)
    print('PASS', case, count, 'cue IDs, peak %.1f ms' % peak)
    return count


def compare(work, special, normal):
    origins = {case: check_move(work, special, case) for case in MOVES}
    total = sum(check_audio(work, special, name, origin) for name, origin in origins.items())
    total += sum(check_audio(work, normal, case) for case in CUES)
    print('PASS 269 scheduled frames and', total, 'sound events')


def run(work, archive, core):
    record(work, archive, core, MOVES + MATRIX + SWEEP + CUES + ('programs', 'timers'))
    matrix_file = work/'choices.txt'
    matrix_file.write_text(''.join((work/case/'choices.txt').read_text() for case in MATRIX + SWEEP))
    for mode in ('special', 'normal'):
        env = dict(os.environ, PB_COMPARE=str(work/mode), PB_HEAP_MB=os.getenv('PB_HEAP_MB', '48'))
        env.pop('PB_SPECIAL', None)
        if mode == 'special':
            env.update(PB_SPECIAL='1', PB_MATRIX=str(matrix_file), PB_PROGRAMS=str(work/'programs'/'programs.txt'),
                       PB_DURATIONS=str(work/'timers'/'timers.txt'))
        subprocess.run([sys.executable, HERE/'field.py', archive, '--vm', '--duel'],
                       cwd=HERE.parent, check=True, env=env, timeout=400)
    compare(work, work/'special', work/'normal')


if __name__ == '__main__' and len(sys.argv) == 4:

    archive, core, case = sys.argv[1:]
    probe = Probe(case)
    dos.capture(core, archive, case, probe)
    if case in MOVES + CUES:
        probe.decode()
elif __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='pal-special-') as d:
        run(Path(d), *(Path(p).resolve(strict=True) for p in sys.argv[1:]))
