# GeniOS

GeniOS est un système live x86_64 construit autour du noyau Linux et de BusyBox. Son bureau principal est GeniOS Nebula : l'interface HTML/CSS/JavaScript partagée avec l'expérience GeniOS Android, affichée en plein écran par GTK3 + WebKitGTK sous Xorg et Openbox. Java 21 reste embarqué pour les applications et services natifs.

## État actuel

Le bureau HTML GeniOS Nebula est l'interface graphique principale. Le même fichier geni.html sert de base visuelle et fonctionnelle au bureau et aux applications GeniOS compatibles. Java 21 est conservé comme runtime complémentaire ; il ne remplace pas le bureau Nebula.

## Fonctionnalités intégrées

- Démarrage live BIOS/UEFI depuis une clé USB ou un DVD, sans formater automatiquement les disques.
- Noyau Linux, BusyBox, console de secours et services système.
- Bureau GeniOS Nebula plein écran, basé sur l'interface HTML/CSS/JavaScript partagée avec GeniOS Android.
- Fenêtres applicatives, explorateur, lanceur, panneau de contrôle et fonctions de bureau fournis par l'interface Nebula et ses services locaux.
- Hôte GTK3 + WebKitGTK pour afficher l'interface et exécuter les applications Web .MDC.
- Xorg et Openbox pour la session graphique ; rendu logiciel activé par défaut pour mieux prendre en charge les anciens GPU et les adaptateurs virtuels.
- Runtime Java 21 intégré à l'ISO pour les composants natifs complémentaires.
- Runtime HTML/CSS/JavaScript conservé pour les applications Web .MDC.
- API locale de fichiers sur 127.0.0.1:8080 et serveur de ressources sur 127.0.0.1:8081.
- Le fichier source .MDC reste intact après installation ; une copie est installée dans le dossier des applications. L'application configurée au démarrage est lancée après l'initialisation de Xorg afin que les applications Web disposent bien de l'affichage graphique.

## Architecture

- genios/ui/geni.html : interface principale GeniOS Nebula, partagée avec la famille d'interfaces GeniOS.
- genios/desktop/genios-nebula.py : hôte GTK3/WebKitGTK plein écran.
- genios/desktop/genios-graphical-session.sh : démarrage de Xorg, Openbox, vérification du serveur UI et lancement de Nebula.
- genios/java/src/genios/desktop/GeniOSDesktop.java : composants natifs Java complémentaires.
- genios/mdc-engine/genios_mdc.py : validation, installation et exécution des paquets .MDC.
- genios/mdc-engine/genios_mdc_webview.py : fenêtre WebKit isolée pour les applications HTML .MDC, avec lecture directe des ressources dans l'archive.
- genios/mdc-engine/genios_fs_api.py : API locale de fichiers.
- genios/mdc-engine/genios_ui_server.py : serveur HTTP pour l'interface et les ressources Web.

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
- la compilation Java et le chargement du runtime ;
- le démarrage du bureau GTK/WebKit et le chargement réel de geni.html sous Xvfb ;
- les tests Python du moteur .MDC et de l'API de fichiers ;
- la syntaxe des scripts ;
- le démarrage du système dans QEMU et le fonctionnement du terminal série.

## Démarrer GeniOS

- Écrire GeniOS.iso sur une clé USB.
- Démarrer le PC sur cette clé.
- Choisir **GeniOS (Boot PC)**.
- Le bureau GeniOS Nebula se lance automatiquement en plein écran ; la console reste disponible comme mode de secours.

## Limites à terminer

- Les fonctions du bureau et des applications doivent encore être validées visuellement sur de vrais ordinateurs et différents formats d'écran.
- La lecture audio/vidéo repose sur MPV et FFmpeg appelés par le bureau Java. Cela couvre de nombreux conteneurs et codecs courants, mais aucun lecteur ne peut garantir absolument tous les formats existants : certains codecs propriétaires, fichiers endommagés ou formats rares peuvent nécessiter des composants supplémentaires. Le rendu PDF utilise Poppler.
- Le navigateur natif, les paramètres matériels complets (Wi-Fi, Bluetooth, audio, affichage) et la gestion avancée des périphériques doivent encore être intégrés.
- Le test Xvfb valide le lancement graphique du bureau, mais un essai visuel sur un vrai PC reste nécessaire.
- La session live est temporaire. Les réglages et fichiers conservés uniquement dans le système live disparaissent à l'arrêt, sauf sauvegarde sur un support persistant.

GeniOS ne monte pas automatiquement les disques internes et ne les formate jamais. Les accès de l'explorateur sont limités au dossier utilisateur et aux emplacements de stockage externe autorisés.
