# GeniOS

GeniOS est un système live x86_64 construit autour du noyau Linux et de BusyBox. Son environnement graphique principal est maintenant un bureau natif Java (Swing/AWT), avec un runtime Java 21 embarqué dans l'image ISO.

## État actuel

La migration des applications système HTML vers Java a commencé. Le bureau Java est lancé automatiquement sur le démarrage graphique. L'ancienne interface HTML est conservée dans le dépôt comme référence et pour la compatibilité des applications Web .MDC ; elle n'est plus le bureau principal.

## Fonctionnalités intégrées

- Démarrage live BIOS/UEFI depuis une clé USB ou un DVD, sans formater automatiquement les disques.
- Noyau Linux, BusyBox, console de secours et services système.
- Bureau Java plein écran avec fenêtres indépendantes, déplacement, réduction, agrandissement, fermeture et barre des applications.
- Explorateur Java : navigation dans les dossiers utilisateur et supports externes autorisés, création de dossiers/fichiers, ouverture, renommage, suppression, copie, couper et coller.
- Gestionnaire Java des applications .MDC : installation, liste, lancement et désinstallation.
- Visionneuse Java pour les fichiers texte, images et PDF (rendu des pages avec Poppler). Lecteur multimédia commun : le bureau Java détecte les types MIME et les extensions audio/vidéo courantes, puis lance MPV avec ses bibliothèques FFmpeg pour décoder un large éventail de formats et codecs.
- Paramètres Java : informations système, informations de stockage et choix d'un fond d'écran enregistré pour la session.
- Runtime Java 21 intégré à l'ISO.
- Runtime HTML/CSS/JavaScript conservé pour les applications Web .MDC.
- API locale de fichiers sur 127.0.0.1:8080 et serveur de ressources sur 127.0.0.1:8081.
- Le fichier source .MDC reste intact après installation ; une copie est installée dans le dossier des applications. L'application configurée au démarrage est lancée après l'initialisation de Xorg afin que les applications Web disposent bien de l'affichage graphique.

## Architecture

- genios/java/src/genios/desktop/GeniOSDesktop.java : bureau Java et applications système natives.
- genios/desktop/genios-graphical-session.sh : lancement de Xorg, Openbox et du bureau Java.
- genios/mdc-engine/genios_mdc.py : validation, installation et exécution des paquets .MDC.
- genios/mdc-engine/genios_mdc_webview.py : fenêtre WebKit isolée pour les applications HTML .MDC, avec lecture directe des ressources dans l'archive.
- genios/mdc-engine/genios_fs_api.py : API locale de fichiers.
- genios/mdc-engine/genios_ui_server.py : serveur HTTP pour l'interface et les ressources Web.
- genios/ui/geni.html : ancienne interface HTML conservée pour référence et compatibilité.
- .github/workflows/build-genios-iso.yml : compilation et tests automatiques de l'ISO.

## Applications .MDC

Un paquet .MDC reste une archive ZIP renommée en .MDC. Le moteur partagé conserve le format et la logique d'installation déjà définis. Pour décrire une application, `manifest.txt` au format simple `KEY=VALUE` est désormais prioritaire ; `manifest.json` reste accepté pour les anciennes applications. Si les deux existent, `manifest.txt` est utilisé. Les applications HTML/CSS/JavaScript continuent d'être des applications Web .MDC ; cette migration ne les transforme pas en fichiers JAR.

Exemple de structure :

```text
Hello.MDC
├── manifest.json
└── index.html
```

Les applications sont installées dans /opt/genios/Applications. Le fichier original reste à son emplacement d'origine. Pour les applications HTML/CSS/JavaScript, le moteur valide le paquet puis sert les fichiers directement depuis l'archive .MDC, à la demande, sur une adresse locale : les ressources Web ne sont pas extraites sur le disque. Les applications à point d'entrée script utilisent encore le mécanisme d'exécution historique.

## Construire l'ISO

1. Ouvrir l'onglet **Actions** du dépôt GitHub.
2. Sélectionner **Build GeniOS ISO**.
3. Attendre la fin de la compilation.
4. Télécharger l'artefact **GeniOS-ISO** si tous les tests sont verts.

La compilation vérifie notamment :
- la compilation Java ;
- le chargement du runtime Java ;
- le démarrage du bureau sous Xvfb ;
- les tests Python du moteur .MDC et de l'API de fichiers ;
- la syntaxe des scripts ;
- le démarrage du système dans QEMU et le fonctionnement du terminal série.

## Démarrer GeniOS

- Écrire GeniOS.iso sur une clé USB.
- Démarrer le PC sur cette clé.
- Choisir **GeniOS (Boot PC)**.
- Le bureau Java se lance sur la session graphique ; la console reste disponible comme mode de secours.

## Limites à terminer

- La migration des fonctions HTML n'est pas encore exhaustive : certaines fonctions avancées de l'ancien explorateur et des paramètres restent à réimplémenter en Java.
- La lecture audio/vidéo repose sur MPV et FFmpeg appelés par le bureau Java. Cela couvre de nombreux conteneurs et codecs courants, mais aucun lecteur ne peut garantir absolument tous les formats existants : certains codecs propriétaires, fichiers endommagés ou formats rares peuvent nécessiter des composants supplémentaires. Le rendu PDF utilise Poppler.
- Le navigateur natif, les paramètres matériels complets (Wi-Fi, Bluetooth, audio, affichage) et la gestion avancée des périphériques doivent encore être intégrés.
- Le test Xvfb valide le lancement graphique du bureau, mais un essai visuel sur un vrai PC reste nécessaire.
- La session live est temporaire. Les réglages et fichiers conservés uniquement dans le système live disparaissent à l'arrêt, sauf sauvegarde sur un support persistant.

GeniOS ne monte pas automatiquement les disques internes et ne les formate jamais. Les accès de l'explorateur sont limités au dossier utilisateur et aux emplacements de stockage externe autorisés.
