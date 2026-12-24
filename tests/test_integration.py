import shutil
import subprocess
import tempfile
import threading
import unittest
from pathlib import Path
from relay.server import make_server

ROOT = Path(__file__).resolve().parents[1]

@unittest.skipUnless(shutil.which("java"), "Java runtime required")
class CryptoRelayIntegration(unittest.TestCase):
    def test_encrypted_exchange(self):
        with tempfile.TemporaryDirectory() as temp:
            folder = Path(temp)
            java = ["javac"] if shutil.which("javac") else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
            subprocess.run([*java, "-encoding", "UTF-8", "-d", temp,
                str(ROOT / "app/src/main/java/com/syntecxhub/securechat/Crypto.java"),
                str(ROOT / "tests/RelayCryptoTest.java")], check=True, timeout=30)
            server = make_server("127.0.0.1", 0, folder / "integration.sqlite3")
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                result = subprocess.run(["java", "-cp", temp, "com.syntecxhub.securechat.RelayCryptoTest",
                          f"http://127.0.0.1:{server.server_port}"], check=True,
                          capture_output=True, text=True, timeout=30)
                self.assertIn("PASS: encrypted end-to-end exchange", result.stdout)
            finally:
                server.shutdown()
                server.server_close()
                thread.join()

if __name__ == "__main__":
    unittest.main()
