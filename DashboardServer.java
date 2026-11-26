import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class DashboardServer {
    // Stores live hop events for the browser to poll
    private static final List<String> eventLog = Collections.synchronizedList(new ArrayList<>());

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);

        // 1. Serve the index.html UI
        server.createContext("/", exchange -> {
            byte[] htmlBytes = Files.readAllBytes(Paths.get("index.html"));
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, htmlBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(htmlBytes);
            }
        });

        // 2. Endpoint for RelayNodes to report every hop/bounce
        server.createContext("/event", exchange -> {
            String query = exchange.getRequestURI().getQuery(); // e.g., from=8001&to=8002&type=NORMAL&info=...
            if (query != null) {
                eventLog.add(query);
            }
            String ok = "OK";
            exchange.sendResponseHeaders(200, ok.length());
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(ok.getBytes());
            }
        });

        // 3. Endpoint for the HTML page to fetch and clear new events
        server.createContext("/poll", exchange -> {
            String response;
            synchronized (eventLog) {
                response = String.join("\n", eventLog);
                eventLog.clear();
            }
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        // 4. Endpoint for the HTML page to send a new encrypted onion message
        server.createContext("/send", exchange -> {
            InputStream is = exchange.getRequestBody();
            String secretMessage = new String(is.readAllBytes(), StandardCharsets.UTF_8).trim();
            if (secretMessage.isEmpty()) secretMessage = "ok";

            try {
                String layer3 = CryptoUtils.encrypt("0:" + secretMessage, "NODE_SECRET_8003");
                String layer2 = CryptoUtils.encrypt("8003:" + layer3, "NODE_SECRET_8002");
                String layer1 = CryptoUtils.encrypt("8002:" + layer2, "NODE_SECRET_8001");

                eventLog.add("from=SENDER&to=8001&type=NORMAL&info=Injected_3-Layer_AES_Onion");

                try (Socket socket = new Socket("localhost", 8001);
                     PrintWriter out = new PrintWriter(socket.getOutputStream(), true)) {
                    out.println(layer1);
                }
            } catch (Exception e) {
                eventLog.add("from=SENDER&to=8001&type=ERROR&info=" + e.getMessage());
            }

            String resp = "Sent";
            exchange.sendResponseHeaders(200, resp.length());
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp.getBytes());
            }
        });

        server.setExecutor(null);
        server.start();
        System.out.println("[DashboardServer] Live UI running at: http://localhost:8080");
    }
}
 
