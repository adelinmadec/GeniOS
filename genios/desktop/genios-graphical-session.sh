#!/bin/sh
# Start the native GeniOS Nebula desktop: Xorg + Openbox + Java Swing.
# Web/CSS/JS is reserved for applications and games running through the MDC Web engine.
set -u

LOG=/opt/genios/Cache/graphical-session.log
XORG_LOG=/opt/genios/Cache/Xorg.0.log
mkdir -p /run /tmp/.X11-unix /opt/genios/Cache /var/log /var/lib/xkb
: > "$LOG"
: > "$XORG_LOG"

export DISPLAY=:0
export XDG_RUNTIME_DIR=/run/user/1000
mkdir -p "$XDG_RUNTIME_DIR"
chown 1000:1000 "$XDG_RUNTIME_DIR"
chmod 700 "$XDG_RUNTIME_DIR"

XORG=/usr/bin/Xorg
[ -x "$XORG" ] || XORG=/usr/lib/xorg/Xorg
if [ ! -x "$XORG" ]; then
    echo "ERREUR: Xorg introuvable" >> "$LOG"
    exit 1
fi

echo "[GRAPHICS] Démarrage Xorg sur VT1" >> "$LOG"
# Do not use -keeptty: PID 1 has no normal login-session controlling TTY.
"$XORG" :0 vt1 -nolisten tcp -noreset -logfile "$XORG_LOG" >>"$LOG" 2>&1 &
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
while [ ! -S /tmp/.X11-unix/X0 ] && [ "$i" -lt 30 ]; do
    kill -0 "$X_PID" 2>/dev/null || {
        echo "ERREUR: Xorg s'est arrêté (voir $XORG_LOG)" >> "$LOG"
        exit 1
    }
    sleep 1
    i=$((i + 1))
done
if [ ! -S /tmp/.X11-unix/X0 ]; then
    echo "ERREUR: socket X11 absent après 30 secondes" >> "$LOG"
    exit 1
fi
if ! xset q >/dev/null 2>&1; then
    echo "ERREUR: Xorg a créé son socket mais ne répond pas" >> "$LOG"
    exit 1
fi
echo "[GRAPHICS] Xorg prêt" >> "$LOG"

xhost +SI:localuser:genios >>"$LOG" 2>&1 || true
openbox >>"$LOG" 2>&1 &
WM_PID=$!
sleep 1

# Launch the optional startup .MDC only after Xorg is ready. The package
# manager selects Java/JAVAFX or WebView from the manifest.
if [ -f /opt/genios/Settings/startup.cfg ]; then
    su -s /bin/sh genios -c 'export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export HOME=/opt/genios/Users; /usr/bin/python3 /usr/local/bin/genios_mdc.py autoboot' \
        >>"$LOG" 2>&1 &
fi

# Start the native Java desktop as the unprivileged GeniOS user.
# AWT/Swing draws the desktop directly through X11; no WebKit process is
# required for the system shell. WebKit is started only for Web-based .MDC apps.
echo "[GRAPHICS] Lancement du bureau natif Java GeniOS Nebula" >> "$LOG"
su -s /bin/sh genios -c 'export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export HOME=/opt/genios/Users; export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64; export PATH="$JAVA_HOME/bin:/usr/bin:/bin"; export LIBGL_ALWAYS_SOFTWARE=1; exec /usr/bin/java -Djava.awt.headless=false -Dsun.java2d.opengl=false -Dsun.java2d.xrender=false -Dawt.useSystemAAFontSettings=on -Dswing.aatext=true -cp /usr/share/genios/genios-desktop.jar genios.desktop.GeniOSDesktop' >>"$LOG" 2>&1
STATUS=$?
echo "Session GeniOS Nebula terminée : $STATUS" >>"$LOG"
exit "$STATUS"
