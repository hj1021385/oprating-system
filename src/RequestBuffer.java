import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class RequestBuffer {
    private final Request[] items;
    private final boolean useSff;
    private int head;
    private int tail;
    private int count;
    private int maxCount;
    private long totalWaitNanos;
    private long dequeuedCount;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notFull = lock.newCondition();
    private final Condition notEmpty = lock.newCondition();

    public RequestBuffer(int capacity, String policy) {
        this.items = new Request[capacity];
        this.useSff = policy.equals("SFF");
    }

    public void put(Request request) throws InterruptedException {
        lock.lock();
        try {
            while (count == items.length) {
                notFull.await();
            }
            request.enqueueTimeNanos = System.nanoTime();
            items[tail] = request;
            tail = (tail + 1) % items.length;
            count++;
            if (count > maxCount) {
                maxCount = count;
            }
            notEmpty.signal();
        } finally {
            lock.unlock();
        }
    }

    public Request take() throws InterruptedException {
        lock.lock();
        try {
            while (count == 0) {
                notEmpty.await();
            }
            Request request;
            if (useSff) {
                request = removeSmallest();
            } else {
                request = items[head];
                items[head] = null;
                head = (head + 1) % items.length;
                count--;
            }
            totalWaitNanos += System.nanoTime() - request.enqueueTimeNanos;
            dequeuedCount++;
            notFull.signal();
            return request;
        } finally {
            lock.unlock();
        }
    }

    public long[] getQueueStats() {
        lock.lock();
        try {
            return new long[]{count, maxCount, totalWaitNanos, dequeuedCount};
        } finally {
            lock.unlock();
        }
    }

    private Request removeSmallest() {
        int bestOffset = 0;
        long bestSize = items[head].fileSize;
        for (int i = 1; i < count; i++) {
            int idx = (head + i) % items.length;
            if (items[idx].fileSize < bestSize) {
                bestSize = items[idx].fileSize;
                bestOffset = i;
            }
        }

        int bestIdx = (head + bestOffset) % items.length;
        Request selected = items[bestIdx];

        for (int i = bestOffset; i < count - 1; i++) {
            int cur = (head + i) % items.length;
            int next = (head + i + 1) % items.length;
            items[cur] = items[next];
        }
        tail = (tail - 1 + items.length) % items.length;
        items[tail] = null;
        count--;
        return selected;
    }
}
