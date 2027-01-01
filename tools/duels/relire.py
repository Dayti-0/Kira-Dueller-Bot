#!/usr/bin/env python3
"""Relit les duels enregistrés par Kira (config/Kira/duels) et montre ce qui s'est mal passé.

    python3 relire.py duels/*.csv                    un résumé par duel, puis le bilan de tous
    python3 relire.py duel.csv --de 12 --a 18        le détail, tick par tick, entre 12 et 18 secondes

Les colonnes sont décrites par la ligne « ms;x;y… » de chaque fichier. États : S au sol, M contre un mur, C course,
A accroupi, U objet en cours d'usage, B bras qui frappe, F en feu, L dans la lave, E dans l'eau. Touches : ZQSD,
J saut, C course, A s'accroupir, U clic droit, B clic gauche.
"""
import argparse
import math
import statistics
from collections import Counter

TICK = 50
CLOSE = 3.0      # portée d'un coup d'épée, du centre au centre à peu près
NEAR = 6.0       # assez près pour que chaque seconde compte


class Tick:
    def __init__(self, cells):
        self.ms = int(cells['ms'])
        self.me = Body(cells, '')
        self.him = Body(cells, 'a') if cells['ax'] else None
        self.keys = cells['touches']
        self.gestures = cells['gestes'].split()
        self.cps = int(cells['cps'])
        self.delay = int(cells['delai'])
        self.absorption = float(cells['absorption'])
        # Absents des duels enregistrés avant le 31/12/2026
        self.his_absorption = float(cells.get('aabsorption') or 0)
        self.on_target = cells['vise'] == 'X' if 'vise' in cells else None
        self.hook, self.his_hook = cells['hamecon'], cells['ahamecon']
        self.arrows = cells['fleches'].split()
        self.events = cells['faits'].split()

    @property
    def distance(self):
        return math.hypot(self.me.x - self.him.x, self.me.z - self.him.z) if self.him else None

    @property
    def off_target(self):
        """Écart entre le regard de Kira et l'adversaire, en degrés, sans la hauteur."""
        if not self.him:
            return None
        wanted = math.degrees(math.atan2(self.him.z - self.me.z, self.him.x - self.me.x)) - 90
        return abs((wanted - self.me.yaw + 180) % 360 - 180)

    @property
    def life(self):
        return self.me.health + self.absorption

    @property
    def his_life(self):
        return self.him.health + self.his_absorption


class Body:
    def __init__(self, c, p):
        self.x, self.y, self.z = (float(c[p + k]) for k in 'xyz')
        self.yaw, self.pitch = float(c[p + 'regard']), float(c[p + 'hauteur'])
        self.health, self.hurt = float(c[p + 'vie']), int(c[p + 'recul'])
        self.state, self.item = c[p + 'etat'], c[p + 'objet']


class Duel:
    def __init__(self, path):
        self.name = path.replace('\\', '/').rsplit('/', 1)[-1].removesuffix('.csv')
        self.ticks, self.info, self.terrain, self.bar, self.pings = [], [], [], [], []
        columns = None
        with open(path, encoding='utf-8') as file:
            for line in file:
                line = line.rstrip('\n')
                cells = line.split(';')
                if line.startswith('#'):
                    self.info.append(line[2:])
                elif line.startswith('=terrain'):
                    self.terrain.append((int(cells[1]), *map(int, cells[2:5]), cells[5].split('/')))
                elif line.startswith('=barre'):
                    self.bar.append((int(cells[1]), cells[2]))
                elif line.startswith('=objets'):
                    self.info.append(f'objets : {cells[2]}')
                elif line.startswith('=ping'):
                    self.pings.append(cells[2:4])
                elif line.startswith('ms;'):
                    columns = cells
                elif columns and len(cells) == len(columns):  # la dernière ligne d'un duel en cours peut être coupée
                    self.ticks.append(Tick(dict(zip(columns, cells))))

    @property
    def result(self):
        end = self.name.rsplit('_', 1)[-1]
        return end if end in ('gagne', 'perdu', 'inconnu') else 'en cours'

    @property
    def mode(self):
        return self.name.split('_')[2] if self.name.count('_') >= 2 else '?'

    def spells(self, test, seconds):
        """Moments où [test] reste vrai au moins [seconds] : liste de listes de ticks."""
        found, current = [], []
        for i, tick in enumerate(self.ticks):
            if test(i, tick):
                current.append(tick)
            else:
                if len(current) * TICK >= seconds * 1000:
                    found.append(current)
                current = []
        if len(current) * TICK >= seconds * 1000:
            found.append(current)
        return found

    def speed(self, i, over=5):
        """Blocs par tick, sur le dernier quart de seconde : un joueur qui court en fait 0,28."""
        if i < over:
            return 1.0
        a, b = self.ticks[i - over].me, self.ticks[i].me
        return math.hypot(a.x - b.x, a.z - b.z) / over

    def faults(self):
        """(moment, texte) de tout ce qui mérite un coup d'œil."""
        seen = []

        def add(kind, spells, detail=lambda s: ''):
            for s in spells:
                seen.append((s[0].ms, f'{kind} pendant {len(s) * TICK / 1000:.1f} s', describe(s) + detail(s)))

        add('Immobile', self.spells(lambda i, t: t.him and self.speed(i) < 0.03, 1.0))
        add('Bloqué contre un mur', self.spells(lambda i, t: 'M' in t.me.state and self.speed(i) < 0.1, 0.7))
        add('Regarde ailleurs de près', self.spells(lambda i, t: t.him and t.distance < NEAR and t.off_target > 60, 0.4))
        add('Dans la lave', self.spells(lambda i, t: 'L' in t.me.state, 0.1))
        add('En feu', self.spells(lambda i, t: 'F' in t.me.state and 'L' not in t.me.state, 1.5))
        # Il est à portée et rien n'occupe les mains, mais aucun clic ne part
        add("À portée sans frapper", self.spells(
            lambda i, t: t.him and t.distance < CLOSE and abs(t.me.y - t.him.y) < 1.5 and t.off_target < 20
            and 'frappe' not in t.events and 'U' not in t.me.state and t.him.hurt == 0, 0.5))
        add("Sans arme de près", self.spells(
            lambda i, t: t.him and t.distance < CLOSE and 'U' not in t.me.state and not armed(t.me.item), 0.5))
        add('Le jeu a ralenti', [[self.ticks[i - 1], t] for i, t in enumerate(self.ticks) if i and t.ms - self.ticks[i - 1].ms > 200],
            lambda s: f' (trou de {s[1].ms - s[0].ms} ms)')

        # Coups encaissés d'affilée, sans en rendre
        run = []
        for t in self.ticks:
            if 'touche' in t.events:
                run = finish_run(run, seen)
            if 'touché' in t.events:
                run.append(t)
        finish_run(run, seen)
        return sorted(seen)

    def losses(self):
        """Vie perdue, par cause probable."""
        causes = Counter()
        for i in range(1, len(self.ticks)):
            t = self.ticks[i]
            lost = self.ticks[i - 1].life - t.life
            if lost < 0.4:
                continue
            # La vie et le coup n'arrivent pas toujours dans le même tick
            is_hit = any('touché' in x.events for x in self.ticks[max(0, i - 2):i + 3])
            if 'L' in t.me.state or 'F' in t.me.state and not (is_hit and t.him and t.distance <= 4.5):
                cause = 'feu ou lave'
            elif not is_hit:
                cause = 'autre'
            elif t.him and t.distance <= 4.5:
                cause = 'épée'
            elif t.him and 'bow' in t.him.item.lower():
                cause = 'flèche'
            else:
                cause = 'coup de loin'
            causes[cause] += lost
        return causes

    def thrown(self):
        """Lancers de canne et flèches de Kira."""
        casts = sum(1 for a, b in zip(self.ticks, self.ticks[1:]) if b.hook and not a.hook)
        mine = [sum(x.startswith('moi:') for x in t.arrows) for t in self.ticks]
        shots = sum(max(0, b - a) for a, b in zip(mine, mine[1:]))
        return casts, shots

    def summary(self):
        if not self.ticks:
            return f'{self.name} : vide'
        t, last = self.ticks, self.ticks[-1]
        seen = [x for x in t if x.him]
        clicks = sum('frappe' in x.events for x in t)
        given, taken = (sum(e in x.events for x in t) for e in ('touche', 'touché'))
        casts, shots = self.thrown()
        lines = [f'== {self.name} : {last.ms / 1000:.0f} s, {given} coups donnés ({clicks} clics sur lui), {taken} reçus, '
                 f'{casts} cannes, {shots} flèches, délai {statistics.median(x.delay for x in t):.0f} ms']
        lines += [f'   {x}' for x in self.info if x.startswith(('kit', 'objets'))]
        # Le dernier tick peut déjà montrer les vies remises à plein
        end = t[-3] if len(t) > 3 else last
        lines.append(f'   fin : vie {end.life:.1f}' + (f' contre {end.his_life:.1f}' if end.him else ''))
        pings = [[int(p[i]) for p in self.pings if p[i]] for i in (0, 1)]
        if any(pings):
            lines.append('   ping : ' + ' contre '.join(f'{statistics.median(p):.0f} ms' if p else 'inconnu' for p in pings))
        lost = self.losses()
        if lost:
            lines.append('   vie perdue : ' + ', '.join(f'{k} {v:.0f}' for k, v in lost.most_common()))
        if seen:
            near = [x for x in seen if x.distance < NEAR]
            lines.append(f'   distance médiane {statistics.median(x.distance for x in seen):.1f} blocs, '
                         f'{100 * len(near) / len(seen):.0f} % du temps à moins de {NEAR:.0f}'
                         + (f' ; de près, regard à {statistics.median(x.off_target for x in near):.0f}° de lui' if near else ''))
            close = [x for x in near if x.distance < CLOSE and x.on_target is not None]
            if close:
                lines.append(f'   à portée, viseur sur lui {100 * sum(x.on_target for x in close) / len(close):.0f} % du temps')
        gestures = Counter(g for x in t for g in x.gestures)
        if gestures:
            lines.append('   gestes : ' + ', '.join(f'{g} {n * TICK / 1000:.1f} s' for g, n in gestures.most_common(8)))
        if self.bar:
            lines.append(f'   barre à la fin : {self.bar[-1][1]}')
        lines += [f'   {ms / 1000:6.1f} s  {what} : {detail}' for ms, what, detail in self.faults()]
        return '\n'.join(lines)

    def detail(self, start, end, every):
        lines = ['    s   dist  écart  vie      lui      touches objet          gestes / faits']
        maps = iter(self.terrain)
        scene = next(maps, None)
        for i, t in enumerate(self.ticks):
            while scene and scene[0] <= t.ms:
                if start <= t.ms / 1000 <= end:
                    lines += draw(scene, t)
                scene = next(maps, None)
            if not start <= t.ms / 1000 <= end or i % every and not t.events:
                continue
            him = f'{t.his_life:4.1f}/{t.him.hurt:<2} {t.him.item[:12]}' if t.him else 'pas vu'
            lines.append(f'{t.ms / 1000:6.2f} {t.distance or 0:5.1f} {t.off_target or 0:5.0f}°{"x" if t.on_target else " "} {t.life:4.1f}/{t.me.hurt:<2} {him:20} '
                         f'{t.keys:8} {t.me.item[:12]:12} {t.me.state:6} y{t.me.y:.1f} {" ".join(t.gestures)}'
                         + (f'  << {" ".join(t.events)}' if t.events else ''))
        return '\n'.join(lines)


def finish_run(run, seen):
    if len(run) >= 3:
        seen.append((run[0].ms, f'{len(run)} coups reçus d\'affilée', describe(run)))
    return []


def armed(item):
    return any(x in item.lower() for x in ('sword', 'hatchet', 'axe', 'fish', 'shovel', 'stick'))


def describe(spell):
    """Ce que Kira faisait pendant ce moment."""
    distances = [t.distance for t in spell if t.him]
    gestures = Counter(g for t in spell for g in t.gestures).most_common(3)
    keys = Counter(t.keys for t in spell).most_common(1)[0][0]
    item = Counter(t.me.item for t in spell).most_common(1)[0][0]
    return (f'à {statistics.median(distances):.1f} blocs, ' if distances else '') + f'touches [{keys}], {item or "main vide"}' \
        + (', ' + ' '.join(g for g, _ in gestures) if gestures else '')


def draw(scene, tick):
    """Le terrain vu de dessus, avec Kira (K) et l'adversaire (X) s'il est dans le cadre."""
    _, x0, y, z0, rows = scene
    grid = [list(row) for row in rows]
    for mark, body in (('X', tick.him), ('K', tick.me)):
        if body:
            row, column = math.floor(body.z) - z0, math.floor(body.x) - x0
            if 0 <= row < len(grid) and 0 <= column < len(grid[row]):
                grid[row][column] = mark
    if all(set(row) <= set('.KX') for row in grid):
        return []  # terrain plat et vide : rien à montrer
    return ['        |' + ''.join(row) + '|' for row in grid]


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('duels', nargs='+')
    parser.add_argument('--de', type=float, help='début du détail, en secondes')
    parser.add_argument('--a', type=float, help='fin du détail')
    parser.add_argument('--tous', type=int, default=1, help='ne montrer qu\'un tick sur N (les coups restent montrés)')
    args = parser.parse_args()
    duels = [Duel(path) for path in args.duels]
    if args.de is not None or args.a is not None:
        for duel in duels:
            print(f'== {duel.name}')
            print(duel.detail(args.de or 0, args.a if args.a is not None else math.inf, args.tous))
        return
    for duel in duels:
        print(duel.summary())
    if len(duels) > 1:
        print('\n== Bilan')
        for mode in sorted({d.mode for d in duels}):
            games = [d for d in duels if d.mode == mode and d.ticks]
            results = Counter(d.result for d in games)
            kinds = Counter(what.split(' pendant')[0] if ' pendant' in what else "3 coups reçus d'affilée ou plus"
                            for d in games for _, what, _ in d.faults())
            print(f'{mode} : {dict(results)} ; ' + ', '.join(f'{k} ×{n}' for k, n in kinds.most_common()))


if __name__ == '__main__':
    main()
