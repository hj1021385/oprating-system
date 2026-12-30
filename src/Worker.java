public class Worker implements Runnable {
    private final RequestBuffer buffer;
    private final HttpHandler handler;

    public Worker(RequestBuffer buffer, HttpHandler handler) {
        this.buffer = buffer;
        this.handler = handler;
    }

    @Override
    public void run() {
        while (true) {
            Request request;
            try {
                request = buffer.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            handler.handle(request.socket);
        }
    }
}
