#!/bin/sh
echo "=== Démarrage de NEX OS ==="

mkdir -p /opt/nexos/System/Kernel \
         /opt/nexos/System/Runtime/MDC-Engine \
         /opt/nexos/System/Services \
         /opt/nexos/Applications \
         /opt/nexos/Users \
         /opt/nexos/Cache \
         /opt/nexos/Settings

echo "Arborescence NEX OS prête dans /opt/nexos"
if [ -x /usr/local/bin/nex_shell.py ]; then
    exec python3 /usr/local/bin/nex_shell.py
else
    exec /bin/sh
fi
