package com.cryoscientific.hrm.biometric;

import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight per-device command queue delivered via GET /iclock/getrequest.
 * Example command: "C:1:DATA QUERY USERINFO"
 */
@Component
public class AdmsCommandQueue {

    private final ConcurrentHashMap<String, Queue<String>> queues = new ConcurrentHashMap<>();
    // Seed with epoch seconds so restarts/redeploys on Render never reuse an ID the terminal already executed
    private final AtomicLong commandId = new AtomicLong(System.currentTimeMillis() / 1000L);

    public String enqueue(String serialNumber, String commandBody) {
        long id = commandId.getAndIncrement();
        String wireCommand = "C:" + id + ":" + commandBody.trim();
        queues.computeIfAbsent(serialNumber.trim(), k -> new ConcurrentLinkedQueue<>()).add(wireCommand);
        return wireCommand;
    }

    public Optional<String> pollNext(String serialNumber) {
        if (serialNumber == null || serialNumber.isBlank()) {
            return Optional.empty();
        }
        Queue<String> queue = queues.get(serialNumber.trim());
        if (queue == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(queue.poll());
    }

    public int pendingCount(String serialNumber) {
        Queue<String> queue = queues.get(serialNumber.trim());
        return queue == null ? 0 : queue.size();
    }
}
