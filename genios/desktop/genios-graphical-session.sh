#!/bin/sh
# Start Xorg, a lightweight window manager and the GeniOS WebKit desktop.
set -u
LOG=/opt/genios/Cache/graphical-session.log
mkdir -p /run /tmp/.X11-unix /opt/genios/Cache /var/log /var/lib/xkb
: > "$LOG"
export DISPLAY=:0
export XDG_RUNTIME_DIR=/run/user/1000
mkdir -p "$XDG_RUNTIME_DIR"
chown 1000:1000 "$XDG_RUNTIME_DIR"
chmod 700 "$XDG_RUNTIME_DIR"

XORG=/usr/bin/Xorg
[ -x "$XORG" ] || XORG=/usr/lib/xorg/Xorg
if [ ! -x "$XORG" ]; then
    echo "Xorg introuvable" >> "$LOG"
    exit 1
fi

"$XORG" :0 vt1 -keeptty -nolisten tcp -noreset >>"$LOG" 2>&1 &
X_PID=$!
cleanup() {
    kill "$WM_PID" "$X_PID" 2>/dev/null || true
    wait "$WM_PID" "$X_PID" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

i=0
while [ ! -S /tmp/.X11-unix/X0 ] && [ "$i" -lt 20 ]; do
    kill -0 "$X_PID" 2>/dev/null || { echo "Xorg a échoué" >>"$LOG"; exit 1; }
    sleep 1
    i=$((i + 1))
done
if [ ! -S /tmp/.X11-unix/X0 ]; then
    echo "Socket X11 absent après 20 secondes" >>"$LOG"
    exit 1
fi

xhost +SI:localuser:genios >>"$LOG" 2>&1 || true
openbox >>"$LOG" 2>&1 &
WM_PID=$!
sleep 1

# WebKit subprocesses run without root privileges.
su -s /bin/sh genios -c 'export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export WEBKIT_DISABLE_SANDBOX_THIS_IS_DANGEROUS=1; dbus-run-session -- /usr/bin/python3 /usr/local/bin/genios-nebula.py' >>"$LOG" 2>&1
STATUS=$?
echo "Nebula terminé : $STATUS" >>"$LOG"
exit "$STATUS"
