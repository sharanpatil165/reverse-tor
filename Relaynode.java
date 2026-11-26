import java.io.*;
import java.net.*;
import java.util.Random;

public class Relaynode {
    private static final int[] ALL_NODES = {8001, 8002, 8003};
    private static final String[] BANNED_PHRASES = {
        "wifi crashed", "kindly revert", "per my last email", "touch base", "i was sick"
    };
    private static final Random random = new Random();
    private static final int MAX_PACKET_SIZE = 65536; // 64KB max packet size to prevent memory exhaustion

    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("Usage: java Relaynode <PORT>");
            return;
        }

        int myPort;
        try {
            myPort = Integer.parseInt(args[0]);
            if (myPort < 1 || myPort > 65535) {
                System.out.println("Error: Port must be between 1 and 65535.");
                return;
            }
        } catch (NumberFormatException e) {
            System.out.println("Error: Invalid port number.");
            return;
        }

        String mySecretKey = "NODE_SECRET_" + myPort;

        try (ServerSocket serverSocket = new ServerSocket(myPort, 50, InetAddress.getByName("127.0.0.1"))) {
            System.out.println("[Node " + myPort + "] Online (Reverse-Tor Chaos Mode) — bound to localhost only...");

            while (true) {
                try (Socket clientSocket = serverSocket.accept()) {
                    // Set socket timeout to prevent slow-loris attacks
                    clientSocket.setSoTimeout(5000);

                    BufferedReader in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()));
                    String encryptedPacket = in.readLine();
                    if (encryptedPacket == null) continue;

                    // Reject oversized packets to prevent memory exhaustion
                    if (encryptedPacket.length() > MAX_PACKET_SIZE) {
                        System.out.println("[Node " + myPort + "] Rejected oversized packet (" + encryptedPacket.length() + " bytes)");
                        continue;
                    }

                    String decryptedLayer;
                    try {
                        decryptedLayer = CryptoUtils.decrypt(encryptedPacket, mySecretKey);
                    } catch (Exception e) {
                        // Failed decryption = tampered or wrong-key packet, drop silently
                        System.out.println("[Node " + myPort + "] Dropped packet: decryption failed (tampered or wrong key)");
                        continue;
                    }

                    if (decryptedLayer.startsWith("PENALTY:")) {
                        handlePenaltyBounce(myPort, decryptedLayer);
                        continue;
                    }

                    int separatorIndex = decryptedLayer.indexOf(':');
                    if (separatorIndex == -1) {
                        System.out.println("[Node " + myPort + "] Malformed packet (no ':' separator)");
                        continue;
                    }

                    int nextPort;
                    try {
                        nextPort = Integer.parseInt(decryptedLayer.substring(0, separatorIndex));
                    } catch (NumberFormatException e) {
                        System.out.println("[Node " + myPort + "] Malformed packet: invalid port number");
                        continue;
                    }

                    // Validate port range
                    if (nextPort != 0 && (nextPort < 1 || nextPort > 65535)) {
                        System.out.println("[Node " + myPort + "] Malformed packet: port out of range");
                        continue;
                    }

                    String remainingPayload = decryptedLayer.substring(separatorIndex + 1);

                    if (nextPort == 0) {
                        if (isBoringMessage(remainingPayload)) {
                            System.out.println("[Node " + myPort + "] \uD83D\uDEA8 VIBE CHECK FAILED! Locking into 50-hop loop...");
                            reportEvent(myPort, myPort, "PENALTY_START", "Vibe_Check_Failed:_50-Hop_Penalty_Triggered!");
                            handlePenaltyBounce(myPort, "PENALTY:50:" + remainingPayload);
                        } else {
                            System.out.println("[Node " + myPort + "] \u2705 DELIVERED: " + remainingPayload);
                            reportEvent(myPort, 0, "DELIVERED", "Delivered_Cleanly:_" + remainingPayload.replace(" ", "_"));
                        }
                    } else {
                        System.out.println("[Node " + myPort + "] Forwarded blind onion to Node " + nextPort);
                        Thread.sleep(300);
                        reportEvent(myPort, nextPort, "NORMAL", "Peeled_AES_layer_->_Forwarded_to_" + nextPort);
                        forwardPacket(nextPort, remainingPayload);
                    }
                } catch (java.net.SocketTimeoutException e) {
                    System.out.println("[Node " + myPort + "] Connection timed out (possible slow-loris attack blocked)");
                } catch (Exception e) {
                    System.out.println("[Node " + myPort + "] Packet error: " + e.getMessage());
                }
            }
        } catch (IOException e) {
            System.out.println("Failed to start node on port " + myPort + ": " + e.getMessage());
        }
    }

    private static boolean isBoringMessage(String msg) {
        String lower = msg.trim().toLowerCase();
        if (lower.length() < 4) return true;
        for (String banned : BANNED_PHRASES) {
            if (lower.contains(banned)) return true;
        }
        return false;
    }

    private static void handlePenaltyBounce(int myPort, String penaltyPacket) throws Exception {
        String[] parts = penaltyPacket.split(":", 3);
        if (parts.length < 3) {
            System.out.println("[Node " + myPort + "] Malformed penalty packet, dropping.");
            return;
        }

        int hopsLeft;
        try {
            hopsLeft = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            System.out.println("[Node " + myPort + "] Invalid hop count in penalty packet, dropping.");
            return;
        }

        String originalMessage = parts[2];

        if (hopsLeft <= 0) {
            System.out.println("[Node " + myPort + "] \uD83D\uDC80 50 HOPS COMPLETE. Packet incinerated!");
            reportEvent(myPort, 0, "INCINERATED", "50_Hops_Complete:_Packet_Incinerated!");
            return;
        }

        // Pick a random node that isn't this one
        int randomTarget = ALL_NODES[random.nextInt(ALL_NODES.length)];
        int attempts = 0;
        while (randomTarget == myPort && attempts < 100) {
            randomTarget = ALL_NODES[random.nextInt(ALL_NODES.length)];
            attempts++;
        }
        if (randomTarget == myPort) {
            System.out.println("[Node " + myPort + "] No other nodes available for penalty bounce. Incinerating.");
            reportEvent(myPort, 0, "INCINERATED", "No_other_nodes_-_Packet_Incinerated!");
            return;
        }

        int nextHopsLeft = hopsLeft - 1;
        System.out.println("[Node " + myPort + "] \uD83D\uDD25 PENALTY BOUNCE! Hops left: " + nextHopsLeft + " -> Node " + randomTarget);
        reportEvent(myPort, randomTarget, "PENALTY", "PENALTY_BOUNCE_(" + nextHopsLeft + "_hops_left)_->_Node_" + randomTarget);

        Thread.sleep(150);

        String newPayload = "PENALTY:" + nextHopsLeft + ":" + originalMessage;
        String reEncrypted = CryptoUtils.encrypt(newPayload, "NODE_SECRET_" + randomTarget);
        forwardPacket(randomTarget, reEncrypted);
    }

    private static void forwardPacket(int targetPort, String payload) {
        try (Socket forwardSocket = new Socket()) {
            // Connect with timeout to prevent hanging on dead nodes
            forwardSocket.connect(new InetSocketAddress("127.0.0.1", targetPort), 3000);
            PrintWriter out = new PrintWriter(forwardSocket.getOutputStream(), true);
            out.println(payload);
        } catch (IOException e) {
            System.out.println("Could not reach Node " + targetPort);
        }
    }

    private static void reportEvent(int from, int to, String type, String info) {
        try {
            String urlStr = "http://127.0.0.1:8080/event?from=" + from + "&to=" + to + "&type=" + type + "&info=" + URLEncoder.encode(info, "UTF-8");
            HttpURLConnection conn = (HttpURLConnection) URI.create(urlStr).toURL().openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(2000);
            conn.setReadTimeout(2000);
            conn.getResponseCode();
            conn.disconnect();
        } catch (Exception ignored) {
            // Ignore if DashboardServer isn't running
        }
    }
}
