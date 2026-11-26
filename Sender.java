import java.io.*;
import java.net.*;

public class Sender {
    public static void main(String[] args) {
        // Take message from terminal argument, or default to a dry text "ok"
        String secretMessage = (args.length > 0) ? String.join(" ", args) : "ok";

        try {
            String layer3 = CryptoUtils.encrypt("0:" + secretMessage, "NODE_SECRET_8003");
            String layer2 = CryptoUtils.encrypt("8003:" + layer3, "NODE_SECRET_8002");
            String layer1 = CryptoUtils.encrypt("8002:" + layer2, "NODE_SECRET_8001");

            System.out.println("[Sender] Sending \"" + secretMessage + "\" through the encrypted onion maze...");

            try (Socket socket = new Socket("localhost", 8001);
                 PrintWriter out = new PrintWriter(socket.getOutputStream(), true)) {
                out.println(layer1);
            }
        } catch (Exception e) {
            System.out.println("[Sender] Error: " + e.getMessage());
        }
    }
}
