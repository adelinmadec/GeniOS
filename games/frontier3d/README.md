# FRONTIER 3D — GeniOS

FRONTIER est un jeu d'action-survie 3D pour ordinateur et téléphone. Sur mobile, le jeu se joue obligatoirement en paysage (horizontal).

## Gameplay
- Personnage humanoïde 3D animé (Cesium Man, vrai modèle GLB riggé).
- Meute de renards hostiles 3D avec animations Survey / Walk / Run.
- IA de poursuite et attaques au contact, santé, combat, éliminations et victoire.
- Monde généré en JavaScript : terrain vallonné, rivière, forêt, village, ruines et relais.
- Cristaux à récupérer, mini-carte, saut permettant d'esquiver les morsures, mission principale, écran de victoire et record sauvegardé localement et affiché dans le HUD.
- Réglages adaptatifs pour limiter la résolution et l'antialiasing sur les téléphones; rendu plus détaillé sur PC.
- PC : WASD, souris pour regarder, clic gauche pour attaquer, E pour utiliser, Espace pour sauter, Shift pour sprinter. Interface large dédiée ordinateur.
- Téléphone : interface optimisée paysage, joystick analogique à gauche, glissement à droite pour orienter la caméra, boutons tactiles Attaque / Saut / Sprint / Utiliser. Verrouillage paysage Android lorsque le WebView l'autorise, avec écran de rotation si le téléphone reste en portrait.

## Modèles, moteur et licences
- Cesium Man : © 2017 Cesium, CC BY 4.0.
- Fox : modèle PixelMannen (CC0), rigging/animation tomkranis (CC BY 4.0),
  conversion glTF AsoboStudio et scurest (CC BY 4.0).
- Three.js r160 : MIT License, version retenue pour garder la compatibilité WebGL 1 sur les anciens GPU.
Les modèles GLB et le moteur Three.js sont embarqués dans le paquet .MDC :
aucune ressource distante n'est nécessaire au lancement. Les scripts de téléchargement
vérifient les empreintes Git blob des fichiers sources.

Les deux modèles GLB sont également encodés dans le HTML final du MDC et chargés avec `GLTFLoader.parseAsync` : cela évite les erreurs `Failed to fetch` des WebView Android lorsque le paquet est ouvert depuis un URI local ou sans accès réseau. Le chargement depuis `assets/` reste disponible pour les tests de développement.

## Construction
    python3 tools/fetch_frontier3d_assets.py
    python3 tools/package_frontier3d.py

Le résultat est dist/Frontier3D.MDC, archive ZIP autonome installable dans GeniOS.


## Correctifs mobiles 2.2.4
- Les commandes tactiles sont activées selon la capacité tactile, même lorsque le téléphone en paysage dépasse 680 px CSS.
- Le joystick reste à gauche et les boutons d'action à droite en paysage.
- L'animation de marche du personnage est arrêtée lorsque le joystick et le clavier ne demandent aucun déplacement.
- En portrait, l'écran de rotation s'affiche dès l'ouverture, avant le menu de démarrage.


## Correctifs gameplay 2.2.5
- Déplacement tactile plus réactif avec accélération/freinage progressifs, vitesse de marche et sprint augmentées.
- Axe horizontal du joystick inversé pour que pousser à droite déplace le personnage à droite.
- Animation de coup au corps à corps avec mouvement du torse et des os de bras détectés sur le modèle.
- Aucun message/toast n'apparaît lorsqu'une attaque ne touche aucune créature.


## Améliorations environnement et audio — 2.2.6
- Végétation plus dense : herbes hautes et fleurs sauvages, avec un chemin de rendu de secours pour les anciens appareils WebGL 1 sans instancing.
- Faune animée : oiseaux qui tournent au-dessus de la vallée et papillons qui dérivent près du joueur.
- Ambiance sonore générée localement avec Web Audio : souffle du vent, chants d'oiseaux, pas, coups, impacts, cristaux et activation du relais.
- Aucun fichier audio distant ni téléchargement au lancement : les sons sont synthétisés par le navigateur après le premier appui sur COMMENCER, pour respecter les restrictions audio des navigateurs mobiles.
- Audio facultatif : si le navigateur ou la WebView ne prend pas en charge Web Audio, le jeu reste jouable sans son.

## Paquet MDC automatisé
Chaque modification de ce dossier déclenche le workflow GitHub Actions `Package Frontier 3D MDC`. Le paquet autonome `Frontier3D.MDC` est publié comme artefact `Frontier3D-MDC` après validation des scripts, des modèles GLB, du manifeste et de l'archive.
