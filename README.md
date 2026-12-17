## Objectif prioritaire du projet

Avant toute contribution ou reprise du projet, lire [OBJECTIF_GENIOS.md](OBJECTIF_GENIOS.md). Ce document définit l'objectif permanent : corriger les erreurs et poursuivre les compilations/tests jusqu'à ce que l'ISO démarre réellement sur le bureau graphique GeniOS Nebula, visible et utilisable. Une compilation réussie seule ne valide pas cet objectif.

# GeniOS

GeniOS est un système live x86_64 construit autour du noyau Linux. Son bureau principal, **GeniOS Nebula**, est désormais une application native C++/Qt 6 exécutée directement sur Xorg. Java reste temporairement embarqué pour compatibilité et secours pendant la migration. Les applications natives et les outils système utilisent Java ; les applications et jeux Web existants conservent leur moteur HTML/CSS/JavaScript.

## Architecture

- **Bureau natif C++/Qt 6** : session graphique principale, barre des tâches, lanceur, explorateur, paramètres et sélection visuelle des fonds d’écran. Les fonctions avancées sont en cours de portage.
- **JavaFX + FXML** : runtime complémentaire pour les applications natives dont l'interface est décrite en XML. Le rendu logiciel est disponible pour les machines et GPU modestes.
- **Applications Web .MDC** : HTML/CSS/JavaScript, WebGL et WebAudio exécutés dans un processus WebKitGTK séparé. Le bureau système lui-même ne dépend pas de WebKit.
- **Moteur .MDC partagé** : valide, installe et lance le bon runtime selon le manifeste. Le paquet original est conservé ; l'installation copie le fichier .MDC dans le dossier Applications.
- **Linux** : noyau, pilotes matériels, Xorg et Openbox assurent le matériel et l'affichage. Java ne remplace pas les pilotes Linux.

## Applications .MDC

Un fichier .MDC est une archive ZIP renommée en .MDC. `manifest.txt` (KEY=VALUE) est prioritaire ; `manifest.json` reste accepté.

### Application Web
```text
HelloWeb.MDC
├── manifest.txt
└── index.html
```

Exemple de manifeste :
```ini
NAME=Hello Web
TYPE=WEB
ENTRY=index.html
```

### Application native Java
```text
HelloJava.MDC
├── manifest.txt
└── app.jar
```

Exemple de manifeste :
```ini
NAME=Hello Java
TYPE=JAVA
ENTRY=app.jar
```

### Application native JavaFX / FXML
```ini
NAME=Hello FXML
TYPE=JAVAFX
ENTRY=app.jar
```

Le JAR peut contenir ses fichiers FXML et ressources XML. GeniOS fournit le runtime JavaFX/FXML et lance l'application avec les modules `javafx.controls` et `javafx.fxml`. Le rendu JavaFX est configuré en mode logiciel par défaut pour maximiser la compatibilité des anciens GPU.

Les applications sont installées dans `/opt/genios/Applications`. Les ressources des applications Web restent servies directement depuis l'archive .MDC ; elles ne sont pas extraites intégralement sur le disque. Les applications Java sont extraites dans le cache isolé puis lancées comme processus distincts sous l'utilisateur non privilégié `genios`.

## Construction et validation

1. Ouvrir **Actions** dans le dépôt GitHub.
2. Lancer **Build GeniOS ISO** et attendre la fin de tous les tests.
3. Télécharger l'artefact **GeniOS-ISO** uniquement si le workflow est vert.
4. Démarrer sur la clé USB et choisir **GeniOS (Boot PC)**.

La CI vérifie la compilation Java, le lancement Swing sous Xvfb, le chargement réel d'un écran FXML sous JavaFX, le moteur WebKit pour les applications Web, les tests du gestionnaire .MDC, l'intégrité de l'ISO et le démarrage QEMU. Ces tests automatisés ne remplacent pas encore un essai visuel sur un PC physique ancien.

## Affichage dans VirtualBox

Pour que GeniOS suive automatiquement la taille de la fenêtre VirtualBox :

1. Installer les **VirtualBox Guest Additions** dans l'environnement invité lorsque le matériel virtuel le permet.
2. Dans VirtualBox, activer **Affichage → Redimensionner automatiquement l'écran invité (Auto-resize Guest Display)**.
3. Utiliser le mode graphique et une mémoire vidéo suffisante (128 Mo si disponible), puis redimensionner la fenêtre ou passer en plein écran.
4. Dans GeniOS, ouvrir **Paramètres → Affichage** pour choisir l'ajustement automatique ou une échelle manuelle.

Le bureau Qt 6 est une interface native : les réglages sont appliqués par les mécanismes Qt et les dimensions des composants, pas par `localStorage` ni par une transformation CSS `#screen-root`. La compatibilité réelle de chaque résolution doit être confirmée par un essai visuel dans VirtualBox ; la compilation seule ne garantit pas l'absence de débordement.

## Raccourcis clavier du bureau

Les raccourcis sont accessibles depuis **F1** ou par clic droit sur le bureau → **Raccourcis clavier**.

| Raccourci | Action |
| --- | --- |
| Super + E / D / I / R | Explorateur / afficher le bureau / paramètres / terminal |
| Ctrl + Alt + T | Terminal |
| Ctrl + Shift + Échap | Gestionnaire des tâches |
| Super + Espace | Lanceur d'applications |
| Alt + Tab / Super + Tab | Fenêtre suivante |
| Alt + F4 / Ctrl + W | Fermer la fenêtre active |
| Super + ← / → / ↑ / ↓ | Ancrer, agrandir ou restaurer la fenêtre |
| Ctrl + N | Nouvelle fenêtre d'explorateur |
| Ctrl + Shift + N | Nouveau dossier |
| Ctrl + Alt + N | Nouveau fichier |
| Ctrl + A / C / X / V | Sélectionner / copier / couper / coller |
| F2 / Suppr / Maj + Suppr / Alt + Entrée | Renommer / corbeille / suppression définitive / propriétés |
| F5 / Ctrl + F / Ctrl + L | Actualiser / rechercher / emplacement |

La Corbeille utilise le dossier utilisateur XDG `~/.local/share/Trash`. La touche **Suppr** y déplace les éléments ; **Maj + Suppr** les supprime définitivement après confirmation. Depuis la Corbeille, le menu contextuel permet de restaurer les éléments ou de vider la corbeille.

## Limites connues

- La compatibilité matérielle dépend toujours du noyau Linux, des pilotes, de Xorg et du GPU ; Java seul ne garantit pas qu'un périphérique soit pris en charge.
- Wi-Fi, Bluetooth, audio, navigateur et gestion avancée de certains périphériques nécessitent encore des validations et intégrations.
- La session live est temporaire : les données uniquement stockées dans le système live disparaissent à l'arrêt, sauf sauvegarde sur un support persistant.
- GeniOS ne formate jamais automatiquement les disques internes.

## Arborescence principale

- `genios/cpp-desktop/` : nouveau bureau natif C++/Qt 6.\n- `genios/java/src/genios/desktop/GeniOSDesktop.java` : ancien bureau Java conservé temporairement comme référence de migration.
- `genios/desktop/genios-graphical-session.sh` : démarrage Xorg/Openbox et du bureau Java.
- `genios/mdc-engine/genios_mdc.py` : installation et sélection des runtimes .MDC.
- `genios/mdc-engine/genios_mdc_webview.py` : moteur Web pour applications HTML .MDC.
- `genios/ui/geni.html` : interface Web historique conservée pour les applications compatibles.
- `.github/workflows/build-genios-iso.yml` : compilation et tests automatiques.
