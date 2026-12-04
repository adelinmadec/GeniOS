#!/usr/bin/env python3
"""Local-only filesystem and .MDC API for the GeniOS desktop."""
import json
import os
import re
import shutil
import subprocess
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

HOST = os.environ.get("GENIOS_FS_HOST", "127.0.0.1")
PORT = int(os.environ.get("GENIOS_FS_PORT", "8080"))
GENIOS_ROOT = os.path.realpath(os.environ.get("GENIOS_ROOT", "/opt/genios"))
ENGINE = os.environ.get("GENIOS_MDC_ENGINE", "/usr/local/bin/genios_mdc.py")
APPS_DIR = os.path.join(GENIOS_ROOT, "Applications")
CACHE_DIR = os.path.join(GENIOS_ROOT, "Cache")
ALLOWED_ROOTS = [GENIOS_ROOT, os.path.realpath("/mnt"), os.path.realpath("/media"),
                 os.path.realpath("/storage")]
WRITE_ROOTS = [os.path.join(GENIOS_ROOT, "Users"), "/mnt/storage"]
ALLOWED_ORIGINS = {"http://127.0.0.1:8081", "http://localhost:8081"}
MAX_BODY = 1024 * 1024
FILE_CHUNK = 64 * 1024
INLINE_TYPES = {".txt":"text/plain; charset=utf-8",".md":"text/plain; charset=utf-8",".log":"text/plain; charset=utf-8",".csv":"text/csv; charset=utf-8",".json":"application/json; charset=utf-8",".pdf":"application/pdf",".png":"image/png",".jpg":"image/jpeg",".jpeg":"image/jpeg",".gif":"image/gif",".webp":"image/webp",".bmp":"image/bmp",".mp3":"audio/mpeg",".wav":"audio/wav",".ogg":"audio/ogg",".flac":"audio/flac",".m4a":"audio/mp4",".mp4":"video/mp4",".webm":"video/webm",".ogv":"video/ogg",".mov":"video/quicktime"}
SAFE_NAME = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._ -]{0,127}$")


def within(path, root):
    return path == root or path.startswith(root + os.sep)


def safe_resolve(raw_path):
    if not isinstance(raw_path, str) or not raw_path or "\x00" in raw_path:
        return None
    candidate = os.path.abspath(os.path.normpath(os.path.expanduser(raw_path)))
    for root in ALLOWED_ROOTS:
        if not within(candidate, root):
            continue
        current = root
        relative = os.path.relpath(candidate, root)
        if relative != ".":
            for part in relative.split(os.sep):
                if part in ("", ".", ".."):
                    return None
                current = os.path.join(current, part)
                if os.path.islink(current):
                    return None
        resolved = os.path.realpath(candidate)
        if within(resolved, root):
            return candidate
    return None


def is_writable_path(path):
    return any(within(path, root) for root in WRITE_ROOTS)


def safe_name(value):
    if not isinstance(value, str):
        return None
    name = value.strip()
    if not SAFE_NAME.fullmatch(name) or name in (".", "..") or "/" in name or "\\" in name:
        return None
    return name


def detect_ext(name):
    if name.lower().endswith(".mdc"):
        return "MDC"
    if "." not in name:
        return "FILE"
    ext = name.rsplit(".", 1)[-1].upper()
    groups = {
        "IMG": {"PNG", "JPG", "JPEG", "WEBP", "GIF", "BMP", "SVG"},
        "MP3": {"MP3", "WAV", "OGG", "FLAC", "M4A"},
        "MP4": {"MP4", "MKV", "AVI", "WEBM", "MOV"},
        "DOC": {"TXT", "MD", "PDF", "DOC", "DOCX", "ODT"},
    }
    for label, values in groups.items():
        if ext in values:
            return label
    return ext[:4]


class GeniFSHandler(BaseHTTPRequestHandler):
    server_version = "GeniOS-FS/1.0"

    def log_message(self, fmt, *args):
        # Logs go to the boot service log, not to the interactive console.
        pass

    def _send_json(self, status, payload):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        origin = self.headers.get("Origin", "")
        if origin in ALLOWED_ORIGINS:
            self.send_header("Access-Control-Allow-Origin", origin)
            self.send_header("Vary", "Origin")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, Range")
        self.send_header("Access-Control-Expose-Headers", "Accept-Ranges, Content-Range, Content-Length")
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def _read_json_body(self):
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            raise ValueError("Taille de requête invalide.")
        if length < 0 or length > MAX_BODY:
            raise ValueError("Requête trop volumineuse.")
        raw = self.rfile.read(length).decode("utf-8")
        data = json.loads(raw or "{}")
        if not isinstance(data, dict):
            raise ValueError("Un objet JSON est attendu.")
        return data

    def do_OPTIONS(self):
        self._send_json(200, {"ok": True})

    def _send_file(self, target):
        """Serve supported user media safely, including byte ranges for seeking."""
        if not os.path.isfile(target) or os.path.islink(target):
            self._send_json(404, {"ok": False, "error": "Fichier introuvable."})
            return
        content_type = INLINE_TYPES.get(os.path.splitext(target)[1].lower())
        if not content_type:
            self._send_json(415, {"ok": False, "error": "Format non pris en charge par les lecteurs GeniOS."})
            return
        size = os.path.getsize(target)
        start, end, status = 0, max(0, size - 1), 200
        value = self.headers.get("Range", "")
        if value:
            match = re.fullmatch(r"bytes=(\\d*)-(\\d*)", value.strip())
            if not match or (not match.group(1) and not match.group(2)):
                self.send_error(416, "Plage invalide")
                return
            if match.group(1):
                start = int(match.group(1))
                end = int(match.group(2)) if match.group(2) else end
            else:
                start = max(0, size - int(match.group(2)))
            if start >= size or end < start:
                self.send_response(416)
                self.send_header("Content-Range", f"bytes */{size}")
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            end = min(end, size - 1)
            status = 206
        length = max(0, end - start + 1) if size else 0
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(length))
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Access-Control-Allow-Origin", "http://127.0.0.1:8081")
        self.send_header("Access-Control-Expose-Headers", "Accept-Ranges, Content-Range, Content-Length")
        self.send_header("Content-Disposition", "inline")
        if status == 206:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.end_headers()
        if self.command == "HEAD" or not length:
            return
        try:
            with open(target, "rb") as source:
                source.seek(start)
                remaining = length
                while remaining:
                    chunk = source.read(min(FILE_CHUNK, remaining))
                    if not chunk: break
                    self.wfile.write(chunk)
                    remaining -= len(chunk)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def do_HEAD(self):
        parsed = urlparse(self.path)
        if parsed.path == "/api/file":
            target = safe_resolve(parse_qs(parsed.query).get("path", [""])[0])
            if target: self._send_file(target)
            else: self.send_error(403, "Chemin non autorisé")
            return
        self.send_error(404)

    def do_GET(self):
        parsed = urlparse(self.path)
        params = parse_qs(parsed.query)
        if parsed.path == "/api/file":
            target = safe_resolve(params.get("path", [""])[0])
            if not target:
                self._send_json(403, {"ok": False, "error": "Chemin non autorisé ou lien symbolique."})
                return
            self._send_file(target)
            return

        if parsed.path == "/api/ping":
            self._send_json(200, {"ok": True, "name": "GeniOS", "version": "1.0",
                                  "defaultRoot": GENIOS_ROOT, "appsRoot": APPS_DIR})
            return

        if parsed.path == "/api/apps":
            os.makedirs(APPS_DIR, exist_ok=True)
            apps = []
            for filename in sorted(os.listdir(APPS_DIR), key=str.lower):
                full = os.path.join(APPS_DIR, filename)
                if filename.lower().endswith(".mdc") and os.path.isfile(full) and not os.path.islink(full):
                    apps.append({"name": filename, "size": os.path.getsize(full),
                                 "path": full, "ext": "MDC"})
            self._send_json(200, {"ok": True, "items": apps})
            return

        if parsed.path == "/api/list":
            target = safe_resolve(params.get("path", [GENIOS_ROOT])[0])
            if not target:
                self._send_json(403, {"ok": False, "error": "Chemin non autorisé ou lien symbolique."})
                return
            if not os.path.exists(target):
                self._send_json(404, {"ok": False, "error": "Dossier introuvable."})
                return
            if not os.path.isdir(target):
                self._send_json(400, {"ok": False, "error": "Ce chemin n'est pas un dossier."})
                return
            try:
                entries = []
                for name in sorted(os.listdir(target), key=str.lower):
                    full = os.path.join(target, name)
                    if os.path.islink(full):
                        continue
                    is_dir = os.path.isdir(full)
                    entries.append({"name": name, "type": "dir" if is_dir else "file",
                                    "path": full, "ext": "" if is_dir else detect_ext(name),
                                    "size": 0 if is_dir else os.path.getsize(full)})
                self._send_json(200, {"ok": True, "path": target, "items": entries})
            except OSError as exc:
                self._send_json(500, {"ok": False, "error": str(exc)})
            return

        self._send_json(404, {"ok": False, "error": "Route introuvable."})

    def do_POST(self):
        try:
            data = self._read_json_body()
        except (ValueError, UnicodeDecodeError, json.JSONDecodeError) as exc:
            self._send_json(400, {"ok": False, "error": str(exc) or "JSON invalide."})
            return

        route = urlparse(self.path).path
        if route in ("/api/mkdir", "/api/touch"):
            parent = safe_resolve(data.get("parent", ""))
            name = safe_name(data.get("name"))
            if not parent or not is_writable_path(parent) or not name or not os.path.isdir(parent):
                self._send_json(400, {"ok": False, "error": "Nom ou dossier parent invalide."})
                return
            destination = os.path.join(parent, name)
            if safe_resolve(destination) is None or not is_writable_path(destination):
                self._send_json(403, {"ok": False, "error": "Chemin non autorisé."})
                return
            if os.path.lexists(destination):
                self._send_json(409, {"ok": False, "error": "Un élément portant ce nom existe déjà."})
                return
            try:
                if route == "/api/mkdir":
                    os.mkdir(destination)
                else:
                    with open(destination, "x", encoding="utf-8"):
                        pass
                self._send_json(201, {"ok": True, "path": destination})
            except OSError as exc:
                self._send_json(500, {"ok": False, "error": str(exc)})
            return

        if route == "/api/rename":
            old = safe_resolve(data.get("path", ""))
            new_name = safe_name(data.get("newName"))
            if not old or not is_writable_path(old) or not new_name or not os.path.lexists(old) or old in ALLOWED_ROOTS or old in WRITE_ROOTS:
                self._send_json(400, {"ok": False, "error": "Élément ou nouveau nom invalide."})
                return
            destination = os.path.join(os.path.dirname(old), new_name)
            if safe_resolve(destination) is None:
                self._send_json(403, {"ok": False, "error": "Chemin non autorisé."})
                return
            if os.path.lexists(destination):
                self._send_json(409, {"ok": False, "error": "Le nom existe déjà."})
                return
            try:
                os.rename(old, destination)
                self._send_json(200, {"ok": True, "path": destination})
            except OSError as exc:
                self._send_json(500, {"ok": False, "error": str(exc)})
            return

        if route == "/api/delete":
            paths = data.get("paths")
            if not isinstance(paths, list) or not paths or len(paths) > 200:
                self._send_json(400, {"ok": False, "error": "Liste de suppression invalide."})
                return
            targets = []
            for raw in paths:
                target = safe_resolve(raw)
                if not target or not is_writable_path(target) or target in ALLOWED_ROOTS or target in WRITE_ROOTS or not os.path.lexists(target):
                    self._send_json(400, {"ok": False, "error": "Un chemin est invalide ou protégé."})
                    return
                targets.append(target)
            try:
                for target in targets:
                    if os.path.islink(target):
                        os.unlink(target)
                    elif os.path.isdir(target):
                        shutil.rmtree(target)
                    else:
                        os.remove(target)
                self._send_json(200, {"ok": True, "deleted": len(targets)})
            except OSError as exc:
                self._send_json(500, {"ok": False, "error": str(exc)})
            return

        if route == "/api/cache/clean":
            cache_root = safe_resolve(os.path.join(CACHE_DIR, "MDC"))
            if not cache_root or not os.path.isdir(cache_root):
                self._send_json(503, {"ok": False, "error": "Dossier cache indisponible."})
                return
            removed = 0
            try:
                for name in os.listdir(cache_root):
                    target = safe_resolve(os.path.join(cache_root, name))
                    if not target or target == cache_root:
                        continue
                    if os.path.isdir(target):
                        shutil.rmtree(target)
                    elif os.path.isfile(target):
                        os.remove(target)
                    removed += 1
                self._send_json(200, {"ok": True, "removed": removed,
                                      "message": "Cache des applications .MDC nettoyé."})
            except OSError as exc:
                self._send_json(500, {"ok": False, "error": str(exc)})
            return

        if route == "/api/transfer":
            sources = data.get("paths")
            destination = safe_resolve(data.get("destDir", ""))
            move = data.get("move", False)
            if not isinstance(sources, list) or not sources or len(sources) > 100 or not destination or not is_writable_path(destination) or not os.path.isdir(destination) or not isinstance(move, bool):
                self._send_json(400, {"ok": False, "error": "Paramètres de transfert invalides."})
                return
            resolved = []
            for raw in sources:
                source = safe_resolve(raw)
                if not source or not os.path.lexists(source) or source in ALLOWED_ROOTS or source in WRITE_ROOTS or (move and not is_writable_path(source)):
                    self._send_json(400, {"ok": False, "error": "Source de transfert invalide."})
                    return
                if os.path.isdir(source) and within(destination, source):
                    self._send_json(400, {"ok": False, "error": "Impossible de copier un dossier dans lui-même."})
                    return
                target = os.path.join(destination, os.path.basename(source))
                if os.path.realpath(source) == os.path.realpath(target):
                    continue
                if os.path.lexists(target):
                    self._send_json(409, {"ok": False, "error": "Un élément existe déjà dans le dossier de destination."})
                    return
                resolved.append((source, target))
            try:
                for source, target in resolved:
                    if move:
                        shutil.move(source, target)
                    elif os.path.isdir(source):
                        shutil.copytree(source, target, symlinks=False)
                    else:
                        shutil.copy2(source, target)
                self._send_json(200, {"ok": True, "transferred": len(resolved)})
            except OSError as exc:
                self._send_json(500, {"ok": False, "error": str(exc)})
            return

        if route in ("/api/apps/run", "/api/apps/install", "/api/apps/uninstall"):
            if not os.path.isfile(ENGINE):
                self._send_json(503, {"ok": False, "error": "Moteur .MDC indisponible."})
                return
            if route == "/api/apps/run":
                name = safe_name(data.get("name"))
                archive = os.path.join(APPS_DIR, (name or "") + ".MDC")
                if not name or not os.path.isfile(archive):
                    self._send_json(404, {"ok": False, "error": "Application .MDC introuvable."})
                    return
                os.makedirs(CACHE_DIR, exist_ok=True)
                log_path = os.path.join(CACHE_DIR, "app-" + re.sub(r"[^A-Za-z0-9_.-]", "_", name) + ".log")
                try:
                    log = open(log_path, "ab")
                    process = subprocess.Popen([sys.executable, ENGINE, "run", name],
                                               stdin=subprocess.DEVNULL, stdout=log,
                                               stderr=subprocess.STDOUT, close_fds=True)
                    log.close()
                    self._send_json(202, {"ok": True, "name": name, "pid": process.pid,
                                          "log": log_path, "message": "Commande de lancement envoyée."})
                except OSError as exc:
                    self._send_json(500, {"ok": False, "error": str(exc)})
                return
            if route == "/api/apps/install":
                source = safe_resolve(data.get("path", ""))
                if not source or not os.path.isfile(source):
                    self._send_json(400, {"ok": False, "error": "Fichier source inaccessible."})
                    return
                result = subprocess.run([sys.executable, ENGINE, "install", source],
                                         capture_output=True, text=True, timeout=120)
            else:
                name = safe_name(data.get("name"))
                if not name:
                    self._send_json(400, {"ok": False, "error": "Nom d'application invalide."})
                    return
                result = subprocess.run([sys.executable, ENGINE, "uninstall", name],
                                        capture_output=True, text=True, timeout=30)
            if result.returncode:
                self._send_json(400, {"ok": False, "error": (result.stderr or result.stdout or "Opération impossible.").strip()})
            else:
                self._send_json(200, {"ok": True, "message": (result.stdout or "Opération terminée.").strip()})
            return

        self._send_json(404, {"ok": False, "error": "Route introuvable."})


def main():
    for root in (GENIOS_ROOT,):
        os.makedirs(root, exist_ok=True)
    server = ThreadingHTTPServer((HOST, PORT), GeniFSHandler)
    server.daemon_threads = True
    print(f"GeniOS API prête sur http://{HOST}:{PORT}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
