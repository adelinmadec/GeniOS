#!/usr/bin/python3
"""GeniOS Nebula graphical shell: lightweight GTK3 + WebKitGTK host."""
import os
import signal
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("WebKit2", "4.1")
from gi.repository import Gtk, WebKit2

URL = os.environ.get("GENIOS_DESKTOP_URL", "http://127.0.0.1:8081/geni.html")

class Nebula(Gtk.Window):
    def __init__(self):
        super().__init__(title="GeniOS Nebula")
        self.set_default_size(1280, 800)
        self.set_position(Gtk.WindowPosition.CENTER)
        self.set_decorated(False)
        self.connect("destroy", Gtk.main_quit)
        settings = WebKit2.Settings()
        settings.set_enable_javascript(True)
        settings.set_enable_webgl(True)
        settings.set_enable_media(True)
        settings.set_enable_webaudio(True)
        settings.set_enable_page_cache(True)
        self.view = WebKit2.WebView()
        self.view.set_settings(settings)
        self.view.connect("load-failed", self.on_load_failed)
        self.view.connect("load-changed", self.on_load_changed)
        self.add(self.view)
        self.show_all()
        self.fullscreen()
        self.view.load_uri(URL)

    def on_load_changed(self, view, event):
        if event == WebKit2.LoadEvent.FINISHED:
            print("GENIOS_NEBULA_PAGE_LOADED:", view.get_uri(), flush=True)

    def on_load_failed(self, view, event, uri, error):
        print("GeniOS Nebula: chargement impossible:", uri, error, flush=True)
        return False

if __name__ == "__main__":
    signal.signal(signal.SIGINT, signal.SIG_DFL)
    Gtk.init([])
    Nebula()
    Gtk.main()
