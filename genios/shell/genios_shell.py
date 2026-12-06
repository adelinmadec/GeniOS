#!/usr/bin/env python3
"""Simple interactive console for the GeniOS live system."""
import os
import shutil
import subprocess
import sys

MDC_CMD = os.environ.get("GENIOS_MDC_ENGINE", "/usr/local/bin/genios_mdc.py")


def run_manager(*args):
    if not os.path.isfile(MDC_CMD):
        print("Le moteur .MDC n'est pas installé.")
        return
    subprocess.run([sys.executable, MDC_CMD, *args], check=False)


def boot_diagnostics():
    path = "/opt/genios/Cache/boot.log"
    print("\\n=== DIAGNOSTIC DE DÉMARRAGE GENIOS ===")
    if not os.path.isfile(path):
        print("Journal absent :", path)
    else:
        try:
            with open(path, "r", encoding="utf-8", errors="replace") as stream:
                lines = stream.readlines()
            print("".join(lines[-160:]) or "Journal vide.")
        except OSError as exc:
            print("Impossible de lire le journal :", exc)
    for label, log_path in (
        ("Matériel", "/opt/genios/Cache/hardware.log"),
        ("Session graphique", "/opt/genios/Cache/graphical-session.log"),
    ):
        print(f"\\n--- {label} : {log_path} ---")
        try:
            with open(log_path, "r", encoding="utf-8", errors="replace") as stream:
                lines = stream.readlines()
            print("".join(lines[-80:]) or "Journal vide.")
        except OSError:
            print("Journal non disponible.")


def system_info():
    print("\n=== INFORMATIONS SYSTÈME ===")
    print("GeniOS : version 1.0")
    try:
        with open("/proc/version", "r", encoding="utf-8") as stream:
            print(stream.read().strip())
    except OSError:
        pass
    for label, path in (("Stockage GeniOS", "/opt/genios"), ("Fichiers utilisateur", "/mnt/storage")):
        try:
            usage = shutil.disk_usage(path)
            print(f"{label}: {usage.free // (1024 * 1024)} Mo libres / {usage.total // (1024 * 1024)} Mo")
        except OSError:
            print(f"{label}: indisponible")
    print("Interface Web : http://127.0.0.1:8081/geni.html (si un navigateur est installé)")


def main():
    while True:
        print("\n" + "=" * 48)
        print("              GENIOS — MENU SYSTÈME")
        print("=" * 48)
        print("  1. Applications .MDC")
        print("  2. Lister les applications installées")
        print("  3. Installer une application .MDC")
        print("  4. Lancer une application .MDC")
        print("  5. Désinstaller une application .MDC")
        print("  6. Choisir l'application au démarrage")
        print("  7. Informations système")
        print("  8. Ouvrir le terminal système")
        print("  9. Redémarrer")
        print(" 10. Diagnostic du démarrage")
        print("  0. Éteindre")
        try:
            choice = input("\nGeniOS > ").strip().lower()
        except (EOFError, KeyboardInterrupt):
            print("\nRetour au terminal.")
            choice = "8"

        if choice == "1":
            run_manager("menu")
        elif choice == "2":
            run_manager("list")
        elif choice == "3":
            path = input("Chemin du fichier .MDC : ").strip()
            if path:
                run_manager("install", path)
        elif choice == "4":
            name = input("Nom de l'application : ").strip()
            if name:
                run_manager("run", name)
        elif choice == "5":
            name = input("Nom de l'application : ").strip()
            if name:
                confirm = input(f"Confirmer la désinstallation de {name} ? [o/N] ").strip().lower()
                if confirm == "o":
                    run_manager("uninstall", name)
        elif choice == "6":
            startup_name = input("Application .MDC au démarrage (vide pour désactiver) : ").strip()
            if startup_name:
                run_manager("set-startup", startup_name)
            else:
                run_manager("set-startup")
        elif choice == "7":
            system_info()
        elif choice == "8":
            os.execv("/bin/sh", ["/bin/sh", "-i"])
        elif choice == "10":
            boot_diagnostics()
        elif choice == "9":
            print("Redémarrage de GeniOS...")
            subprocess.run(["/bin/busybox", "reboot"], check=False)
            return
        elif choice == "0":
            print("Arrêt de GeniOS...")
            subprocess.run(["/bin/busybox", "poweroff"], check=False)
            return
        else:
            print("Choix invalide.")


if __name__ == "__main__":
    main()
