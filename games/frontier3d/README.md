# FRONTIER 3D — GeniOS

FRONTIER est un jeu d'action-survie 3D pour ordinateur et téléphone.

## Gameplay
- Personnage humanoïde 3D animé (Cesium Man, vrai modèle GLB riggé).
- Meute de renards hostiles 3D avec animations Survey / Walk / Run.
- IA de poursuite et attaques au contact, santé, combat, éliminations et victoire.
- Monde généré en JavaScript : terrain vallonné, rivière, forêt, village, ruines et relais.
- Cristaux à récupérer, mini-carte et mission principale.
- PC : WASD, souris, clic gauche / ESPACE pour attaquer, E pour utiliser, Shift pour courir.
- Téléphone : joystick à gauche, glissement à droite pour orienter la caméra,
  boutons tactiles Attaque / Courir / Utiliser. Interface portrait et paysage.

## Modèles, moteur et licences
- Cesium Man : © 2017 Cesium, CC BY 4.0.
- Fox : modèle PixelMannen (CC0), rigging/animation tomkranis (CC BY 4.0),
  conversion glTF AsoboStudio et scurest (CC BY 4.0).
- Three.js r160 : MIT License, version retenue pour garder la compatibilité WebGL 1 sur les anciens GPU.
Les modèles GLB et le moteur Three.js sont embarqués dans le paquet .MDC :
aucune ressource distante n'est nécessaire au lancement. Les scripts de téléchargement
vérifient les empreintes Git blob des fichiers sources.

## Construction
    python3 tools/fetch_frontier3d_assets.py
    python3 tools/package_frontier3d.py

Le résultat est dist/Frontier3D.MDC, archive ZIP autonome installable dans GeniOS.


## Choix du héros
L'écran de départ propose Aurion, Nyx et Kaël, avec des palettes, armures, capes, armes et effets distincts. Dans cette version, les trois variantes utilisent encore le même modèle humanoïde Cesium Man comme base : ce ne sont pas encore trois modèles de personnages indépendants. Le bouton de départ reste désactivé tant que les deux modèles locaux ne sont pas chargés.
