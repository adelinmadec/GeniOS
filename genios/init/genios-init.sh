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

printf "          ${GRAY}Noyau & Runtime dédié aux applications .MDC${RESET}\n"
printf "${CYAN}${BOLD}======================================================================${RESET}\n\n"

printf "${BLUE}[1/3]${RESET} ${WHITE}Montage des systèmes virtuels...${RESET}\n"
mkdir -p /proc /sys /dev
mount -t proc proc /proc 2>/dev/null || true
mount -t sysfs sysfs /sys 2>/dev/null || true

printf "${BLUE}[2/3]${RESET} ${WHITE}Préparation de l'environnement /opt/genios...${RESET}\n"
mkdir -p /opt/genios/System/Kernel \
         /opt/genios/System/Runtime/MDC-Engine \
         /opt/genios/System/Services \
         /opt/genios/System/UI \
         /opt/genios/Applications \
         /opt/genios/Users \
         /opt/genios/Cache \
         /opt/genios/Settings

for src in \
  "$(dirname "$0")/../ui/geni.html" \
  "./genios/ui/geni.html" \
  "../ui/geni.html" \
  "/genios/ui/geni.html" \
  "/mnt/genios/ui/geni.html" \
  "/cdrom/genios/ui/geni.html"
do
  if [ -f "$src" ]; then
    cp -f "$src" /opt/genios/System/UI/geni.html
    break
  fi
done

printf "${BLUE}[3/3]${RESET} ${WHITE}Démarrage du runtime .MDC...${RESET}\n"
sleep 1
printf "${GREEN}${BOLD}Statut : RUNTIME .MDC PRÊT${RESET}\n"
printf "${CYAN}----------------------------------------------------------------------${RESET}\n\n"

if command -v python3 >/dev/null 2>&1 && [ -f /usr/local/bin/genios_mdc.py ]; then
    exec python3 /usr/local/bin/genios_mdc.py menu
else
    exec /bin/sh
fi
