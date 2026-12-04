#!/usr/bin/env python3
import os
import shutil
import sys
import zipfile

GENIOS_ROOT = "/opt/genios"
APPS_DIR = os.path.join(GENIOS_ROOT, "Applications")
CACHE_DIR = os.path.join(GENIOS_ROOT, "Cache", "MDC")


def ensure_dirs():
    os.makedirs(APPS_DIR, exist_ok=True)
    os.makedirs(CACHE_DIR, exist_ok=True)


def install_mdc(source_path):
    ensure_dirs()
    if not os.path.isfile(source_path) or not source_path.lower().endswith(".mdc"):
        print("Erreur : fichier .MDC invalide ou introuvable.")
        return False

    base_name = os.path.basename(source_path)
    app_name = base_name[:-4]
    target_path = os.path.join(APPS_DIR, app_name + ".MDC")

    shutil.copy2(source_path, target_path)
    app_cache = os.path.join(CACHE_DIR, app_name)
    if os.path.exists(app_cache):
        shutil.rmtree(app_cache, ignore_errors=True)

    print(f"Installé : {target_path}")
    print(f"Original intact : {source_path}")
    return True


def list_mdc():
    ensure_dirs()
    apps = [f[:-4] for f in sorted(os.listdir(APPS_DIR)) if f.lower().endswith(".mdc")]
    for app in apps:
        print(f"- {app}.MDC")
    return apps


def uninstall_mdc(app_name):
    ensure_dirs()
    clean = app_name[:-4] if app_name.lower().endswith(".mdc") else app_name
    target_path = os.path.join(APPS_DIR, clean + ".MDC")
    app_cache = os.path.join(CACHE_DIR, clean)

    removed = False
    if os.path.exists(target_path):
        os.remove(target_path)
        removed = True
    if os.path.exists(app_cache):
        shutil.rmtree(app_cache, ignore_errors=True)

    if removed:
        print(f"Désinstallé : {clean}.MDC (fichier original non touché)")
    else:
        print(f"Application introuvable : {clean}")
    return removed


def run_mdc(target):
    ensure_dirs()
    if os.path.isfile(target) and target.lower().endswith(".mdc"):
        mdc_path = target
    else:
        clean = target[:-4] if target.lower().endswith(".mdc") else target
        mdc_path = os.path.join(APPS_DIR, clean + ".MDC")

    if not os.path.isfile(mdc_path):
        print(f"Archive .MDC introuvable : {mdc_path}")
        return

    with zipfile.ZipFile(mdc_path, "r") as zf:
        entries = [n for n in zf.namelist() if not n.endswith("/")]
        print(f"Lancement de {os.path.basename(mdc_path)} ({len(entries)} fichiers dans l'archive)")
        for name in entries[:15]:
            print(f"  * {name}")


def main():
    if len(sys.argv) < 2:
        print("Usage: genios_mdc.py <list|install|uninstall|run> [cible]")
        return

    cmd = sys.argv[1].lower()
    if cmd == "list":
        list_mdc()
    elif cmd == "install" and len(sys.argv) >= 3:
        install_mdc(sys.argv[2])
    elif cmd == "uninstall" and len(sys.argv) >= 3:
        uninstall_mdc(sys.argv[2])
    elif cmd == "run" and len(sys.argv) >= 3:
        run_mdc(sys.argv[2])
    else:
        print("Commande invalide.")


if __name__ == "__main__":
    main()
