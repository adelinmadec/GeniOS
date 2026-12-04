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

printf "${BLUE}[1/4]${RESET} ${WHITE}Montage des systèmes virtuels...${RESET}\n"
mkdir -p /proc /sys /dev /mnt /opt/genios
mount -t proc proc /proc 2>/dev/null || true
mount -t sysfs sysfs /sys 2>/dev/null || true
mount -t devtmpfs devtmpfs /dev 2>/dev/null || true

# Montage du lecteur optique (ISO)
for cddev in /dev/sr0 /dev/cdrom /dev/hdc; do
  if [ -b "$cddev" ]; then
    mount -t iso9660 -o ro "$cddev" /mnt 2>/dev/null && break
  fi
done

printf "${BLUE}[2/4]${RESET} ${WHITE}Activation de la persistance disque (ger.vdi)...${RESET}\n"
PERSISTENT_OK=0
for disk in /dev/sda1 /dev/sda /dev/vda1 /dev/vda; do
  if [ -b "$disk" ]; then
    if mount "$disk" /opt/genios 2>/dev/null; then
      PERSISTENT_OK=1
      printf "      ${GREEN}-> Disque persistant monté ($disk sur /opt/genios)${RESET}\n"
      break
    elif command -v mkfs.ext4 >/dev/null 2>&1; then
      printf "      ${GRAY}-> Formatage initial de $disk en ext4...${RESET}\n"
      if mkfs.ext4 -F -L GENIOS_DATA "$disk" >/dev/null 2>&1 && mount "$disk" /opt/genios 2>/dev/null; then
        PERSISTENT_OK=1
        printf "      ${GREEN}-> Disque formaté et monté ($disk)${RESET}\n"
        break
      fi
    fi
  fi
done

if [ "$PERSISTENT_OK" -eq 0 ]; then
  printf "      ${GRAY}-> Mode Live RAM (aucun disque persistant monté)${RESET}\n"
fi

printf "${BLUE}[3/4]${RESET} ${WHITE}Préparation de l'environnement /opt/genios...${RESET}\n"
mkdir -p /opt/genios/System/Kernel \
         /opt/genios/System/Runtime/MDC-Engine \
         /opt/genios/System/Services \
         /opt/genios/System/UI \
         /opt/genios/Applications \
         /opt/genios/Users/Downloads/Images \
         /opt/genios/Users/Downloads/Music \
         /opt/genios/Users/Downloads/Videos \
         /opt/genios/Users/Downloads/Documents \
         /opt/genios/Cache \
         /opt/genios/Settings

for src in \
  "/mnt/genios/ui/geni.html" \
  "/cdrom/genios/ui/geni.html" \
  "/usr/share/genios/geni.html" \
  "./genios/ui/geni.html"
do
  if [ -f "$src" ]; then
    cp -f "$src" /opt/genios/System/UI/geni.html
    break
  fi
done

printf "${BLUE}[4/4]${RESET} ${WHITE}Démarrage des services et de l'interface GeniOS...${RESET}\n"
if command -v python3 >/dev/null 2>&1 && [ -f /usr/local/bin/genios_fs_api.py ]; then
  python3 /usr/local/bin/genios_fs_api.py >/opt/genios/Cache/fs_api.log 2>&1 &
  printf "      ${GREEN}-> Service Explorateur API actif (http://127.0.0.1:8080)${RESET}\n"
fi

if command -v python3 >/dev/null 2>&1 && [ -f /usr/local/bin/genios_ui_server.py ]; then
  python3 /usr/local/bin/genios_ui_server.py >/opt/genios/Cache/ui_server.log 2>&1 &
  printf "      ${GREEN}-> Interface graphique prête (http://127.0.0.1:8081/geni.html)${RESET}\n"
fi

if [ -n "$DISPLAY" ] || [ -n "$WAYLAND_DISPLAY" ]; then
  for browser in chromium chromium-browser google-chrome firefox; do
    if command -v "$browser" >/dev/null 2>&1; then
      "$browser" "http://127.0.0.1:8081/geni.html" >/opt/genios/Cache/ui_browser.log 2>&1 &
      break
    fi
  done
fi

sleep 1
printf "${GREEN}${BOLD}Statut : SYSTÈME & INTERFACE GENIOS PRÊTS${RESET}\n"
printf "${CYAN}----------------------------------------------------------------------${RESET}\n\n"

if command -v python3 >/dev/null 2>&1 && [ -f /usr/local/bin/genios_mdc.py ]; then
    exec python3 /usr/local/bin/genios_mdc.py menu
else
    exec /bin/sh
fi
