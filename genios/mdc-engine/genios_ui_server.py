#!/usr/bin/env python3
import functools
import os
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

HOST = "127.0.0.1"
PORT = int(os.environ.get("GENIOS_UI_PORT", "8081"))
UI_DIR = os.environ.get("GENIOS_UI_DIR", "/opt/genios/System/UI")


class GeniUIHandler(SimpleHTTPRequestHandler):
    def log_message(self, format, *args):
        pass

    def end_headers(self):
        self.send_header("Cache-Control", "no-store")
        super().end_headers()


def main():
    os.makedirs(UI_DIR, exist_ok=True)
    handler = functools.partial(GeniUIHandler, directory=UI_DIR)
    server = ThreadingHTTPServer((HOST, PORT), handler)
    print(f"GeniOS UI Server actif sur http://{HOST}:{PORT}/geni.html")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
