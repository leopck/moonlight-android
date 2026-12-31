#!/usr/bin/env python3
"""Paired-host protocol fixture. Keys are ephemeral and live only in a temp dir."""

import argparse
import ctypes
import http.server
import pathlib
import ssl
import socketserver
import struct
import subprocess
import tempfile
import threading
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[2]
CLIP_CODEC = ROOT / "app/src/main/jni/moonlight-core/moonlight-common-c/src"
TEXT = b"A\x00\r\x00\n\x00\x00\x00"
SNAPSHOT = (struct.pack("<4sHHIIQQ", b"PCBB", 1, 1, 32, 1, 56, 0) +
            struct.pack("<IIQ", 1, 0, len(TEXT)) + TEXT)
DISPLAY_XML = """<root status_code="200"><Display>
<Name>\\\\.\\DISPLAY2</Name><Active>1</Active><FriendlyName>Studio</FriendlyName>
<X>-1920</X><Y>0</Y><Width>1920</Width><Height>1080</Height><Primary>0</Primary>
</Display></root>"""
PINNED_XML = """<root><gamesession>1</gamesession><ProductivityDisplay>
<Name>\\\\.\\DISPLAY2</Name><X>-1920</X><Y>0</Y><Width>1920</Width><Height>1080</Height>
<DesktopX>-1920</DesktopX><DesktopY>0</DesktopY><DesktopWidth>3840</DesktopWidth>
<DesktopHeight>1080</DesktopHeight></ProductivityDisplay></root>"""


class ThreadingHost(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True


class Handler(http.server.BaseHTTPRequestHandler):
    displaylist_calls = 0

    def do_GET(self):  # noqa: N802 - stdlib callback name
        parsed = urllib.parse.urlsplit(self.path)
        query = urllib.parse.parse_qs(parsed.query, keep_blank_values=True)
        if parsed.path == "/serverinfo":
            self.reply(200, "<root><PairStatus>1</PairStatus><appversion>7.1.0.0</appversion>"
                            "<hostname>fixture</hostname><currentgame>0</currentgame></root>")
        elif parsed.path in ("/launch", "/resume"):
            if "display" not in query:
                self.reply(400, "display must be present, including display=")
                return
            if query["display"][0] == "Missing":
                self.reply(404, "no such display")
                return
            self.server.selected_displays.append(query["display"][0])
            self.reply(200, PINNED_XML)
        elif parsed.path == "/displaylist":
            type(self).displaylist_calls += 1
            if type(self).displaylist_calls <= 2:
                self.reply(503, "capture restarting")
            else:
                self.reply(200, DISPLAY_XML)
        elif parsed.path == "/clipboard-fixture":
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Content-Length", str(len(SNAPSHOT)))
            self.end_headers()
            self.wfile.write(SNAPSHOT)
        else:
            self.reply(404, "not found")

    def reply(self, status, text):
        data = text.encode()
        self.send_response(status)
        self.send_header("Content-Type", "text/xml")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, fmt, *args):
        # Do not print monitor selectors or other request contents.
        pass


def make_server(cert, key, port):
    server = ThreadingHost(("127.0.0.1", port), Handler)
    server.selected_displays = []
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(cert, key)
    server.socket = context.wrap_socket(server.socket, server_side=True)
    return server


def get(base, path, expected=200):
    try:
        with urllib.request.urlopen(base + path, context=ssl._create_unverified_context()) as response:
            assert response.status == expected, (path, response.status)
            return response.read()
    except urllib.error.HTTPError as error:
        assert error.code == expected, (path, error.code)
        return error.read()


def validate_clipboard_with_native_codec(data):
    with tempfile.TemporaryDirectory(prefix="seconddesk-codec-") as temp:
        library_path = pathlib.Path(temp) / "clipboard.so"
        subprocess.run(["cc", "-shared", "-fPIC", "-std=c99", "-I", str(CLIP_CODEC),
                        str(CLIP_CODEC / "ClipboardSnapshot.c"), "-o", str(library_path)], check=True)
        library = ctypes.CDLL(str(library_path))

        class Item(ctypes.Structure):
            _fields_ = [("kind", ctypes.c_uint32), ("data", ctypes.c_void_p),
                        ("size", ctypes.c_size_t)]

        items = (Item * 9)()
        payload = ctypes.create_string_buffer(data)
        count = library.LiClipboardParseSnapshot(payload, len(data), items)
        assert count == 1, count
        assert items[0].kind == 1
        assert items[0].size == len(TEXT)
        assert ctypes.string_at(items[0].data, items[0].size) == TEXT


def self_test():
    Handler.displaylist_calls = 0
    with tempfile.TemporaryDirectory(prefix="seconddesk-fake-host-") as temp:
        cert = pathlib.Path(temp) / "cert.pem"
        key = pathlib.Path(temp) / "key.pem"
        subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
                        "-keyout", str(key), "-out", str(cert), "-days", "1",
                        "-subj", "/CN=productivity-test.invalid"], check=True,
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        server = make_server(cert, key, 0)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            base = "https://127.0.0.1:%d" % server.server_port
            get(base, "/serverinfo")
            get(base, "/launch?appid=1&display=")
            get(base, "/resume?display=Missing", expected=404)
            selected = "\\\\.\\DISPLAY2"
            get(base, "/resume?display=" + urllib.parse.quote(selected, safe=""))
            assert server.selected_displays == ["", selected], server.selected_displays
            assert get(base, "/displaylist", expected=503)
            assert get(base, "/displaylist", expected=503)
            assert get(base, "/displaylist").startswith(b"<root")
            clipboard = get(base, "/clipboard-fixture")
            assert clipboard == SNAPSHOT
            validate_clipboard_with_native_codec(clipboard)
            print("fake host: display=, displaylist 503 retry, 404, native clipboard bytes: PASS")
        finally:
            server.shutdown()
            server.server_close()
            thread.join()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--port", type=int, default=47989)
    args = parser.parse_args()
    if args.self_test:
        self_test()
        return
    with tempfile.TemporaryDirectory(prefix="seconddesk-fake-host-") as temp:
        cert = pathlib.Path(temp) / "cert.pem"
        key = pathlib.Path(temp) / "key.pem"
        subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
                        "-keyout", str(key), "-out", str(cert), "-days", "1",
                        "-subj", "/CN=productivity-test.invalid"], check=True)
        server = make_server(cert, key, args.port)
        print("Serving fake host on 127.0.0.1:%d" % server.server_port, flush=True)
        server.serve_forever()


if __name__ == "__main__":
    main()
