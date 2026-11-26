import java.io.*;
import java.net.*;
import java.util.Random;

public class Relaynode {
    private static final int[] ALL_NODES = {8001, 8002, 8003};
    private static final String[] BANNED_PHRASES = {
        "wifi crashed", "kindly revert", "per my last email", "touch base", "i was sick"
    };
    private static final Random random = new Random();

    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("Usage: java Relaynode <PORT>");
            return;
        }

        int myPort = Integer.parseInt(args[0]);
        String mySecretKey = "NODE_SECRET_" + myPort;

        try (ServerSocket serverSocket = new ServerSocket(myPort)) {
            System.out.println("[Node " + myPort + "] Online (Reverse-Tor Chaos Mode)...");

            while (true) {
                try (Socket clientSocket = serverSocket.accept();
                     BufferedReader in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()))) {

                    String encryptedPacket = in.readLine();
                    if (encryptedPacket == null) continue;

                    String decryptedLayer = CryptoUtils.decrypt(encryptedPacket, mySecretKey);

                    if (decryptedLayer.startsWith("PENALTY:")) {
                        handlePenaltyBounce(myPort, decryptedLayer);
                        continue;
                    }

                    int separatorIndex = decryptedLayer.indexOf(':');
                    if (separatorIndex == -1) {
                        System.out.println("[Node " + myPort + "] Malformed packet (no ':' separator): " + decryptedLayer);
                        continue;
                    }
                    int nextPort = Integer.parseInt(decryptedLayer.substring(0, separatorIndex));
                    String remainingPayload = decryptedLayer.substring(separatorIndex + 1);

                    if (nextPort == 0) {
                        if (isBoringMessage(remainingPayload)) {
                            System.out.println("[Node " + myPort + "] 🚨 VIBE CHECK FAILED! Locking into 50-hop loop...");
                            reportEvent(myPort, myPort, "PENALTY_START", "Vibe_Check_Failed:_50-Hop_Penalty_Triggered!");
                            handlePenaltyBounce(myPort, "PENALTY:50:" + remainingPayload);
                        } else {
                            System.out.println("[Node " + myPort + "] ✅ DELIVERED: " + remainingPayload);
                            reportEvent(myPort, 0, "DELIVERED", "Delivered_Cleanly:_" + remainingPayload.replace(" ", "_"));
                        }
                    } else {
                        System.out.println("[Node " + myPort + "] Forwarded blind onion to Node " + nextPort);
                        Thread.sleep(300); // Slight pause so normal hops are clearly visible on UI
                        reportEvent(myPort, nextPort, "NORMAL", "Peeled_AES_layer_->_Forwarded_to_" + nextPort);
                        forwardPacket(nextPort, remainingPayload);
                    }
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
        int hopsLeft = Integer.parseInt(parts[1]);
        String originalMessage = parts[2];

        if (hopsLeft <= 0) {
            System.out.println("[Node " + myPort + "] 💀 50 HOPS COMPLETE. Packet incinerated!");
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
        System.out.println("[Node " + myPort + "] 🔥 PENALTY BOUNCE! Hops left: " + nextHopsLeft + " -> Node " + randomTarget);
        reportEvent(myPort, randomTarget, "PENALTY", "PENALTY_BOUNCE_(" + nextHopsLeft + "_hops_left)_->_Node_" + randomTarget);

        Thread.sleep(150);

        String newPayload = "PENALTY:" + nextHopsLeft + ":" + originalMessage;
        String reEncrypted = CryptoUtils.encrypt(newPayload, "NODE_SECRET_" + randomTarget);
        forwardPacket(randomTarget, reEncrypted);
    }

    private static void forwardPacket(int targetPort, String payload) {
        try (Socket forwardSocket = new Socket("localhost", targetPort);
             PrintWriter out = new PrintWriter(forwardSocket.getOutputStream(), true)) {
            out.println(payload);
        } catch (IOException e) {
            System.out.println("Could not reach Node " + targetPort);
        }
    }

    private static void reportEvent(int from, int to, String type, String info) {
        try {
            String urlStr = "http://localhost:8080/event?from=" + from + "&to=" + to + "&type=" + type + "&info=" + URLEncoder.encode(info, "UTF-8");
            HttpURLConnection conn = (HttpURLConnection) URI.create(urlStr).toURL().openConnection();
            conn.setRequestMethod("GET");
            conn.getResponseCode();
        } catch (Exception ignored) {
            // Ignore if DashboardServer isn't running
        } 
    }
}
