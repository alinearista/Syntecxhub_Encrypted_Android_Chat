"""Development-only, ciphertext-only relay. No external dependencies."""
from __future__ import annotations
import argparse
import base64
import binascii
import json
import re
import sqlite3
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

ROOM_PATH = re.compile(r"/rooms/([A-Za-z0-9_-]{16,64})/messages")
MAX_BODY = 32_768
PAGE_SIZE = 100


def initialize(db: Path) -> None:
    with sqlite3.connect(db) as con:
        con.execute("PRAGMA journal_mode=WAL")
        con.execute("""CREATE TABLE IF NOT EXISTS messages (
            sequence INTEGER PRIMARY KEY AUTOINCREMENT,
            room TEXT NOT NULL, id TEXT NOT NULL, nonce TEXT NOT NULL,
            ciphertext TEXT NOT NULL, UNIQUE(room,id)
        )""")
        con.execute("CREATE INDEX IF NOT EXISTS room_sequence ON messages(room,sequence)")


def validate_envelope(data: object) -> dict:
    if not isinstance(data, dict) or set(data) != {"id", "nonce", "ciphertext"}:
        raise ValueError("Expected id, nonce and ciphertext only.")
    if not all(isinstance(data[k], str) for k in data):
        raise ValueError("Envelope fields must be strings.")
    if str(uuid.UUID(data["id"])) != data["id"]:
        raise ValueError("Invalid message identifier.")
    try:
        nonce = base64.b64decode(data["nonce"], validate=True)
        cipher = base64.b64decode(data["ciphertext"], validate=True)
    except (ValueError, binascii.Error) as exc:
        raise ValueError("Invalid base64 envelope.") from exc
    if len(nonce) != 12 or not 16 <= len(cipher) <= 20_000:
        raise ValueError("Invalid envelope size.")
    return data


def make_server(host: str, port: int, db: Path) -> ThreadingHTTPServer:
    initialize(db)

    class Handler(BaseHTTPRequestHandler):
        # Suppress request logging (room codes and IP addresses are not logged).
        def log_message(self, *_args):
            pass

        def respond(self, status: int, value: dict):
            body = json.dumps(value, separators=(",", ":")).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            try:
                self.wfile.write(body)
            except (BrokenPipeError, ConnectionResetError):
                pass

        def do_GET(self):
            url = urlsplit(self.path)
            if url.path == "/health":
                return self.respond(200, {"ok": True})
            match = ROOM_PATH.fullmatch(url.path)
            if not match:
                return self.respond(404, {"error": "Not found"})
            try:
                values = parse_qs(url.query, strict_parsing=True) if url.query else {}
                if set(values) - {"after"} or len(values.get("after", ["0"])) != 1:
                    raise ValueError
                after = int(values.get("after", ["0"])[0])
                if not 0 <= after <= 2**63 - 1:
                    raise ValueError
            except ValueError:
                return self.respond(400, {"error": "Invalid cursor"})
            try:
                with sqlite3.connect(db, timeout=5) as con:
                    con.row_factory = sqlite3.Row
                    rows = con.execute(
                        "SELECT sequence,id,nonce,ciphertext FROM messages "
                        "WHERE room=? AND sequence>? ORDER BY sequence LIMIT ?",
                        (match.group(1), after, PAGE_SIZE),
                    ).fetchall()
                return self.respond(200, {"messages": [dict(row) for row in rows]})
            except sqlite3.Error:
                return self.respond(503, {"error": "Storage unavailable"})

        def do_POST(self):
            url = urlsplit(self.path)
            match = ROOM_PATH.fullmatch(url.path)
            if not match or url.query:
                return self.respond(404, {"error": "Not found"})
            if self.headers.get_content_type() != "application/json":
                return self.respond(415, {"error": "JSON required"})
            try:
                length = int(self.headers.get("Content-Length", "0"))
                if not 0 < length <= MAX_BODY:
                    return self.respond(413, {"error": "Invalid request length"})
                envelope = validate_envelope(json.loads(self.rfile.read(length)))
            except (ValueError, UnicodeError, TypeError):
                return self.respond(400, {"error": "Invalid encrypted envelope"})
            try:
                with sqlite3.connect(db, timeout=5) as con:
                    # Serialize writes and distinguish idempotent retries from conflicts.
                    con.execute("BEGIN IMMEDIATE")
                    existing = con.execute(
                        "SELECT sequence,nonce,ciphertext FROM messages WHERE room=? AND id=?",
                        (match.group(1), envelope["id"]),
                    ).fetchone()
                    if existing:
                        if existing[1:] != (envelope["nonce"], envelope["ciphertext"]):
                            return self.respond(409, {"error": "Conflicting message ID"})
                        sequence = existing[0]
                        code = 200
                    else:
                        cursor = con.execute(
                            "INSERT INTO messages(room,id,nonce,ciphertext) VALUES (?,?,?,?)",
                            (match.group(1), envelope["id"], envelope["nonce"], envelope["ciphertext"]),
                        )
                        sequence = cursor.lastrowid
                        code = 201
                return self.respond(code, {"sequence": sequence})
            except sqlite3.Error:
                return self.respond(503, {"error": "Storage unavailable"})

    return ThreadingHTTPServer((host, port), Handler)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--host", default="127.0.0.1", help="Default: loopback only")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--db", type=Path, default=Path("relay.sqlite3"))
    args = parser.parse_args()
    server = make_server(args.host, args.port, args.db)
    print(f"Development ciphertext relay listening on {args.host}:{args.port}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
