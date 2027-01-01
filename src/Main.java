import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public class Main {
    public static void main(String[] args) {
        Config config;
        try {
            config = Config.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
            return;
        }

        RequestBuffer buffer = new RequestBuffer(config.bufferSize, config.policy);
        FileCache cache = new FileCache(config.cacheKb);
        Stats stats = new Stats(config.threads);
        HttpHandler handler = new HttpHandler(config.baseDir, buffer, cache, stats);

        for (int i = 0; i < config.threads; i++) {
            Thread worker = new Thread(new Worker(i, buffer, handler), "worker-" + i);
            worker.start();
        }

        try (ServerSocket serverSocket = new ServerSocket(config.port, 128)) {
            System.out.println("Server listening on port " + config.port);
            while (true) {
                Socket client = serverSocket.accept();
                Request request;
                try {
                    client.setSoTimeout(5000);
                    request = handler.readRequest(client);
                } catch (IOException e) {
                    closeQuietly(client);
                    continue;
                }
                if (request == null) {
                    closeQuietly(client);
                    continue;
                }
                try {
                    buffer.put(request);
                } catch (InterruptedException e) {
                    closeQuietly(client);
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        } catch (IOException e) {
            System.err.println("Server error: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
