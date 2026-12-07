"""Plays the companion's AI against the game's AI loop endpoint, for the manual cases in docs/manualTest_aiLoopOrders.md.

It calls the tools an AI app calls (loop contract, section 1), over MCP's Streamable HTTP transport, on 127.0.0.1 only:
it waits for the next event, prints it, sends one order for it, and prints what the game answered. It stands in for the
AI app until S0.2.7 plays the same cases with the real one: the steps are the same, only the caller changes.

    python play_the_ai.py <word> [--kind wood|crops] [--count N] [--model NAME] [--port PORT] [--event ID]
    python play_the_ai.py --wait [--port PORT]
    python play_the_ai.py --status [--port PORT]

<word> is the order to send: follow, hold, gather, resume or NO_CHANGE, or any other word, which the game refuses.
--event sends the order for that event id without waiting first. --wait only waits and prints the event; it is how an
AI attaches (loop contract, section 4). --wait with --event is refused before anything is sent: --wait sends no order. The port is the game's ai-loop.port, 25580 by default.

Waiting asks again after each "nothing yet", up to 20 wait calls (about 15 minutes at the game's 45-second timer). If
none brings an event, the script prints that it timed out and exits with status 1, having sent no order. A wait the
game ends ("session_ended": the companion ended) or replaces (a newer wait call took its place) is printed as the game
answered it, and the script exits with status 0, sending no order.

Python 3 standard library only. The host is fixed: no argument, setting or environment variable can point it anywhere
but 127.0.0.1, and no proxy is used (http.client reads none).
"""

import argparse
import http.client
import json
import sys

HOST = "127.0.0.1"
PATH = "/mcp"
DEFAULT_PORT = 25580
PROTOCOL_REVISION = "2025-11-25"
# The game's wait timer is 45 seconds at most (contract, section 8); an app's tool timeout is 90.
CALL_TIMEOUT_SECONDS = 90
# One wait call answers "nothing yet" after the wait timer; the script asks again this many times before it gives up.
MOST_WAITS = 20


def port_number(text):
    """A port from 1024 to 65535, the range ai-loop.port accepts."""
    port = int(text)
    if not 1024 <= port <= 65535:
        raise argparse.ArgumentTypeError(f"{text} is not a port from 1024 to 65535")
    return port


def rpc(port, method, params=None, request_id=1):
    """One JSON-RPC request to the endpoint on 127.0.0.1, as an app sends it. Returns the parsed reply, or None for 202."""
    body = {"jsonrpc": "2.0", "id": request_id, "method": method}
    if params is not None:
        body["params"] = params
    connection = http.client.HTTPConnection(HOST, port, timeout=CALL_TIMEOUT_SECONDS)
    try:
        connection.request("POST", PATH, body=json.dumps(body).encode("utf-8"),
                           headers={"Content-Type": "application/json", "Accept": "application/json, text/event-stream"})
        response = connection.getresponse()
        text = response.read().decode("utf-8")
    finally:
        connection.close()
    if response.status == 202:
        return None
    if response.status != 200:
        raise RuntimeError(f"HTTP {response.status}: {text}")
    return json.loads(text)


def call_tool(port, tool, arguments):
    """A tools/call, and the JSON object the tool answered with (contract, section 1: one object in the result's text)."""
    reply = rpc(port, "tools/call", {"name": tool, "arguments": arguments})
    if "error" in reply:
        raise RuntimeError(f"{tool}: {reply['error']}")
    return json.loads(reply["result"]["content"][0]["text"])


def connect(port):
    """initialize, as an app does when it connects its tool server. It does not attach: the first wait call does."""
    rpc(port, "initialize", {"protocolVersion": PROTOCOL_REVISION, "capabilities": {},
                             "clientInfo": {"name": "play_the_ai", "version": "1"}})


def show(label, answer):
    print(f"{label}:")
    print(json.dumps(answer, indent=2, ensure_ascii=False))
    sys.stdout.flush()


class TimedOut(Exception):
    """No wait call brought an event, in all the calls the script makes."""


def next_event(port):
    """
    Waits until an event comes, printing each answer that is not one. None if the game ended or replaced the wait.
    Raises TimedOut if MOST_WAITS calls brought none.
    """
    for _ in range(MOST_WAITS):
        answer = call_tool(port, "wait_for_event", {})
        show("wait_for_event answered", answer)
        if "event" in answer:
            return answer["event"]
        if answer.get("session_ended") or answer.get("replaced"):
            return None
    raise TimedOut()


def order_arguments(args, event_id):
    arguments = {"event_id": event_id, "word": args.word}
    if args.kind is not None:
        arguments["kind"] = args.kind
    if args.count is not None:
        arguments["count"] = args.count
    if args.model is not None:
        arguments["model"] = args.model
    return arguments


def main(argv=None):
    parser = argparse.ArgumentParser(description="Plays the AI against the game's loop endpoint on 127.0.0.1.")
    parser.add_argument("word", nargs="?", help="the order word to send")
    parser.add_argument("--kind", help="for gather: wood or crops")
    parser.add_argument("--count", type=int, help="for gather: how many")
    parser.add_argument("--model", default="play_the_ai", help="the model field the order carries")
    parser.add_argument("--event", help="send the order for this event id, without waiting")
    parser.add_argument("--port", type=port_number, default=DEFAULT_PORT, help="the game's ai-loop.port")
    parser.add_argument("--wait", action="store_true", help="only wait for the next event and print it")
    parser.add_argument("--status", action="store_true", help="only print get_status")
    args = parser.parse_args(argv)
    if not (args.word or args.wait or args.status):
        parser.error("give an order word, --wait or --status")
    if args.wait and args.event is not None:
        parser.error("--wait only waits and sends no order, so it cannot be given with --event")

    connect(args.port)
    if args.status:
        show("get_status answered", call_tool(args.port, "get_status", {}))
        return 0
    event_id = args.event
    if event_id is None:
        try:
            event = next_event(args.port)
        except TimedOut:
            print(f"Timed out: no event came in {MOST_WAITS} wait calls. No order was sent.")
            sys.stdout.flush()
            return 1
        if event is None or args.wait:
            return 0
        event_id = event["event_id"]
    arguments = order_arguments(args, event_id)
    show("give_order sent", arguments)
    show("give_order answered", call_tool(args.port, "give_order", arguments))
    return 0


if __name__ == "__main__":
    sys.exit(main())
