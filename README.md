# GeniOS

Système d'exploitation léger conçu pour démarrer sur PC (BIOS & UEFI) avec gestion des applications `.MDC` (copie système dans `/opt/genios/Applications/`, fichier source original conservé intact, exécution à la demande).

## Structure du projet
- `.github/workflows/build-genios-iso.yml` : compilation automatique de `GeniOS.iso`
- `genios/init/genios-init.sh` : initialisation de l'arborescence GeniOS au démarrage
- `genios/mdc-engine/genios_mdc.py` : installation, listage, désinstallation et exécution des paquets `.MDC`
- `genios/shell/genios_shell.py` : menu interactif de GeniOS
