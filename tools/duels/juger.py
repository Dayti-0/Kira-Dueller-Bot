#!/usr/bin/env python3
"""Dit quels réglages font gagner, d'après des duels simulés où beaucoup changent à la fois.

    lancer.sh /tmp/sim 2500 fantomes 0 -Dplan=plan.txt | grep tirage > tirages.txt
    python3 juger.py plan.txt tirages.txt [autres tirages…]

Chaque ligne du plan donne un réglage, sa valeur d'origine, puis celles à essayer. L'effet est l'écart avec la valeur d'origine,
en points de victoire, tous les autres réglages étant pris en compte. L'incertitude suit ; en dessous de deux fois cette
incertitude, l'écart peut venir du hasard. Avec cent valeurs à l'essai, quelques-unes dépassent ce seuil par chance : rejouer
les meilleures à part avant d'y croire.
"""
import sys

import numpy as np


def read(path):
    for line in open(path):
        words = line.split()
        if len(words) == 5 and words[0] == 'tirage':
            yield int(words[1]), float(words[2]) - float(words[3]), [int(c) for c in words[4]]


def main():
    plan = [line.split() for line in open(sys.argv[1]) if line.strip()]
    duels = [duel for path in sys.argv[2:] for duel in read(path)]
    won = np.array([duel[0] for duel in duels], float)
    life = np.array([duel[1] for duel in duels])
    picks = np.array([duel[2] for duel in duels])
    names, columns = [], [np.ones(len(duels))]
    for i, (key, start, *others) in enumerate(plan):
        for level, value in enumerate(others, 1):
            names.append(f'{key} {start} -> {value}')
            columns.append((picks[:, i] == level).astype(float))
    table = np.stack(columns, 1)
    inverse = np.linalg.inv(table.T @ table)

    def effects(result):
        found = inverse @ table.T @ result
        noise = ((result - table @ found) ** 2).sum() / (len(duels) - table.shape[1])
        return found, np.sqrt(noise * np.diag(inverse))
    wins, wins_error = effects(won)
    lives, lives_error = effects(life)
    print(f'{len(duels)} duels, gagnés {100 * won.mean():.1f} % ; sans rien changer, environ {100 * wins[0]:.0f} %')
    # Les vies restantes disent la même chose que la victoire, avec un peu moins de hasard : les deux comptent
    score = wins[1:] / wins_error[1:] + lives[1:] / lives_error[1:]
    for i in np.argsort(-score):
        print(f'{names[i]:48} victoires {100 * wins[i + 1]:+5.1f} ±{100 * wins_error[i + 1]:.1f}   vies {lives[i + 1]:+5.2f} ±{lives_error[i + 1]:.2f}   {"*" * int(abs(score[i]) / 2)}')


if __name__ == '__main__':
    main()
