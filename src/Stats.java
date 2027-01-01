public class Stats {
    private long totalRequests;
    private final long[] workerServed;
    private long cacheHits;
    private long cacheMisses;
    private long cacheEvictions;

    public Stats(int workerCount) {
        this.workerServed = new long[workerCount];
    }

    public synchronized void recordServed(int workerId) {
        totalRequests++;
        workerServed[workerId]++;
    }

    public synchronized void recordCacheHit() {
        cacheHits++;
    }

    public synchronized void recordCacheMiss() {
        cacheMisses++;
    }

    public synchronized void recordCacheEvictions(int count) {
        cacheEvictions += count;
    }

    public synchronized long[] getSnapshot() {
        long[] snap = new long[4 + workerServed.length];
        snap[0] = totalRequests;
        snap[1] = cacheHits;
        snap[2] = cacheMisses;
        snap[3] = cacheEvictions;
        System.arraycopy(workerServed, 0, snap, 4, workerServed.length);
        return snap;
    }
}
