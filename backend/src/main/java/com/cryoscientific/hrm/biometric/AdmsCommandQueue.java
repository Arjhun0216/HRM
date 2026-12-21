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
    // Keep command IDs as safe 4-6 digit integers (some ZKTeco firmwares reject 10-digit IDs) while varying across restarts
    private final AtomicLong commandId = new AtomicLong(((System.currentTimeMillis() / 1000L) % 800000L) + 1000L);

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
