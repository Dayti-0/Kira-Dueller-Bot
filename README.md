<div align="center">
  <img src="kira.png" alt="" width="200">
  <h1>Kira Dueller</h1>
</div>

![Page d'accueil du menu, avec des résultats d'exemple](docs/images/accueil.png)

> [!WARNING]
> **L’automatisation du jeu peut entraîner un bannissement.** Utilisez Kira uniquement là où les règles autorisent les bots, les clics automatiques et l’aide à la visée. Aucun réglage ne vous protège d’une sanction.

## Ce que Kira sait faire

Kira joue onze modes, chacun avec sa propre façon de combattre.

| Mode | Comment il joue |
|---|---|
| **Classic** | Fonce dès le début. Canne à pêche à moyenne distance, arc de loin, épée au contact. |
| **ClassicV2** | Même équipement, plus prudent : attend que la partie soit bien lancée, et n'approche en sautant que de loin. |
| **OP** | Court, jette ses potions devant lui et saute dedans, hors de portée de l'adversaire, mange dès que sa vie baisse, et tire sur un adversaire occupé à manger ou à boire. |
| **Combo** | Relance sa course à chaque coup pour garder l'adversaire en l'air. Projeté en l'air à son tour, il revient avec une perle. |
| **Sumo** | Relance son sprint à chaque coup pour projeter plus loin, et revient vers le centre dès que le vide approche. |
| **Boxing** | Court droit sur l'adversaire, et relance sa course après chaque coup donné, pour le repousser plus loin. |
| **Bow** | Court et saute entre ses tirs, garde ses distances, et contourne les murs pour trouver une ligne de tir. |
| **Blitz** | Reconnaît le kit à ses objets et suit une stratégie propre à chacun des 42 : meilleure arme, arc, canne, potions, lait, pommes, œufs de monstres, feu et TNT. Peut aussi choisir le kit avant le duel, parmi ceux que vous cochez ou au hasard. S'abrite derrière ses planches d'un archer perché sur une tour, et laisse celui qui tire en reculant vider son carquois de loin. |
| **NoDebuff** | Tourne le dos, jette ses potions de soin devant lui et saute dedans, pour les recevoir en entier. Remplit sa barre depuis l'inventaire avant qu'elle soit vide, et rejoint l'adversaire avec ses perles. |
| **UHC** | Mange une pomme avant le premier contact, puis ses têtes d'un clic en plein combat. Verse sa lave sous l'adversaire qui mange, le frappe pendant qu'il s'y débat et la reprend ensuite, éteint avec son eau le feu qu'il a sur lui. Pris dans la lave sans eau, la reprend avec un seau vide. Garde ses distances avec la lave au sol, la contourne ou la saute. S'abrite derrière ses planches quand l'adversaire tire sans arrêt. Contourne les murs, ou les casse s'il le faut, reste plus bas que l'adversaire et tire sur celui qui se perche. |
| **Bow Spleef** | Vise le coin de quatre blocs de TNT, là où l'adversaire va poser les pieds, et court là où il reste du sol. Tire trois flèches d'un coup quand l'adversaire retombe, le repousse de tout près, et se rattrape d'une chute avec un double saut ou sa plume. |

À l'épée, il coupe la route à un adversaire qui fuit ou qui le tient à distance, et le coince contre un mur. Tant que l'adversaire peut frapper, il le garde dans son viseur. Presque mort et mené, il le tient lui-même à l'écart à coups de canne, sans se laisser enfermer dans un coin, le temps que sa vie remonte.

Quel que soit le mode, il saute à l'instant où un coup d'épée le touche, pour moins reculer. Il esquive les flèches, pare à l'épée celles qu'il ne peut pas éviter, évite le feu au sol, saute sans arrêt sous un plafond bas pour aller plus vite, saute les marches, et corrige lui-même sa visée à l'arc d'après les flèches qu'il a déjà tirées. Pour le style, il fait aussi, de temps en temps, un tour complet sur lui-même en bandant son arc ou en sautant, salue l'adversaire, tape dans le vide à main nue et tourne après une victoire. Tout cela se coupe dans le menu.

Entre deux combats, il peut aussi :

- **enchaîner les parties**, et se reconnecter si le serveur redémarre ;
- **changer de mode** entre ceux que vous choisissez à l'accueil : il joue surtout ceux où il gagne le plus pendant la session, et reteste parfois les autres ;
- **s'arrêter tout seul** après un nombre de parties, un temps de jeu ou 15 défaites de suite ;
- **apprendre** : à chaque partie il essaie des réglages proches de ceux d'origine, et revient plus souvent à ceux qui gagnent ;
- **compter les résultats**, y compris ceux de vos propres duels si vous le demandez.

Que vous jouiez ou que ce soit le bot, l'épée s'anime comme en 1.7, avec son « block hit » : elle finit son coup même en parant. Seule l'image change, et la page « Affichage » permet de revenir à l'épée de la 1.8.

La même page propose une caméra cinématique, qui filme le bot comme le ferait un spectateur : les deux joueurs restent dans l'image, le viseur et la barre d'objets disparaissent, et il ne reste que les cœurs.

## Installation

1. Installez [Forge 11.15.1.2318 pour Minecraft 1.8.9](https://files.minecraftforge.net/net/minecraftforge/forge/index_1.8.9.html).
2. Téléchargez le `.jar` de la [dernière version](https://github.com/Dayti-0/Kira-Dueller-Bot/releases) et placez-le dans le dossier `mods`.
3. Lancez le jeu.

Depuis la version 2.0, aucun autre mod n'est nécessaire.

**Pour passer de la version 1 à la version 2**, retirez l'ancien `.jar` et mettez le nouveau à sa place. Vos réglages, vos statistiques et votre historique sont repris. Ce que l'ancien apprentissage avait retenu compte encore, mais peu : il notait une partie d'après le bilan de toute la session. Le [journal des versions](CHANGELOG.md) liste tout ce qui change.

## Premiers pas

| | |
|---|---|
| <kbd>Maj droite</kbd> ou `/kira` | Ouvre le menu |
| <kbd>;</kbd>, ou <kbd>$</kbd> sur un clavier AZERTY sous Windows | Démarre ou arrête le bot. Arrêté juste avant ou juste après un duel, il vous ramène au lobby |
| `/kira mode Sumo` | Choisit le mode |
| `/kira stats` | Résultats de la session et au total |
| `/kira hud` | Déplace l'affichage en jeu |
| `/kira rapport` | Copie un rapport de diagnostic |

Les deux touches se changent dans les commandes de Minecraft, catégorie « ! Kira Dueller ».

Une fois connecté, choisissez un ou plusieurs modes à l'accueil, puis démarrez le bot : il cherche une partie tout seul. Il joue avec vos touches, donc chacune doit être attribuée : avancer, reculer, gauche, droite, sauter, sprinter, s'accroupir, attaquer et utiliser. La page « Diagnostic » le vérifie.

## Le menu

<table>
  <tr>
    <td width="50%"><img src="docs/images/combat.png" alt="Page Combat"></td>
    <td width="50%"><img src="docs/images/statistiques.png" alt="Page Statistiques"></td>
  </tr>
  <tr>
    <td>Chaque réglage est expliqué. Une flèche apparaît à côté de ceux que vous avez changés, pour revenir à la valeur d'origine.</td>
    <td>Les résultats de la session ou depuis le début, mode par mode, avec l'historique des parties.</td>
  </tr>
  <tr>
    <td><img src="docs/images/apprentissage.png" alt="Page Apprentissage"></td>
    <td><img src="docs/images/affichage-en-jeu.png" alt="Affichage en jeu"></td>
  </tr>
  <tr>
    <td>Ce que le bot préfère désormais aux réglages d'origine, et à quel point il en est sûr.</td>
    <td>Le panneau affiché pendant les combats. Il se place où vous voulez et peut n'afficher que l'essentiel.</td>
  </tr>
</table>

Le menu est en français ou en anglais, selon la langue de Minecraft. Ces images sont dessinées par les tests, avec des résultats d'exemple.

## Vos fichiers

Tout est dans `.minecraft/config/Kira`. La page « Diagnostic » a un bouton qui ouvre ce dossier.

| Fichier | Contenu |
|---|---|
| `kira.toml` | Les réglages |
| `stats.json` | Les totaux par mode |
| `history.csv` | Une ligne par partie, sans le nom de l'adversaire, à ouvrir avec Excel ou LibreOffice |
| `duels/` | Les 100 derniers duels du bot, notés tick par tick et sans le nom de l'adversaire, pour les relire sans vidéo |
| `Tuner/` | Ce que le bot a appris : un fichier par mode, et `bow_aim.json` pour la visée à l'arc |

Pour relire un duel, il faut Python : `python3 tools/duels/relire.py <fichier>` dit quand le bot est resté immobile, a regardé ailleurs, a pris plusieurs coups d'affilée, et bien d'autres choses. L'enregistrement se coupe dans la page « Affichage », avec « Enregistrer les duels ».

Un fichier devenu illisible n'est jamais effacé : il est mis de côté sous un nom qui contient `_corrupt_`, et le mod repart sur un fichier neuf.

Avec l'option « Suivi externe », l'état du bot est aussi écrit dans `.minecraft/kira/kira_status.json`, pour un script ou un autre écran.

## En cas de problème

Ouvrez la page « Diagnostic » : elle signale les touches manquantes, les raccourcis en double et les erreurs. Le bouton « Copier le rapport » rassemble de quoi [décrire un problème](https://github.com/Dayti-0/Kira-Dueller-Bot/issues). Votre nom d'utilisateur Windows en est retiré.

## Développement

Il faut un JDK 17 pour lancer Gradle. Le mod, lui, est compilé et testé avec Java 8, la version du jeu : Gradle le trouve sur l'ordinateur, ou le télécharge.

```bash
./gradlew test    # les tests seuls ; les images du menu arrivent dans build/previews
./gradlew build   # les tests, puis le mod dans build/libs
```

À chaque changement sur `main` ou dans une pull request, les tests automatisés compilent le mod et le lancent dans Minecraft 1.8.9. Un second mod simule le serveur et l'adversaire pour vérifier le comportement du bot. Le `.jar` et les captures d'écran sont joints à chaque exécution, dans l'onglet [Actions](https://github.com/Dayti-0/Kira-Dueller-Bot/actions).

[docs/architecture.md](docs/architecture.md) explique comment le code est organisé, et comment ajouter un mode ou un réglage.

## Crédits

Kira est développé par [Nix](https://github.com/Dayti-0), à partir de Duck Dueller, créé par [HumanDuck23](https://github.com/HumanDuck23).

Le menu utilise la police [Inter](https://rsms.me/inter/) (licence OFL) et les icônes [Phosphor](https://phosphoricons.com/) (licence MIT). Leurs licences sont dans le `.jar`, avec les polices.
