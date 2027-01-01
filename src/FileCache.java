import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class FileCache {
    private static class Node {
        final String key;
        final byte[] data;
        Node prev;
        Node next;

        Node(String key, byte[] data) {
            this.key = key;
            this.data = data;
        }
    }

    private final long maxBytes;
    private long usedBytes;
    private final Map<String, Node> map = new HashMap<>();
    private Node head;
    private Node tail;
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();

    public FileCache(int cacheKb) {
        this.maxBytes = (long) cacheKb * 1024L;
    }

    public boolean isEnabled() {
        return maxBytes > 0;
    }

    public boolean canCache(long size) {
        return maxBytes > 0 && size <= maxBytes;
    }

    public byte[] get(String key) {
        if (maxBytes == 0) {
            return null;
        }

        rwLock.readLock().lock();
        try {
            Node node = map.get(key);
            if (node == null) {
                return null;
            }
            if (node == head) {
                return node.data;
            }
        } finally {
            rwLock.readLock().unlock();
        }

        rwLock.writeLock().lock();
        try {
            Node node = map.get(key);
            if (node == null) {
                return null;
            }
            moveToFront(node);
            return node.data;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public int put(String key, byte[] data) {
        if (maxBytes == 0 || data.length > maxBytes) {
            return 0;
        }

        int evicted = 0;
        rwLock.writeLock().lock();
        try {
            Node existing = map.get(key);
            if (existing != null) {
                usedBytes -= existing.data.length;
                removeNode(existing);
                map.remove(key);
            }

            while (usedBytes + data.length > maxBytes && tail != null) {
                Node oldest = tail;
                removeNode(oldest);
                map.remove(oldest.key);
                usedBytes -= oldest.data.length;
                evicted++;
            }

            Node node = new Node(key, data);
            addToFront(node);
            map.put(key, node);
            usedBytes += data.length;
        } finally {
            rwLock.writeLock().unlock();
        }
        return evicted;
    }

    private void addToFront(Node node) {
        node.prev = null;
        node.next = head;
        if (head != null) {
            head.prev = node;
        }
        head = node;
        if (tail == null) {
            tail = node;
        }
    }

    private void removeNode(Node node) {
        if (node.prev != null) {
            node.prev.next = node.next;
        } else {
            head = node.next;
        }
        if (node.next != null) {
            node.next.prev = node.prev;
        } else {
            tail = node.prev;
        }
        node.prev = null;
        node.next = null;
    }

    private void moveToFront(Node node) {
        if (node == head) {
            return;
        }
        removeNode(node);
        addToFront(node);
    }
}
