# FRONTIER 3D — GeniOS

FRONTIER est un jeu d'action-survie 3D pour ordinateur et téléphone. Sur mobile, le jeu se joue en paysage (horizontal).

## Personnage et ennemis — version 2.3.0
- Le personnage provisoire Cesium Man est remplacé par Chase, le modèle humanoïde complet déjà présent dans le dépôt Frontier3D : 1 squelette, 9 meshes et 18 animations nommées (idle, marche, course, trois attaques, esquive, dégâts et mort).
- 18 adversaires apparaissent dans la vallée : cinq espèces distinctes issues du pack Alien Creatures and Monsters : guerrier insectoïde, reptilien lourd, amphibien à collerette, créature flottante tentaculaire et strider cristallin.
- Un boss reptilien colossal garde le relais ancien. Il possède beaucoup plus de santé, frappe plus fort et se déplace plus lentement.
- Les ennemis du pack alien sont des modèles statiques sans rig ni clips d'animation. Le jeu leur applique une poursuite, une orientation, un flottement/balancement et un système d'attaque procéduraux; ils ne sont pas présentés comme des personnages riggés.
- Le joueur utilise les clips réels du modèle Chase pour idle, déplacement et attaques. Les trois attaques sont alternées.

## Gameplay
- IA de poursuite et attaques au contact, santé, dégâts, éliminations et victoire.
- Monde généré en JavaScript : terrain vallonné, rivière, forêt, village, ruines et relais.
- Cristaux à récupérer, mini-carte, saut permettant d'esquiver les attaques, mission principale, écran de victoire et record sauvegardé localement et affiché dans le HUD.
- Réglages adaptatifs pour limiter la résolution et l'antialiasing sur les téléphones; rendu plus détaillé sur PC.
- PC : WASD, souris pour regarder, clic gauche pour attaquer, E pour utiliser, Espace pour sauter, Shift pour sprinter.
- Téléphone : interface paysage, joystick analogique à gauche, glissement à droite pour orienter la caméra, boutons tactiles Attaque / Saut / Sprint / Utiliser.

## Modèles, moteur et licences
- Chase : fichier GLB déjà présent dans le dépôt Frontier3D et fourni par le propriétaire du projet. Le créateur d'origine et la licence n'ont pas encore été vérifiés. Ne pas redistribuer ni utiliser commercialement avant confirmation des droits.
- Insectoid, Reptile, Amphibian, Floater et Strider : pack Alien Creatures and Monsters de 3DAssets.dev, CC0 1.0 Universal. Modèles statiques, sans rig ni animations. Source : https://3dassets.dev/packs/xeno-species-and-alien-creatures
- Three.js r160 : licence MIT. Version retenue pour garder la compatibilité WebGL 1 sur les anciens GPU.
- Les six GLB, le moteur et les données d'intégrité sont embarqués dans le paquet .MDC. Aucune ressource distante n'est nécessaire au lancement.
- Les modèles sont encodés dans le HTML final et chargés avec GLTFLoader.parseAsync afin d'éviter les erreurs Failed to fetch dans les WebView Android ouvertes depuis un URI local.

## Construction
    python3 tools/fetch_frontier3d_assets.py
    python3 tools/package_frontier3d.py

Le résultat est dist/Frontier3D.MDC, archive ZIP autonome installable dans GeniOS.

## Historique
- 2.3.0 : remplacement du héros provisoire par Chase et ses 18 animations; remplacement de la meute de renards par 18 ennemis de cinq espèces distinctes et un boss; intégration hors ligne des six modèles.
- 2.2.6 : végétation plus dense, faune animée et ambiance sonore générée localement par Web Audio.
- 2.2.5 : déplacement tactile plus réactif, correction de l'axe horizontal du joystick et animation de coup.
- 2.2.4 : commandes tactiles fiables en paysage et écran de rotation en portrait.

## Paquet MDC automatisé
Chaque modification de ce dossier déclenche le workflow GitHub Actions Package Frontier 3D MDC. Le paquet autonome Frontier3D.MDC est publié comme artefact Frontier3D-MDC après validation des scripts, des modèles GLB, du manifeste et de l'archive.
