#!/bin/sh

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

printf "          ${GRAY}Système d'exploitation léger — Gestion paquets .MDC${RESET}\n"
printf "${CYAN}${BOLD}======================================================================${RESET}\n\n"

printf "${BLUE}[1/3]${RESET} ${WHITE}Montage des systèmes virtuels...${RESET}\n"
mkdir -p /proc /sys /dev
mount -t proc proc /proc 2>/dev/null || true
mount -t sysfs sysfs /sys 2>/dev/null || true

printf "${BLUE}[2/3]${RESET} ${WHITE}Préparation de l'environnement /opt/genios...${RESET}\n"
mkdir -p /opt/genios/System/Kernel \
         /opt/genios/System/Runtime/MDC-Engine \
         /opt/genios/System/Services \
         /opt/genios/Applications \
         /opt/genios/Users \
         /opt/genios/Cache \
         /opt/genios/Settings

printf "${BLUE}[3/3]${RESET} ${WHITE}Chargement du moteur .MDC et du shell...${RESET}\n"
sleep 1
printf "${GREEN}${BOLD}Statut : SYSTÈME PRÊT${RESET}\n"
printf "${CYAN}----------------------------------------------------------------------${RESET}\n\n"

if [ -x /usr/local/bin/genios_shell.py ]; then
    exec python3 /usr/local/bin/genios_shell.py
else
    exec /bin/sh
fi
