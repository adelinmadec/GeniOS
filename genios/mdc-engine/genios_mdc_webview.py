#!/usr/bin/python3
"""Open an HTML .MDC package without extracting its resources to disk."""
import json
import mimetypes
import os
import sys
import threading
import zipfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import PurePosixPath
from urllib.parse import quote, unquote, urlsplit

sys.path.insert(0, "/usr/local/bin")
import genios_mdc as engine


def get_entrypoint(archive):
    names = {item.filename for item in archive.infolist() if not item.is_dir()}
    if "manifest.json" in names:
        try:
            manifest = json.loads(archive.read("manifest.json").decode("utf-8"))
            entry = manifest.get("entrypoint", "")
            if isinstance(entry, str) and entry:
                clean = PurePosixPath(entry)
                if not clean.is_absolute() and all(part not in ("", ".", "..") for part in clean.parts):
                    candidate = clean.as_posix()
                    if candidate in names:
                        return candidate
        except (ValueError, UnicodeError, AttributeError):
            pass
    for candidate in ("run.sh", "main.sh", "start.sh", "main.py", "app.py", "index.html"):
        matches = sorted(name for name in names if PurePosixPath(name).name == candidate)
        if matches:
            return matches[0]
    return None


def make_handler(archive, entrypoint):
    class MDCHandler(BaseHTTPRequestHandler):
        def log_message(self, fmt, *args):
            print("MDC Web:", fmt % args)

        def do_GET(self):
            requested = unquote(urlsplit(self.path).path).lstrip("/")
            if not requested:
                requested = entrypoint
            if requested.endswith("/"):
                requested += "index.html"
            clean = PurePosixPath(requested)
            if clean.is_absolute() or any(part in ("", ".", "..") for part in clean.parts):
                self.send_error(400, "Invalid resource path")
                return
            member = clean.as_posix()
            if member not in archive.namelist():
                self.send_error(404, "Resource not found in .MDC")
                return
            try:
                info = archive.getinfo(member)
                payload = archive.read(member)
            except (KeyError, OSError, zipfile.BadZipFile):
                self.send_error(404, "Resource unavailable")
                return
            content_type = mimetypes.guess_type(member)[0] or "application/octet-stream"
            self.send_response(200)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(payload)))
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(payload)

    return MDCHandler


def main():
    if len(sys.argv) != 2:
        print("Usage: genios_mdc_webview.py application.MDC", file=sys.stderr)
        return 2
    archive_path = os.path.realpath(sys.argv[1])
    if not os.path.isfile(archive_path) or not archive_path.lower().endswith(".mdc"):
        print("Archive .MDC introuvable", file=sys.stderr)
        return 2

    try:
        engine.validate_archive(archive_path)
        archive = zipfile.ZipFile(archive_path, "r")
        entrypoint = get_entrypoint(archive)
        if not entrypoint:
            print("Aucun point d'entrée trouvé dans le paquet .MDC", file=sys.stderr)
            archive.close()
            return 2
        if not entrypoint.lower().endswith((".html", ".htm")):
            archive.close()
            return engine.run_mdc(archive_path)
    except Exception as exc:
        print("Paquet .MDC invalide :", exc, file=sys.stderr)
        return 2

    os.environ.setdefault("GDK_BACKEND", "x11")
    try:
        import gi
        gi.require_version("Gtk", "3.0")
        gi.require_version("WebKit2", "4.1")
        from gi.repository import Gtk, WebKit2
    except Exception as exc:
        archive.close()
        print("Runtime WebKit indisponible :", exc, file=sys.stderr)
        return 3

    server = ThreadingHTTPServer(("127.0.0.1", 0), make_handler(archive, entrypoint))
    server.daemon_threads = True
    server_thread = threading.Thread(target=server.serve_forever, daemon=True)
    server_thread.start()

    name = os.path.basename(archive_path)
    window = Gtk.Window(title=name)
    window.set_default_size(960, 680)
    window.set_position(Gtk.WindowPosition.CENTER)
    view = WebKit2.WebView()
    settings = view.get_settings()
    settings.set_enable_javascript(True)
    settings.set_enable_webgl(True)
    settings.set_enable_media(True)
    settings.set_enable_webaudio(True)
    resource = quote(entrypoint, safe="/")
    view.load_uri("http://127.0.0.1:%d/%s" % (server.server_port, resource))
    window.add(view)

    def close_window(_window):
        threading.Thread(target=server.shutdown, daemon=True).start()
        Gtk.main_quit()

    window.connect("destroy", close_window)
    window.show_all()
    try:
        Gtk.main()
    finally:
        server.server_close()
        archive.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
