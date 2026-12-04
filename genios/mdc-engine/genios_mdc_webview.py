#!/usr/bin/python3
"""Launch a Web-based .MDC application in its own WebKitGTK window."""
import os
import sys
from pathlib import Path

sys.path.insert(0, "/usr/local/bin")
import genios_mdc as engine


def main():
    if len(sys.argv) != 2:
        print("Usage: genios_mdc_webview.py application.MDC", file=sys.stderr)
        return 2
    archive = os.path.realpath(sys.argv[1])
    if not os.path.isfile(archive) or not archive.lower().endswith(".mdc"):
        print("Archive .MDC introuvable", file=sys.stderr)
        return 2

    engine.ensure_dirs()
    name = engine.clean_app_name(os.path.basename(archive))
    extract_dir = os.path.join(engine.CACHE_DIR, name)
    try:
        engine.safe_extract(archive, extract_dir)
        entry = engine.find_entrypoint(extract_dir)
        if not entry:
            print("Aucun point d'entrée trouvé dans le paquet .MDC", file=sys.stderr)
            return 2
        engine.prepare_app_permissions(extract_dir)
    except Exception as exc:
        print("Paquet .MDC invalide :", exc, file=sys.stderr)
        return 2

    if not entry.lower().endswith((".html", ".htm")):
        return engine.run_mdc(archive)

    os.environ.setdefault("GDK_BACKEND", "x11")
    import gi
    gi.require_version("Gtk", "3.0")
    gi.require_version("WebKit2", "4.1")
    from gi.repository import Gtk, WebKit2

    window = Gtk.Window(title=name)
    window.set_default_size(960, 680)
    window.set_position(Gtk.WindowPosition.CENTER)
    view = WebKit2.WebView()
    settings = view.get_settings()
    settings.set_enable_javascript(True)
    settings.set_enable_webgl(True)
    settings.set_enable_media(True)
    settings.set_enable_webaudio(True)
    view.load_uri(Path(entry).resolve().as_uri())
    window.add(view)
    window.connect("destroy", Gtk.main_quit)
    window.show_all()
    Gtk.main()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
