#!/bin/sh

# ==========================================================
# GENI OS - SYSTEM BOOT
# Kernel & Runtime dedie aux applications .MDC
# ==========================================================

RESET="\033[0m"
BOLD="\033[1m"
WHITE="\033[97m"
RED="\033[91m"
CYAN="\033[36m"
GREEN="\033[32m"
BLUE="\033[34m"
GRAY="\033[37m"

printf "\033[2J\033[H"

printf "${CYAN}${BOLD}======================================================================${RESET}\n\n"

printf "${BOLD}${WHITE}"
cat << 'EOF'
   ██████╗    ███████╗███╗   ██╗██╗
  ██╔════╝    ██╔════╝████╗  ██║██║
  ██║  ███╗   █████╗  ██╔██╗ ██║██║
  ██║   ██║   ██╔══╝  ██║╚██╗██║██║
  ╚██████╔╝   ███████╗██║ ╚████║██║
   ╚═════╝    ╚══════╝╚═╝  ╚═══╝╚═╝
EOF
printf "${RESET}\n"

printf "${BOLD}${RED}"
cat << 'EOF'
                        ██████╗ ███████╗
                       ██╔═══██╗██╔════╝
                       ██║   ██║███████╗
                       ██║   ██║╚════██║
                       ╚██████╔╝███████║
                        ╚═════╝ ╚══════╝
EOF
printf "${RESET}\n"

printf "          ${GRAY}Noyau & Runtime dédié aux applications .MDC${RESET}\n"
printf "${CYAN}${BOLD}======================================================================${RESET}\n\n"


# ==========================================================
# [1/4] MONTAGE DES SYSTEMES VIRTUELS
# ==========================================================

printf "${BLUE}[1/4]${RESET} ${WHITE}Montage des systèmes virtuels...${RESET}\n"

mkdir -p /proc /sys /dev /mnt /opt/genios 2>/dev/null

mount -t proc proc /proc 2>/dev/null || true
mount -t sysfs sysfs /sys 2>/dev/null || true

if ! mountpoint -q /dev 2>/dev/null; then
    mount -t devtmpfs devtmpfs /dev 2>/dev/null || true
fi

mkdir -p /dev/pts 2>/dev/null
mount -t devpts devpts /dev/pts 2>/dev/null || true


# Montage du support ISO

for cddev in /dev/sr0 /dev/cdrom /dev/hdc; do

    if [ -b "$cddev" ]; then

        if mount -t iso9660 -o ro "$cddev" /mnt 2>/dev/null; then
            printf "      ${GREEN}-> ISO monté depuis $cddev${RESET}\n"
            break
        fi

    fi

done


# ==========================================================
# [2/4] ACTIVATION DE LA PERSISTANCE
# ==========================================================

printf "\n${BLUE}[2/4]${RESET} ${WHITE}Activation de la persistance disque...${RESET}\n"

PERSISTENT_OK=0

# Les partitions sont testées avant les disques complets.
# AUCUN FORMATAGE AUTOMATIQUE.

for disk in \
    /dev/sda1 /dev/sda2 \
    /dev/sdb1 /dev/sdb2 \
    /dev/vda1 /dev/vda2 \
    /dev/hda1 /dev/hda2 \
    /dev/sda /dev/sdb /dev/vda /dev/hda
do

    if [ -b "$disk" ]; then

        printf "      ${GRAY}-> Test de $disk...${RESET}\n"

        if mount "$disk" /opt/genios 2>/dev/null; then

            PERSISTENT_OK=1

            printf "      ${GREEN}-> Disque persistant monté : $disk${RESET}\n"

            break

        fi

    fi

done


if [ "$PERSISTENT_OK" -eq 0 ]; then

    printf "      ${GRAY}-> Mode Live RAM (aucun disque persistant monté)${RESET}\n"

fi


# ==========================================================
# [3/4] PREPARATION DE L'ENVIRONNEMENT GENIOS
# ==========================================================

printf "\n${BLUE}[3/4]${RESET} ${WHITE}Préparation de l'environnement /opt/genios...${RESET}\n"

mkdir -p \
    /opt/genios/System/Kernel \
    /opt/genios/System/Runtime/MDC-Engine \
    /opt/genios/System/Services \
    /opt/genios/System/UI \
    /opt/genios/Applications \
    /opt/genios/Users/Downloads/Images \
    /opt/genios/Users/Downloads/Music \
    /opt/genios/Users/Downloads/Videos \
    /opt/genios/Users/Downloads/Documents \
    /opt/genios/Cache \
    /opt/genios/Settings \
    2>/dev/null


# Recherche de l'interface GENIOS

for src in \
    "/mnt/genios/ui/geni.html" \
    "/cdrom/genios/ui/geni.html" \
    "/usr/share/genios/geni.html" \
    "./genios/ui/geni.html"
do

    if [ -f "$src" ]; then

        cp -f "$src" /opt/genios/System/UI/geni.html 2>/dev/null

        printf "      ${GREEN}-> Interface GENIOS trouvée${RESET}\n"

        break

    fi

done


# ==========================================================
# [4/4] DEMARRAGE DES SERVICES
# ==========================================================

printf "\n${BLUE}[4/4]${RESET} ${WHITE}Démarrage des services GENIOS...${RESET}\n"


# Service API du système de fichiers

if [ -f /usr/local/bin/genios_fs_api.py ] && command -v python3 >/dev/null 2>&1; then

    printf "      ${GRAY}-> Lancement genios_fs_api.py...${RESET}\n"

    python3 /usr/local/bin/genios_fs_api.py \
        >/opt/genios/Cache/fs_api.log 2>&1 &

fi


# Serveur de l'interface GENIOS

if [ -f /usr/local/bin/genios_ui_server.py ] && command -v python3 >/dev/null 2>&1; then

    printf "      ${GRAY}-> Lancement genios_ui_server.py...${RESET}\n"

    python3 /usr/local/bin/genios_ui_server.py \
        >/opt/genios/Cache/ui_server.log 2>&1 &

fi


sleep 1

printf "\n${GREEN}${BOLD}Statut : SYSTEME GENIOS PRET${RESET}\n"

printf "${CYAN}----------------------------------------------------------------------${RESET}\n\n"


# ==========================================================
# GENIOS - INITIALISATION DU TERMINAL
# ==========================================================

printf "${GREEN}Initialisation du terminal GENIOS...${RESET}\n"


# Vérification de cttyhack dans BusyBox

if [ -x /bin/busybox ]; then

    if /bin/busybox --list 2>/dev/null | grep -qx "cttyhack"; then

        printf "${GREEN}-> Initialisation TTY via cttyhack${RESET}\n"

        exec /bin/busybox cttyhack /bin/sh -i

    fi

fi


# Solution de repli : connexion directe à la console

if [ -c /dev/console ]; then

    exec </dev/console >/dev/console 2>&1

elif [ -c /dev/tty1 ]; then

    exec </dev/tty1 >/dev/tty1 2>&1

fi


# Lancement du shell

if [ -x /bin/sh ]; then

    exec /bin/sh -i

else

    exec /bin/busybox sh -i

fi
