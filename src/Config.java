import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public class Config {
    public final Path baseDir;
    public final int port;
    public final int threads;
    public final int bufferSize;
    public final String policy;
    public final int cacheKb;

    private Config(Path baseDir, int port, int threads, int bufferSize, String policy, int cacheKb) {
        this.baseDir = baseDir;
        this.port = port;
        this.threads = threads;
        this.bufferSize = bufferSize;
        this.policy = policy;
        this.cacheKb = cacheKb;
    }

    public static Config parse(String[] args) {
        Path baseDir = Path.of(".").toAbsolutePath().normalize();
        int port = 10000;
        int threads = 1;
        int bufferSize = 1;
        String policy = "FIFO";
        int cacheKb = 0;

        for (int i = 0; i < args.length; i++) {
            String flag = args[i];
            if (i + 1 >= args.length) {
                throw new IllegalArgumentException("Missing value for " + flag);
            }
            String value = args[++i];
            switch (flag) {
                case "-d":
                    baseDir = Path.of(value).toAbsolutePath().normalize();
                    break;
                case "-p":
                    port = parseInt(value, "-p");
                    break;
                case "-t":
                    threads = parseInt(value, "-t");
                    break;
                case "-b":
                    bufferSize = parseInt(value, "-b");
                    break;
                case "-s":
                    policy = value.toUpperCase(Locale.ROOT);
                    break;
                case "-c":
                    cacheKb = parseInt(value, "-c");
                    break;
                default:
                    throw new IllegalArgumentException("Unknown option: " + flag);
            }
        }

        if (!Files.isDirectory(baseDir)) {
            throw new IllegalArgumentException("Directory does not exist: " + baseDir);
        }
        if (port <= 1023 || port > 65535) {
            throw new IllegalArgumentException("Port must be between 1024 and 65535");
        }
        if (threads < 1) {
            throw new IllegalArgumentException("Thread count must be at least 1");
        }
        if (bufferSize < 1) {
            throw new IllegalArgumentException("Buffer size must be at least 1");
        }
        if (!policy.equals("FIFO") && !policy.equals("SFF")) {
            throw new IllegalArgumentException("Policy must be FIFO or SFF");
        }
        if (cacheKb < 0) {
            throw new IllegalArgumentException("Cache size cannot be negative");
        }

        return new Config(baseDir, port, threads, bufferSize, policy, cacheKb);
    }

    private static int parseInt(String value, String flag) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid integer for " + flag + ": " + value);
        }
    }
}
