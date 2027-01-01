import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public class HttpHandler {
    private final Path baseDir;
    private final RequestBuffer buffer;
    private final FileCache cache;
    private final Stats stats;

    public HttpHandler(Path baseDir, RequestBuffer buffer, FileCache cache, Stats stats) {
        this.baseDir = baseDir;
        this.buffer = buffer;
        this.cache = cache;
        this.stats = stats;
    }

    public Request readRequest(Socket socket) throws IOException {
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1));
        String requestLine = reader.readLine();
        if (requestLine == null || requestLine.isEmpty()) {
            return null;
        }

        String line;
        while ((line = reader.readLine()) != null && !line.isEmpty()) {
        }

        String[] parts = requestLine.split(" ");
        if (parts.length < 2) {
            return new Request(socket, null, null, null, 0, true);
        }

        String method = parts[0];
        String target = parts[1];
        int qIndex = target.indexOf('?');
        String rawPath = qIndex >= 0 ? target.substring(0, qIndex) : target;
        String query = qIndex >= 0 ? target.substring(qIndex + 1) : null;
        long fileSize = estimateSize(method, rawPath);
        return new Request(socket, method, rawPath, query, fileSize, false);
    }

    public void handle(Request request, int workerId) {
        try (Socket s = request.socket) {
            OutputStream out = s.getOutputStream();
            stats.recordServed(workerId);

            if (request.badRequest) {
                sendText(out, 400, "Bad Request", "400 Bad Request\n");
                return;
            }

            if (!request.method.equals("GET")) {
                sendText(out, 501, "Not Implemented", "501 Not Implemented\n");
                return;
            }

            if (request.rawPath.contains("..")) {
                sendText(out, 403, "Forbidden", "403 Forbidden\n");
                return;
            }

            if (request.rawPath.equals("/spin")) {
                handleSpin(out, request.query);
                return;
            }

            if (request.rawPath.equals("/stats")) {
                handleStats(out);
                return;
            }

            handleFile(out, request.rawPath);
        } catch (IOException ignored) {
        }
    }

    private long estimateSize(String method, String rawPath) {
        if (!method.equals("GET")) {
            return 0;
        }
        if (rawPath.contains("..") || rawPath.equals("/spin") || rawPath.equals("/stats")) {
            return 0;
        }
        String relative = rawPath.startsWith("/") ? rawPath.substring(1) : rawPath;
        if (relative.isEmpty()) {
            return 0;
        }
        Path filePath;
        try {
            filePath = baseDir.resolve(relative).normalize();
        } catch (Exception e) {
            return 0;
        }
        if (!filePath.startsWith(baseDir) || !Files.isRegularFile(filePath)) {
            return 0;
        }
        try {
            return Files.size(filePath);
        } catch (IOException e) {
            return 0;
        }
    }

    private void handleSpin(OutputStream out, String query) throws IOException {
        Long ms = parseMs(query);
        if (ms == null || ms < 0) {
            sendText(out, 400, "Bad Request", "400 Bad Request\n");
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            sendText(out, 500, "Internal Server Error", "500 Internal Server Error\n");
            return;
        }
        sendText(out, 200, "OK", "spun " + ms + " ms\n");
    }

    private void handleStats(OutputStream out) throws IOException {
        long[] q = buffer.getQueueStats();
        long[] s = stats.getSnapshot();
        long currentQueue = q[0];
        long maxQueue = q[1];
        double avgWaitMs = q[3] == 0 ? 0.0 : (q[2] / (double) q[3]) / 1_000_000.0;

        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"total_requests\": ").append(s[0]).append(",\n");
        json.append("  \"worker_requests\": [");
        for (int i = 4; i < s.length; i++) {
            if (i > 4) {
                json.append(", ");
            }
            json.append(s[i]);
        }
        json.append("],\n");
        json.append("  \"queue_current\": ").append(currentQueue).append(",\n");
        json.append("  \"queue_max\": ").append(maxQueue).append(",\n");
        json.append("  \"avg_queue_wait_ms\": ").append(String.format(Locale.US, "%.3f", avgWaitMs)).append(",\n");
        json.append("  \"cache_hits\": ").append(s[1]).append(",\n");
        json.append("  \"cache_misses\": ").append(s[2]).append(",\n");
        json.append("  \"cache_evictions\": ").append(s[3]).append("\n");
        json.append("}\n");

        byte[] data = json.toString().getBytes(StandardCharsets.UTF_8);
        sendResponse(out, 200, "OK", "application/json; charset=utf-8", data);
    }

    private Long parseMs(String query) {
        if (query == null || query.isEmpty()) {
            return null;
        }
        String[] params = query.split("&");
        for (String param : params) {
            if (param.startsWith("ms=")) {
                String value = param.substring(3);
                try {
                    return Long.parseLong(value);
                } catch (NumberFormatException e) {
                    return null;
                }
            }
        }
        return null;
    }

    private void handleFile(OutputStream out, String rawPath) throws IOException {
        String relative = rawPath.startsWith("/") ? rawPath.substring(1) : rawPath;
        if (relative.isEmpty()) {
            sendText(out, 404, "Not Found", "404 Not Found\n");
            return;
        }

        Path filePath;
        try {
            filePath = baseDir.resolve(relative).normalize();
        } catch (Exception e) {
            sendText(out, 400, "Bad Request", "400 Bad Request\n");
            return;
        }

        if (!filePath.startsWith(baseDir)) {
            sendText(out, 403, "Forbidden", "403 Forbidden\n");
            return;
        }

        if (!Files.exists(filePath) || !Files.isRegularFile(filePath)) {
            sendText(out, 404, "Not Found", "404 Not Found\n");
            return;
        }

        long size = Files.size(filePath);
        String contentType = getContentType(filePath.getFileName().toString());

        if (cache.isEnabled()) {
            String key = filePath.toString();
            if (cache.canCache(size)) {
                byte[] cached = cache.get(key);
                if (cached != null) {
                    stats.recordCacheHit();
                    sendResponse(out, 200, "OK", contentType, cached);
                    return;
                }
                stats.recordCacheMiss();
                byte[] data = Files.readAllBytes(filePath);
                int evicted = cache.put(key, data);
                if (evicted > 0) {
                    stats.recordCacheEvictions(evicted);
                }
                sendResponse(out, 200, "OK", contentType, data);
                return;
            }
            stats.recordCacheMiss();
        }

        String header = "HTTP/1.1 200 OK\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + size + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.ISO_8859_1));

        byte[] readBuffer = new byte[8192];
        try (InputStream in = Files.newInputStream(filePath)) {
            int read;
            while ((read = in.read(readBuffer)) != -1) {
                out.write(readBuffer, 0, read);
            }
        }
        out.flush();
    }

    private void sendText(OutputStream out, int code, String reason, String body) throws IOException {
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        sendResponse(out, code, reason, "text/plain; charset=utf-8", data);
    }

    private void sendResponse(OutputStream out, int code, String reason, String contentType, byte[] data)
            throws IOException {
        String header = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.ISO_8859_1));
        out.write(data);
        out.flush();
    }

    private String getContentType(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) {
            return "text/html; charset=utf-8";
        }
        if (lower.endsWith(".txt")) {
            return "text/plain; charset=utf-8";
        }
        if (lower.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (lower.endsWith(".js")) {
            return "application/javascript";
        }
        if (lower.endsWith(".json")) {
            return "application/json";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        return "application/octet-stream";
    }
}
