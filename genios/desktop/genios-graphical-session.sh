#!/bin/sh
# Start the real GeniOS Nebula desktop: Xorg + Openbox + GTK/WebKit host.
# The desktop UI is the same HTML/CSS/JS shell used by GeniOS Android.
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

# Wait for the local UI server before opening the desktop WebView.
if ! /usr/bin/python3 - <<'PY' >>"$LOG" 2>&1
import time
import urllib.request
url = "http://127.0.0.1:8081/healthz"
for _ in range(30):
    try:
        with urllib.request.urlopen(url, timeout=1) as response:
            if response.status == 200:
                print("[GRAPHICS] Serveur UI prêt")
                raise SystemExit(0)
    except Exception:
        time.sleep(1)
print("[GRAPHICS] ERREUR: serveur UI indisponible")
raise SystemExit(1)
PY
then
    echo "ERREUR: impossible de joindre le serveur de l'interface GeniOS" >> "$LOG"
    exit 1
fi

# Keep startup .MDC support, but launch it only after Xorg and the UI server
# are ready so HTML applications can connect to their WebKit display.
if [ -f /opt/genios/Settings/startup.cfg ]; then
    su -s /bin/sh genios -c 'export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export HOME=/opt/genios/Users; export LIBGL_ALWAYS_SOFTWARE=1; /usr/bin/python3 /usr/local/bin/genios_mdc.py autoboot' \
        >>"$LOG" 2>&1 || echo "AVERTISSEMENT: échec du lancement MDC automatique" >>"$LOG"
fi

echo "[GRAPHICS] Lancement du bureau HTML GeniOS Nebula" >> "$LOG"
# Software GL is intentional for older Intel GPUs and basic QEMU adapters.
# The HTML shell is the desktop; Java remains available for native services,
# but must not replace the APK-compatible GeniOS interface.
su -s /bin/sh genios -c 'export DISPLAY=:0; export XDG_RUNTIME_DIR=/run/user/1000; export HOME=/opt/genios/Users; export GDK_BACKEND=x11; export LIBGL_ALWAYS_SOFTWARE=1; export WEBKIT_DISABLE_DMABUF_RENDERER=1; exec /usr/bin/python3 /usr/local/bin/genios-nebula.py' >>"$LOG" 2>&1
STATUS=$?
echo "Session GeniOS Nebula terminée : $STATUS" >>"$LOG"
exit "$STATUS"
