# Nitroxyde Navigation 0.11.1

## Corrections
- **Fenêtres « clé d'accès » de Windows supprimées** : les sites (Discord, Google, ChatGPT…) interrogeaient les passkeys
  en arrière-plan et Electron ouvrait à chaque fois la fenêtre de Windows. Nouveau script `webauthn.js`, injecté dans
  les onglets, la navigation privée et le panneau latéral : seules les demandes faites juste après un clic passent.
- **Plus aucun emoji dans l'interface** : nouveau jeu d'icônes vectorielles `src/icons.js` (barre, rail de gauche,
  notifications, météo, accueil, Paramètres, son des onglets, suggestion de mot de passe).
  Les vrais logos de Discord, WhatsApp, Telegram, etc. sont conservés.
- Badge Gaming en texte seul (« CPU 12 % | RAM 840 Mo »), chiffres à chasse fixe, CPU en jaune puis rouge sous la charge.
- Rail de gauche : repère lumineux de l'élément ouvert, icônes d'outils au trait.

## Thèmes
- **OUTRUN devient « Nightcall »** : palmiers retirés ; ville de nuit aux fenêtres néon qui pulsent sur la musique,
  antennes clignotantes, soleil rayé couchant, autoroute infinie (bords cyan, pointillés), feux arrière et phares, grain VHS.
- Musiques de thème livrées : « Clubbed to Death » (MATRIX), « Nightcall » de Kavinsky (OUTRUN).

## Optimisation
- Fonds canvas : dégradés et halos pré-calculés (plus aucun créé à chaque image), murs de lumière TRON sans dégradés.
- Qualité adaptative : la résolution baisse seule si la machine descend sous ~42 i/s.
- Mode Gaming : fonds animés à 30 i/s (moitié moins de travail pour la carte graphique).
- Le spectre de la musique n'est plus envoyé que si le nouvel onglet ou le lecteur est affiché ;
  variables CSS du disque réécrites seulement quand la valeur change.
- Badge Gaming : aucune mesure CPU/RAM quand la fenêtre est réduite.

# Nitroxyde Navigation 0.11.0 — « Grille »

Sauvegarde de la version 0.10.2 : dossier `nitroxyde-navigation-SAUVEGARDE-2026-12-22` à côté du projet.

## Musique
- **Lecteur complet** (clic sur le disque ♪ ou Alt+M) : visualiseur de spectre en direct, barre de progression cliquable,
  précédente / lecture / suivante, aléatoire, répétition, volume, playlist (suppression des pistes ajoutées),
  raccourcis vers YouTube Music, Spotify et Deezer dans le panneau latéral.
- Clic molette sur le disque : pause rapide. Clic droit : menu rapide (avec précédente et aléatoire).
- **Fondus enchaînés** entre les pistes, fondu à la pause et à la reprise.
- **Touches multimédia** du clavier/casque et panneau multimédia de Windows (titre + artiste affichés).
- Raccourcis : Ctrl+Alt+M (pause), Ctrl+Alt+← / → (piste précédente / suivante) — modifiables dans Paramètres.
- Lecture aléatoire sans répétition immédiate, historique pour revenir en arrière.
- **Analyse du spectre** (16 bandes, basses, détection des coups de grosse caisse) diffusée à l'interface :
  le disque ♪, le logo et les fonds animés battent au rythme de la musique (désactivable : « Fonds réactifs »).

## Thèmes spéciaux
- **TRON refait** :
  - fond sur canvas : grille en perspective, ville de la Grille, montagnes néon, plafond en parallaxe,
    motos de lumière qui tournent à 90° en laissant de vrais murs de lumière, ondes lumineuses sur chaque basse,
    vitesse de défilement liée à la musique ;
  - interface : onglets biseautés, arête lumineuse, reflet qui balaye la barre, barre d'adresse à coins coupés,
    disque d'identité à la place du disque ♪, pages internes (titres, champs, cases, barres de défilement) aux couleurs de la Grille ;
  - intro : console de démarrage, circuits qui se tracent jusqu'au logo, disque d'identité, mur de lumière, glitch RGB.
- **MATRIX** (nouveau) : pluie de code réactive, police terminal, lignes de balayage, intro « Réveille-toi… ».
- **OUTRUN** (nouveau) : soleil rayé qui grossit sur les basses, palmiers, montagnes, grille magenta, intro rétro 1984.
- Musique de thème : n'importe quel fichier audio déposé dans `themes/<thème>/` (voir `themes/LISEZ-MOI.txt`).

## Fonds animés
- Nouveaux : **Égaliseur** (anneau de spectre autour du logo + spectre en bas, aux couleurs de ton thème),
  **Pluie de code**, **Outrun 84**, nouvelle **Grille Tron**.
- Les fonds CSS existants (Synthwave, Aurore) réagissent aussi aux basses.
- Fonds canvas : résolution plafonnée, couches fixes pré-dessinées, arrêt complet quand l'onglet est caché.

## Correction importante (bug existant)
- Le **bloqueur avancé Ghostery ne fonctionnait pas** : il plantait au démarrage (« second handler ») et,
  sur la session principale, remplaçait silencieusement le filtre de main.js (HTTPS automatique et nettoyage des liens perdus).
  Désormais main.js garde la main et interroge le moteur : EasyList/EasyPrivacy/uBlock actifs, filtres cosmétiques
  sur les sessions normale et privée, HTTPS et nettoyage des liens rétablis.

## Fichiers
- Nouveau : `src/walls.js` (moteurs des fonds canvas).
- Modifiés : `main.js`, `extras.js`, `popup.js`, `preload.js`, `store.js`, `adblock.js`, `src/renderer.js`, `src/popup.js`,
  `src/popup.html`, `src/newtab.js`, `src/newtab.html`, `src/intro.html`, `src/theme.css`, `src/style.css`, `src/pages.js`.
