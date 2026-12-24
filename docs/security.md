# Security model and risk assessment

## What is protected

CipherRoom protects message content against a passive relay and attempts to modify encrypted messages in transit or at rest, assuming participants choose an adequate secret and their devices are not compromised. The relay is treated as untrusted for confidentiality and availability.

### Cryptographic choices

- AES-256-GCM provides authenticated encryption using a random 12-byte nonce and a 16-byte authentication tag.
- A room's 256-bit key is derived from the shared passphrase using PBKDF2-HMAC-SHA256 (600,000 iterations). The domain-separated SHA-256 of the room code is the salt. Each generated room code has 192 random bits, but is metadata, not a replacement for the secret passphrase.
- The associated data includes the protocol version, room code and message UUID. A ciphertext copied to a different room or identifier should fail authentication.
- The ciphertext envelope is Base64-encoded for JSON transport. Base64 is an encoding, not encryption.
- Sender name, body, and timestamp are authenticated together inside the encrypted payload.

### Local key handling

By default, the derived key exists in process memory only while the room is unlocked. The optional remember-key feature uses a non-exportable, device-local Android Keystore AES key to wrap the shared room key via AES-GCM. The app stores the wrapped blob in private preferences with the room code as associated data. Hardware-backed storage depends on the device and is not assumed. The app does not persist the original passphrase. Memory wiping is best effort; the JVM, input subsystem, and OS may retain copies.

Locking clears the active room key and composer from normal app use. Forgetting a key removes its wrapped blob; neither is guaranteed secure erasure. Cached ciphertext remains in app-private SQLite so that the room can be reopened. Clear app storage to remove the local database and stored wrapped keys. This does not remove the relay's copies.

## Threats and boundaries

| Threat | Mitigation | Remaining risk |
| --- | --- | --- |
| Network observation / relay disk inspection | Application-layer AES-GCM | Room code, message timing, ciphertext length, IP and delivery metadata remain visible; use TLS for meaningful transport security |
| Edited or substituted message content | GCM tag verification and associated data | The relay can drop, delay, replay or reorder envelopes; availability is not cryptographically protected |
| Offline password guessing | PBKDF2 work factor and room-separated salt | Attackers with ciphertext and room code may guess weak or reused passphrases; use a unique high-entropy secret |
| Device theft | Optional Android Keystore key wrapping, app-private files and no backup | Remembered keys are accessible to the app without fresh biometric/device authentication; an unlocked or compromised device may reveal messages |
| Duplicate message IDs | Relay idempotency and history uniqueness | There is no complete replay/freshness protocol and relay-controlled sequence values are untrusted |
| Participant impersonation | Encrypted sender name | Any room-key holder can claim another name or produce valid messages; there is no independent identity authentication |
| Lost room key or passphrase | None; deliberate absence of recovery service | Prior messages may be inaccessible if the secret is lost |
| Relay abuse | Bounded payload validation, loopback default | No account authorization, rate limits, quotas or denial-of-service protections |
| Compromised room key | Manual creation of a new room with a new secret | No automatic rotation or forward secrecy; previous ciphertext may be decryptable |

## Deployment and privacy

Debug builds alone permit local HTTP. Release builds disallow cleartext traffic. A real messaging system would require authenticated key agreement, independently verified identities, forward secrecy, replay defenses, TLS, authenticated accounts, secure backups, key lifecycle management, audit and review, and abuse protections. The relay's persistent SQLite file contains ciphertext and metadata; delete it only when no longer needed and after stopping the service. Do not use real credentials or sensitive conversations for demonstrations.

No security certification is claimed. The purpose is to demonstrate client-side encryption, exchange, authenticated decryption and basic key-storage tradeoffs.
