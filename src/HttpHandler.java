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

    public HttpHandler(Path baseDir) {
        this.baseDir = baseDir;
    }

    public void handle(Socket socket) {
        try (Socket s = socket) {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1));
            OutputStream out = s.getOutputStream();

            String requestLine = reader.readLine();
            if (requestLine == null || requestLine.isEmpty()) {
                return;
            }

            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
            }

            String[] parts = requestLine.split(" ");
            if (parts.length < 2) {
                sendText(out, 400, "Bad Request", "400 Bad Request\n");
                return;
            }

            String method = parts[0];
            String target = parts[1];

            if (!method.equals("GET")) {
                sendText(out, 501, "Not Implemented", "501 Not Implemented\n");
                return;
            }

            int qIndex = target.indexOf('?');
            String rawPath = qIndex >= 0 ? target.substring(0, qIndex) : target;
            String query = qIndex >= 0 ? target.substring(qIndex + 1) : null;

            if (rawPath.contains("..")) {
                sendText(out, 403, "Forbidden", "403 Forbidden\n");
                return;
            }

            if (rawPath.equals("/spin")) {
                handleSpin(out, query);
                return;
            }

            handleFile(out, rawPath);
        } catch (IOException ignored) {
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
        String header = "HTTP/1.1 200 OK\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Content-Length: " + size + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.ISO_8859_1));

        byte[] buffer = new byte[8192];
        try (InputStream in = Files.newInputStream(filePath)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
        out.flush();
    }

    private void sendText(OutputStream out, int code, String reason, String body) throws IOException {
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        String header = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: text/plain; charset=utf-8\r\n"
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
