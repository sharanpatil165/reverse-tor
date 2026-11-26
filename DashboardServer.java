import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class DashboardServer {
    // Max events stored to prevent memory exhaustion (DoS protection)
    private static final int MAX_EVENT_LOG_SIZE = 10000;
    private static final List<String> eventLog = Collections.synchronizedList(new ArrayList<>());

    public static void main(String[] args) throws Exception {
        // Bind to localhost only — not accessible from external network
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 8080), 0);

        // 1. Serve the index.html UI
        server.createContext("/", exchange -> {
            // Only serve the exact file, prevent path traversal
            String path = exchange.getRequestURI().getPath();
            if (!path.equals("/") && !path.equals("/index.html")) {
                sendResponse(exchange, 404, "Not Found");
                return;
            }
            byte[] htmlBytes = Files.readAllBytes(Paths.get("index.html"));
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
            exchange.getResponseHeaders().set("Content-Security-Policy", "default-src 'self'; script-src 'unsafe-inline'; style-src 'unsafe-inline'");
            exchange.sendResponseHeaders(200, htmlBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(htmlBytes);
            }
        });

        // 2. Endpoint for RelayNodes to report every hop/bounce
        server.createContext("/event", exchange -> {
            // Only accept from localhost
            if (!isLocalRequest(exchange)) {
                sendResponse(exchange, 403, "Forbidden");
                return;
            }
            String query = exchange.getRequestURI().getQuery();
            if (query != null && query.length() < 2048) {
                synchronized (eventLog) {
                    if (eventLog.size() >= MAX_EVENT_LOG_SIZE) {
                        eventLog.subList(0, eventLog.size() / 2).clear(); // Drop oldest half
                    }
                    eventLog.add(query);
                }
            }
            sendResponse(exchange, 200, "OK");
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
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        // 4. Endpoint for the HTML page to send a new encrypted onion message
        server.createContext("/send", exchange -> {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }

            InputStream is = exchange.getRequestBody();
            byte[] bodyBytes = is.readAllBytes();

            // Reject oversized messages (max 4KB)
            if (bodyBytes.length > 4096) {
                sendResponse(exchange, 413, "Message too large");
                return;
            }

            String secretMessage = new String(bodyBytes, StandardCharsets.UTF_8).trim();
            if (secretMessage.isEmpty()) secretMessage = "ok";

            try {
                String layer3 = CryptoUtils.encrypt("0:" + secretMessage, "NODE_SECRET_8003");
                String layer2 = CryptoUtils.encrypt("8003:" + layer3, "NODE_SECRET_8002");
                String layer1 = CryptoUtils.encrypt("8002:" + layer2, "NODE_SECRET_8001");

                synchronized (eventLog) {
                    eventLog.add("from=SENDER&to=8001&type=NORMAL&info=Injected_3-Layer_AES_Onion");
                }

                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress("127.0.0.1", 8001), 3000);
                    PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
                    out.println(layer1);
                }
            } catch (Exception e) {
                synchronized (eventLog) {
                    eventLog.add("from=SENDER&to=8001&type=ERROR&info=Send_Failed");
                }
            }

            sendResponse(exchange, 200, "Sent");
        });

        server.setExecutor(null);
        server.start();
        System.out.println("[DashboardServer] Live UI running at: http://127.0.0.1:8080 (localhost only)");
    }

    private static boolean isLocalRequest(HttpExchange exchange) {
        InetAddress remote = exchange.getRemoteAddress().getAddress();
        return remote.isLoopbackAddress();
    }

    private static void sendResponse(HttpExchange exchange, int code, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
