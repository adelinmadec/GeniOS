#!/usr/bin/env python3
"""Loopback-only HTTP server for the GeniOS desktop and extracted MDC assets."""
import json
import os
import posixpath
import urllib.parse
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

HOST = os.environ.get("GENIOS_UI_HOST", "127.0.0.1")
PORT = int(os.environ.get("GENIOS_UI_PORT", "8081"))
UI_DIR = os.path.realpath(os.environ.get("GENIOS_UI_DIR", "/opt/genios/System/UI"))
APPS_DIR = os.path.realpath(os.environ.get("GENIOS_MDC_CACHE", "/opt/genios/Cache/MDC"))


class GeniUIHandler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=UI_DIR, **kwargs)

    def log_message(self, fmt, *args):
        pass

    def end_headers(self):
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "no-referrer")
        super().end_headers()

    def translate_path(self, path):
        parsed = urllib.parse.urlsplit(path)
        decoded = urllib.parse.unquote(parsed.path)
        if decoded == "/apps" or decoded.startswith("/apps/"):
            relative = posixpath.normpath(decoded[len("/apps"):]).lstrip("/")
            if relative in ("", "."):
                return APPS_DIR
            candidate = os.path.realpath(os.path.join(APPS_DIR, *relative.split("/")))
            if candidate == APPS_DIR or candidate.startswith(APPS_DIR + os.sep):
                return candidate
            return os.path.join(APPS_DIR, "__not_found__")
        return super().translate_path(path)

    def do_GET(self):
        if urllib.parse.urlsplit(self.path).path == "/healthz":
            body = json.dumps({"ok": True, "service": "GeniOS UI"}).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        super().do_GET()


def main():
    os.makedirs(UI_DIR, exist_ok=True)
    os.makedirs(APPS_DIR, exist_ok=True)
    server = ThreadingHTTPServer((HOST, PORT), GeniUIHandler)
    server.daemon_threads = True
    print(f"GeniOS UI disponible sur http://{HOST}:{PORT}/geni.html")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
