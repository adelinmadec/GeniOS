# GeniOS

GeniOS est un système live x86_64 construit autour de BusyBox, d'un noyau Linux et d'un environnement Python embarqué. Il démarre depuis une image ISO compatible avec les menus BIOS et UEFI et fournit une console système ainsi qu'une interface Web locale.

> État actuel : base live et services système en cours de stabilisation. L'interface HTML est incluse et servie localement ; un navigateur graphique n'est pas encore intégré à l'image ISO.

## Fonctionnalités

- Démarrage live depuis une clé USB ou un DVD, sans installer ni formater automatiquement un disque.
- Shell BusyBox et menu de commandes GeniOS.
- Runtime Python autonome embarqué dans l'initramfs.
- API locale de fichiers sur `127.0.0.1:8080`.
- Interface GeniOS servie sur `127.0.0.1:8081`.
- Gestionnaire commun des applications `.MDC` : installation, liste, lancement, désinstallation et démarrage automatique.
- Le fichier `.MDC` source reste intact après installation.
- Les scripts des applications sont exécutés avec l'utilisateur non privilégié `genios` (UID 1000).
- Les opérations de fichiers de l'API sont limitées aux dossiers utilisateur et au stockage externe préparé dans `/mnt/storage`.

## Structure

- `.github/workflows/build-genios-iso.yml` : construit et publie l'ISO comme artefact GitHub Actions.
- `genios/init/genios-init.sh` : PID 1, montage des systèmes virtuels et lancement des services.
- `genios/mdc-engine/genios_mdc.py` : installation et exécution des paquets `.MDC`.
- `genios/mdc-engine/genios_fs_api.py` : API locale de fichiers et d'applications.
- `genios/mdc-engine/genios_ui_server.py` : serveur HTTP de l'interface et des ressources d'applications.
- `genios/shell/genios_shell.py` : menu de contrôle en console.
- `genios/ui/geni.html` : interface graphique Web.

## Construire l'ISO

1. Ouvrir l'onglet **Actions** du dépôt GitHub.
2. Sélectionner **Build GeniOS ISO**.
3. Cliquer sur **Run workflow** si aucune compilation n'est déjà en cours.
4. Attendre que toutes les étapes soient vertes.
5. Télécharger l'artefact **GeniOS-ISO** dans le résultat de la compilation.

Le workflow vérifie la syntaxe des modules Python et la présence du runtime Python dans l'initramfs avant de créer l'ISO.

## Démarrer GeniOS

- Écrire `GeniOS.iso` sur une clé USB avec un outil de création de clé bootable.
- Démarrer le PC sur cette clé.
- Choisir **GeniOS (Boot PC)** dans GRUB.
- Le menu GeniOS apparaît dans la console.

Le système ne monte pas automatiquement les disques internes et ne les formate jamais. Pour utiliser un disque externe, il doit être monté explicitement sous `/mnt/storage`.

## Applications .MDC

Un paquet `.MDC` est une archive ZIP renommée en `.MDC`. Exemple minimal :

```text
Hello.MDC
├── manifest.json
└── run.sh
```

Exemple de `manifest.json` :

```json
{
  "name": "Hello",
  "version": "1.0.0",
  "entrypoint": "run.sh"
}
```

Exemple de `run.sh` :

```sh
#!/bin/sh
echo "Bonjour depuis GeniOS !"
```

Le moteur accepte également `main.py`, `app.py` et `index.html` comme points d'entrée de secours. Les archives sont contrôlées avant installation et extraction : chemins dangereux, liens symboliques, fichiers excessifs et archives corrompues sont refusés.

Commandes depuis la console :

```sh
python3 /usr/local/bin/genios_mdc.py list
python3 /usr/local/bin/genios_mdc.py install /mnt/storage/Hello.MDC
python3 /usr/local/bin/genios_mdc.py run Hello
python3 /usr/local/bin/genios_mdc.py uninstall Hello
python3 /usr/local/bin/genios_mdc.py menu
```

## Dossiers importants

- `/opt/genios/Applications` : paquets installés.
- `/opt/genios/Users` : fichiers utilisateur.
- `/opt/genios/Cache/MDC` : cache d'exécution des applications.
- `/opt/genios/Settings/startup.cfg` : application configurée au démarrage.
- `/mnt/storage` : point de montage réservé aux supports de stockage externes.

## Limites connues

- L'image actuelle est une base live en console ; elle ne fournit pas encore de serveur graphique X11 ni de navigateur embarqué. L'interface HTML est servie sur 127.0.0.1:8081, mais il faut ajouter un navigateur et un environnement graphique à GeniOS pour l'afficher directement sur le PC. L'interface HTML est incluse et servie localement ; aucun navigateur ni serveur graphique n'est encore intégré à l'ISO.
- La session est temporaire : les modifications faites dans le système live sont perdues à l'arrêt, sauf si elles sont enregistrées sur un support monté sous `/mnt/storage`.
- Le moteur .MDC exécute du code fourni par les paquets. Installer uniquement des applications provenant de sources fiables.
