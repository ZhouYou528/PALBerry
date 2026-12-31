"""Replay a privately supplied DOS build and the compiled Java ME JAR.

Usage: python3 tests/dos_compare.py PAL_DOS.zip /local/dosbox_pure_libretro.so
The input archives, emulator and captures are neither shipped nor published.
"""
import os
from concurrent.futures import ThreadPoolExecutor
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
HZ = 70.0863
CASES = ('duo', 'trio', 'hit', 'heal', 'cure', 'spell', 'guard', 'misc', 'win', 'rain', 'bolt',
         'join', 'toss', 'summon', 'level', 'attacks', 'incoming', 'heavy')


def read(path, box=None):
    with Image.open(path) as im:
        if im.size != (320, 200):
            raise AssertionError(path)
        return (im.crop(box) if box else im).convert('RGB').tobytes()


def reference(directory, box=None):
    index = {}
    for path in sorted(directory.glob('*.png')):
        index.setdefault(read(path, box), []).append(int(path.stem))
    if not index:
        raise AssertionError(f'empty recording {directory.name}')
    return index


def compare(work):
    out = work / 'java'
    times = {}
    for line in (out / 'time.txt').read_text().splitlines():
        key, ms = line.split()
        times[key] = int(ms)
    totals = {'full': 0, 'region': 0}

    def exact(case, key, box=None):
        if read(out / (key + '.png'), box) not in reference(work / case, box):
            raise AssertionError(f'{case}: {key} differs, region={box}')
        totals['region' if box else 'full'] += 1

    def series(case, keys, box=None):
        # Record the first exact occurrence in order. Never substitute a
        # nearest-looking frame or let a previous tick satisfy the next pose.
        table = reference(work / case, box)
        last = -1
        peak = 0
        for key in keys:
            pixels = read(out / (key + '.png'), box)
            tick = next((n for n in table.get(pixels, ()) if n > last), None)
            if tick is None:
                raise AssertionError(f'{key}: no exact frame after tick {last}, region={box}')
            if last < 0:
                initial = tick
                start = times[key]
            delta = times[key] - start - round((tick - initial) * 1000 / HZ)
            peak = max(peak, abs(delta))
            if abs(delta) > 45:
                raise AssertionError(f'{key}: timing error {delta} ms')
            totals['region' if box else 'full'] += 1
            last = tick
        print('PASS', case, box or 'full', len(keys), 'ordered exact samples, max timing error', peak, 'ms')

    def poses(name, kind, steps, first=0):
        return [f'{name}-{k:03d}-{kind}-{k-first:02d}' for k in steps]

    for case, key in [('hit', 'idle1-0'), ('duo', 'idle2-0'), ('trio', 'idle3-0'),
                      ('guard', 'guard-000-4-00'), ('win', 'reward')]:
        exact(case, key)
    print('PASS full 320x200 idle x 3, guard and victory')
    # Include all six inks, starting at the low end of the DOS palette ramp.
    series('heal', [f'ink-{i}' for i in (3, 5, 7, 9, 11, 14)])
    exact('misc', 'misc-0', (0, 14, 84, 138))
    exact('misc', 'items-5', (0, 14, 101, 138))
    # Two independent random streams. Check the sword and body below
    # the damage counter, then check the trailing enemy attack poses.
    series('hit', poses('hit', 1, [0, 4, 6, 7, 8, 9, 10, 11, 12, 13]), (0, 30, 320, 200))
    series('hit', poses('hit', 8, [18, 19], 14), (175, 90, 217, 155))
    # Both sides animate independently. Check the entire caster half
    # including the yellow +75 HP number and the return pose.
    series('cure', poses('cure', 2, [0, 1, 2, 3, *range(6, 37), *range(38, 62)]), (165, 0, 320, 200))
    # Whole frames including enemy positions, caster, effects and backdrop.
    # For repeating effects start two poses into the first loop so that the
    # transfer into video RAM has completed on the reference machine.
    for name, start, end in [('spell', 17, 28), ('win', 19, 57), ('rain', 19, 49), ('bolt', 19, 24)]:
        series(name, poses(name, 2, range(start, end)))
    # All four spell results are legible in the DOS HUD. Check the
    # independent counters on both targets before the palette transition.
    for name, start in [('spell', 25), ('bolt', 24), ('win', 57), ('rain', 49)]:
        series(name, poses(name, 2, range(start, start + 7)), (48, 0, 153, 22))
    # Sample six-lane palette passes of a defeated monster. No other
    # actor can obscure the foreground monster in these two setups.
    for name, start in [('win', 67), ('rain', 59)]:
        series(name, poses(name, 2, range(start + 6, start + 49, 6)), (0, 22, 95, 151))
    # Freeze the combat roll just before impact. The reference is DOS's
    # rendered number, including its placement even for an overkill.
    records = (work / 'attacks' / 'attacks.txt').read_text().splitlines()
    if len(records) != 104:
        raise AssertionError('incomplete set of DOS swings')
    for i in range(len(records)):
        name = f'damage-{i}.png'
        area = (48, 0, 85, 22)
        if read(out / name, area) != read(work / 'attacks' / name, area):
            raise AssertionError(f'physical strike {i} differs')
        totals['region'] += 1
        # Critical and extra-power hits place the sword 16 pixels farther
        # left and lower. This area is below the randomly idling foe.
        edge = (20, 130, 88, 152)
        if read(out / name, edge) != read(work / 'attacks' / name, edge):
            raise AssertionError(f'blade effect {i} differs')
        totals['region'] += 1
    print('PASS', len(records), 'DOS physical rolls, damage digits and blade position')
    # A held page can repeat identically for successive hidden bonuses.
    # Observe it once per actual confirmation key, not once per change.
    level = work / 'level'
    if (out / 'result.txt').read_text().split() != (level / 'result.txt').read_text().split():
        raise AssertionError('end stats, primary or secondary XP differ')
    pages = sorted(out.glob('award-*.png'), key=lambda p: int(p.stem.split('-')[1]))
    if len(pages) < 8:
        raise AssertionError('missing growth pages')
    for k, page in enumerate(pages):
        if read(page) != read(level / f'{1350 + 65 * k}.png'):
            raise AssertionError(f'award page {k} differs')
        totals['full'] += 1
    print('PASS', len(pages), 'full reward, level, training and spell pages plus 26 values')
    series('join', poses('join', 6, [1, 2, 3, 4, 5, 6, 10, 13, 14, 17, 18, *range(21, 28)]))
    series('join', poses('join', 6, range(104, 110)), (170, 60, 320, 200))
    # Start at the next palette transition. The ink already on screen
    # when the bag first opens is a partial interval.
    series('toss', [f'bag-{n}' for n in (11, 14, 16, 18, 20, 22)])
    series('toss', poses('toss', 2, range(18, 33)))
    series('toss', poses('toss', 2, range(33, 40)), (48, 0, 153, 22))
    series('summon', poses('summon', 2, [0, 1, 2, 3, 6, 7, *range(8, 23)]))
    # The wind's private stream starts at the original summon. Check both
    # randomly displaced enemies as well as the god and animated leaves.
    series('summon', poses('summon', 2, range(109, 157)))
    series('summon', poses('summon', 2, range(157, 164)), (48, 0, 153, 22))
    print('PASS', sum(totals.values()), 'exact sampled comparisons', totals)


def ramp_steps(directory):
    # Two points at the top and bottom of the DOS caster have the same
    # shade for all 16 steps. A 70 Hz scanout of a 20 ms step can straddle
    # a VGA copy. Check the DOS source alone, before launching the JAR.
    shades = set()
    for path in directory.glob('10[012]?.png'):
        if 1003 <= int(path.stem) <= 1029:
            with Image.open(path) as image:
                top = image.getpixel((228, 101))
                if top == image.getpixel((218, 153)):
                    shades.add(top)
    return len(shades)


def main():
    archive, core = (Path(x).resolve(strict=True) for x in sys.argv[1:])
    with tempfile.TemporaryDirectory(prefix='pal-compare-') as d:
        work = Path(d)
        def capture(case, direct):
            print('Recording', case, flush=True)
            direct.mkdir()
            result = subprocess.run(
                [sys.executable, HERE / 'dos_capture.py', core, archive, case],
                cwd=direct, timeout=300 if case in ('attacks', 'incoming', 'heavy') else 100, capture_output=True)
            if result.returncode:
                raise RuntimeError(result.stderr.decode(errors='replace')[-1400:])
        def record(case):
            if case != 'summon':
                return capture(case, work / case)
            # Never splice frames, retry a failed comparison or relax the
            # pixel/timing criteria. Keep the first complete DOS recording.
            for attempt in range(8):
                with tempfile.TemporaryDirectory(dir=work) as trial:
                    direct = Path(trial) / case
                    capture(case, direct)
                    n = ramp_steps(direct)
                    if n == 16:
                        direct.rename(work / case)
                        return
                    print('Incomplete DOS scanout:', n, 'of 16 shades, take', attempt + 1, flush=True)
            raise AssertionError('Could not capture all DOS summon shades')
        # Each guest has a separate executable, save area and emulator.
        with ThreadPoolExecutor(max_workers=2) as pool:
            list(pool.map(record, CASES))
        incoming = work / 'incoming.tsv'
        incoming.write_text('attack_modifier seed_at_target hp_lost\n' + '\n'.join(
            (work / case / (case + '.txt')).read_text() for case in ('incoming', 'heavy')))
        env = dict(os.environ, PB_INCOMING=str(incoming), PB_COMPARE=str(work / 'java'), PB_HEAP_MB=os.getenv('PB_HEAP_MB', '48'))
        env['PB_WIND'] = (work / 'summon' / 'wind.txt').read_text()
        env['PB_LEVEL'] = (work / 'level' / 'level.txt').read_text()
        env['PB_ATTACKS'] = str(work / 'attacks' / 'attacks.txt')
        subprocess.run([sys.executable, HERE / 'field.py', archive, '--vm', '--duel'],
                       cwd=HERE.parent, check=True, env=env, timeout=400)
        compare(work)


if __name__ == '__main__':
    main()
