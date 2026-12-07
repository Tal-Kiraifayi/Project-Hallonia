"""A throwaway MCP tool server for one question: does an AI app accept a plain http tool server on a loopback address?

It is not the product's endpoint. It speaks just enough of the MCP Streamable HTTP transport (one POST endpoint,
JSON answers, no event stream) to be listed and called, and it writes one log line per request so a trial can show
what the app sent. Python 3 standard library only.

    python trial_server.py --host 127.0.0.1 --port 25610 --log trial-requests.log

Two tools: `trial_ping` answers at once; `trial_wait` answers "nothing yet" after the seconds it is given (at most 120),
to try the app's time limits on a long call.
"""

import argparse
import json
import socket
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

SERVER_INFO = {"name": "loop-trial", "version": "0.1"}
DEFAULT_PROTOCOL = "2025-06-18"
LONGEST_WAIT_SECONDS = 120
LOOPBACK_HOSTS = {"localhost", "127.0.0.1", "::1"}
# Header values worth recording: none of them can hold a secret. Any other header is recorded by name only.
RECORDED_HEADERS = ("Host", "Origin", "Accept", "Content-Type", "MCP-Protocol-Version", "Mcp-Session-Id", "User-Agent")

TOOLS = [
    {
        "name": "trial_ping",
        "description": "Answers pong at once, with the server's time. Use it to check that the tool server can be called.",
        "inputSchema": {"type": "object", "properties": {}, "additionalProperties": False},
    },
    {
        "name": "trial_wait",
        "description": "Waits the given number of seconds, then answers 'nothing yet'.",
        "inputSchema": {
            "type": "object",
            "properties": {"seconds": {"type": "integer", "minimum": 0, "maximum": LONGEST_WAIT_SECONDS}},
            "required": ["seconds"],
            "additionalProperties": False,
        },
    },
]

log_lock = threading.Lock()


def origin_is_allowed(origin):
    """No Origin header (a program, not a browser page) or an Origin on a loopback host. Anything else is refused."""
    if origin is None:
        return True
    return (urlsplit(origin).hostname or "") in LOOPBACK_HOSTS


def text_result(text):
    return {"content": [{"type": "text", "text": text}], "isError": False}


def call_tool(name, arguments):
    if name == "trial_ping":
        return text_result("pong " + time.strftime("%H:%M:%S"))
    if name == "trial_wait":
        seconds = arguments.get("seconds")
        if not isinstance(seconds, int) or not 0 <= seconds <= LONGEST_WAIT_SECONDS:
            return {"content": [{"type": "text", "text": "seconds must be a whole number from 0 to 120"}], "isError": True}
        time.sleep(seconds)
        return text_result("nothing yet after %d seconds" % seconds)
    return None


def answer(message):
    """The JSON-RPC answer to one message, or None for a notification."""
    method = message.get("method")
    if "id" not in message:
        return None
    reply = {"jsonrpc": "2.0", "id": message["id"]}
    params = message.get("params") or {}
    if method == "initialize":
        reply["result"] = {
            "protocolVersion": params.get("protocolVersion", DEFAULT_PROTOCOL),
            "capabilities": {"tools": {"listChanged": False}},
            "serverInfo": SERVER_INFO,
        }
    elif method == "ping":
        reply["result"] = {}
    elif method == "tools/list":
        reply["result"] = {"tools": TOOLS}
    elif method == "tools/call":
        result = call_tool(params.get("name"), params.get("arguments") or {})
        if result is None:
            reply["error"] = {"code": -32602, "message": "unknown tool"}
        else:
            reply["result"] = result
    else:
        reply["error"] = {"code": -32601, "message": "method not found"}
    return reply


class Handler(BaseHTTPRequestHandler):
    log_path = None

    def record(self, status, rpc_methods):
        headers = {name: self.headers.get(name) for name in RECORDED_HEADERS if self.headers.get(name) is not None}
        recorded = {name.lower() for name in RECORDED_HEADERS}
        others = sorted({name.lower() for name in self.headers.keys()} - recorded)
        line = {
            "time": time.strftime("%Y-%m-%dT%H:%M:%S"),
            "client": self.client_address[0],
            "request": "%s %s" % (self.command, self.path),
            "rpc": rpc_methods,
            "status": status,
            "headers": headers,
            "other_header_names": others,
        }
        with log_lock:
            with open(self.log_path, "a", encoding="utf-8") as log:
                log.write(json.dumps(line) + "\n")

    def send_json(self, status, body):
        data = json.dumps(body).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def refuse(self, status, rpc_methods=None):
        self.record(status, rpc_methods or [])
        self.send_response(status)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_POST(self):
        if self.path.rstrip("/") != "/mcp":
            return self.refuse(404)
        if not origin_is_allowed(self.headers.get("Origin")):
            return self.refuse(403)
        length = int(self.headers.get("Content-Length") or 0)
        try:
            payload = json.loads(self.rfile.read(length) or b"null")
        except ValueError:
            return self.refuse(400)
        messages = payload if isinstance(payload, list) else [payload]
        methods = [m.get("method") for m in messages if isinstance(m, dict)]
        replies = [r for r in (answer(m) for m in messages if isinstance(m, dict)) if r is not None]
        if not replies:
            return self.refuse(202, methods)
        self.record(200, methods)
        self.send_json(200, replies if isinstance(payload, list) else replies[0])

    def do_GET(self):
        # No event stream is offered: the transport allows a server to answer 405 here.
        self.refuse(405)

    def do_DELETE(self):
        self.refuse(405)

    def log_message(self, format, *args):  # the request log above replaces the default stderr lines
        pass


class DualStackServer(ThreadingHTTPServer):
    daemon_threads = True


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=25610)
    parser.add_argument("--log", default="trial-requests.log")
    options = parser.parse_args()
    Handler.log_path = options.log
    if ":" in options.host:
        DualStackServer.address_family = socket.AF_INET6
    server = DualStackServer((options.host, options.port), Handler)
    print("loop-trial listening on %s port %d" % (options.host, options.port), flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
