#!/usr/bin/env python3
import subprocess

MDC_CMD = "/usr/local/bin/genios_mdc.py"


def main():
    while True:
        print("\n=== GeniOS — MENU PRINCIPAL ===")
        print("1. Lister les applications .MDC installées")
        print("2. Installer un fichier .MDC")
        print("3. Lancer une application .MDC")
        print("4. Désinstaller une application .MDC")
        print("5. Quitter vers le shell")
        choice = input("> ").strip()

        if choice == "1":
            subprocess.run(["python3", MDC_CMD, "list"], check=False)
        elif choice == "2":
            path = input("Chemin du .MDC > ").strip()
            subprocess.run(["python3", MDC_CMD, "install", path], check=False)
        elif choice == "3":
            app = input("Nom ou chemin du .MDC > ").strip()
            subprocess.run(["python3", MDC_CMD, "run", app], check=False)
        elif choice == "4":
            app = input("Nom de l'app à désinstaller > ").strip()
            subprocess.run(["python3", MDC_CMD, "uninstall", app], check=False)
        elif choice == "5":
            break


if __name__ == "__main__":
    main()
