#!/bin/sh
# GeniOS live init. PID 1 must remain alive and must never format user disks.

RESET="\033[0m"
CYAN="\033[36m"
GREEN="\033[32m"
YELLOW="\033[33m"
RED="\033[31m"
BOLD="\033[1m"

export PATH="/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin"
export HOME="/opt/genios/Users"
export LANG="C.UTF-8"
export GENIOS_ROOT="/opt/genios"
export GENIOS_MDC_ENGINE="/usr/local/bin/genios_mdc.py"
export GENIOS_UI_DIR="/opt/genios/System/UI"

printf "\033[2J\033[H"
printf "${CYAN}${BOLD}"
cat <<'EOF'
   ██████╗ ███████╗███╗   ██╗██╗ ██████╗ ███████╗
  ██╔════╝ ██╔════╝████╗  ██║██║██╔═══██╗██╔════╝
  ██║  ███╗█████╗  ██╔██╗ ██║██║██║   ██║███████╗
  ██║   ██║██╔══╝  ██║╚██╗██║██║██║   ██║╚════██║
  ╚██████╔╝███████╗██║ ╚████║██║╚██████╔╝███████║
   ╚═════╝ ╚══════╝╚═╝  ╚═══╝╚═╝ ╚═════╝ ╚══════╝
EOF
printf "${RESET}\n"
printf "${CYAN}Démarrage du système live GeniOS... ${RESET}\n"

# 1. Essential virtual filesystems.
mkdir -p /proc /sys /dev /dev/pts /run /tmp /mnt /mnt/iso /mnt/storage /opt/genios
mount -t proc proc /proc 2>/dev/null || true
mount -t sysfs sysfs /sys 2>/dev/null || true
mount -t devtmpfs devtmpfs /dev 2>/dev/null || true
mkdir -p /dev/pts
mount -t devpts devpts /dev/pts 2>/dev/null || true
mount -t tmpfs -o mode=1777,nosuid,nodev tmpfs /tmp 2>/dev/null || true
chmod 1777 /tmp 2>/dev/null || true

# Populate device nodes and enable hotplug when BusyBox mdev is available.
if [ -x /bin/mdev ]; then
    echo /bin/mdev > /proc/sys/kernel/hotplug 2>/dev/null || true
    /bin/mdev -s 2>/dev/null || true
fi

# 2. Create the writable live-session folders. No disk is formatted or
# mounted over /opt/genios automatically; external disks remain user-controlled.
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
    /opt/genios/Cache/MDC \
    /opt/genios/Settings \
    /opt/genios/Users/Documents \
    /opt/genios/Users/Pictures \
    /opt/genios/Users/Music \
    /opt/genios/Users/Videos \
    /mnt/storage

# A dedicated unprivileged account owns user data and extracted app files.
mkdir -p /etc
printf 'root:x:0:0:root:/root:/bin/sh\ngenios:x:1000:1000:GeniOS App User:/opt/genios/Users:/bin/sh\n' > /etc/passwd
printf 'root:x:0:\ngenios:x:1000:\n' > /etc/group
chown -R 1000:1000 /opt/genios/Users /opt/genios/Applications /opt/genios/Cache /opt/genios/Settings /mnt/storage 2>/dev/null || true
chmod 755 /opt/genios /opt/genios/Applications /opt/genios/Cache 2>/dev/null || true

# Copy the desktop interface into the writable GeniOS system tree.
if [ -f /usr/share/genios/geni.html ]; then
    cp -f /usr/share/genios/geni.html /opt/genios/System/UI/geni.html
fi

# 2.5 Detect laptop hardware and request matching kernel drivers.
# Missing optional modules are logged, never fatal to boot.
if [ -x /usr/local/bin/genios-hardware-init.sh ]; then
    /usr/local/bin/genios-hardware-init.sh || true
fi

# 3. Start local services. They bind to loopback only.
if command -v python3 >/dev/null 2>&1; then
    if [ -f /usr/local/bin/genios_fs_api.py ]; then
        # Run filesystem/network-facing services without root privileges.
        su -s /bin/sh genios -c '/usr/bin/python3 /usr/local/bin/genios_fs_api.py' \
            >/opt/genios/Cache/fs_api.log 2>&1 &
        echo $! >/run/genios-fs-api.pid
    else
        printf "${YELLOW}API fichiers absente. ${RESET}\n"
    fi

    if [ -f /usr/local/bin/genios_ui_server.py ]; then
        su -s /bin/sh genios -c '/usr/bin/python3 /usr/local/bin/genios_ui_server.py' \
            >/opt/genios/Cache/ui_server.log 2>&1 &
        echo $! >/run/genios-ui-server.pid
    else
        printf "${YELLOW}Serveur interface absent. ${RESET}\n"
    fi
else
    printf "${RED}Python 3 absent : les services GeniOS ne peuvent pas démarrer. ${RESET}\n"
fi

# Launch the configured .MDC startup application without blocking the console.
if command -v python3 >/dev/null 2>&1 && [ -f /opt/genios/Settings/startup.cfg ]; then
    python3 /usr/local/bin/genios_mdc.py autoboot \
        >/opt/genios/Cache/autoboot.log 2>&1 || true
fi

# 4. Optional optical media mount; never mount an internal disk automatically.
for cddev in /dev/sr0 /dev/cdrom /dev/hdc; do
    if [ -b "$cddev" ] && mount -t iso9660 -o ro "$cddev" /mnt/iso 2>/dev/null; then
        printf "${GREEN}Support optique détecté : $cddev${RESET}\n"
        break
    fi
done

sleep 1
printf "\n${GREEN}${BOLD}GeniOS est démarré.${RESET}\n"
printf "Stockage temporaire : /opt/genios\n"
printf "Dossier pour disques externes : /mnt/storage\n"
printf "Bureau natif : Java 21 / GeniOS Nebula\n"
printf "Interface Web héritée : http://127.0.0.1:8081/geni.html\n"
printf "API système : http://127.0.0.1:8080/api/ping\n\n"

# 5. Start the graphical GeniOS desktop on normal VGA boots.
# Serial QEMU tests and recovery boots deliberately keep the console shell.
if ! grep -q 'console=ttyS0' /proc/cmdline 2>/dev/null &&
   [ -x /usr/local/bin/genios-graphical-session.sh ]; then
    printf "${CYAN}Démarrage du bureau natif Java GeniOS... ${RESET}\n"
    /usr/local/bin/genios-graphical-session.sh
    GRAPHICS_STATUS=$?
    printf "${YELLOW}Session graphique terminée (code $GRAPHICS_STATUS), retour au terminal. ${RESET}\n"
fi

# 6. Give the interactive console a real controlling terminal.
if [ -x /bin/busybox ] && /bin/busybox --list 2>/dev/null | /bin/busybox grep -qx cttyhack; then
    # Become a session leader before acquiring the real controlling terminal.
    if /bin/busybox --list 2>/dev/null | /bin/busybox grep -qx setsid; then
        exec /bin/busybox setsid /bin/busybox cttyhack /usr/bin/python3 /usr/local/bin/genios_shell.py
    fi
    exec /bin/busybox cttyhack /usr/bin/python3 /usr/local/bin/genios_shell.py
fi

if [ -c /dev/console ]; then
    exec </dev/console >/dev/console 2>&1
elif [ -c /dev/tty1 ]; then
    exec </dev/tty1 >/dev/tty1 2>&1
fi

if command -v python3 >/dev/null 2>&1 && [ -f /usr/local/bin/genios_shell.py ]; then
    exec /usr/bin/python3 /usr/local/bin/genios_shell.py
fi
exec /bin/sh -i
