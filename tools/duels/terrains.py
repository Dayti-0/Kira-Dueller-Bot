"""Reconstruit le sol d'un terrain d'après les duels qui s'y sont joués : où les joueurs ont marché, et ce que Kira voyait."""
import math
from collections import Counter, defaultdict

import numpy as np

HALF = 42               # demi-largeur, murs compris
SIZE = 2 * HALF + 1
SEEN_OFTEN = 0.6        # un mur vu moins souvent que ça est une planche posée
WALL = 3                # hauteur donnée à un mur dont on ne voit pas le haut
OUTSIDE = 8             # hors du terrain, au-dessus du vide : personne ne doit pouvoir y aller
ALIKE = 0.85            # part des cases communes de même hauteur pour que deux duels soient sur le même terrain


class Ground:
    """Ce qu'un duel apprend du sol : des hauteurs sûres, et ailleurs la hauteur à ne pas dépasser."""

    def __init__(self, duel):
        walked, tops, limits, views, empty = defaultdict(Counter), defaultdict(Counter), {}, Counter(), set()
        for tick in duel.ticks:
            for body in (tick.me, tick.him):
                if body and 'S' in body.state and abs(body.y - round(body.y)) < 0.01:
                    walked[math.floor(body.x), math.floor(body.z)][round(body.y)] += 1
        for _, x0, y, z0, rows in duel.terrain:
            for dz, row in enumerate(rows):
                for dx, mark in enumerate(row):
                    cell = (x0 + dx, z0 + dz)
                    views[cell] += 1
                    if mark == '#':
                        tops[cell][y + 1] += 1
                    elif mark == 'H':
                        tops[cell][y + 1 + WALL] += 1
                    elif mark == ' ':
                        empty.add(cell)
                    else:
                        limits[cell] = min(limits.get(cell, 999), y)
        self.sure, self.limits = {}, limits
        for cell, seen in tops.items():
            if sum(seen.values()) >= SEEN_OFTEN * views[cell]:
                self.sure[cell] = max(seen)
        for cell, seen in walked.items():
            self.sure[cell] = min(seen)     # le plus bas : plus haut, c'était sur une planche
        heights = Counter()
        for seen in walked.values():
            heights += seen
        self.level = heights.most_common(1)[0][0]
        for cell in empty - self.sure.keys() - limits.keys():
            self.sure[cell] = self.level + OUTSIDE

    def is_alike(self, other):
        common = [cell for cell in self.sure if cell in other.sure]
        return len(common) >= 25 and sum(self.sure[c] == other.sure[c] for c in common) >= ALIKE * len(common)

    def add(self, other):
        for cell, top in other.sure.items():
            self.sure.setdefault(cell, top)
        for cell, limit in other.limits.items():
            self.limits[cell] = min(limit, self.limits.get(cell, 999))

    def heights(self):
        """
        Une hauteur par case, à partir de la plus basse. Une case dont la hauteur n'est pas sûre prend celle de la plus proche,
        sans dépasser sa limite : prendre la limite elle-même ferait un mur de chaque endroit vu pendant un saut.
        """
        known, most = np.full((SIZE, SIZE), np.nan), np.full((SIZE, SIZE), 999)
        for cells, grid in ((self.limits, most), (self.sure, known)):
            for (x, z), top in cells.items():
                if abs(x) <= HALF and abs(z) <= HALF:
                    grid[z + HALF, x + HALF] = top
        zs, xs = np.nonzero(~np.isnan(known))
        values = known[zs, xs]
        out = np.empty((SIZE, SIZE), int)
        for z in range(SIZE):
            out[z] = values[((zs[:, None] - z) ** 2 + (xs[:, None] - np.arange(SIZE)) ** 2).argmin(0)]
        out = np.where(np.isnan(known), np.minimum(out, most), out)
        return np.clip(out - self.level, -8, 12).astype('i1')


def rebuild(duels):
    """Le sol de chaque duel, complété par les autres duels du même terrain."""
    grounds = [Ground(duel) for duel in duels]
    maps, owner = [], []
    for ground in grounds:
        found = next((i for i, m in enumerate(maps) if m.is_alike(ground)), None)
        if found is None:
            found = len(maps)
            maps.append(Ground.__new__(Ground))
            maps[found].sure, maps[found].limits, maps[found].level = dict(ground.sure), dict(ground.limits), ground.level
        else:
            maps[found].add(ground)
        owner.append(found)
    drawn = [m.heights() for m in maps]
    return [drawn[i] for i in owner], len(maps)
