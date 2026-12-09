#!/usr/bin/python3
"""Open an HTML .MDC package without extracting its resources to disk."""
import mimetypes
import json
import os
import sys
import threading
import zipfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import PurePosixPath
from urllib.parse import quote, unquote, urlsplit

GPU_RUNTIME_PATH = os.environ.get("GENIOS_GPU_RUNTIME", "/usr/share/genios/genios-gpu-runtime.js")

sys.path.insert(0, "/usr/local/bin")
import genios_mdc as engine


def get_entrypoint(archive):
    names = {item.filename for item in archive.infolist() if not item.is_dir()}
    manifest = engine.read_archive_manifest(archive)
    candidate = engine.manifest_entrypoint(manifest)
    if candidate:
        if candidate in names:
            return candidate
        raise ValueError("Le point d'entrée déclaré dans le manifeste est absent du paquet.")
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
            request_path = unquote(urlsplit(self.path).path)
            if request_path == "/__genios/gpu-runtime.js":
                try:
                    with open(GPU_RUNTIME_PATH, "rb") as runtime_file:
                        payload = runtime_file.read()
                    self.send_response(200)
                    self.send_header("Content-Type", "application/javascript; charset=utf-8")
                    self.send_header("Content-Length", str(len(payload)))
                    self.send_header("Cache-Control", "no-store")
                    self.send_header("X-Content-Type-Options", "nosniff")
                    self.end_headers()
                    self.wfile.write(payload)
                except OSError:
                    self.send_error(503, "GeniOS GPU runtime unavailable")
                return
            if request_path == "/__genios/performance":
                try:
                    import genios_gpu
                    payload = json.dumps(genios_gpu.get_profile(), ensure_ascii=False).encode("utf-8")
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json; charset=utf-8")
                    self.send_header("Content-Length", str(len(payload)))
                    self.send_header("Cache-Control", "no-store")
                    self.send_header("Access-Control-Allow-Origin", "null")
                    self.end_headers()
                    self.wfile.write(payload)
                except Exception as exc:
                    self.send_error(503, "GPU profile unavailable: " + str(exc))
                return
            requested = request_path.lstrip("/")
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
            if member == entrypoint and content_type in ("text/html", "application/xhtml+xml"):
                bootstrap = """<script>
(function(){
  if(window.GeniOSPerformance)return;
  var current=null,listeners=[];
  function publish(profile){
    var next=JSON.stringify(profile);
    if(next===current)return;
    current=next;
    window.GeniOSPerformance.profile=profile;
    window.dispatchEvent(new CustomEvent('genios-performance-change',{detail:profile}));
    listeners.slice().forEach(function(fn){try{fn(profile);}catch(e){}});
  }
  window.GeniOSPerformance={
    profile:null,
    getProfile:function(){return this.profile;},
    onChange:function(fn){if(typeof fn==='function'){listeners.push(fn);if(this.profile)fn(this.profile);}
      return function(){listeners=listeners.filter(function(item){return item!==fn;});};}
  };
  function refresh(){fetch('/__genios/performance',{cache:'no-store'}).then(function(r){
    if(!r.ok)throw new Error('GPU profile unavailable');return r.json();
  }).then(publish).catch(function(){});}
  refresh();setInterval(refresh,3000);
})();
</script>"""
                try:
                    text = payload.decode("utf-8")
                    lower = text.lower()
                    marker = lower.find("<head")
                    runtime_script = '<script src="/__genios/gpu-runtime.js"></script>'
                    if marker >= 0:
                        end = text.find(">", marker)
                        if end >= 0:
                            text = text[:end + 1] + runtime_script + bootstrap + text[end + 1:]
                        else:
                            text = runtime_script + bootstrap + text
                    else:
                        text = runtime_script + bootstrap + text
                    payload = text.encode("utf-8")
                except UnicodeDecodeError:
                    pass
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
