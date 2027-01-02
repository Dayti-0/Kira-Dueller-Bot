#!/usr/bin/env python3
"""Compare des groupes de duels enregistrés, par exemple les vrais et les simulés, pour savoir si l'on peut croire le simulateur.

    lancer.sh /tmp/sim 96 fantomes 0 -Drecord=/tmp/simules
    python3 comparer.py vrais/*UHC_*.csv -- /tmp/simules/*.csv

Chaque « -- » commence une colonne de plus. Une colonne proche de celle des vrais duels veut dire que le duel se passe de la
même façon : autant de coups, de soins et de temps, et la même suite après chaque coup.
"""
import math
import sys
from collections import defaultdict

import fantomes
import relire

FOLLOWS = 16       # ticks pendant lesquels un coup en suit un autre
FAR = 6.0          # au-delà, c'est une flèche
FLIGHT = 14        # ticks de vol d'un hameçon, au plus
NAMES = (('lui', 'adversaire'), ('moi', 'Kira'))


def casts(ticks, mine):
    """Lancers de canne : l'hameçon apparaît, ou revient d'un coup près du lanceur."""
    places = [(tick.hook if mine else tick.his_hook) for tick in ticks]
    found = []
    for i, (before, after) in enumerate(zip(places, places[1:]), 1):
        if not after:
            continue
        who = ticks[i].me if mine else ticks[i].him
        away = [math.hypot(float(p.split(',')[0]) - who.x, float(p.split(',')[2]) - who.z) for p in (before, after) if p]
        if not before or away[1] < away[0] - 1.5:
            found.append(i)
    return found


def measure(duel):
    """Ce qui s'est passé dans un duel : des nombres à additionner, puis à diviser par les minutes ou par les coups."""
    ticks = [tick for tick in duel.ticks if tick.him]
    if len(ticks) < fantomes.SHORTEST or duel.result not in ('gagne', 'perdu'):
        return None
    ticks = fantomes.even(ticks)
    found = defaultdict(float, duels=1, gagnés=duel.result == 'gagne', minutes=len(ticks) / 1200)
    hits = []
    for who, name in NAMES:
        mine = who == 'moi'
        life = [tick.life if mine else tick.his_life for tick in ticks]
        thrown = casts(ticks, not mine)
        found[name + ' : lancers de canne'] += len(casts(ticks, mine))
        for before, after in zip(life, life[1:]):
            if before - after > fantomes.SCRATCH:
                found[name + ' : vie perdue'] += before - after
            elif after - before > fantomes.SCRATCH:
                found[name + ' : vie reprise'] += after - before
        for i in fantomes.onset([(tick.me if mine else tick.him).hurt for tick in ticks]).nonzero()[0]:
            if not 1 <= i < len(ticks) - 3:
                continue
            loss = life[i - 1] - min(life[i:i + 3])
            body, other = (ticks[i].me, ticks[i - 1].him) if mine else (ticks[i].him, ticks[i - 1].me)
            if loss < 0.05:
                kind = 'hameçons' if any(0 <= i - at <= FLIGHT for at in thrown) else None
            elif 'F' in body.state and loss < 1.3:
                kind = 'brûlures'
            else:
                kind = 'flèches' if ticks[i - 1].distance > FAR or other.item == 'bow' else "coups d'épée"
            if kind:
                found[f'{name} : {kind} reçus'] += 1
                hits.append((i, name, kind))
    follow(sorted(hits), ticks, found)
    return found


def follow(hits, ticks, found):
    """Ce qui suit chaque coup : à quelle distance il envoie, et qui touche ensuite."""
    for at, (i, name, kind) in enumerate(hits):
        if kind not in ("coups d'épée", 'hameçons') or i + 12 >= len(ticks):
            continue
        key = f"après {'un coup' if kind != 'hameçons' else 'un hameçon'} reçu par {'Kira' if name == 'Kira' else 'lui'}"
        nexts = [other for j, other, _ in hits[at + 1:at + 6] if j - i <= FOLLOWS]
        for what, value in (('distance 12 ticks plus tard', ticks[i + 12].distance), ('% où Kira est encore touchée', 100 * ('Kira' in nexts)),
                            ("% où l'adversaire l'est", 100 * ('adversaire' in nexts))):
            found['n ' + key, what] += 1
            found[key, what] += value


def column(paths):
    total = defaultdict(float)
    for path in paths:
        for key, value in (measure(relire.Duel(path)) or {}).items():
            total[key] += value
    lines = {'duels': total['duels'], '% gagnés': 100 * total['gagnés'] / total['duels'], 'secondes par duel': 60 * total['minutes'] / total['duels']}
    for key, value in total.items():
        if isinstance(key, tuple) and not key[0].startswith('n '):
            lines[', '.join(key)] = value / total['n ' + key[0], key[1]]
        elif isinstance(key, str) and ' : ' in key:
            lines[key + ' par minute'] = value / total['minutes']
    return lines


def main():
    groups = [[]]
    for word in sys.argv[1:]:
        groups.append([]) if word == '--' else groups[-1].append(word)
    columns = [column(paths) for paths in groups if paths]
    if not columns:
        sys.exit(__doc__)
    first = list(columns[0])
    for name in first[:3] + sorted({key for each in columns for key in each} - set(first[:3])):
        print(f'{name:72}' + ''.join(f'{each.get(name, 0):9.1f}' for each in columns))


if __name__ == '__main__':
    main()
