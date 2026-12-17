#!/usr/bin/env python3
"""GeniOS Browser — lightweight GTK 3 / WebKitGTK browser."""
import os
import sys
from urllib.parse import quote

import gi
gi.require_version("Gtk", "3.0")
gi.require_version("WebKit2", "4.1")
from gi.repository import Gtk, Gdk, GLib, WebKit2

HOME = os.path.expanduser("~")
DOWNLOADS = os.path.join(HOME, "Downloads")
os.makedirs(DOWNLOADS, exist_ok=True)
SEARCH_URL = "https://duckduckgo.com/?q="


def normalize_url(value):
    value = value.strip()
    if not value:
        return "https://duckduckgo.com"
    if "://" not in value and " " not in value and "." in value:
        value = "https://" + value
    if "://" not in value:
        return SEARCH_URL + quote(value)
    return value


class Browser(Gtk.Window):
    def __init__(self, smoke_test=False):
        super().__init__(title="Navigateur — GeniOS")
        self.set_default_size(1180, 760)
        self.set_position(Gtk.WindowPosition.CENTER)
        self.set_icon_name("web-browser")
        self.smoke_test = smoke_test

        root = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)
        self.add(root)

        header = Gtk.HeaderBar()
        header.set_show_close_button(True)
        header.props.title = "GeniOS Browser"
        header.props.subtitle = "Navigation Web"
        self.set_titlebar(header)

        self.back = self.button("go-previous", "Précédent", self.go_back)
        self.forward = self.button("go-next", "Suivant", self.go_forward)
        self.reload = self.button("view-refresh", "Actualiser", self.reload_page)
        self.home = self.button("go-home", "Accueil", self.go_home)
        for widget in (self.back, self.forward, self.reload, self.home):
            header.pack_start(widget)

        self.address = Gtk.Entry()
        self.address.set_placeholder_text("Saisir une adresse Web ou une recherche…")
        self.address.set_hexpand(True)
        self.address.connect("activate", self.navigate)
        header.pack_start(self.address)

        self.bookmark = self.button("emblem-favorite", "Ajouter aux favoris", self.add_bookmark)
        header.pack_end(self.bookmark)
        self.new_tab = self.button("list-add", "Nouvel onglet", self.add_tab)
        header.pack_end(self.new_tab)

        self.tabs = Gtk.Notebook()
        self.tabs.set_scrollable(True)
        self.tabs.connect("switch-page", self.on_switch_page)
        root.pack_start(self.tabs, True, True, 0)

        self.status = Gtk.Label(label="Prêt")
        self.status.set_xalign(0.0)
        self.status.set_margin_start(8)
        self.status.set_margin_end(8)
        self.status.set_margin_top(4)
        self.status.set_margin_bottom(4)
        root.pack_start(self.status, False, False, 0)

        self.context = WebKit2.WebContext.get_default()
        self.context.connect("download-started", self.on_download_started)
        self.add_tab("https://duckduckgo.com")
        self.connect("key-press-event", self.on_key_press)
        self.connect("destroy", Gtk.main_quit)

        if smoke_test:
            GLib.timeout_add_seconds(8, self.finish_smoke_test)

    def button(self, icon, tooltip, callback):
        button = Gtk.Button()
        button.set_relief(Gtk.ReliefStyle.NONE)
        button.set_image(Gtk.Image.new_from_icon_name(icon, Gtk.IconSize.BUTTON))
        button.set_tooltip_text(tooltip)
        button.connect("clicked", lambda *_: callback())
        return button

    def current_view(self):
        page = self.tabs.get_nth_page(self.tabs.get_current_page())
        return getattr(page, "webview", None) if page else None

    def add_tab(self, uri="https://duckduckgo.com"):
        page = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        view = WebKit2.WebView(web_context=self.context)
        page.webview = view
        view.set_hexpand(True)
        view.set_vexpand(True)
        view.connect("load-changed", self.on_load_changed)
        view.connect("load-failed", self.on_load_failed)
        view.connect("notify::title", self.on_title_changed)
        view.connect("notify::estimated-load-progress", self.on_progress)
        view.connect("decide-policy", self.on_policy)
        view.connect("create", self.on_create_webview)
        page.pack_start(view, True, True, 0)
        label = Gtk.Label(label="Nouvel onglet")
        index = self.tabs.append_page(page, label)
        self.tabs.set_current_page(index)
        view.load_uri(uri)
        view.grab_focus()
        return view

    def on_create_webview(self, _view, _navigation_action):
        return self.add_tab("about:blank")

    def on_policy(self, view, decision, decision_type):
        if decision_type == WebKit2.PolicyDecisionType.NEW_WINDOW_ACTION:
            decision.ignore()
            return True
        return False

    def navigate(self, *_):
        view = self.current_view()
        if view:
            uri = normalize_url(self.address.get_text())
            self.address.set_text(uri)
            view.load_uri(uri)

    def go_back(self):
        view = self.current_view()
        if view and view.can_go_back():
            view.go_back()

    def go_forward(self):
        view = self.current_view()
        if view and view.can_go_forward():
            view.go_forward()

    def reload_page(self):
        view = self.current_view()
        if view:
            view.reload()

    def go_home(self):
        view = self.current_view()
        if view:
            view.load_uri("https://duckduckgo.com")

    def add_bookmark(self):
        view = self.current_view()
        if not view:
            return
        uri = view.get_uri() or ""
        title = view.get_title() or uri
        path = os.path.join(HOME, ".genios-browser-bookmarks.txt")
        with open(path, "a", encoding="utf-8") as handle:
            handle.write(title.replace("\n", " ") + "\t" + uri + "\n")
        self.status.set_text("Favori enregistré : " + title)

    def on_load_changed(self, view, event):
        if event == WebKit2.LoadEvent.STARTED:
            self.status.set_text("Chargement…")
        elif event == WebKit2.LoadEvent.FINISHED:
            uri = view.get_uri() or ""
            if self.current_view() is view:
                self.address.set_text(uri)
            self.status.set_text(uri)
            if self.smoke_test and uri.startswith("data:text/html"):
                GLib.timeout_add(400, self.finish_smoke_test)

    def on_load_failed(self, _view, _event, uri, error):
        self.status.set_text("Échec du chargement : " + str(error))
        return False

    def on_title_changed(self, view, *_):
        page = view.get_parent()
        index = self.tabs.page_num(page)
        if index >= 0:
            title = view.get_title() or "Onglet"
            self.tabs.set_tab_label_text(page, title[:24])

    def on_progress(self, view, *_):
        if self.current_view() is view:
            self.status.set_text("Chargement : %d%%" % int(view.get_estimated_load_progress() * 100))

    def on_switch_page(self, _notebook, page, _page_num):
        view = getattr(page, "webview", None)
        if view:
            self.address.set_text(view.get_uri() or "")

    def on_download_started(self, _context, download):
        suggested = download.get_suggested_filename() or "Téléchargement"
        destination = os.path.join(DOWNLOADS, os.path.basename(suggested))
        stem, ext = os.path.splitext(destination)
        count = 1
        while os.path.exists(destination):
            destination = "%s (%d)%s" % (stem, count, ext)
            count += 1
        download.set_destination(GLib.filename_to_uri(destination))
        download.connect("finished", lambda *_: self.status.set_text("Téléchargé : " + os.path.basename(destination)))
        self.status.set_text("Téléchargement : " + suggested)

    def on_key_press(self, _widget, event):
        ctrl = bool(event.state & Gdk.ModifierType.CONTROL_MASK)
        if ctrl and event.keyval == Gdk.KEY_l:
            self.address.grab_focus()
            self.address.select_region(0, -1)
            return True
        if ctrl and event.keyval == Gdk.KEY_t:
            self.add_tab()
            return True
        if ctrl and event.keyval == Gdk.KEY_w:
            page = self.tabs.get_current_page()
            if self.tabs.get_n_pages() > 1:
                self.tabs.remove_page(page)
            else:
                self.destroy()
            return True
        if ctrl and event.keyval == Gdk.KEY_r:
            self.reload_page()
            return True
        if event.state & Gdk.ModifierType.ALT_MASK and event.keyval == Gdk.KEY_Left:
            self.go_back()
            return True
        if event.state & Gdk.ModifierType.ALT_MASK and event.keyval == Gdk.KEY_Right:
            self.go_forward()
            return True
        return False

    def finish_smoke_test(self):
        print("GENIOS_BROWSER_SMOKE_OK", flush=True)
        self.destroy()
        return False


if __name__ == "__main__":
    smoke = "--smoke-test" in sys.argv
    win = Browser(smoke_test=smoke)
    win.show_all()
    if smoke:
        view = win.current_view()
        view.load_uri("data:text/html,<html><title>GeniOS Browser Test</title><body>Browser ready</body></html>")
    Gtk.main()
