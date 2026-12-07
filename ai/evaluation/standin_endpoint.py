"""Stub: the stand-in endpoint is not built yet. Every request is answered 501, so each test fails on what it checks."""

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


class SetError(ValueError):
    pass


def read_set(path):
    return {"version": None, "cases": []}


class _NotBuilt(BaseHTTPRequestHandler):
    def answer_501(self):
        self.send_response(501)
        self.send_header("Content-Length", "0")
        self.end_headers()

    do_GET = do_POST = do_DELETE = answer_501

    def log_message(self, format, *args):
        pass


class _NoSession:
    def has_open_wait(self):
        return False


def build_server(set_path, record_path, port=0, wait_seconds=45, session_seconds=0, run_label=None):
    server = ThreadingHTTPServer(("127.0.0.1", port), _NotBuilt)
    server.session = _NoSession()
    return server
