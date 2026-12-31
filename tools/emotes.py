"""Writes assets/kizuna/emotes.json. Channels: part.axis in degrees, root.x/y/z in pixels (y up), pitch/yaw/roll in degrees.
Right arm: x -180 is straight up, z + is outwards, y - is inwards. The left arm mirrors z and y."""
import json, math, os
E = []
def osc(base, amp, freq, length, phase=0, start=0, n=8):
    """cosine sampled so that it loops"""
    k = max(2, round(length * freq * n))
    return [[round(start + i * length / k, 3), round(base + amp * math.cos(2 * math.pi * (freq * i * length / k + phase)), 2)] for i in range(k + 1)]
def hold(v, a, b): return [[a, v], [b, v]]
def emote(id, length, loop=False, walk=False, pivot=0, **ch):
    out = {}
    for k, v in ch.items():
        out[k.replace('_', '.')] = v if isinstance(v, list) else [[0, v]]
    E.append(dict(id=id, length=length, loop=loop, walk=walk, pivot=pivot, channels=out))

emote('wave', 2.4, walk=True, rArm_x=-8, rArm_y=0, rArm_z=osc(152, 20, 1.67, 2.4), head_z=6)
emote('clap', 2.4, walk=True, rArm_x=-72, lArm_x=-72, rArm_y=osc(-24, 14, 2.5, 2.4), lArm_y=osc(24, -14, 2.5, 2.4), rArm_z=0, lArm_z=0)
emote('point', 2.2, walk=True, rArm_x=-88, rArm_y=-4, rArm_z=0, lArm_x=0, lArm_z=-28, lArm_y=30)
emote('salute', 2.2, walk=True, rArm_x=-125, rArm_y=-32, rArm_z=22, lArm_x=0, lArm_y=0, lArm_z=-3, head_x=-4, head_z=0)
emote('facepalm', 2.8, walk=True, rArm_x=-128, rArm_y=-38, rArm_z=0, head_x=26, head_y=osc(0, 7, 1.25, 2.8, .25), head_z=0)
emote('shrug', 1.8, walk=True, rArm_x=-34, lArm_x=-34, rArm_z=[[0, 10], [.35, 42], [1.4, 42], [1.8, 10]], lArm_z=[[0, -10], [.35, -42], [1.4, -42], [1.8, -10]],
      rArm_y=20, lArm_y=-20, head_z=[[0, 0], [.35, 13], [1.4, 13], [1.8, 0]], head_x=4)
emote('bow', 2.6, bend_x=[[0, 0], [.6, 48], [1.8, 48], [2.6, 0]], head_x=[[0, 0], [.6, 52], [1.8, 52], [2.6, 0]], head_y=0, head_z=0,
      rArm_x=[[0, 0], [.6, -42], [1.8, -42], [2.6, 0]], rArm_y=[[0, 0], [.6, -52], [1.8, -52], [2.6, 0]], rArm_z=0,
      lArm_x=[[0, 0], [.6, 48], [1.8, 48], [2.6, 0]], lArm_y=0, lArm_z=-10, rLeg_x=0, lLeg_x=0)
emote('cheer', 2.4, loop=True, root_y=[[i * .3, 0 if i % 2 == 0 else 7] for i in range(9)], rArm_x=-172, lArm_x=-172, rArm_y=0, lArm_y=0,
      rArm_z=osc(16, 13, 3.333, 2.4), lArm_z=osc(-16, -13, 3.333, 2.4), rLeg_x=osc(0, 9, 1.6667, 2.4), lLeg_x=osc(0, -9, 1.6667, 2.4), head_x=-14)
emote('laugh', 2.8, loop=True, bend_x=osc(14, 5, 3.571, 2.8), head_x=osc(-8, 8, 3.571, 2.8), head_z=osc(0, 5, .714, 2.8), rArm_x=-46, rArm_y=-54, rArm_z=0,
      lArm_x=-46, lArm_y=54, lArm_z=0, rLeg_x=0, lLeg_x=0)
emote('cry', 3, loop=True, bend_x=osc(12, 2.5, 3, 3), head_x=osc(32, 4, 3, 3), head_y=osc(0, 5, .333, 3), rArm_x=osc(-118, 7, 3, 3), rArm_y=-32, rArm_z=0,
      lArm_x=osc(-118, -7, 3, 3), lArm_y=32, lArm_z=0, rLeg_x=0, lLeg_x=0)
emote('sit', 4, loop=True, root_y=-9.6, rLeg_x=-84, lLeg_x=-84, rLeg_y=12, lLeg_y=-12, rLeg_z=0, lLeg_z=0, rArm_x=osc(22, 1.5, .25, 4), lArm_x=osc(22, 1.5, .25, 4),
      rArm_z=14, lArm_z=-14, rArm_y=0, lArm_y=0)
emote('lie', 4, loop=True, root_pitch=90, root_y=2.2, root_z=-14, rArm_x=-165, lArm_x=-165, rArm_z=-32, lArm_z=32, rArm_y=0, lArm_y=0, head_x=osc(14, 2, .25, 4), head_y=0,
      rLeg_x=0, lLeg_x=-4, rLeg_z=16, lLeg_z=2)
emote('meditate', 4, loop=True, root_y=osc(-3, 2, .25, 4), rLeg_x=-72, lLeg_x=-72, rLeg_y=-28, lLeg_y=28, rLeg_z=18, lLeg_z=-18, rArm_x=-40, lArm_x=-40, rArm_z=22, lArm_z=-22,
      rArm_y=14, lArm_y=-14, head_x=8, head_y=0)
b = 2.0
emote('groove', b * 2, loop=True, root_x=osc(0, 2.6, .5, 4), root_y=osc(-.7, .7, 2, 4), bend_z=osc(0, 9, .5, 4), body_y=osc(0, 12, .5, 4, .25), head_z=osc(0, -9, .5, 4), head_x=osc(4, 5, 2, 4),
      rArm_x=osc(-52, 26, 1, 4), lArm_x=osc(-52, -26, 1, 4), rArm_y=-18, lArm_y=18, rArm_z=osc(14, 8, .5, 4), lArm_z=osc(-14, 8, .5, 4), rLeg_z=osc(5, 5, .5, 4), lLeg_z=osc(-5, 5, .5, 4),
      rLeg_x=osc(0, 7, 1, 4), lLeg_x=osc(0, -7, 1, 4))
emote('disco', 3.2, loop=True, root_y=osc(-.6, .6, 1.25, 3.2), bend_z=[[0, -8], [.8, 8], [1.6, -8], [2.4, 8], [3.2, -8]], head_y=[[0, -24], [.8, 22], [1.6, -24], [2.4, 22], [3.2, -24]],
      rArm_x=[[0, -160], [.8, -34], [1.6, -160], [2.4, -34], [3.2, -160]], rArm_z=[[0, 38], [.8, -34], [1.6, 38], [2.4, -34], [3.2, 38]], rArm_y=0,
      lArm_x=-18, lArm_z=-34, lArm_y=36, rLeg_z=[[0, 12], [.8, 3], [1.6, 12], [2.4, 3], [3.2, 12]], lLeg_z=-7, rLeg_x=0, lLeg_x=0)
emote('cossack', 1.6, loop=True, root_y=osc(-5.2, -1, 2.5, 1.6), rArm_x=-78, lArm_x=-78, rArm_y=-62, lArm_y=62, rArm_z=0, lArm_z=0,
      rLeg_x=[[0, -82], [.4, -28], [.8, -82], [1.2, -28], [1.6, -82]], lLeg_x=[[0, -28], [.4, -82], [.8, -28], [1.2, -82], [1.6, -28]], rLeg_z=4, lLeg_z=-4, head_x=-6)
def step(vals, dt):
    out = []
    for i, v in enumerate(vals):
        out += [[round(i * dt + (.1 if i else 0), 3), v], [round((i + 1) * dt, 3), v]]
    out[-1][1] = vals[-1]
    out.append([round(len(vals) * dt + .001, 3), vals[0]]) if vals[0] != vals[-1] else None
    return out
emote('robot', 3.2, loop=True, rArm_x=step([-90, -90, 0, -45, -90, -90, 0, 0], .4), lArm_x=step([0, -45, -90, -90, 0, -90, -90, 0], .4), rArm_z=step([0, 45, 45, 0, 0, 0, 90, 0], .4),
      lArm_z=step([-90, 0, 0, -45, -90, 0, 0, 0], .4), rArm_y=0, lArm_y=0, head_y=step([0, 40, 40, 0, -40, -40, 0, 0], .4), head_x=0, body_y=step([0, 12, 12, 0, -12, -12, 0, 0], .4), rLeg_x=0, lLeg_x=0)
emote('spin', 2.2, root_yaw=[[0, 0], [.35, -30], [1.7, 1080], [2.2, 1080]], root_y=[[0, 0], [.35, -1], [1, 2], [1.7, 0]], rArm_x=0, lArm_x=0, rArm_y=0, lArm_y=0,
      rArm_z=[[0, 5], [.35, 40], [.9, 95], [1.6, 60], [2.2, 5]], lArm_z=[[0, -5], [.35, -40], [.9, -95], [1.6, -60], [2.2, -5]], lLeg_x=[[0, 0], [.5, -30], [1.5, -30], [1.9, 0]], rLeg_x=0, head_x=-6)
emote('backflip', 1.5, pivot=16, root_pitch=[[0, 0], [.4, -12], [1.1, 360], [1.5, 360]], root_y=[[0, 0], [.35, -3], [.75, 24], [1.12, 0], [1.25, -2], [1.5, 0]],
      rArm_x=[[0, 0], [.35, 50], [.6, -170], [1, -60], [1.5, 0]], lArm_x=[[0, 0], [.35, 50], [.6, -170], [1, -60], [1.5, 0]], rArm_z=8, lArm_z=-8,
      rLeg_x=[[0, 0], [.35, -16], [.6, 10], [.85, -75], [1.1, -10], [1.5, 0]], lLeg_x=[[0, 0], [.35, -16], [.6, 10], [.85, -75], [1.1, -10], [1.5, 0]], head_x=0, head_y=0)
emote('zombie', 4, loop=True, walk=True, rArm_x=osc(-88, 5, .5, 4), lArm_x=osc(-88, 5, .5, 4, .3), rArm_y=-4, lArm_y=4, rArm_z=0, lArm_z=0, head_z=osc(0, 9, .25, 4), head_x=8)
p = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources/assets/kizuna/emotes.json')
open(p, 'w').write('[\n' + ',\n'.join(json.dumps(e, separators=(',', ':')) for e in E) + '\n]\n'); print(len(E), 'emotes')
