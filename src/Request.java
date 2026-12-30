import java.net.Socket;

public class Request {
    public final Socket socket;

    public Request(Socket socket) {
        this.socket = socket;
    }
}
