#!/usr/bin/env python3
import json
import os
import shutil
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

HOST = "127.0.0.1"
PORT = int(os.environ.get("GENIOS_FS_PORT", "8080"))

ALLOWED_ROOTS = [
    os.path.realpath("/opt/genios"),
    os.path.realpath("/mnt"),
]

# Si lancé en test hors /opt/genios (ex: python3 genios_fs_api.py ./test_dir)
if len(sys.argv) > 1 and sys.argv[1].strip():
    custom_root = os.path.realpath(sys.argv[1].strip())
    os.makedirs(custom_root, exist_ok=True)
    ALLOWED_ROOTS.insert(0, custom_root)


def is_allowed_path(target_path: str) -> bool:
    real = os.path.realpath(target_path)
    for root in ALLOWED_ROOTS:
        if real == root or real.startswith(root + os.sep):
            return True
    return False


def safe_resolve(raw_path: str):
    if not raw_path:
        return None
    candidate = os.path.realpath(raw_path)
    if not is_allowed_path(candidate):
        return None
    return candidate


def detect_ext(name: str) -> str:
    if name.lower().endswith(".mdc"):
        return "MDC"
    if "." in name:
        ext = name.rsplit(".", 1)[-1].strip().upper()
        if ext in ("PNG", "JPG", "JPEG", "WEBP", "GIF"):
            return "IMG"
        if ext in ("MP3", "WAV", "OGG", "FLAC"):
            return "MP3"
        if ext in ("MP4", "MKV", "AVI", "WEBM"):
            return "MP4"
        if ext in ("TXT", "MD", "PDF", "DOC", "DOCX"):
            return "DOC"
        return ext[:4]
    return "FILE"


class GeniFSHandler(BaseHTTPRequestHandler):
    def log_message(self, format, *args):
        pass

    def _send_json(self, status: int, payload: dict):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.end_headers()
        self.wfile.write(body)

    def _read_json_body(self) -> dict:
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0:
            return {}
        raw = self.rfile.read(length).decode("utf-8", errors="replace")
        return json.loads(raw)

    def do_OPTIONS(self):
        self._send_json(200, {"ok": True})

    def do_GET(self):
        parsed = urlparse(self.path)
        params = parse_qs(parsed.query)

        if parsed.path == "/api/ping":
            default_root = ALLOWED_ROOTS[0]
            self._send_json(200, {"ok": True, "defaultRoot": default_root})
            return

        if parsed.path == "/api/list":
            raw_path = params.get("path", [ALLOWED_ROOTS[0]])[0]
            target = safe_resolve(raw_path)
            if not target:
                self._send_json(403, {"ok": False, "error": "Chemin non autorisé"})
                return

            if not os.path.exists(target):
                os.makedirs(target, exist_ok=True)

            if not os.path.isdir(target):
                self._send_json(400, {"ok": False, "error": "Ce chemin n'est pas un dossier"})
                return

            entries = []
            try:
                names = sorted(os.listdir(target), key=lambda s: s.lower())
                for name in names:
                    full_path = os.path.join(target, name)
                    is_dir = os.path.isdir(full_path)
                    entries.append({
                        "name": name,
                        "type": "dir" if is_dir else "file",
                        "path": full_path,
                        "ext": "" if is_dir else detect_ext(name),
                    })
            except Exception as exc:
                self._send_json(500, {"ok": False, "error": str(exc)})
                return

            self._send_json(200, {"ok": True, "path": target, "items": entries})
            return

        self._send_json(404, {"ok": False, "error": "Route introuvable"})

    def do_POST(self):
        parsed = urlparse(self.path)
        try:
            data = self._read_json_body()
        except Exception:
            self._send_json(400, {"ok": False, "error": "JSON invalide"})
            return

        if parsed.path == "/api/mkdir":
            parent = safe_resolve(data.get("parent", ""))
            name = (data.get("name") or "").strip()
            if not parent or not name or "/" in name or "\\" in name:
                self._send_json(400, {"ok": False, "error": "Nom ou dossier invalide"})
                return
            dest = os.path.join(parent, name)
            if not is_allowed_path(dest):
                self._send_json(403, {"ok": False, "error": "Chemin non autorisé"})
                return
            os.makedirs(dest, exist_ok=True)
            self._send_json(200, {"ok": True, "path": dest})
            return

        if parsed.path == "/api/touch":
            parent = safe_resolve(data.get("parent", ""))
            name = (data.get("name") or "").strip()
            if not parent or not name or "/" in name or "\\" in name:
                self._send_json(400, {"ok": False, "error": "Nom ou fichier invalide"})
                return
            dest = os.path.join(parent, name)
            if not is_allowed_path(dest):
                self._send_json(403, {"ok": False, "error": "Chemin non autorisé"})
                return
            os.makedirs(parent, exist_ok=True)
            if not os.path.exists(dest):
                with open(dest, "w", encoding="utf-8") as f:
                    f.write("")
            self._send_json(200, {"ok": True, "path": dest})
            return

        if parsed.path == "/api/rename":
            old_path = safe_resolve(data.get("path", ""))
            new_name = (data.get("newName") or "").strip()
            if not old_path or not new_name or "/" in new_name or "\\" in new_name:
                self._send_json(400, {"ok": False, "error": "Paramètres invalides"})
                return
            if not os.path.exists(old_path):
                self._send_json(404, {"ok": False, "error": "Élément introuvable"})
                return
            new_path = os.path.join(os.path.dirname(old_path), new_name)
            if not is_allowed_path(new_path):
                self._send_json(403, {"ok": False, "error": "Chemin non autorisé"})
                return
            os.rename(old_path, new_path)
            self._send_json(200, {"ok": True, "path": new_path})
            return

        if parsed.path == "/api/delete":
            paths = data.get("paths") or []
            if not isinstance(paths, list) or not paths:
                self._send_json(400, {"ok": False, "error": "Aucun chemin fourni"})
                return
            for p in paths:
                target = safe_resolve(p)
                if not target or not os.path.exists(target):
                    continue
                # Protège la racine elle-même
                if target in ALLOWED_ROOTS:
                    continue
                if os.path.isdir(target):
                    shutil.rmtree(target)
                else:
                    os.remove(target)
            self._send_json(200, {"ok": True})
            return

        if parsed.path == "/api/transfer":
            src_paths = data.get("paths") or []
            dest_dir = safe_resolve(data.get("destDir", ""))
            move = bool(data.get("move", False))
            if not dest_dir or not isinstance(src_paths, list):
                self._send_json(400, {"ok": False, "error": "Paramètres de transfert invalides"})
                return
            os.makedirs(dest_dir, exist_ok=True)
            for raw_src in src_paths:
                src = safe_resolve(raw_src)
                if not src or not os.path.exists(src):
                    continue
                base_name = os.path.basename(src)
                target = os.path.join(dest_dir, base_name)
                if not is_allowed_path(target) or os.path.realpath(src) == os.path.realpath(target):
                    continue
                if move:
                    shutil.move(src, target)
                else:
                    if os.path.isdir(src):
                        shutil.copytree(src, target, dirs_exist_ok=True)
                    else:
                        shutil.copy2(src, target)
            self._send_json(200, {"ok": True})
            return

        self._send_json(404, {"ok": False, "error": "Route introuvable"})


def main():
    for root in ALLOWED_ROOTS:
        os.makedirs(root, exist_ok=True)
    server = ThreadingHTTPServer((HOST, PORT), GeniFSHandler)
    print(f"GeniOS FS API écoute sur http://{HOST}:{PORT}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
