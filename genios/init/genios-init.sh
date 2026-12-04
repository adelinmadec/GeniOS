#!/bin/sh
echo "=== Démarrage de GeniOS ==="

mkdir -p /opt/genios/System/Kernel \
         /opt/genios/System/Runtime/MDC-Engine \
         /opt/genios/System/Services \
         /opt/genios/Applications \
         /opt/genios/Users \
         /opt/genios/Cache \
         /opt/genios/Settings

echo "Arborescence GeniOS prête dans /opt/genios"
if [ -x /usr/local/bin/genios_shell.py ]; then
    exec python3 /usr/local/bin/genios_shell.py
else
    exec /bin/sh
fi
