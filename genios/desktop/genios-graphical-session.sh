#!/bin/sh
# Start Xorg, Openbox and the native Java GeniOS Nebula desktop.
set -u
LOG=/opt/genios/Cache/graphical-session.log
mkdir -p /run /tmp/.X11-unix /opt/genios/Cache /var/log /var/lib/xkb
: > "$LOG"
export DISPLAY=:0
export GDK_BACKEND=x11
export XDG_RUNTIME_DIR=/run/user/1000
mkdir -p "$XDG_RUNTIME_DIR"
chown 1000:1000 "$XDG_RUNTIME_DIR"
rm -f "$XDG_RUNTIME_DIR/genios-desktop.ready"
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
JAVA_PID=""
cleanup() {
    [ -z "$JAVA_PID" ] || kill "$JAVA_PID" 2>/dev/null || true
    [ -z "$WM_PID" ] || kill "$WM_PID" 2>/dev/null || true
    kill "$X_PID" 2>/dev/null || true
    [ -z "$JAVA_PID" ] || wait "$JAVA_PID" 2>/dev/null || true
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

# Java/Swing is the primary desktop shell. Start it first, then launch the
# optional startup .MDC app so its window appears above the ready desktop.
su -s /bin/sh genios -c 'export DISPLAY=:0 XDG_RUNTIME_DIR=/run/user/1000 HOME=/opt/genios/Users JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:/usr/bin:/bin LD_LIBRARY_PATH=/usr/lib/jvm/java-21-openjdk-amd64/lib:/usr/lib/jvm/java-21-openjdk-amd64/lib/server; exec "$JAVA_HOME/bin/java" -Dsun.java2d.opengl=false -cp /opt/genios/java/classes genios.desktop.GeniOSDesktop' >>"$LOG" 2>&1 &
JAVA_PID=$!
# Wait for the Java desktop to report that its main window is visible.
i=0
while [ ! -f "$XDG_RUNTIME_DIR/genios-desktop.ready" ] && [ "$i" -lt 20 ]; do
    kill -0 "$JAVA_PID" 2>/dev/null || { echo "Bureau Java arrêté avant son initialisation" >>"$LOG"; break; }
    sleep 0.5
    i=$((i + 1))
done
if [ -f "$XDG_RUNTIME_DIR/genios-desktop.ready" ] && kill -0 "$JAVA_PID" 2>/dev/null && [ -x /usr/local/bin/genios_mdc.py ]; then
    su -s /bin/sh genios -c '/usr/bin/python3 /usr/local/bin/genios_mdc.py autoboot' >>"$LOG" 2>&1 || true
else
    echo "Application de démarrage ignorée : bureau Java non prêt." >>"$LOG"
fi
wait "$JAVA_PID"
STATUS=$?
echo "Bureau Java GeniOS Nebula terminé : $STATUS" >>"$LOG"
exit "$STATUS"
