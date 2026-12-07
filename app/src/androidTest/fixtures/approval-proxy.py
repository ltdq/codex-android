#!/usr/bin/env python3
"""Small app-server peer for the notification round-trip test, carried over SSH stdio."""
import base64
import hashlib
import json
import struct
import sys

if sys.argv[1:] == ["--version"]:
    print("codex-cli fixture")
    sys.exit(0)
if sys.argv[1:] == ["app-server", "daemon", "start"]:
    sys.exit(0)
if sys.argv[1:] != ["app-server", "proxy"]:
    sys.exit(1)

source, sink = sys.stdin.buffer, sys.stdout.buffer
headers = {}
for line in source:
    if line == b"\r\n":
        break
    if b":" in line:
        key, value = line.split(b":", 1)
        headers[key.lower()] = value.strip()
salt = b"258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
accept = base64.b64encode(hashlib.sha1(headers[b"sec-websocket-key"] + salt).digest())
sink.write(b"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + accept + b"\r\n\r\n")
sink.flush()


def frame(opcode, payload):
    size = len(payload)
    length = bytes([size]) if size < 126 else b"\x7e" + struct.pack("!H", size)
    sink.write(bytes([0x80 | opcode]) + length + payload)
    sink.flush()


def send(message):
    frame(1, json.dumps(message).encode())


def read_message():
    while True:
        header = source.read(2)
        if len(header) != 2:
            sys.exit(0)
        opcode, size = header[0] & 15, header[1] & 127
        if size >= 126:
            size = int.from_bytes(source.read(2 if size == 126 else 8), "big")
        mask = source.read(4)
        payload = bytes(b ^ mask[i % 4] for i, b in enumerate(source.read(size)))
        if opcode == 8:
            sys.exit(0)
        if opcode == 9:
            frame(10, payload)
        if opcode == 1:
            return json.loads(payload)


results = {
    "initialize": {"userAgent": "notification-fixture"},
    "account/read": {"requiresOpenaiAuth": False, "account": None},
    "model/list": {"data": []},
    "thread/loaded/list": {"data": ["existing-worker", "existing-question"]},
    "thread/list": {"data": []},
}
requests = {
    "question": {"method": "item/tool/requestUserInput", "params": {"threadId": "question-thread", "questions": [
        {"id": "mode", "header": "Mode", "question": "Select a mode", "options": [{"label": "Preview", "description": "Preview the change"}]}
    ]}},
    "approval": {"method": "item/commandExecution/requestApproval", "params": {
        "threadId": "approval-thread", "command": "fixture command", "availableDecisions": ["accept", "decline"]
    }},
}
expected = {"question": {"answers": {"mode": {"answers": ["Preview"]}}}, "approval": {"decision": "decline"}}
while True:
    msg = read_message()
    if "id" not in msg:
        continue
    if "method" in msg:
        if msg["method"] == "thread/read":
            thread = msg["params"]["threadId"]
            flags = ["waitingOnUserInput"] if thread == "existing-question" else []
            result = {"thread": {"id": thread, "status": {"type": "active", "activeFlags": flags}}}
        else:
            result = results[msg["method"]]
        send({"id": msg["id"], "result": result})
        if msg["method"] == "thread/list":
            send({"method": "thread/status/changed", "params": {"threadId": "new-worker", "status": {"type": "active", "activeFlags": []}}})
            for request_id, request in requests.items():
                send({"id": request_id, **request})
    else:
        # Only acknowledge the exact response that the server expects for this request ID.
        assert msg == {"id": msg["id"], "result": expected.pop(msg["id"])}, msg
        if not expected:
            send({"method": "thread/status/changed", "params": {"threadId": "new-worker", "status": {"type": "idle"}}})
            send({"method": "thread/closed", "params": {"threadId": "existing-question"}})
            send({"method": "thread/started", "params": {"thread": {"id": "round-trip-ok", "cwd": "/fixture", "name": "Both replies verified"}}})
