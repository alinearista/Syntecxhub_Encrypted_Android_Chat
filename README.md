# CipherRoom — Encrypted Android Chat

Cybersecurity Internship | Syntecxhub | Project 2  
**Participant:** Aline Arista Ruiz

CipherRoom is an educational Android messaging prototype. Two Android clients join a room with a shared passphrase, encrypt messages on-device, exchange encrypted envelopes through a small Python relay, and decrypt messages only on the receiving client. Local SQLite history also stores encrypted envelopes rather than message text.

> This is a classroom proof of concept, not an audited or production-ready secure messenger. Use test data only.

## Project requirements

| Requirement | Implementation |
| --- | --- |
| Android chat prototype | Native Android client (Java, Android SDK 26+) |
| Client-side AES encryption and decryption | AES-256-GCM with fresh 96-bit nonces and 128-bit authentication tags |
| Send and receive messages | Two or more clients exchange ciphertext through an HTTP/HTTPS relay |
| Secure key handling | PBKDF2-HMAC-SHA256, opt-in Android Keystore wrapping, lock/forget actions |
| Basic user interface | Join-room screen, conversation, message composer, connection status |
| Message history | App-private SQLite table containing encrypted envelopes only |
| Error handling | Input validation, connection retry, wrong-key/tamper rejection and delivery error display |
| Discuss key storage risks | [Security model and limitations](docs/security.md) |

## Architecture

```mermaid
flowchart LR
    A[Android client A] -->|Encrypt locally| B[AES-GCM envelope]
    B -->|POST ciphertext| R[Python relay]
    R -->|Encrypted envelope| C[Android client B]
    C --> D[Authenticate and decrypt locally]
    A --> L[(Local encrypted history)]
    C --> M[(Local encrypted history)]
```

The relay stores only a room code, message identifier, sequence number, nonce and authenticated ciphertext. A sender's name, message content and timestamp are inside the encrypted payload. Both participants manually share their room code and strong passphrase using a trusted separate channel.

## Repository structure

```text
app/                         Native Android application
  src/main/java/...          UI, encryption, key storage, network, history
  src/main/res/              App theme
  src/debug/                 Local HTTP permission for debug only
relay/server.py               Development message relay
tests/                       Crypto and relay tests
docs/security.md             Threat model and limitations
docs/demo.md                 Two-client demonstration and manual QA checklist
.github/workflows/ci.yml     Test and debug APK build workflow
```

## Quick start

### Prerequisites

- Python 3.10 or newer
- Android Studio with Android SDK Platform 35 and Build Tools 35.0.0
- JDK 17 and Gradle 8.9 (Android Gradle Plugin 8.7.3)
- Two Android emulators, or one emulator and a compatible Android device
- No API keys, Firebase project, paid service or database setup required

### 1. Start the relay

Open a terminal in the repository root:

```bash
python3 relay/server.py
```

On Windows, use `python relay/server.py`. The default relay binds only to `127.0.0.1:8765`, creates its own SQLite database, and is accessible from Android Studio emulators via `http://10.0.2.2:8765`. Visit `http://127.0.0.1:8765/health` on the host to check it.

### 2. Build the Android client

1. Open the repository root (not just `app/`) in Android Studio.
2. Use JDK 17 and Gradle 8.9. Install SDK 35 when prompted.
3. If Android Studio asks for a Gradle distribution, use an installed Gradle 8.9, or run `gradle wrapper --gradle-version 8.9` in the repository root first. The wrapper can be generated locally; the archive does not include wrapper binaries.
4. Sync the project, select the `app` debug configuration and run on an emulator.
5. Start a second emulator and install/run the same debug app.

With Gradle 8.9 installed, a terminal build is also possible:

```bash
gradle :app:assembleDebug
```

The debug APK is created at `app/build/outputs/apk/debug/app-debug.apk`.

### 3. Exchange an encrypted message

1. On emulator A, leave the relay URL as `http://10.0.2.2:8765`. Generate a room code.
2. Choose a strong, unique shared passphrase (at least 12 characters; longer high-entropy phrases are recommended). Enter a display name such as Alice.
3. Tap **Unlock & connect**.
4. On emulator B, enter the same relay URL, room code and passphrase, but a different display name such as Bob.
5. Send a message from Alice and reply from Bob. New messages appear automatically when the clients poll (roughly every two seconds).
6. Lock either client and reopen the room to see the locally cached messages. On connection, available relay history is synced again.

The optional **Remember key on this device** setting uses Android Keystore to wrap the derived room key. It is off by default. To remove a remembered key, enter its room code and tap **Forget saved key**.

For a physical phone on a trusted local network, start the relay explicitly with `python3 relay/server.py --host 0.0.0.0` and use the host computer's LAN IP (e.g., `http://192.168.1.10:8765`) in the debug app. Keep the host firewall restricted to your test network. Do not expose the development relay to the public internet. Release builds disallow cleartext HTTP; an HTTPS reverse proxy and further hardening would be necessary before real deployment.

## Automated tests

```bash
sh tests/run_crypto.sh
python3 -m unittest discover -s tests -v
```

The cryptography tests run on a regular JDK (no Android SDK needed). The Python tests run using the standard library and temporary relay databases. CI is configured to run both and build an Android debug APK after push.

### Verification performed for this delivery

- 13 JVM cryptography checks passed (including wrong key, nonce uniqueness sample, room/message-ID binding and tamper rejection).
- 6 Python relay tests passed (including exchange, room separation, cursor, malformed input, duplicate handling and stored schema).
- 1 cross-component integration test passed: actual JVM-derived AES-GCM ciphertext was transmitted through the running Python relay, retrieved by a second client and successfully decrypted.
- Full Android Gradle build and two-emulator UI verification remain to be run. The creation environment had a Java runtime/compiler module and Python, but no Android SDK or Gradle installed. CI is provided to perform the build after upload; the manual device test plan is in `docs/demo.md`.

## Security considerations

- Room keys are derived locally; the relay never receives the shared passphrase or AES key.
- GCM authenticates payloads and room/message identifiers; invalid tags are rejected.
- Unique message IDs prevent duplicate local history entries.
- Remembered keys are wrapped by an Android Keystore AES key. No plaintext passphrase is persisted.
- The prototype lacks identity verification, forward secrecy, rate limiting, replay protection across devices, central authentication, secure deletion and production-grade transport/deployment controls.

Read [the threat model](docs/security.md) before adapting this prototype to any sensitive use.

## Internship submission

Recommended GitHub repository name: `Syntecxhub_Encrypted_Android_Chat`.

Upload the repository's **contents** (including the hidden `.github/` and `.gitignore` items). Do not upload local SQLite files, APKs, room codes, passphrases or keystore material. Use the published GitHub URL in the official internship submission form.

