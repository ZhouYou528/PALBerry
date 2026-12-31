"""Capture an isolated DOSBox Pure process for tests/dos_compare.py.

The executable runs unchanged. Controlled inputs include the starting
event, temporary enemy XP/attack fields and the battle random stream.
"""
import ctypes as c
import hashlib
import os
import struct
import sys
import zipfile
from pathlib import Path

from PIL import Image

P, U, S, B, H, T = c.c_void_p, c.c_uint, c.c_size_t, c.c_bool, c.c_int16, c.c_char_p
KEYBOARD = c.CFUNCTYPE(None, B, U, c.c_uint32, c.c_uint16)
BUILD = '44d1c9b15f378b29d72726b9041462a2c1070a8cf19e7c2d14b0f332e25bb932'
FILES = """0.RPG ABC.MKF BALL.MKF DATA.MKF F.MKF FBP.MKF FIRE.MKF GOP.MKF M.MSG
MAP.MKF MGO.MKF MIDI.MKF MPU401.DRV MUS.MKF PAL.EXE PAT.MKF RGM.MKF RNG.MKF
SETUP.DAT SSS.MKF VOC.MKF WOR16.ASC WOR16.FON WORD.DAT""".split()
SPELLS = {'spell': 312, 'win': 313, 'rain': 322, 'bolt': 316, 'level': 313, 'summon': 315}
OPTIONS = {b'dosbox_pure_cycles': b'10000', b'dosbox_pure_midi': b'disabled'}
ROOT = os.fsencode(Path('sys').resolve())
held = set()
keyboard = frame = None
pixel_format = 0
probe_active = False


class Game(c.Structure):
    _fields_ = [('path', T), ('data', P), ('size', S), ('meta', T)]


def target(pointer, value_type):
    return c.cast(pointer, c.POINTER(value_type))


@c.CFUNCTYPE(B, U, P)
def env(cmd, data):
    # Only the libretro callbacks needed for local video and keyboard replay.
    global keyboard, pixel_format
    if cmd == 65583 and probe_active:  # GET_AUDIO_VIDEO_ENABLE
        target(data, U)[0] = 3
        return True
    if cmd == 10:  # SET_PIXEL_FORMAT
        pixel_format = target(data, U)[0]
    elif cmd == 12:  # SET_KEYBOARD_CALLBACK
        keyboard = target(data, KEYBOARD)[0]
    elif cmd in (9, 30, 31):  # system, content and save directories
        target(data, T)[0] = ROOT
    elif cmd == 3:
        target(data, B)[0] = True
    elif cmd == 15:  # GET_VARIABLE
        key = target(data, T)[0]
        target(data, T)[1] = OPTIONS.get(key)
        return key in OPTIONS
    elif cmd == 17:
        target(data, B)[0] = False
    elif cmd == 61:
        target(data, U)[0] = 2
    else:
        return False
    return True


@c.CFUNCTYPE(None, P, U, U, S)
def video(data, width, height, stride):
    global frame
    if data:
        frame = (c.string_at(data, stride * height), width, height, stride)


@c.CFUNCTYPE(S, P, S)
def audio(data, count):
    return count


@c.CFUNCTYPE(None, H, H)
def sample(left, right):
    pass


@c.CFUNCTYPE(None)
def poll():
    pass


@c.CFUNCTYPE(H, U, U, U, U)
def state(port, device, index, key):
    return int(device == 3 and key in held)


def press(key, on):
    (held.add if on else held.discard)(key)
    if keyboard:
        keyboard(on, key, 0, 0)


def fixture(archive, case):
    root = Path('game')
    root.mkdir()
    with zipfile.ZipFile(archive) as z:
        entries = {k.upper(): k for k in z.namelist()}
        for name in FILES:
            data = z.read(entries['PAL_DOS/' + name])
            if name == 'PAL.EXE' and hashlib.sha256(data).hexdigest() != BUILD:
                raise ValueError('Unknown DOS edition, no fixture for this build')
            (root / name).write_bytes(data)
    party = {'duo': 2, 'trio': 3, 'join': 3}.get(case, 1)
    script = root / 'SSS.MKF'
    data = bytearray(script.read_bytes())
    offset = struct.unpack_from('<I', data, 16)[0] + 7952 * 8
    rows = [(0x43, 0), (0x45, 0), (0x75, 1, 2 if party >= 2 else 0, 3 if party >= 3 else 0)]
    if case in SPELLS:
        # Fix spiritual power at zero to measure elemental damage without
        # pretending two different generators use the same random stream.
        rows.extend([(0x1a, 18, 0, 1), (0x56, 296, 1), (0x55, SPELLS[case], 1)])
    if case == 'join':
        rows.append((0x1a, 9, 240, 2))
    if case == 'toss':
        rows.append((0x1f, 66, 2))
    if case in ('incoming', 'heavy'):
        rows.append((0x1a, 20, 0, 1))  # slow player forces the enemy to go first
    if case in ('level', 'heavy'):
        table = root / 'DATA.MKF'
        monsters = bytearray(table.read_bytes())
        base = struct.unpack_from('<I', monsters, 4)[0]
        if case == 'level':
            struct.pack_into('<H', monsters, base + (35 + 12) * 2, 600)
        else:
            struct.pack_into('<H', monsters, base + (35 + 21) * 2, 64)
        table.write_bytes(monsters)
    if case == 'cure':
        rows.append((0x1a, 9, 75, 1))
    for row in rows + [(0x4a, 8), (7, 0), (0,)]:
        struct.pack_into('<4H', data, offset, *(row + (0, 0, 0))[:4])
        offset += 8
    script.write_bytes(data)
    return root / 'PAL.EXE'


def dice_position(ram):
    table = Path('game/DATA.MKF').read_bytes()
    offset = struct.unpack_from('<I', table, 12)[0]
    base = ram.find(table[offset:offset + 36])
    if base < 0x642f:
        raise AssertionError('Unrecognized DOSBox Pure state layout')
    return base - 0x642f


def picture():
    data, width, height, stride = frame
    if pixel_format != 1 or (width, height) != (320, 200):
        raise ValueError('320x200 XRGB8888 required for DOS comparison')
    return Image.frombytes('RGB', (width, height), data, 'raw', 'BGRX', stride, 1)


def digits():
    # Match the blue damage digits with the original DOS HUD sprites.
    data = Path('game/DATA.MKF').read_bytes()
    palette = Path('game/PAT.MKF').read_bytes()
    start = struct.unpack_from('<I', palette)[0]
    bank = struct.unpack_from('<I', data, 9 * 4)[0]
    glyphs = []
    for tile in range(29, 39):
        pos = bank + struct.unpack_from('<H', data, bank + tile * 2)[0] * 2
        if data[pos:pos + 4] == b'\x02\x00\x00\x00':
            pos += 4
        w, h = struct.unpack_from('<2H', data, pos)
        pos += 4
        pts = []
        n = 0
        while n < w * h:
            run = data[pos]
            pos += 1
            if 128 <= run <= 128 + w:
                n += run - 128
                continue
            for ink in data[pos:pos + run]:
                rgb = palette[start + 3 * ink:start + 3 * ink + 3]
                pts.append((n % w, n // w, tuple(4 * c + c // 16 for c in rgb)))
                n += 1
            pos += run
        assert pts and w <= 6 and h <= 9
        glyphs.append(pts)
    return glyphs


def swings(core, case):
    # Restore a held target selection and vary only the 24-bit game roll.
    # The running battle itself, rather than a Java formula, supplies the
    # reference image. No save state or sprites leave this temporary folder.
    import random
    rng = random.Random(12900)
    core.retro_serialize_size.restype = S
    core.retro_serialize.restype = core.retro_unserialize.restype = B
    size = core.retro_serialize_size()
    snap = c.create_string_buffer(size)
    buf = c.create_string_buffer(size * 2)
    assert core.retro_serialize(snap, size)
    offset = dice_position(snap.raw[:850000])
    incoming = case != 'attacks'
    letters = None if incoming else digits()
    rows = []
    for i in range({'incoming': 75, 'heavy': 60, 'attacks': 104}[case]):
        last = rng.randrange(1 << 24)
        snap[offset:offset + 3] = last.to_bytes(3, 'little')
        if not core.retro_unserialize(snap, size):
            raise RuntimeError('DOSBox state reload failed')
        moment = previous = None
        for j in range(70):
            if j in (3, 10):
                press(13, j == 3)
            core.retro_run()
            if incoming and moment is not None and j >= moment + 27:
                count = core.retro_serialize_size()
                if count > len(buf) or not core.retro_serialize(buf, count):
                    raise RuntimeError('DOSBox HP read failed')
                hp = struct.unpack_from('<H', buf, offset + 0x642f + 9 * 12)[0]
                rows.append(f'{64 if case == "heavy" else -1} {seed} {150 - hp}')
                break
            if moment is None:
                count = core.retro_serialize_size()
                if count > len(buf) or not core.retro_serialize(buf, count):
                    raise RuntimeError('DOSBox state read failed')
                current = int.from_bytes(buf[offset:offset + 3], 'little')
                if current != last:
                    roll = last
                    # On an enemy opener, six setup rolls precede the
                    # three for targeting, defense, and the first pose.
                    for draw in range(9 if incoming else 5):
                        roll = (roll * 0xfd43fd + 0xc39ec3) & 0xffffff
                        if draw == 5:
                            target_seed = roll
                    if roll == current:
                        moment, seed = j, target_seed if incoming else last
                    last = current
            elif not incoming and moment + 16 <= j <= moment + 26:
                im = picture()
                pixels = im.load()
                found = []
                for x in (58, 64, 70):
                    for value, pts in enumerate(letters):
                        if all(pixels[x + dx, 11 + dy] == col for dx, dy, col in pts):
                            found.append(str(value))
                # DOSBox may present a partial VGA scan after the digits
                # become readable. Require stable pixels in both crops
                # on successive refreshes before capturing the pose.
                sample = (im.crop((48, 0, 85, 22)).tobytes(),
                          im.crop((20, 130, 88, 152)).tobytes())
                stable, previous = sample == previous, sample
                if stable and len(found) in (2, 3):
                    im.save(f'damage-{i}.png', compress_level=1)
                    rows.append(f'{seed} {"".join(found)}')
                    break
        else:
            raise AssertionError(f'Missing damage at step 9, run {i}')
    Path(case + '.txt').write_text('\n'.join(rows))


def observation(core, before):
    # This location is specific to the fingerprinted DOS build and
    # uncompressed Pure save states. Keep only the numeric battle readings.
    core.retro_serialize_size.restype = S
    core.retro_serialize.restype = B
    size = core.retro_serialize_size()
    snap = c.create_string_buffer(size)
    if not core.retro_serialize(snap, size):
        raise RuntimeError('DOS state unavailable')
    ram = snap.raw[:850000]
    base = dice_position(ram) + 0x642f
    if struct.unpack_from('<H', ram, base + 72)[0] != (1 if before else 7):
        raise AssertionError('Unexpected party or XP award time')
    counters = [struct.unpack_from('<4H', ram, base - 384 + i * 48) for i in range(8)]
    if before:
        pos = base - 0x642f
        values = [int.from_bytes(ram[pos:pos + 3], 'little')]
        values.extend(x[j] for x in counters[1:] for j in (0, 2, 3))
    else:
        values = [struct.unpack_from('<H', ram, base + 12 * i)[0]
                  for i in (6, 7, 8, 9, 10, 17, 18, 19, 20, 21, 33)]
        values.append(counters[0][0])
        values.extend(x[j] for x in counters[1:] for j in (0, 2))
    Path('level.txt' if before else 'result.txt').write_text(' '.join(map(str, values)))


def capture(core_path, archive, case, probe=None):
    global probe_active
    probe_active = probe is not None
    Path('sys').mkdir()
    game = Game(os.fsencode(fixture(archive, case).resolve()), None, 0, None)
    keys = dict.fromkeys(range(80, 656, 115), 13)
    if case in ('attacks', 'incoming', 'heavy'):
        keys[920] = 13
    if case == 'join':
        keys.update({920: 275, 946: 13, 976: 13})
    if case == 'toss':
        keys.update({920: 274, 946: 13, 980: 274, 1010: 13, 1040: 274,
                     1070: 13, 1130: 13, 1160: 13, 1190: 13})
    if case == 'level':
        keys.update(dict.fromkeys(range(1400, 2600, 65), 13))
    if case == 'hit':
        keys.update({980: 13, 1010: 13})
    if case in ('cure', 'heal') or case in SPELLS:
        keys.update({920: 276, 946: 13})
        if case != 'heal':
            keys[976] = 13
    if case in ('spell', 'bolt'):
        keys[1008] = 13
    if case == 'misc':
        keys.update({930: 274, 960: 13, 1050: 274, 1100: 13})
    if case == 'guard':
        keys[930] = 100

    if probe:
        probe.configure(keys)
    core = c.CDLL(core_path)
    core.retro_set_environment(env)
    core.retro_set_video_refresh(video)
    core.retro_set_audio_sample_batch(probe.audio if probe else audio)
    core.retro_set_audio_sample(sample)
    core.retro_set_input_poll(poll)
    core.retro_set_input_state(state)
    core.retro_init()
    core.retro_load_game.restype = B
    if not core.retro_load_game(c.byref(game)):
        core.retro_deinit()
        raise RuntimeError('DOSBox refused the executable')
    try:
        if probe:
            core.retro_get_system_av_info(c.create_string_buffer(256))
        previous = None
        for i in range(940 if case in ('duo', 'trio') else 2670 if case == 'level' else 1750):
            if i in keys:
                press(keys[i], True)
            if i - 7 in keys:
                press(keys[i - 7], False)
            core.retro_run()
            if probe:
                if probe.observe(core, i):
                    break
                if i < 940:
                    continue
            if (case == 'summon' and i == 1100) or (case == 'hit' and i == 1007):
                # Separate the ordinary strike -> counter sequence from
                # the 104 controlled runs including lethal criticals.
                core.retro_serialize_size.restype = S
                core.retro_serialize.restype = B
                n = core.retro_serialize_size()
                statebuf = c.create_string_buffer(n)
                if not core.retro_serialize(statebuf, n):
                    raise RuntimeError('No wind motion state')
                off = dice_position(statebuf.raw[:850000])
                if case == 'hit':
                    statebuf[off:off+3] = (80).to_bytes(3, 'little')
                    core.retro_unserialize.restype = B
                    if not core.retro_unserialize(statebuf, n):
                        raise RuntimeError('Could not set normal-hit input')
                else:
                    Path('wind.txt').write_text(str(int.from_bytes(statebuf[off:off+3], 'little')))
                del statebuf
            if case == 'level' and i in (1350, 2600):
                observation(core, i == 1350)
            if case in ('attacks', 'incoming', 'heavy'):
                if i == 946:
                    swings(core, case)
                    return
                continue
            held_page = case == 'level' and i >= 1350 and (i - 1350) % 65 == 0
            if i < 760 or not frame or (frame == previous and not held_page):
                continue
            previous = frame
            data, width, height, stride = frame
            if (width, height) != (320, 200):
                continue
            image = picture()
            image.save(f'{i:04d}.png', compress_level=1)
    finally:
        core.retro_unload_game()
        core.retro_deinit()


if __name__ == '__main__':
    capture(*sys.argv[1:])
