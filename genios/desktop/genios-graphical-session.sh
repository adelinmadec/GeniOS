#!/bin/sh
# Start Xorg, Openbox and the native Java GeniOS desktop.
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
WM_PID=""
cleanup() {
    [ -z "$WM_PID" ] || kill "$WM_PID" 2>/dev/null || true
    kill "$X_PID" 2>/dev/null || true
    [ -z "$WM_PID" ] || wait "$WM_PID" 2>/dev/null || true
    wait "$X_PID" 2>/dev/null || true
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

# Launch the selected .MDC only after Xorg is ready. This is essential for
# HTML applications because WebKit needs the graphical DISPLAY.
if [ -f /opt/genios/Settings/startup.cfg ]; then
    su -s /bin/sh genios -c 'export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export HOME=/opt/genios/Users; /usr/bin/python3 /usr/local/bin/genios_mdc.py autoboot' \
        >>"$LOG" 2>&1 || true
fi

# The desktop and its native applications run as the unprivileged GeniOS user.
su -s /bin/sh genios -c 'export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export HOME=/opt/genios/Users; export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64; export LD_LIBRARY_PATH="$JAVA_HOME/lib:$JAVA_HOME/lib/server${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"; exec /usr/bin/java -Dfile.encoding=UTF-8 -cp /usr/share/genios/genios-desktop.jar genios.desktop.GeniOSDesktop' >>"$LOG" 2>&1
STATUS=$?
echo "Bureau Java GeniOS terminé : $STATUS" >>"$LOG"
exit "$STATUS"
