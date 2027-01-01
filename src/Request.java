import java.net.Socket;

public class Request {
    public final Socket socket;
    public final String method;
    public final String rawPath;
    public final String query;
    public final long fileSize;
    public final boolean badRequest;
    public long enqueueTimeNanos;

    public Request(Socket socket, String method, String rawPath, String query, long fileSize, boolean badRequest) {
        this.socket = socket;
        this.method = method;
        this.rawPath = rawPath;
        this.query = query;
        this.fileSize = fileSize;
        this.badRequest = badRequest;
    }
}
