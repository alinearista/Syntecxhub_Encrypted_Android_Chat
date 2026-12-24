import base64
import json
import sqlite3
import tempfile
import threading
import unittest
import uuid
import urllib.request
import urllib.error
from pathlib import Path
from relay.server import make_server

ROOM = "test_room_code_123456"
OTHER = "other_room_code_12345"

def envelope():
    # Synthetic opaque bytes; the relay is deliberately blind to plaintext/authentication.
    return {"id": str(uuid.uuid4()), "nonce": base64.b64encode(b"0"*12).decode(),
            "ciphertext": base64.b64encode(b"x"*32).decode()}

class RelayTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.db = Path(self.temp.name) / "test.sqlite3"
        self.server = make_server("127.0.0.1", 0, self.db)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.base = f"http://127.0.0.1:{self.server.server_port}"

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join()
        self.temp.cleanup()

    def request(self, path, payload=None):
        data = None if payload is None else json.dumps(payload).encode()
        request = urllib.request.Request(self.base + path, data=data,
            headers={"Content-Type":"application/json"})
        try:
            with urllib.request.urlopen(request, timeout=3) as response:
                return response.status, json.load(response)
        except urllib.error.HTTPError as error:
            return error.code, json.load(error)

    def post(self, entry, room=ROOM):
        return self.request(f"/rooms/{room}/messages", entry)

    def get(self, room=ROOM, cursor=0):
        return self.request(f"/rooms/{room}/messages?after={cursor}")

    def test_health(self):
        self.assertEqual(self.request("/health"), (200, {"ok":True}))

    def test_two_clients_send_receive_and_cursor(self):
        first, second = envelope(), envelope()
        code, a = self.post(first)
        self.assertEqual(code, 201)
        code, b = self.post(second)
        self.assertEqual(code, 201)
        code, result = self.get()
        self.assertEqual(code, 200)
        self.assertEqual(result["messages"], [
            dict(first, sequence=a["sequence"]), dict(second, sequence=b["sequence"])])
        self.assertEqual(self.get(cursor=a["sequence"])[1]["messages"],[dict(second,sequence=b["sequence"])])
        self.assertEqual(self.get(cursor=b["sequence"])[1]["messages"], [])

    def test_room_isolation(self):
        self.post(envelope())
        self.assertEqual(self.get(OTHER)[1]["messages"], [])

    def test_idempotency_and_conflict(self):
        entry = envelope()
        self.assertEqual(self.post(entry)[0], 201)
        self.assertEqual(self.post(entry)[0], 200)
        changed = dict(entry, ciphertext=base64.b64encode(b"z"*32).decode())
        self.assertEqual(self.post(changed)[0], 409)
        self.assertEqual(len(self.get()[1]["messages"]),1)

    def test_invalid_input(self):
        for entry in ({"message":"plaintext"},dict(envelope(),nonce="foo"),
                      dict(envelope(),id="nope"),dict(envelope(),extra="plaintext")):
            self.assertEqual(self.post(entry)[0],400)
        self.assertEqual(self.get(cursor=-1)[0],400)
        self.assertEqual(self.post(envelope(),"short")[0],404)

    def test_persisted_schema_is_ciphertext_only(self):
        entry = envelope()
        self.post(entry)
        with sqlite3.connect(self.db) as con:
            row=con.execute("SELECT id,nonce,ciphertext FROM messages").fetchone()
            columns=[item[1] for item in con.execute("PRAGMA table_info(messages)")]
        self.assertEqual(row, (entry["id"],entry["nonce"],entry["ciphertext"]))
        self.assertEqual(columns,["sequence","room","id","nonce","ciphertext"])

if __name__ == "__main__":
    unittest.main()
