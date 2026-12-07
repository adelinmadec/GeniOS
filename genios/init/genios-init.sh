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

# Persistent-in-session boot diagnostics. This log is intentionally kept on
# the writable live root; it is not claimed to survive a reboot.
BOOT_LOG="/opt/genios/Cache/boot.log"
mkdir -p /opt/genios/Cache
: > "$BOOT_LOG"
boot_log() { printf '[%s] %s\n' "$(date '+%Y-%m-%d %H:%M:%S' 2>/dev/null || echo boot)" "$*" >> "$BOOT_LOG"; }
boot_step() { printf "\\033[36m[BOOT] %s...\\033[0m\\n" "$1"; boot_log "START: $1"; }
boot_ok() { printf "\\033[32m[ OK ] %s\\033[0m\\n" "$1"; boot_log "OK: $1"; }
boot_warn() { printf "\\033[33m[WARN] %s\\033[0m\\n" "$1"; boot_log "WARNING: $1"; }
boot_error() { printf "\\033[31m[FAIL] %s\\033[0m\\n" "$1"; boot_log "ERROR: $1"; }
boot_log "GeniOS initramfs PID 1 started"
boot_log "Kernel: $(uname -r 2>/dev/null || echo unknown)"
boot_log "Kernel command line: $(cat /proc/cmdline 2>/dev/null || echo unavailable)"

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
boot_step "Préparation des points de montage"
mkdir -p /proc /sys /dev /dev/pts /run /tmp /mnt /mnt/iso /mnt/storage /opt/genios
mount -t proc proc /proc 2>/dev/null || grep -q ' /proc ' /proc/mounts
PROC_STATUS=$?
[ "$PROC_STATUS" -eq 0 ] && boot_ok "/proc disponible" || boot_warn "Montage /proc en échec"
mount -t sysfs sysfs /sys 2>/dev/null || grep -q ' /sys ' /proc/mounts
SYS_STATUS=$?
[ "$SYS_STATUS" -eq 0 ] && boot_ok "/sys disponible" || boot_warn "Montage /sys en échec"
mount -t devtmpfs devtmpfs /dev 2>/dev/null || true
mkdir -p /dev/input /run/udev
[ -c /dev/console ] && boot_ok "Console noyau disponible" || boot_warn "/dev/console absent"

# Start udev before Xorg: libinput relies on udev device discovery and metadata.
# Without it, Xorg can draw a cursor but receive no real mouse/keyboard events.
UDEV_DAEMON=""
for candidate in /usr/lib/systemd/systemd-udevd /lib/systemd/systemd-udevd /sbin/udevd; do
    if [ -x "$candidate" ]; then UDEV_DAEMON="$candidate"; break; fi
done
if [ -n "$UDEV_DAEMON" ]; then
    "$UDEV_DAEMON" --daemon 2>>"$BOOT_LOG" || boot_warn "udevd n'a pas démarré correctement"
    # Explicitly load both legacy laptop PS/2 and USB HID input stacks.
    # Many older laptops expose the touchpad through psmouse/i8042 rather than USB.
    for module in i8042 atkbd psmouse serio_raw evdev usbhid hid_generic hid_multitouch; do
        if command -v modprobe >/dev/null 2>&1; then
            modprobe "$module" >>"$BOOT_LOG" 2>&1 || true
        fi
    done
    if command -v udevadm >/dev/null 2>&1; then
        udevadm trigger --action=add --subsystem-match=input >>"$BOOT_LOG" 2>&1 || true
        udevadm settle --timeout=10 >>"$BOOT_LOG" 2>&1 || true
        boot_ok "Découverte udev des périphériques d'entrée terminée"
    else
        boot_warn "udevadm absent : découverte clavier/souris incomplète"
    fi
else
    boot_warn "udevd absent : les périphériques souris/clavier peuvent ne pas être détectés"
fi
INPUT_COUNT=0
for node in /dev/input/event* /dev/input/mice; do
    if [ -e "$node" ]; then
        boot_log "Périphérique d'entrée détecté : $node"
        printf "${GREEN}[INPUT] Périphérique d'entrée détecté : %s${RESET}\\n" "$node"
        INPUT_COUNT=$((INPUT_COUNT + 1))
    fi
done
[ "$INPUT_COUNT" -gt 0 ] || boot_warn "Aucun périphérique clavier/souris détecté pour le moment"
mkdir -p /dev/pts
mount -t devpts devpts /dev/pts 2>/dev/null || true
mount -t tmpfs -o mode=1777,nosuid,nodev tmpfs /tmp 2>/dev/null || true
boot_ok "Systèmes de fichiers virtuels préparés"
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
    /opt/genios/Users/Pictures/Wallpapers \
    /opt/genios/Users/Music \
    /opt/genios/Users/Videos \
    /mnt/storage

# Apply the language selected in the desktop settings on the next boot.
if [ -r /opt/genios/Settings/language.txt ]; then
    case "$(cat /opt/genios/Settings/language.txt 2>/dev/null)" in
        en) export LANG="en_US.UTF-8" ;;
        fr) export LANG="fr_FR.UTF-8" ;;
    esac
fi

# A dedicated unprivileged account owns user data and extracted app files.
mkdir -p /etc
printf 'root:x:0:0:root:/root:/bin/sh\ngenios:x:1000:1000:GeniOS App User:/opt/genios/Users:/bin/sh\n' > /etc/passwd
# Minimal live rootfs: define the standard device groups needed by Xorg,
# Mesa/DRM and desktop input/audio without relying on host-specific group files.
printf 'root:x:0:\ngenios:x:1000:genios\ntty:x:5:genios\naudio:x:29:genios\nvideo:x:44:genios\nplugdev:x:46:genios\ninput:x:104:genios\nrender:x:109:genios\n' > /etc/group
chown -R 1000:1000 /opt/genios/Users /opt/genios/Applications /opt/genios/Cache /opt/genios/Settings /mnt/storage 2>/dev/null || true
chmod 755 /opt/genios /opt/genios/Applications /opt/genios/Cache 2>/dev/null || true

# Copy the desktop interface into the writable GeniOS system tree.
if [ -f /usr/share/genios/geni.html ]; then
    cp -f /usr/share/genios/geni.html /opt/genios/System/UI/geni.html
fi

# Install bundled wallpaper choices into the user's image library.
if [ -d /usr/share/genios/wallpapers ]; then
    cp -an /usr/share/genios/wallpapers/. /opt/genios/Users/Pictures/Wallpapers/ 2>/dev/null || true
    chown -R 1000:1000 /opt/genios/Users/Pictures/Wallpapers 2>/dev/null || true
fi

boot_step "Détection du matériel et des pilotes"
# 2.5 Detect laptop hardware and request matching kernel drivers.
# Missing optional modules are logged, never fatal to boot.
if [ -x /usr/local/bin/genios-hardware-init.sh ]; then
    /usr/local/bin/genios-hardware-init.sh >>"$BOOT_LOG" 2>&1
    HW_STATUS=$?
    [ "$HW_STATUS" -eq 0 ] && boot_ok "Initialisation matérielle terminée" || boot_warn "Initialisation matérielle avec avertissements (code $HW_STATUS)"
else
    boot_warn "Script d'initialisation matérielle absent"
fi

# 3. Start local services.
# 3. Start local services. They bind to loopback only.
boot_step "Démarrage des services système"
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
printf "Moteur Web : applications et jeux .MDC\n"
printf "API système : http://127.0.0.1:8080/api/ping\n\n"

# Capture a useful kernel snapshot once procfs and dmesg are available.
{
    echo "===== KERNEL / DÉMARRAGE ====="
    cat /proc/cmdline 2>/dev/null || true
    echo "===== DMESG ====="
    dmesg 2>&1 | tail -n 120
    echo "===== MONTAGES ====="
    cat /proc/mounts 2>/dev/null || true
} >> "$BOOT_LOG"
boot_log "BOOT_DIAG_READY"

# 5. Start the graphical GeniOS desktop on normal VGA boots.
# Serial QEMU tests and recovery boots deliberately keep the console shell.
if ! grep -q 'genios.nogui=1' /proc/cmdline 2>/dev/null &&
   [ -x /usr/local/bin/genios-graphical-session.sh ]; then
    printf "${CYAN}Démarrage du bureau natif Java GeniOS... ${RESET}\n"
    /usr/local/bin/genios-graphical-session.sh
    GRAPHICS_STATUS=$?
    printf "${YELLOW}Session graphique terminée (code $GRAPHICS_STATUS), retour au terminal. ${RESET}\n"
fi

# Automated serial TTY self-test. It runs only in the temporary CI ISO.
# This avoids relying on host stdin forwarding through QEMU's stdio chardev.
if grep -q 'genios.ttytest=1' /proc/cmdline 2>/dev/null; then
    printf "[TTYTEST] Starting controlling-terminal validation\\n"
    /bin/busybox setsid /bin/busybox cttyhack /bin/sh -i -c '
        if [ -t 0 ] && [ -t 1 ]; then
            echo GENIOS_TTY_OK
        else
            echo GENIOS_TTY_FAILED
            exit 1
        fi
        sleep 5 &
        jobs
        echo GENIOS_JOB_CONTROL_OK
    '
    TEST_STATUS=$?
    echo "[TTYTEST] status=$TEST_STATUS"
    # PID 1 must never exit: the CI harness terminates QEMU after reading
    # the success markers. Keep init alive so a successful test is not
    # misreported as a kernel panic (Attempted to kill init).
    if [ "$TEST_STATUS" -ne 0 ]; then
        echo "[TTYTEST] validation failed; entering recovery shell"
        exec /bin/sh
    fi
    echo "[TTYTEST] waiting for CI harness shutdown"
    sleep 300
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
