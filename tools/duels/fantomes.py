#!/usr/bin/env python3
"""Tire des duels enregistrés ce que chaque adversaire voyait et ce qu'il faisait, pour que le simulateur les rejoue.

    python3 fantomes.py sortie.gz duels/*UHC_*.csv

Kira ne voit pas l'adversaire agir en direct : chaque geste lui arrive après un trajet sur le réseau, et l'adversaire lui
répondait à une image de Kira qui avait déjà fait ce trajet dans l'autre sens. Les décalages ci-dessous, en ticks, remettent
ce qu'il voyait en face de ce qu'il a fait. Ils rendent sa visée la plus précise possible sur l'ensemble des duels.
"""
import gzip
import math
import struct
import sys

import numpy as np

import relire
import terrains

AIMED_PLACE = range(10, 18)   # la place de Kira que suit sa main, selon sa connexion
HAND = 2            # sa main est en retard de deux ticks sur ce qu'il voit
SEEN_GESTURE = 10   # un objet ou un lancer de Kira
SEEN_HIT = 6        # un coup ou un hameçon : le serveur l'annonce aux deux
OWN_PLACE = 2       # sa main suit ce qu'il voit avec un peu de retard
OWN_GESTURE = 2     # un objet sorti se voit avant le pas fait au même moment
EYES = 1.62
CHEST = 1.0
SWORD, ROD, BOW, APPLE, HEAD, PLANKS, LAVA, AXE, OTHER, WATER, EMPTY, FLINT, FLASK = range(13)
KINDS = (('sword', SWORD), ('fish', ROD), ('bow', BOW), ('apple', APPLE), ('skull', HEAD), ('wood', PLANKS), ('stone', PLANKS),
         ('log', PLANKS), ('cobble', PLANKS), ('bucketLava', LAVA), ('bucketWater', WATER), ('bucket', EMPTY), ('hatchet', AXE), ('flint', FLINT), ('potion', FLASK))
BUCKETS = (LAVA, WATER, EMPTY)
CAST, POUR = 1, 2
JITTER = 2
LIFTED = 7
CALM = 0.08
MY_JUMPS, HIS_JUMPS = 0.16, 0.32    # ceux de Kira, les siens
FIELDS = 28
SHORTEST = 200     # ticks : un duel de Classic se finit parfois en quinze secondes
SCRATCH = 0.3      # une baisse de vie plus petite vient de l'arrondi
DOUBT = 0.5        # minutes de duel moyen ajoutées à chacun, pour juger son niveau
DIRECTIONS = [(f, s) for f in (-1, 0, 1) for s in (-1, 0, 1)]


def kind(item):
    return next((k for name, k in KINDS if item.startswith(name)), OTHER)


def shift(values, by):
    """Les valeurs d'il y a [by] ticks, ou de dans -[by] ticks."""
    i = np.clip(np.arange(len(values)) - by, 0, len(values) - 1)
    return values[i]


def since(starts, most=30):
    """Ticks depuis le dernier vrai de [starts], au plus [most]."""
    out, count = np.empty(len(starts)), most
    for i, on in enumerate(starts):
        count = 0 if on else min(most, count + 1)
        out[i] = count
    return out


def onset(hurt):
    return np.array([i > 0 and hurt[i] > hurt[i - 1] for i in range(len(hurt))])


def even(ticks):
    """Une ligne toutes les 50 ms : celle de Kira la plus proche."""
    ms = np.array([t.ms for t in ticks])
    wanted = np.arange(ms[0], ms[-1], 50)
    found = np.clip(np.searchsorted(ms, wanted), 1, len(ms) - 1)
    found -= (wanted - ms[found - 1]) < (ms[found] - wanted)
    return [ticks[i] for i in found]


def turn(a):
    return (a + 180) % 360 - 180


def axes(yaw):
    a = np.radians(yaw)
    return np.stack([-np.sin(a), np.cos(a)], -1), np.stack([np.cos(a), np.sin(a)], -1)


def ground_keys(speed, ahead, left, sprints, slow):
    """Au sol, la vitesse prend en deux ticks la direction des touches. On ne court qu'en avançant."""
    f, s = float(speed @ ahead), float(speed @ left)
    if sprints:
        return 1, 0 if abs(s) < 0.4 * f or math.hypot(f, s) < 0.07 else int(np.sign(s))
    size = math.hypot(f, s)
    if size < (0.02 if slow else 0.07):
        return 0, 0
    angle = round(math.atan2(s, f) / (math.pi / 4))
    return int(np.sign(round(math.cos(angle * math.pi / 4), 3))), int(np.sign(round(math.sin(angle * math.pi / 4), 3)))


def air_keys(speed, ahead, left, sprints, slow, before):
    """
    En l'air, les touches changent à peine la vitesse : celles qui expliquent le mieux tout le vol, plutôt les mêmes qu'avant.
    La vitesse y perd 9 % par tick, et tend vers celle que donnent les touches.
    """
    fade = 0.91 ** np.arange(len(speed))[:, None]
    best, least = before, 1e9
    for f, s in DIRECTIONS[6:] if sprints else DIRECTIONS:
        force = 0 if not f and not s else (0.026 if sprints and f > 0 else 0.02) / math.hypot(f, s) * (0.2 if slow else 1)
        end = force / 0.09 * (f * ahead + s * left)
        rest = speed - end * (1 - fade)
        first = (rest * fade).sum(0) / (fade ** 2).sum()
        miss = float(((rest - first * fade) ** 2).sum()) + (0 if (f, s) == before else CHANGE) + (0 if f or s else NOTHING)
        if miss < least:
            best, least = (f, s), miss
    return best


CHANGE, NOTHING = 0.0003, 0.002     # ce que coûte de changer de touches, ou de n'en tenir aucune


def keys(place, yaw, state, hit):
    n = len(place)
    ground = np.array(['S' in s for s in state])
    sprint = np.array(['C' in s for s in state])
    use = np.array(['U' in s for s in state])
    speed = np.zeros((n, 2))
    speed[1:-1] = (place[2:, :2] - place[:-2, :2]) / 2
    steady = np.zeros((n, 2))
    steady[2:-2] = (place[4:, :2] - place[:-4, :2]) / 4
    dy = np.diff(place[:, 2], prepend=place[0, 2])
    ahead, left = axes(yaw)
    jump = np.zeros(n, bool)
    for i in range(1, n - 3):
        rises = place[i + 3, 2] - place[i, 2] > 0.28
        if rises and not since_near(hit, i) and (ground[i] and not ground[i + 1] or dy[i] <= 0 < dy[i + 1] - 0.1):
            jump[i:i + 3] = True
    out = np.full((n, 2), 9)
    settled = np.minimum(since(~ground), since(hit))         # ticks depuis le dernier moment en l'air, ou le dernier coup
    for i in range(n):
        if settled[i] >= 4:
            out[i] = ground_keys(steady[i], ahead[i], left[i], sprint[i], use[i])
    before, i = (1, 0), 0
    while i < n:
        if ground[i]:
            if out[i, 0] != 9:
                before = tuple(out[i])
            i += 1
            continue
        j = i + 1
        while j < n and not ground[j] and not hit[j] and not jump[j] * (j > i + 4):
            j += 1
        a, b = i + 3, j - 1
        if b - a >= 4:
            m = (a + b) // 2
            before = air_keys(speed[a:b], ahead[m], left[m], sprint[a:b].mean() > 0.5, use[m], before)
        out[i:j] = before
        i = j
    # Entre deux, le temps de reprendre appui : comme juste après
    for i in range(n - 2, -1, -1):
        if out[i, 0] == 9:
            out[i] = out[i + 1]
    out[out == 9] = 0
    out[shift(sprint, OWN_GESTURE), 0] = 1
    return out, sprint, jump


def since_near(hit, i):
    """Un recul, et non un saut : il se voit jusqu'à six ticks après l'annonce du coup."""
    return hit[max(0, i - LIFTED):i + 4].any()


def rows(duel):
    """Une ligne par tick : d'abord ce que voyait l'adversaire, puis ce qu'il faisait."""
    t = [x for x in duel.ticks if x.him]
    if len(t) < SHORTEST:
        return None
    t = even(t)
    n = len(t)
    me = np.array([[x.me.x, x.me.z, x.me.y] for x in t])
    him = np.array([[x.him.x, x.him.z, x.him.y] for x in t])
    yaw = np.array([x.him.yaw for x in t])
    pitch = np.array([x.him.pitch for x in t])
    state = [x.him.state for x in t]
    hit = onset([x.him.hurt for x in t])
    my_hit = onset([x.me.hurt for x in t])
    item = np.array([kind(x.him.item) for x in t])
    my_item = np.array([kind(x.me.item) for x in t])
    my_use = np.array(['U' in x.me.state for x in t])
    hook = np.array([bool(x.hook) for x in t])
    his_hook = np.array([bool(x.his_hook) for x in t])
    casts = np.array([False] + [bool(b.his_hook) and (not a.his_hook or jumped(a, b)) for a, b in zip(t, t[1:])])
    life = np.array([x.his_life for x in t])
    my_life = np.array([x.life for x in t])

    fire = np.array(['F' in s for s in state])
    acts = np.where(casts, CAST, 0)
    for i in range(1, n):
        if item[i] != item[i - 1] and item[i] in BUCKETS and item[i - 1] in BUCKETS and EMPTY in (item[i], item[i - 1]):
            acts[i] = POUR

    late = min(AIMED_PLACE, key=lambda by: miss(me, him, yaw, item, by) + 0.04 * abs(by - 14))
    seen = shift(me, late - HAND)
    gap = seen - him
    far = np.maximum(np.hypot(gap[:, 0], gap[:, 1]), 0.05)
    toward = gap[:, :2] / far[:, None]
    side = np.stack([toward[:, 1], -toward[:, 0]], -1)      # à sa gauche, quand il fait face à Kira
    my_speed = (shift(seen, 0) - shift(seen, 2))[:, :2] / 2
    his_speed = (shift(him, -1) - shift(him, 1))[:, :2] / 2

    aim = shift(me, late) - shift(him, OWN_PLACE)
    flat = np.maximum(np.hypot(aim[:, 0], aim[:, 1]), 0.3)
    yaw_error = off(yaw, aim)
    near = (item == SWORD) & (flat < 7)
    seen_ways = [shift(me, late + by) - shift(him, OWN_PLACE) for by in range(-JITTER, JITTER + 1)]
    yaw_error[near] = steadiest([off(yaw, way) for way in seen_ways])[near]
    # Les yeux suivent à peine les sauts : le regard garde à peu près la hauteur du sol où se tiennent les deux joueurs
    his_eyes, my_body = calm(shift(him, OWN_PLACE)[:, 2], HIS_JUMPS), calm(shift(me, late)[:, 2], MY_JUMPS)
    level = my_body - his_eyes
    pitch_error = above(pitch, flat, level)

    pressed, _, jumps = keys(him, yaw, state, hit)
    swing = np.array(['B' in s for s in state])
    clicks = swing & (shift(swing, -4))                     # le bras bouge encore six ticks après le dernier clic
    use = np.array(['U' in s for s in state])
    sprint = np.array(['C' in s for s in state])
    ground = np.array(['S' in s for s in state])
    held = shift(item, OWN_GESTURE)
    dot = lambda a, b: (a * b).sum(-1)
    table = [
        far * 100, -dot(my_speed, toward) * 1000, dot(my_speed, side) * 1000, dot(his_speed, toward) * 1000, dot(his_speed, side) * 1000,
        since(shift(hit, SEEN_HIT)), since(shift(my_hit, SEEN_HIT)), held, since(np.diff(held, prepend=held[0]) != 0),
        shift(his_hook, SEEN_HIT), since(shift(casts, OWN_GESTURE)), shift(my_item, SEEN_GESTURE), shift(my_use, SEEN_GESTURE), shift(hook, SEEN_HIT),
        ground, gap[:, 2] * 100, shift(life, SEEN_HIT) * 10, shift(my_life, SEEN_HIT) * 10,
        yaw_error * 10, pitch_error * 10, pressed[:, 0], pressed[:, 1], shift(sprint, OWN_GESTURE), jumps,
        shift(clicks, OWN_GESTURE), shift(use, OWN_GESTURE), shift(acts, OWN_GESTURE), shift(fire, SEEN_HIT)
    ]
    assert len(table) == FIELDS
    return np.clip(np.round(np.array(table, float)), -32000, 32000).astype('>i2')[:, late:n - 8], late


def off(yaw, aim):
    return turn(yaw - (np.degrees(np.arctan2(aim[:, 1], aim[:, 0])) - 90))


def above(pitch, flat, level):
    """De combien son regard passe sous la poitrine de Kira, en degrés."""
    return pitch + np.degrees(np.arctan2(level + CHEST - EYES, flat))


def calm(height, jumps):
    """Hauteur moyenne des dernières secondes, plus la part des sauts que les yeux suivent."""
    out = height.copy()
    for i in range(1, len(out)):
        out[i] = out[i - 1] + CALM * (height[i] - out[i - 1])
    return out + jumps * (height - out)


def miss(me, him, yaw, item, by):
    """Son écart de visée habituel, l'épée en main, si Kira lui apparaissait avec ce retard."""
    aim = shift(me, by) - shift(him, OWN_PLACE)
    far = np.hypot(aim[:, 0], aim[:, 1])
    error = np.abs(off(yaw, aim))
    near = (far > 1.5) & (far < 6) & (item == SWORD) & (error < 40)
    return float(np.median(error[near])) if near.sum() > 50 else 99


def steadiest(errors):
    """
    Le retard varie d'un instant à l'autre : l'écart le plus petit parmi ceux que donnent les retards voisins, ou zéro s'ils
    passent d'un côté à l'autre. Sans cela, une visée parfaite sur un Kira qui court de côté paraîtrait mauvaise.
    """
    errors = np.array(errors)
    low, high = errors.min(0), errors.max(0)
    return np.where(low > 0, low, np.where(high < 0, high, np.where(high - low < 90, 0, errors[len(errors) // 2])))


def jumped(a, b):
    """Un hameçon revenu dans la main d'un tick à l'autre : relancé."""
    p, q = (tuple(map(float, x.his_hook.split(','))) for x in (a, b))
    away = lambda h, x: math.hypot(h[0] - x.him.x, h[2] - x.him.z)
    return away(q, b) < away(p, a) - 1.5


def skills(duels):
    """
    Ce que chacun inflige et encaisse par minute, comparé à la moyenne. Ses gestes, rejoués, ne disent pas tout de son niveau :
    le simulateur s'en sert pour que les forts restent forts. Un duel court compte moins, d'où la part de moyenne.
    """
    def lost(duel, life):
        ticks = [tick for tick in duel.ticks if tick.him]
        return sum(max(0, life(a) - life(b)) for a, b in zip(ticks, ticks[1:]) if life(a) - life(b) > SCRATCH)
    minutes = np.array([(duel.ticks[-1].ms - duel.ticks[0].ms) / 60_000 for duel in duels])
    found = []
    for life in (lambda tick: tick.life, lambda tick: tick.his_life):
        losses = np.array([lost(duel, life) for duel in duels])
        mean = losses.sum() / minutes.sum()
        found.append((losses + mean * DOUBT) / (minutes + DOUBT) / mean)
    return found[0], 1 / found[1]


def main():
    found = []
    for path in sorted(sys.argv[2:]):
        duel = relire.Duel(path)
        if duel.result not in ('gagne', 'perdu'):
            continue
        made = rows(duel)
        if made is not None:
            found.append((duel, *made))
    grounds, maps = terrains.rebuild([duel for duel, _, _ in found])
    with gzip.open(sys.argv[1], 'wb', 9) as out:
        out.write(struct.pack('>iii', len(found), FIELDS, terrains.SIZE))
        for (duel, table, late), ground, strength, toughness in zip(found, grounds, *skills([duel for duel, _, _ in found])):
            # Aucun nom : seulement l'ordre des duels et leur résultat, vu de Kira
            start = duel.ticks[0].me
            out.write(struct.pack('>iiiffff', duel.result == 'gagne', late, table.shape[1], start.x, start.z, strength, toughness))
            out.write(ground.tobytes())
            out.write(table.tobytes())
    print(f'{len(found)} adversaires, {sum(t.shape[1] for _, t, _ in found) / 1200:.0f} minutes, {maps} terrains')


if __name__ == '__main__':
    main()
