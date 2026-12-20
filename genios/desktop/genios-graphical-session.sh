#!/bin/sh
# GeniOS Nebula graphical session. Xorg owns the display; C++/Qt 6 owns the desktop.
# Keep detailed diagnostics on disk and mirror fatal errors to the boot console.
set -u

LOG=/opt/genios/Cache/graphical-session.log
QT_LOG=/opt/genios/Cache/qt-desktop.log
XORG_LOG=/opt/genios/Cache/Xorg.0.log
mkdir -p /run /tmp/.X11-unix /opt/genios/Cache /var/log /var/lib/xkb
: > "$LOG"
: > "$QT_LOG"
: > "$XORG_LOG"

log() { printf '%s\n' "$*" | tee -a "$LOG"; }
dump_diagnostics() {
    log "========== GeniOS GRAPHICS DIAGNOSTICS =========="
    for file in "$LOG" "$QT_LOG" "$XORG_LOG"; do
        if [ -r "$file" ]; then
            printf '\n----- %s -----\n' "$file"
            tail -n 160 "$file" 2>/dev/null || cat "$file"
        fi
    done
    log "========== END GRAPHICS DIAGNOSTICS ============="
}
fail() {
    log "ERREUR: $*"
    dump_diagnostics
    exit 1
}

export DISPLAY=:0
export XDG_RUNTIME_DIR=/run/user/1000
mkdir -p "$XDG_RUNTIME_DIR"
chown 1000:1000 "$XDG_RUNTIME_DIR" 2>/dev/null || fail "Impossible de préparer XDG_RUNTIME_DIR"
chmod 700 "$XDG_RUNTIME_DIR"

XORG=/usr/bin/Xorg
[ -x "$XORG" ] || XORG=/usr/lib/xorg/Xorg
[ -x "$XORG" ] || fail "Xorg introuvable"
[ -c /dev/tty0 ] || fail "/dev/tty0 absent : pilote console VT non disponible"
[ -c /dev/tty1 ] || fail "/dev/tty1 absent : impossible d'ouvrir le terminal graphique VT1"
command -v xset >/dev/null 2>&1 || fail "xset absent du système"
command -v openbox >/dev/null 2>&1 || fail "Openbox absent du système"

log "[GRAPHICS] Matériel d'affichage :"
for node in /dev/dri/card* /dev/dri/renderD*; do
    [ -e "$node" ] && log "  $node"
done

# VirtualBox VMSVGA needs the guest kernel interface and its X11 resize client.
# Load the optional modules before Xorg probes the graphics device.
if command -v modprobe >/dev/null 2>&1; then
    modprobe vboxguest >>"$LOG" 2>&1 && log "[VBOX] Module vboxguest chargé" || log "[VBOX] Module vboxguest non disponible (machine probablement physique)"
    modprobe vmwgfx >>"$LOG" 2>&1 && log "[VBOX] Pilote vmwgfx chargé" || log "[VBOX] Pilote vmwgfx non disponible"
fi
# Refresh input discovery immediately before Xorg starts; this also covers
# QEMU hotplug and laptops whose PS/2 devices appear after initramfs startup.
if command -v udevadm >/dev/null 2>&1; then
    udevadm trigger --action=add --subsystem-match=input >>"$LOG" 2>&1 || true
    udevadm settle --timeout=10 >>"$LOG" 2>&1 || true
fi
# mdev is a fallback device-node scan for minimal live roots.
if [ -x /bin/mdev ]; then
    /bin/mdev -s >>"$LOG" 2>&1 || true
fi
# Wait briefly for late USB/PS2 hotplug events to create their event nodes.
INPUT_WAIT=0
while [ "$INPUT_WAIT" -lt 10 ]; do
    for node in /dev/input/event*; do
        [ -e "$node" ] && break 2
    done
    sleep 1
    INPUT_WAIT=$((INPUT_WAIT + 1))
done
log "[GRAPHICS] Périphériques souris/clavier :"
for node in /dev/input/event* /dev/input/mice; do
    [ -e "$node" ] && log "  $node"
done
log "[GRAPHICS] Préparation d'une vraie session VT1 pour Xorg"
command -v setsid >/dev/null 2>&1 || fail "setsid absent : impossible de créer une session de terminal graphique"
# PID 1 has no controlling terminal. Give Xorg an actual VT1 before using
# -keeptty; otherwise xf86OpenConsole() may fail setsid() and report no screens.
setsid /bin/sh -c 'exec </dev/tty1 >/dev/tty1 2>&1; exec "$@"' genios-xorg \
    "$XORG" :0 vt1 -keeptty -nolisten tcp -noreset -logfile "$XORG_LOG" -logverbose 6 >>"$LOG" 2>&1 &
X_PID=$!
WM_PID=""
TAIL_PID=""
QT_PID=""
cleanup() {
    [ -z "$TAIL_PID" ] || kill "$TAIL_PID" 2>/dev/null || true
    [ -z "$QT_PID" ] || kill "$QT_PID" 2>/dev/null || true
    [ -z "$WM_PID" ] || kill "$WM_PID" 2>/dev/null || true
    kill "$X_PID" 2>/dev/null || true
    [ -z "$TAIL_PID" ] || wait "$TAIL_PID" 2>/dev/null || true
    [ -z "$WM_PID" ] || wait "$WM_PID" 2>/dev/null || true
    wait "$X_PID" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

i=0
while [ ! -S /tmp/.X11-unix/X0 ] && [ "$i" -lt 30 ]; do
    kill -0 "$X_PID" 2>/dev/null || fail "Xorg s'est arrêté avant de créer le socket X11"
    sleep 1
    i=$((i + 1))
done
[ -S /tmp/.X11-unix/X0 ] || fail "Socket X11 absent après 30 secondes"
if ! xset q >/dev/null 2>&1; then
    fail "Le socket X11 existe mais le serveur ne répond pas"
fi
log "[GRAPHICS] Xorg prêt"
# VirtualBox dynamic display sizing. Current Guest Additions use --vmsvga
# for the VMSVGA controller; --display is retained only for older Additions.
# Keep the client alive for the whole X11 session so host-window resize events
# change the guest mode instead of leaving VirtualBox scrollbars visible.
if command -v VBoxClient >/dev/null 2>&1; then
    VBOX_HELP=$(VBoxClient --help 2>&1 || true)
    if printf '%s' "$VBOX_HELP" | grep -q -- '--vmsvga'; then
        VBOX_RESIZE_OPTION=--vmsvga
    elif printf '%s' "$VBOX_HELP" | grep -q -- '--display'; then
        VBOX_RESIZE_OPTION=--display
    else
        VBOX_RESIZE_OPTION=""
    fi
    if [ -n "$VBOX_RESIZE_OPTION" ]; then
        su -s /bin/sh genios -c "export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export HOME=/opt/genios/Users; exec VBoxClient $VBOX_RESIZE_OPTION --nodaemon" >>"$LOG" 2>&1 &
        VBOX_PID=$!
        sleep 2
        if kill -0 "$VBOX_PID" 2>/dev/null; then
            log "[VBOX] Service de redimensionnement actif ($VBOX_RESIZE_OPTION)"
        else
            log "[WARN] VBoxClient s'est arrêté au démarrage ($VBOX_RESIZE_OPTION)"
        fi
    else
        log "[WARN] VBoxClient présent mais aucune option de redimensionnement reconnue"
        printf '%s\\n' "$VBOX_HELP" >>"$LOG"
    fi
else
    log "[INFO] VBoxClient absent : affichage dynamique VirtualBox non disponible sur cette machine"
fi
# Let the guest driver process the initial host monitor hint before starting Qt.
sleep 2
if command -v xrandr >/dev/null 2>&1; then
    xrandr --auto >>"$LOG" 2>&1 || log "[WARN] xrandr --auto indisponible"
    log "[GRAPHICS] Résolution X11 détectée après initialisation du pilote :"
    xrandr --current >>"$LOG" 2>&1 || true
fi
# A device node alone does not prove that Xorg can use it. Confirm libinput
# has matched both the keyboard and the pointer classes.
INPUT_CLASS_WAIT=0
while [ "$INPUT_CLASS_WAIT" -lt 5 ]; do
    grep -Eiq 'Applying InputClass.*libinput keyboard catchall' "$XORG_LOG" &&
    grep -Eiq 'Applying InputClass.*libinput (pointer|touchpad|tablet) catchall' "$XORG_LOG" && break
    sleep 1
    INPUT_CLASS_WAIT=$((INPUT_CLASS_WAIT + 1))
done
if grep -Eiq 'Applying InputClass.*libinput keyboard catchall' "$XORG_LOG"; then
    log "[INPUT] Xorg clavier libinput prêt"
else
    fail "Xorg n'a associé aucun pilote libinput au clavier ; consulter Xorg.0.log"
fi
if grep -Eiq 'Applying InputClass.*libinput (pointer|touchpad|tablet) catchall' "$XORG_LOG"; then
    log "[INPUT] Xorg pointeur libinput prêt"
else
    fail "Xorg n'a associé aucun pilote libinput à la souris/au pavé tactile ; consulter Xorg.0.log"
fi
# Also require actual libinput device instances, not merely matching rules.
LIBINPUT_DEVICES=$(grep -Eic "Using input driver 'libinput'" "$XORG_LOG" || true)
if [ "$LIBINPUT_DEVICES" -ge 2 ]; then
    log "[INPUT] Xorg appareils libinput ouverts : $LIBINPUT_DEVICES"
else
    fail "Xorg n'a initialisé que $LIBINPUT_DEVICES appareil(s) libinput ; clavier et pointeur non confirmés"
fi

xhost +SI:localuser:genios >>"$LOG" 2>&1 || log "[WARN] xhost n'a pas pu ajouter genios"
# Verify X11 access from the exact unprivileged account that will run the Qt desktop.
# A root-owned xset success alone does not prove that user genios can connect.
su -s /bin/sh genios -c 'export DISPLAY=:0; export HOME=/opt/genios/Users; export PATH=/usr/bin:/bin; xset q' \
    >>"$LOG" 2>&1 || fail "Le serveur X11 répond à root mais refuse la connexion de l'utilisateur genios"
log "[INPUT] Connexion X11 de l'utilisateur genios confirmée"
openbox >>"$LOG" 2>&1 &
WM_PID=$!
sleep 1
kill -0 "$WM_PID" 2>/dev/null || fail "Openbox s'est arrêté au démarrage"

# Start a per-user PulseAudio server so UI effects and MPV playback
# use the same ALSA/Pulse audio path.
if command -v pulseaudio >/dev/null 2>&1; then
    su -s /bin/sh genios -c 'export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export HOME=/opt/genios/Users; pulseaudio --start --exit-idle-time=-1 --log-target=file:/opt/genios/Cache/pulseaudio.log' \
        >>"$LOG" 2>&1 || log "[WARN] PulseAudio n'a pas pu démarrer ; vérifier le périphérique audio ALSA"
    AUDIO_WAIT=0
    while [ ! -S /run/user/1000/pulse/native ] && [ "$AUDIO_WAIT" -lt 5 ]; do
        sleep 1
        AUDIO_WAIT=$((AUDIO_WAIT + 1))
    done
    [ -S /run/user/1000/pulse/native ] && log "[AUDIO] Serveur PulseAudio prêt" || log "[WARN] Socket PulseAudio absent ; audio matériel non confirmé"
else
    log "[WARN] PulseAudio absent ; les sons d'interface resteront silencieux"
fi

if [ -f /opt/genios/Settings/startup.cfg ]; then
    su -s /bin/sh genios -c 'export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export HOME=/opt/genios/Users; /usr/bin/python3 /usr/local/bin/genios_mdc.py autoboot' \
        >>"$LOG" 2>&1 &
fi

log "[GRAPHICS] Vérification du bureau natif C++/Qt"
[ -x /usr/bin/genios-desktop-cpp ] || fail "Binaire C++/Qt GeniOS absent"
log "[GRAPHICS] Lancement du bureau natif C++/Qt 6 GeniOS Nebula"
# Keep Qt diagnostics in a dedicated file and mirror them to the active
# kernel console. The CI graphical boot validates the real Qt marker emitted
# after showFullScreen(), not the obsolete Java/Swing marker.
su -s /bin/sh genios -c '
    export DISPLAY=:0
    export XDG_RUNTIME_DIR=/run/user/1000
    export HOME=/opt/genios/Users
    export QT_QPA_PLATFORM=xcb
    export QT_DEBUG_PLUGINS=1
    mkdir -p "$XDG_RUNTIME_DIR"
    chmod 700 "$XDG_RUNTIME_DIR"
    exec /usr/bin/genios-desktop-cpp
' >>"$QT_LOG" 2>&1 &
QT_PID=$!
tail -n +1 -f "$QT_LOG" >/dev/console 2>&1 &
TAIL_PID=$!
wait "$QT_PID"
STATUS=$?
[ -z "$TAIL_PID" ] || kill "$TAIL_PID" 2>/dev/null || true
TAIL_PID=""
QT_PID=""
log "Session GeniOS Nebula terminée : $STATUS"
dump_diagnostics
exit "$STATUS"
