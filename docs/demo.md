# Demo and manual QA plan

## 90-second submission demonstration

1. Start the terminal relay and show its health endpoint.
2. Open two Android emulators running the debug APK.
3. Generate a test room code and join as Alice and Bob with the same throwaway passphrase.
4. Send "Hello Bob" as Alice. Show the reply appearing on both devices.
5. Show the relay database using the inspection command below. The sender, body and timestamp must not appear as plaintext columns.
6. Lock and reopen Alice's room to show message history.
7. Explain that AES-GCM authenticates messages, the shared key is not sent to the relay, and the prototype lacks identity authentication and forward secrecy.

Use only synthetic messages and a disposable demo passphrase.

## Inspect the relay database

From the project root after sending a test message:

```bash
python3 -c "import sqlite3; c=sqlite3.connect('relay.sqlite3'); print(c.execute('SELECT sequence, room, id, nonce, ciphertext FROM messages LIMIT 3').fetchall())"
```

The visible room code, identifier, nonce and ciphertext are metadata/encoded ciphertext. This output is not proof of total confidentiality; it demonstrates the relay's storage format.

## Manual device checks

These are planned acceptance checks; they were not executed in the repository creation environment.

| ID | Action | Expected result |
|---|---|---|
| M01 | Generate room code | Room field has a random URL-safe code |
| M02 | Try a short passphrase or invalid room | Join blocked with validation message |
| M03 | Two clients join with identical room and secret | Both show connection status |
| M04 | Send and reply, including Unicode text | Messages appear on both clients with sender and timestamp |
| M05 | Join same room with incorrect passphrase | Existing messages fail authentication; no readable message is displayed |
| M06 | Lock and reopen with correct secret | Cached history appears; relay sync does not duplicate messages |
| M07 | Stop relay, attempt to send | Error shown, compose text remains available for retry |
| M08 | Resume relay | Connection state and history recover via polling |
| M09 | Enable remember key, lock, use remembered key | Same room unlocks without entering passphrase |
| M10 | Forget remembered key, then attempt saved-key unlock | Saved-key unlock fails; passphrase is required |
| M11 | Open different room | Previous room's history is not shown |
| M12 | Inspect relay database | No plaintext message or sender column |
| M13 | Build release and use HTTP relay | Cleartext request rejected |
| M14 | Open app switcher / screenshot | FLAG_SECURE blocks normal OS screenshot capture |
| M15 | Send an empty or oversized message | No invalid message is sent |
