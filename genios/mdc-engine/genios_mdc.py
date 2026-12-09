#!/usr/bin/env python3
"""GeniOS .MDC package manager and shared runtime.

An .MDC file is a ZIP archive. Installation copies the original archive into
GeniOS; the source file is never moved or modified.
"""
import json
import os
import re
import shutil
import stat
import subprocess
import sys
import tempfile
import zipfile
from pathlib import PurePosixPath

GENIOS_ROOT = os.path.realpath(os.environ.get("GENIOS_ROOT", "/opt/genios"))
APPS_DIR = os.path.join(GENIOS_ROOT, "Applications")
CACHE_DIR = os.path.join(GENIOS_ROOT, "Cache", "MDC")
SETTINGS_DIR = os.path.join(GENIOS_ROOT, "Settings")
STARTUP_FILE = os.path.join(SETTINGS_DIR, "startup.cfg")
# Large native games (for example Xonotic) must fit in one offline .MDC.
# Limits remain finite to protect the installer from ZIP bombs and disk exhaustion.
MAX_ARCHIVE_FILES = 20000
MAX_ARCHIVE_BYTES = 4 * 1024 * 1024 * 1024
MAX_FILE_BYTES = 2 * 1024 * 1024 * 1024
MAX_COMPRESSION_RATIO = 1000
MIN_FREE_SPACE_BYTES = 256 * 1024 * 1024
SAFE_NAME = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._ -]{0,127}$")


def ensure_dirs():
    for directory in (APPS_DIR, CACHE_DIR, SETTINGS_DIR):
        os.makedirs(directory, exist_ok=True)


def clean_app_name(value):
    raw = (value or "").strip()
    if not raw or raw != os.path.basename(raw) or "/" in raw or "\\" in raw:
        raise ValueError("Nom d'application invalide.")
    name = raw
    if name.lower().endswith(".mdc"):
        name = name[:-4]
    if not SAFE_NAME.fullmatch(name) or name in (".", ".."):
        raise ValueError("Nom d'application invalide.")
    return name


def app_archive_path(value):
    return os.path.join(APPS_DIR, clean_app_name(value) + ".MDC")


def get_startup_app():
    ensure_dirs()
    try:
        with open(STARTUP_FILE, "r", encoding="utf-8") as stream:
            value = stream.read().strip()
        return clean_app_name(value) + ".MDC" if value else None
    except (OSError, ValueError):
        return None


def set_startup_app(mdc_name):
    ensure_dirs()
    if not mdc_name:
        try:
            os.remove(STARTUP_FILE)
        except FileNotFoundError:
            pass
        print("Démarrage automatique désactivé.")
        return True
    try:
        target = clean_app_name(mdc_name) + ".MDC"
    except ValueError as exc:
        print("Erreur :", exc)
        return False
    if not os.path.isfile(os.path.join(APPS_DIR, target)):
        print(f"Erreur : {target} n'est pas installé.")
        return False
    fd, temporary = tempfile.mkstemp(prefix=".startup-", dir=SETTINGS_DIR, text=True)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as stream:
            stream.write(target + "\n")
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(temporary, STARTUP_FILE)
    finally:
        if os.path.exists(temporary):
            os.remove(temporary)
    print(f"Application au démarrage : {target}")
    return True


def validate_archive(archive_path):
    if not zipfile.is_zipfile(archive_path):
        raise ValueError("Le fichier .MDC doit être une archive ZIP valide.")
    with zipfile.ZipFile(archive_path, "r") as archive:
        infos = archive.infolist()
        if not infos or len(infos) > MAX_ARCHIVE_FILES:
            raise ValueError("Archive vide ou contenant trop de fichiers.")
        total = 0
        seen = set()
        for info in infos:
            raw = info.filename
            if not raw or "\x00" in raw or "\\" in raw:
                raise ValueError("Chemin invalide dans l'archive.")
            path = PurePosixPath(raw)
            if path.is_absolute() or any(part in ("", ".", "..") for part in path.parts):
                raise ValueError(f"Chemin dangereux dans l'archive : {raw}")
            if path.parts and ":" in path.parts[0]:
                raise ValueError("Chemin de type Windows interdit dans l'archive.")
            normalized = str(path)
            if normalized in seen:
                raise ValueError(f"Fichier en double dans l'archive : {raw}")
            seen.add(normalized)
            mode = (info.external_attr >> 16) & 0xFFFF
            if stat.S_ISLNK(mode):
                raise ValueError("Les liens symboliques sont interdits dans un paquet .MDC.")
            if info.flag_bits & 0x1:
                raise ValueError("Les archives .MDC chiffrées ne sont pas prises en charge.")
            if info.file_size > MAX_FILE_BYTES:
                raise ValueError(f"Fichier trop volumineux : {raw}")
            total += info.file_size
            if total > MAX_ARCHIVE_BYTES:
                raise ValueError("Archive trop volumineuse après décompression.")
            if info.compress_size and info.file_size > info.compress_size * MAX_COMPRESSION_RATIO:
                raise ValueError(f"Taux de compression anormal : {raw}")
        bad = archive.testzip()
        if bad:
            raise ValueError(f"Archive endommagée : {bad}")
        # Validate package metadata at installation time, not only at launch.
        manifest = read_archive_manifest(archive)
        entrypoint = manifest_entrypoint(manifest)
        if entrypoint and entrypoint not in seen:
            raise ValueError("Le point d'entrée déclaré dans le manifeste est absent du paquet.")
    return True


def install_mdc(source_path):
    ensure_dirs()
    source = os.path.realpath(os.path.expanduser(source_path or ""))
    if not source.lower().endswith(".mdc") or not os.path.isfile(source):
        print("Erreur : fichier .MDC introuvable.")
        return False
    try:
        validate_archive(source)
        name = clean_app_name(os.path.basename(source))
    except (ValueError, OSError, zipfile.BadZipFile) as exc:
        print("Installation refusée :", exc)
        return False

    destination = os.path.join(APPS_DIR, name + ".MDC")
    required_space = os.path.getsize(source) + MIN_FREE_SPACE_BYTES
    if shutil.disk_usage(APPS_DIR).free < required_space:
        print("Installation refusée : espace disque insuffisant pour copier le paquet complet.")
        return False
    fd, temporary = tempfile.mkstemp(prefix=".install-", suffix=".MDC", dir=APPS_DIR)
    os.close(fd)
    try:
        shutil.copy2(source, temporary)
        validate_archive(temporary)
        os.replace(temporary, destination)
    except Exception as exc:
        print("Échec de l'installation :", exc)
        return False
    finally:
        if os.path.exists(temporary):
            os.remove(temporary)

    cache = os.path.join(CACHE_DIR, name)
    if os.path.isdir(cache):
        shutil.rmtree(cache, ignore_errors=True)
    print(f"Installé : {destination}")
    print(f"Fichier original conservé : {source}")
    return True


def list_mdc():
    ensure_dirs()
    startup = get_startup_app()
    apps = sorted((f for f in os.listdir(APPS_DIR) if f.lower().endswith(".mdc")), key=str.lower)
    if not apps:
        print("Aucune application .MDC installée.")
    for filename in apps:
        mark = " [DÉMARRAGE]" if filename.lower() == (startup or "").lower() else ""
        print(f"- {filename}{mark}")
    return apps


def uninstall_mdc(app_name):
    ensure_dirs()
    try:
        name = clean_app_name(app_name)
    except ValueError as exc:
        print("Erreur :", exc)
        return False
    target = os.path.join(APPS_DIR, name + ".MDC")
    cache = os.path.join(CACHE_DIR, name)
    removed = False
    if os.path.isfile(target):
        os.remove(target)
        removed = True
    if os.path.isdir(cache):
        shutil.rmtree(cache, ignore_errors=True)
    if (get_startup_app() or "").lower() == (name + ".MDC").lower():
        set_startup_app(None)
    if removed:
        print(f"Désinstallé : {name}.MDC (original non modifié).")
    else:
        print(f"Application introuvable : {name}.")
    return removed


def safe_extract(archive_path, destination):
    validate_archive(archive_path)
    parent = os.path.dirname(destination)
    os.makedirs(parent, exist_ok=True)
    with zipfile.ZipFile(archive_path, "r") as package:
        expanded_bytes = sum(item.file_size for item in package.infolist())
    required_space = expanded_bytes + MIN_FREE_SPACE_BYTES
    if shutil.disk_usage(parent).free < required_space:
        raise OSError(
            "Espace disque insuffisant pour préparer cette application .MDC "
            f"({expanded_bytes / (1024 ** 3):.2f} Gio nécessaires, hors réserve)."
        )
    temporary = tempfile.mkdtemp(prefix=".mdc-extract-", dir=parent)
    try:
        with zipfile.ZipFile(archive_path, "r") as archive:
            for info in archive.infolist():
                relative = PurePosixPath(info.filename)
                target = os.path.realpath(os.path.join(temporary, *relative.parts))
                if target != temporary and not target.startswith(temporary + os.sep):
                    raise ValueError("Tentative de sortie du dossier d'extraction.")
                if info.is_dir():
                    os.makedirs(target, exist_ok=True)
                    continue
                os.makedirs(os.path.dirname(target), exist_ok=True)
                with archive.open(info, "r") as source, open(target, "xb") as output:
                    shutil.copyfileobj(source, output, length=1024 * 1024)
                # Preserve executable bits for native Linux game binaries and scripts,
                # while never preserving setuid/setgid or other privileged mode bits.
                source_mode = (info.external_attr >> 16) & 0xFFFF
                os.chmod(target, 0o755 if source_mode & 0o111 else 0o644)
        if os.path.isdir(destination):
            shutil.rmtree(destination)
        os.replace(temporary, destination)
        temporary = ""
    finally:
        if temporary and os.path.isdir(temporary):
            shutil.rmtree(temporary, ignore_errors=True)


def parse_manifest_txt(content):
    """Parse the simple KEY=VALUE manifest format used by GeniOS apps."""
    manifest = {}
    for number, raw_line in enumerate(content.lstrip("\ufeff").splitlines(), start=1):
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if "=" not in line:
            raise ValueError(f"manifest.txt : ligne {number} invalide (KEY=VALUE attendu).")
        key, value = line.split("=", 1)
        key = key.strip().upper()
        value = value.strip()
        if not re.fullmatch(r"[A-Z][A-Z0-9_]{0,63}", key) or not value:
            raise ValueError(f"manifest.txt : clé ou valeur invalide à la ligne {number}.")
        if key in manifest:
            raise ValueError(f"manifest.txt : clé dupliquée {key}.")
        manifest[key] = value
    return manifest


def read_archive_manifest(archive):
    """Read manifest.txt first; retain manifest.json as a compatible fallback."""
    names = set(archive.namelist())
    if "manifest.txt" in names:
        try:
            return parse_manifest_txt(archive.read("manifest.txt").decode("utf-8-sig"))
        except (UnicodeError, ValueError) as exc:
            raise ValueError(f"Manifest TXT invalide : {exc}") from exc
    if "manifest.json" in names:
        try:
            data = json.loads(archive.read("manifest.json").decode("utf-8"))
        except (UnicodeError, ValueError) as exc:
            raise ValueError(f"Manifest JSON invalide : {exc}") from exc
        if not isinstance(data, dict):
            raise ValueError("manifest.json doit contenir un objet.")
        return data
    return {}


def manifest_entrypoint(manifest):
    entry = manifest.get("ENTRY", manifest.get("ENTRYPOINT", manifest.get("entrypoint", "")))
    if not isinstance(entry, str) or not entry.strip():
        return None
    clean = PurePosixPath(entry.strip())
    if clean.is_absolute() or not clean.parts or any(part in ("", ".", "..") for part in clean.parts) or ":" in clean.parts[0]:
        raise ValueError("Point d'entrée dangereux dans le manifeste.")
    return clean.as_posix()


def find_entrypoint(extract_dir):
    manifest_paths = (os.path.join(extract_dir, "manifest.txt"), os.path.join(extract_dir, "manifest.json"))
    for manifest_path in manifest_paths:
        if os.path.isfile(manifest_path):
            try:
                if manifest_path.endswith(".txt"):
                    with open(manifest_path, "r", encoding="utf-8-sig") as stream:
                        manifest = parse_manifest_txt(stream.read())
                else:
                    with open(manifest_path, "r", encoding="utf-8") as stream:
                        manifest = json.load(stream)
                    if not isinstance(manifest, dict):
                        raise ValueError("manifest.json doit contenir un objet.")
                entry = manifest_entrypoint(manifest)
                if entry:
                    candidate = os.path.realpath(os.path.join(extract_dir, *PurePosixPath(entry).parts))
                    if candidate.startswith(extract_dir + os.sep) and os.path.isfile(candidate):
                        return candidate
                    raise ValueError("Le point d'entrée déclaré dans le manifeste est absent du paquet.")
            except (OSError, ValueError, AttributeError, UnicodeError):
                if manifest_path.endswith(".txt"):
                    raise
    candidates = ("run.sh", "main.sh", "start.sh", "main.py", "app.py", "index.html")
    for root, dirs, files in os.walk(extract_dir):
        dirs.sort()
        for candidate in candidates:
            if candidate in files:
                return os.path.join(root, candidate)
    return None


def prepare_app_permissions(directory):
    """Make the extracted app writable by the restricted app account."""
    if os.geteuid() != 0:
        return
    for root, dirs, files in os.walk(directory):
        try:
            os.chown(root, 1000, 1000)
        except OSError:
            pass
        for name in dirs + files:
            path = os.path.join(root, name)
            try:
                os.chown(path, 1000, 1000, follow_symlinks=False)
            except OSError:
                pass


def drop_app_privileges():
    """Applications never inherit PID 1's root privileges."""
    os.setgroups([])
    os.setgid(1000)
    os.setuid(1000)


def gpu_launch_environment(app_name):
    """Expose a common GPU profile contract to every native/JVM/.MDC game."""
    sys.path.insert(0, os.path.dirname(os.path.realpath(__file__)))
    import genios_gpu
    profile = genios_gpu.get_profile()
    profile_dir = os.path.join(CACHE_DIR, ".gpu-profiles")
    os.makedirs(profile_dir, mode=0o755, exist_ok=True)
    os.chmod(profile_dir, 0o755)
    profile_path = os.path.join(profile_dir, re.sub(r"[^A-Za-z0-9_.-]", "_", app_name) + ".json")
    genios_gpu.write_profile(profile_path)
    os.chmod(profile_path, 0o644)
    environment = os.environ.copy()
    environment.update({
        "GENIOS_GPU_MODE": profile["mode"],
        "GENIOS_GPU_EFFECTIVE_MODE": profile["effective_mode"],
        "GENIOS_GPU_PROFILE_FILE": profile_path,
        "GENIOS_GPU_PROFILE_JSON": json.dumps(profile, separators=(",", ":")),
        "GENIOS_GPU_TEXTURE_QUALITY": profile["texture_quality"],
        "GENIOS_GPU_RENDER_SCALE": str(profile["render_scale"]),
        "GENIOS_GPU_REDUCED_EFFECTS": str(profile["reduced_effects"]).lower(),
        "GENIOS_GPU_FPS_LIMIT": str(profile["fps_limit"]),
        "GENIOS_GPU_STREAMING": str(profile["streaming"]).lower(),
    })
    return environment, profile_path


def start_gpu_profile_monitor(profile_path, process):
    """Refresh the shared profile while a native game or JVM app is running."""
    try:
        subprocess.Popen(
            [sys.executable, os.path.join(os.path.dirname(__file__), "genios_gpu.py"),
             "monitor", profile_path, str(process.pid)],
            stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL, close_fds=True, start_new_session=True,
        )
    except OSError as exc:
        print("Surveillance GPU adaptative indisponible :", exc)


def run_mdc(target):
    ensure_dirs()
    try:
        if os.path.isfile(target) and target.lower().endswith(".mdc"):
            archive_path = os.path.realpath(target)
        else:
            archive_path = app_archive_path(target)
    except ValueError as exc:
        print("Erreur :", exc)
        return 2
    if not os.path.isfile(archive_path):
        print(f"Archive .MDC introuvable : {archive_path}")
        return 2

    name = clean_app_name(os.path.basename(archive_path))
    extract_dir = os.path.join(CACHE_DIR, name)
    marker = os.path.join(extract_dir, ".genios-package.json")
    signature = {"size": os.path.getsize(archive_path), "mtime": os.path.getmtime(archive_path)}
    try:
        cached = False
        if os.path.isfile(marker):
            with open(marker, "r", encoding="utf-8") as stream:
                cached = json.load(stream) == signature
        if not cached:
            safe_extract(archive_path, extract_dir)
            with open(marker, "w", encoding="utf-8") as stream:
                json.dump(signature, stream)
        entry = find_entrypoint(extract_dir)
    except (OSError, ValueError, zipfile.BadZipFile) as exc:
        print("Paquet .MDC invalide :", exc)
        return 2

    if not entry:
        print("Aucun point d'entrée trouvé (run.sh, main.py, app.py ou index.html).")
        return 2
    prepare_app_permissions(extract_dir)
    print(f"Lancement de {os.path.basename(archive_path)} (utilisateur non privilégié)")
    cwd = os.path.dirname(entry)
    privilege_drop = drop_app_privileges if os.geteuid() == 0 else None
    try:
        gpu_environment, gpu_profile_path = gpu_launch_environment(name)
        with zipfile.ZipFile(archive_path, "r") as package:
            manifest = read_archive_manifest(package)
        runtime = str(manifest.get("TYPE", manifest.get("RUNTIME",
                    manifest.get("type", manifest.get("runtime", ""))))).strip().upper()
        if runtime in ("NATIVE", "LINUX", "EXECUTABLE"):
            if not os.access(entry, os.X_OK):
                raise OSError("Le point d'entrée natif n'est pas exécutable dans le paquet.")
            log_path = os.path.join(CACHE_DIR, name + ".log")
            with open(log_path, "ab") as log:
                process = subprocess.Popen(
                    [entry], cwd=cwd, stdin=subprocess.DEVNULL,
                    stdout=log, stderr=subprocess.STDOUT, close_fds=True,
                    start_new_session=True, preexec_fn=privilege_drop, env=gpu_environment,
                )
            start_gpu_profile_monitor(gpu_profile_path, process)
            print(f"Application native lancée (PID {process.pid}).")
            return 0
        if runtime in ("JAVA", "JVM", "JAVAFX") or entry.lower().endswith(".jar"):
            java = shutil.which("java") or "/usr/bin/java"
            if not os.path.isfile(java):
                raise OSError("Runtime Java introuvable dans GeniOS.")
            if not entry.lower().endswith(".jar"):
                raise ValueError("Une application Java doit déclarer un fichier JAR comme ENTRY.")
            command = [java]
            if runtime == "JAVAFX":
                fx_path = os.environ.get("GENIOS_FX_MODULE_PATH", "/usr/share/openjfx/lib")
                if not os.path.isdir(fx_path):
                    raise OSError("Runtime JavaFX/FXML absent de cette installation GeniOS.")
                command += ["--module-path", fx_path, "--add-modules", "javafx.controls,javafx.fxml",
                            "-Dprism.order=sw"]
            command += ["-jar", entry]
            log_path = os.path.join(CACHE_DIR, name + ".log")
            with open(log_path, "ab") as log:
                process = subprocess.Popen(command, cwd=cwd, stdin=subprocess.DEVNULL,
                                           stdout=log, stderr=subprocess.STDOUT,
                                           close_fds=True, start_new_session=True,
                                           preexec_fn=privilege_drop, env=gpu_environment)
            start_gpu_profile_monitor(gpu_profile_path, process)
            print(f"Application Java lancée (PID {process.pid}).")
            return 0
        if entry.endswith(".html") or runtime == "WEB":
            webview = "/usr/local/bin/genios_mdc_webview.py"
            if not os.path.isfile(webview):
                raise OSError("Moteur Web .MDC introuvable.")
            log_path = os.path.join(CACHE_DIR, name + ".log")
            with open(log_path, "ab") as log:
                process = subprocess.Popen([sys.executable, webview, archive_path], cwd=cwd,
                                           stdin=subprocess.DEVNULL, stdout=log,
                                           stderr=subprocess.STDOUT, close_fds=True,
                                           start_new_session=True, preexec_fn=privilege_drop,
                                           env=gpu_environment)
            print(f"Application Web lancée (PID {process.pid}).")
            return 0
        if entry.endswith(".sh"):
            result = subprocess.run(["/bin/sh", entry], cwd=cwd, check=False, preexec_fn=privilege_drop, env=gpu_environment)
        elif entry.endswith(".py"):
            result = subprocess.run([sys.executable or "python3", entry], cwd=cwd, check=False, preexec_fn=privilege_drop, env=gpu_environment)
        else:
            print("Type de point d'entrée non pris en charge.")
            return 2
        return result.returncode
    except (OSError, ValueError) as exc:
        print("Impossible de lancer l'application :", exc)
        return 127


def choose_startup_app(apps):
    print("\n--- Application au démarrage ---")
    print("  [0] Aucune")
    for index, app in enumerate(apps, start=1):
        print(f"  [{index}] {app}")
    choice = input("Sélection : ").strip()
    if choice == "0":
        set_startup_app(None)
    elif choice.isdigit() and 1 <= int(choice) <= len(apps):
        set_startup_app(apps[int(choice) - 1])
    else:
        print("Choix invalide.")


def interactive_mdc_menu():
    ensure_dirs()
    while True:
        apps = sorted((f for f in os.listdir(APPS_DIR) if f.lower().endswith(".mdc")), key=str.lower)
        startup = get_startup_app() or "Aucune"
        print("\n=== GENIOS — GESTIONNAIRE .MDC ===")
        print(f"Applications : {APPS_DIR}")
        print(f"Au démarrage : {startup}")
        for index, app in enumerate(apps, start=1):
            print(f"  [{index}] Lancer {app}")
        print("  [b] Choisir l'application au démarrage")
        print("  [i] Installer un fichier .MDC")
        print("  [d] Désinstaller une application")
        print("  [s] Ouvrir le shell système")
        print("  [q] Quitter")
        try:
            choice = input("Choix : ").strip().lower()
        except EOFError:
            print()
            return
        if choice in ("s", "q"):
            return
        if choice == "b":
            choose_startup_app(apps)
        elif choice == "i":
            install_mdc(input("Chemin du fichier .MDC : ").strip())
        elif choice == "d":
            uninstall_mdc(input("Nom de l'application : ").strip())
        elif choice.isdigit() and 1 <= int(choice) <= len(apps):
            run_mdc(apps[int(choice) - 1])
        else:
            print("Choix invalide.")


def autoboot():
    """Launch the configured .MDC app through its declared runtime."""
    startup = get_startup_app()
    if not startup:
        return 0
    ensure_dirs()
    log_path = os.path.join(CACHE_DIR, "startup.log")
    try:
        with open(log_path, "ab") as log:
            process = subprocess.Popen(
                [sys.executable, __file__, "run", startup],
                stdin=subprocess.DEVNULL,
                stdout=log,
                stderr=subprocess.STDOUT,
                close_fds=True,
                start_new_session=True,
            )
        print(f"Application de démarrage lancée : {startup} (PID {process.pid})")
        return process.pid
    except OSError as exc:
        print("Impossible de lancer l'application de démarrage :", exc)
        return 1


def main():
    if len(sys.argv) < 2:
        interactive_mdc_menu()
        return 0
    command = sys.argv[1].lower()
    args = sys.argv[2:]
    if command == "autoboot":
        autoboot()
    elif command == "menu":
        interactive_mdc_menu()
    elif command == "list":
        list_mdc()
    elif command == "install" and args:
        return 0 if install_mdc(args[0]) else 1
    elif command == "uninstall" and args:
        return 0 if uninstall_mdc(args[0]) else 1
    elif command == "run" and args:
        return run_mdc(args[0])
    elif command == "set-startup":
        return 0 if set_startup_app(args[0] if args else None) else 1
    else:
        print("Usage: genios_mdc.py <autoboot|menu|list|install|uninstall|run|set-startup> [cible]")
        return 2


if __name__ == "__main__":
    sys.exit(main() or 0)