public class Worker implements Runnable {
    private final int workerId;
    private final RequestBuffer buffer;
    private final HttpHandler handler;

    public Worker(int workerId, RequestBuffer buffer, HttpHandler handler) {
        this.workerId = workerId;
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
            handler.handle(request, workerId);
        }
    }
}
