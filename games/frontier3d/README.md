# FRONTIER 3D — jeu monde ouvert pour GeniOS

FRONTIER est un prototype jouable en 3D conçu comme application Web .MDC autonome.
Il utilise WebGL natif du navigateur intégré de GeniOS : aucune bibliothèque distante,
aucun compte et aucune connexion Internet ne sont nécessaires.

## Fonctionnalités
- Monde ouvert procédural : plaines, forêt, rivière, village, ruines et relais ancien.
- Personnage 3D à la troisième personne avec déplacement, course et caméra orientable.
- Objets 3D : arbres, rochers, maisons, piliers, cristaux, animaux, eau et structures.
- Exploration et interaction : cristaux à collecter, PNJ, relais et mission principale.
- Cycle jour/crépuscule/nuit, mini-carte, HUD et commandes tactiles.
- Commandes clavier : WASD, souris, E et Shift.

## Construire le paquet
Le paquet final est dist/Frontier3D.MDC. Il s'agit d'une archive ZIP avec extension
.MDC, conformément au moteur GeniOS. Le manifeste texte est prioritaire.

    python3 tools/package_frontier3d.py

Dans GeniOS : Applications → Installer → choisir Frontier3D.MDC.
Le rendu 3D dépend du support WebGL du pilote graphique et de WebKitGTK installé.
