# NEX OS

Système d'exploitation léger conçu pour démarrer sur PC (BIOS & UEFI) avec gestion des applications `.MDC` (copie système dans `Applications/`, fichier source original conservé intact, exécution à la demande).

## Structure du projet
- `.github/workflows/build-nexos-iso.yml` : compilation automatique de `NEX-OS.iso`
- `nexos/init/nex-init.sh` : initialisation de l'arborescence NEX OS au démarrage
- `nexos/mdc-engine/nex_mdc.py` : installation, listage, désinstallation et exécution `.MDC`
- `nexos/shell/nex_shell.py` : menu interactif de NEX OS
