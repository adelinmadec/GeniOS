#!/bin/sh
# Start Xorg, Openbox and the HTML/CSS/JavaScript GeniOS Nebula desktop.
set -u
LOG=/opt/genios/Cache/graphical-session.log
mkdir -p /run /tmp/.X11-unix /opt/genios/Cache /var/log /var/lib/xkb
: > "$LOG"
export DISPLAY=:0
export GDK_BACKEND=x11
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
WM_PID=""
cleanup() {
    [ -z "$WM_PID" ] || kill "$WM_PID" 2>/dev/null || true
    kill "$X_PID" 2>/dev/null || true
    [ -z "$WM_PID" ] || wait "$WM_PID" 2>/dev/null || true
    wait "$X_PID" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

i=0
while [ ! -S /tmp/.X11-unix/X0 ] && [ "$i" -lt 25 ]; do
    kill -0 "$X_PID" 2>/dev/null || { echo "Xorg a échoué" >>"$LOG"; exit 1; }
    sleep 1
    i=$((i + 1))
done
if [ ! -S /tmp/.X11-unix/X0 ]; then
    echo "Socket X11 absent après 25 secondes" >>"$LOG"
    exit 1
fi

xhost +SI:localuser:genios >>"$LOG" 2>&1 || true
openbox >>"$LOG" 2>&1 &
WM_PID=$!
sleep 1

# Nebula is the original web desktop, rendered by WebKitGTK.
su -s /bin/sh genios -c 'export DISPLAY=:0 GDK_BACKEND=x11 XDG_RUNTIME_DIR=/run/user/1000 HOME=/opt/genios/Users; exec /usr/bin/python3 /usr/local/bin/genios-nebula.py' >>"$LOG" 2>&1
STATUS=$?
echo "Bureau HTML GeniOS Nebula terminé : $STATUS" >>"$LOG"
exit "$STATUS"
