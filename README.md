# 🧅 Reverse-Tor: Multi-Hop Encrypted Onion Router

A distributed, zero-knowledge onion routing network built from scratch in Core Java (`java.net`, `javax.crypto`, `com.sun.net.httpserver`) with a real-time HTML/SVG network topology visualizer.

## Architecture & Features
- **Multi-Layered AES-128 Encryption:** Wraps payloads in nested cryptographic layers so intermediate relay nodes only decrypt the next hop address while remaining blind to the message payload and final destination.
- **Custom Packet Framing:** Implements a lightweight routing protocol (`NEXT_PORT:PAYLOAD`) over raw TCP sockets.
- **Dynamic Penalty Re-Routing ("Reverse-Tor" Mode):** Exit nodes inspect decrypted payloads against configurable content rules; flagged messages trigger mid-flight AES re-encryption and a randomized 50-hop bounce loop before packet incineration.
- **Live Telemetry Dashboard:** Embedded Java HTTP server streaming real-time hop and bounce events to an interactive dark-mode SVG network map.

## Project Structure

| File | Description |
|---|---|
| `CryptoUtils.java` | AES-128-GCM authenticated encryption/decryption utility (`SHA-256` key derivation, random 96-bit IV, 128-bit tag, Base64) |
| `Relaynode.java` | Relay node — decrypts its layer, forwards to next hop, runs vibe checks and penalty bounces |
| `Sender.java` | CLI sender — wraps a message in 3 AES onion layers and injects into the network |
| `DashboardServer.java` | HTTP server serving the live UI and accepting telemetry events from relay nodes |
| `index.html` | Dark-mode SVG network topology visualizer with real-time hop/bounce animations |

## How to Run

1. **Compile all source files:**
   ```bash
   javac *.java
   ```

2. **Start the Dashboard (Terminal 1):**
   ```bash
   java DashboardServer
   ```
   Open [http://localhost:8080](http://localhost:8080) in your browser.

3. **Start Relay Nodes (Terminals 2, 3, 4):**
   ```bash
   java Relaynode 8001
   java Relaynode 8002
   java Relaynode 8003
   ```

4. **Send a message (Terminal 5 or via the web UI):**
   ```bash
   # Good message — delivered cleanly through 3 hops
   java Sender Meet me at the secret lab at midnight

   # Boring message — triggers 50-hop penalty bounce then incineration
   java Sender ok
   ```

## How It Works

```
Sender → [AES Layer 1] → Node 8001 → [AES Layer 2] → Node 8002 → [AES Layer 3] → Node 8003 (EXIT)
                                                                                        │
                                                                              ┌─────────┴─────────┐
                                                                              │   VIBE CHECK 🧐    │
                                                                              ├───────────────────┤
                                                                              │ ✅ Interesting?    │──→ DELIVERED
                                                                              │ 🚨 Boring?         │──→ 50-HOP PENALTY LOOP → 💀 INCINERATED
                                                                              └───────────────────┘
```

## Tech Stack
- **Language:** Java (no external dependencies)
- **Crypto:** `javax.crypto` (AES-128-GCM + Base64)
- **Networking:** `java.net` (raw TCP sockets)
- **Dashboard:** `com.sun.net.httpserver` (embedded HTTP server)
- **Frontend:** Vanilla HTML/CSS/JS with SVG animations

## License
Licensed under the [MIT License](LICENSE).
