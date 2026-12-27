#!/usr/bin/env python3
"""
Woodland Weave Run - make_icons.py (a tool; the results are in the repo, run it only to change the launcher icon). Needs numpy and Pillow.

Draws the launcher icon in the six orb colours: the three bare trees at the size they always had in this icon, and between them the glass orb at the size it has in Weave Racer's
icon (36 px across on the 432 px canvas), with its light on the trees and its reflection on the ground.
  tools/icon/trees.png  the trees alone, white, larger than needed   tools/icon/orb_<colour>.png  the orb alone, 48 x 48
Usage: python3 tools/make_icons.py            (from the repo's root)
"""
import os
import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__)); RES = os.path.join(HERE, '..', 'app', 'src', 'main', 'res')
N = 432                                   # 108 dp at xxxhdpi
TOP, FOOT, LEFT, RIGHT = 112, 308, 169, 263   # where the trees stand (as in the icon up to 5.0.0)
ORB = (225.0, 248.0)                      # between the thin tree and the right one, where the small light was
BACK = (0x28, 0x28, 0x28)
COLOURS = {'red': 0xff1a10, 'blue': 0x2ea8ff, 'green': 0x3dff6a, 'gold': 0xffc21a, 'violet': 0xb04bff, 'pale': 0xe8e2d2}
GLOW = .74                                # the light's reach, against Weave Racer's (its trees are larger by as much)


def over(a, b):
    """b over a, straight alpha, floats 0..1."""
    al = b[..., 3:] + a[..., 3:] * (1 - b[..., 3:]); c = (b[..., :3] * b[..., 3:] + a[..., :3] * a[..., 3:] * (1 - b[..., 3:])) / np.maximum(al, 1e-6)
    return np.concatenate([c, al], -1)


def trees():
    t = Image.open(os.path.join(HERE, 'icon', 'trees.png')).convert('RGBA'); t = t.crop(t.getchannel('A').point(lambda v: 255 if v > 60 else 0).getbbox()).resize((RIGHT - LEFT, FOOT - TOP), Image.LANCZOS)
    out = Image.new('RGBA', (N, N), (255, 255, 255, 0)); out.paste(t, (LEFT, TOP)); return np.asarray(out).astype(float) / 255


def orb(name, white=False):
    o = Image.open(os.path.join(HERE, 'icon', f'orb_{name}.png')).convert('RGBA'); a = np.asarray(o).astype(float) / 255
    if white: a[..., :3] = 1
    out = np.zeros((N, N, 4)); x = int(ORB[0]) - 24; y = int(ORB[1]) - 24; out[y:y + 48, x:x + 48] = a; return out


def icon(name):
    c = COLOURS[name]; rgb = np.array([c >> 16 & 255, c >> 8 & 255, c & 255]) / 255; rgb = np.maximum(rgb, .06)
    yy, xx = np.mgrid[0:N, 0:N] + .5; dx = xx - ORB[0]; dy = yy - ORB[1]; d = np.hypot(dx, dy) / GLOW
    light = .80 * np.exp(-(d / 44) ** 1.45) + .10 * np.exp(-(d / 78) ** 2)
    fall = np.clip(dy / GLOW, 0, None); streak = .42 * np.exp(-(dx / GLOW / (15 - np.clip(fall * .07, 0, 9))) ** 2) * np.exp(-(fall / 62) ** 1.6) * (dy > 0)
    glow = np.zeros((N, N, 4)); glow[..., :3] = rgb; glow[..., 3] = np.clip(light + streak * (1 - light), 0, .92)
    t = trees(); k = np.clip(.62 * np.exp(-(d / 62) ** 1.7), 0, 1)[..., None]
    t[..., :3] = t[..., :3] * (1 - k) + (rgb * .65 + .35 * t[..., :3]) * k * 1.12; t[..., :3] = np.clip(t[..., :3], 0, 1)
    return over(over(glow, t), orb(name))


def save(a, path): os.makedirs(os.path.dirname(path), exist_ok=True); Image.fromarray((np.clip(a, 0, 1) * 255 + .5).astype(np.uint8), 'RGBA').save(path)


def main():
    for n in COLOURS: save(icon(n), os.path.join(RES, 'drawable-nodpi', f'pp_fg_{n}.png'))
    save(over(trees(), orb('red', True)), os.path.join(RES, 'drawable-nodpi', 'pp_fg_mono.png'))
    # the app's own icon (settings, the installer) and the old square and round ones
    base = Image.open(os.path.join(RES, 'drawable-nodpi', 'pp_fg_pale.png'))   # (the default colour: ui/OrbChoice.kt)
    for d, k in (('mdpi', 1), ('hdpi', 1.5), ('xhdpi', 2), ('xxhdpi', 3), ('xxxhdpi', 4)):
        p = os.path.join(RES, f'mipmap-{d}'); base.resize((int(108 * k),) * 2, Image.LANCZOS).save(os.path.join(p, 'ic_launcher_foreground.png'))
        full = Image.new('RGBA', (N, N), BACK + (255,)); full.alpha_composite(base); full = full.crop((72, 72, 360, 360)); s = 4
        for name, r in (('ic_launcher', .18), ('ic_launcher_round', .5)):
            m = Image.new('L', (288 * s, 288 * s), 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, 288 * s - 1, 288 * s - 1), int(288 * s * r), fill=255)
            q = full.copy(); q.putalpha(m.resize((288, 288), Image.LANCZOS)); q.resize((int(48 * k),) * 2, Image.LANCZOS).save(os.path.join(p, name + '.png'))


if __name__ == '__main__': main()
