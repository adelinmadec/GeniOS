#!/usr/bin/env python3
import os
import shutil
import stat
import subprocess
import sys
import zipfile

GENIOS_ROOT = "/opt/genios"
APPS_DIR = os.path.join(GENIOS_ROOT, "Applications")
CACHE_DIR = os.path.join(GENIOS_ROOT, "Cache", "MDC")
SETTINGS_DIR = os.path.join(GENIOS_ROOT, "Settings")
STARTUP_FILE = os.path.join(SETTINGS_DIR, "startup.cfg")


def ensure_dirs():
    os.makedirs(APPS_DIR, exist_ok=True)
    os.makedirs(CACHE_DIR, exist_ok=True)
    os.makedirs(SETTINGS_DIR, exist_ok=True)


def get_startup_app():
    ensure_dirs()
    if not os.path.isfile(STARTUP_FILE):
        return None
    with open(STARTUP_FILE, "r", encoding="utf-8") as f:
        name = f.read().strip()
    if not name:
        return None
    clean = name[:-4] if name.lower().endswith(".mdc") else name
    return clean + ".MDC"


def set_startup_app(mdc_name):
    ensure_dirs()
    if not mdc_name:
        if os.path.exists(STARTUP_FILE):
            os.remove(STARTUP_FILE)
        print("Démarrage automatique désactivé.")
        return

    clean = mdc_name[:-4] if mdc_name.lower().endswith(".mdc") else mdc_name
    target = clean + ".MDC"
    if not os.path.isfile(os.path.join(APPS_DIR, target)):
        print(f"Erreur : {target} n'est pas présent dans {APPS_DIR}.")
        return

    with open(STARTUP_FILE, "w", encoding="utf-8") as f:
        f.write(target + "\n")
    print(f"Application au démarrage définie sur : {target}")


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
    startup = get_startup_app()
    apps = [f[:-4] for f in sorted(os.listdir(APPS_DIR)) if f.lower().endswith(".mdc")]
    for app in apps:
        tag = " [BOOT]" if (app + ".MDC") == startup else ""
        print(f"- {app}.MDC{tag}")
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

    if get_startup_app() == (clean + ".MDC"):
        set_startup_app(None)

    if removed:
        print(f"Désinstallé : {clean}.MDC (fichier original non touché)")
    else:
        print(f"Application introuvable : {clean}")
    return removed


def find_entrypoint(extract_dir):
    candidates = [
        "run.sh",
        "main.sh",
        "start.sh",
        "main.py",
        "app.py",
        "index.html",
    ]
    for root, _, files in os.walk(extract_dir):
        for cand in candidates:
            if cand in files:
                return os.path.join(root, cand)
    return None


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

    app_name = os.path.basename(mdc_path)[:-4]
    extract_dir = os.path.join(CACHE_DIR, app_name)
    if os.path.exists(extract_dir):
        shutil.rmtree(extract_dir, ignore_errors=True)
    os.makedirs(extract_dir, exist_ok=True)

    with zipfile.ZipFile(mdc_path, "r") as zf:
        zf.extractall(extract_dir)
        entries = [n for n in zf.namelist() if not n.endswith("/")]

    print(f"Lancement de {os.path.basename(mdc_path)} ({len(entries)} fichiers extraits)")
    entry = find_entrypoint(extract_dir)

    if entry and entry.endswith(".sh"):
        os.chmod(entry, os.stat(entry).st_mode | stat.S_IXUSR)
        subprocess.run(["/bin/sh", entry], cwd=os.path.dirname(entry), check=False)
    elif entry and entry.endswith(".py"):
        subprocess.run(["python3", entry], cwd=os.path.dirname(entry), check=False)
    elif entry and entry.endswith(".html"):
        print(f"Application web détectée : {entry}")
    else:
        print("Aucun point d'entrée exécutable (.sh / .py) trouvé. Fichiers :")
        for name in entries[:15]:
            print(f"  * {name}")


def choose_startup_app(apps):
    print("\n--- Choisir l'application au démarrage ---")
    print("  [0] Aucune (ouvrir le menu .MDC)")
    for idx, app in enumerate(apps, start=1):
        print(f"  [{idx}] {app}.MDC")
    choice = input("Sélection : ").strip()
    if choice == "0":
        set_startup_app(None)
    elif choice.isdigit():
        pos = int(choice) - 1
        if 0 <= pos < len(apps):
            set_startup_app(apps[pos] + ".MDC")
        else:
            print("Numéro hors limites.")
    else:
        print("Choix invalide.")


def autoboot():
    startup = get_startup_app()
    if startup and os.path.isfile(os.path.join(APPS_DIR, startup)):
        print(f"Démarrage automatique de {startup}...")
        run_mdc(startup)
    interactive_mdc_menu()


def interactive_mdc_menu():
    ensure_dirs()
    while True:
        apps = [f[:-4] for f in sorted(os.listdir(APPS_DIR)) if f.lower().endswith(".mdc")]
        startup = get_startup_app() or "Aucune"

        print("\n=== RUNTIME .MDC — GENIOS ===")
        print(f"Dossier applications : {APPS_DIR}")
        print(f"App au démarrage     : {startup}")
        if not apps:
            print("Aucune application .MDC installée.")
        else:
            for idx, app in enumerate(apps, start=1):
                mark = " [BOOT]" if (app + ".MDC") == startup else ""
                print(f"  [{idx}] Lancer {app}.MDC{mark}")

        print("  [b] Définir / changer l'app au démarrage")
        print("  [i] Installer un fichier .MDC (chemin)")
        print("  [d] Désinstaller une application .MDC")
        print("  [s] Ouvrir le shell système (/bin/sh)")
        print("  [q] Quitter vers /bin/sh")

        choice = input("\nChoix : ").strip()
        if choice == "s" or choice == "q":
            subprocess.run(["/bin/sh"], check=False)
            break
        elif choice == "b":
            choose_startup_app(apps)
        elif choice == "i":
            src = input("Chemin du fichier .MDC : ").strip()
            install_mdc(src)
        elif choice == "d":
            name = input("Nom de l'application .MDC à supprimer : ").strip()
            uninstall_mdc(name)
        elif choice.isdigit():
            pos = int(choice) - 1
            if 0 <= pos < len(apps):
                run_mdc(apps[pos])
            else:
                print("Numéro hors limites.")
        else:
            print("Choix invalide.")


def main():
    if len(sys.argv) < 2:
        interactive_mdc_menu()
        return

    cmd = sys.argv[1].lower()
    if cmd == "autoboot":
        autoboot()
    elif cmd == "menu":
        interactive_mdc_menu()
    elif cmd == "list":
        list_mdc()
    elif cmd == "install" and len(sys.argv) >= 3:
        install_mdc(sys.argv[2])
    elif cmd == "uninstall" and len(sys.argv) >= 3:
        uninstall_mdc(sys.argv[2])
    elif cmd == "run" and len(sys.argv) >= 3:
        run_mdc(sys.argv[2])
    elif cmd == "set-startup" and len(sys.argv) >= 3:
        set_startup_app(sys.argv[2])
    else:
        print("Usage: genios_mdc.py <autoboot|menu|list|install|uninstall|run|set-startup> [cible]")


if __name__ == "__main__":
    main()
