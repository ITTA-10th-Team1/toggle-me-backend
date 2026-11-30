package com.itta.toggleme.global.exception;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class RecentErrors {

    private static final int CAPACITY = 50;
    private static final int MAX_MESSAGE_LENGTH = 300;

    // shortcut: 재시작 시 초기화된다. 통합 이력은 외부 오류 수집이 필요하다.
    private final Deque<Entry> entries = new ArrayDeque<>(CAPACITY);

    public synchronized void record(String method, String path, Exception exception) {
        String message = exception.getMessage();
        if (message != null && message.length() > MAX_MESSAGE_LENGTH) {
            int end = MAX_MESSAGE_LENGTH;
            if (Character.isSurrogatePair(message.charAt(end - 1), message.charAt(end))) {
                end--;
            }
            message = message.substring(0, end);
        }
        if (entries.size() == CAPACITY) {
            entries.removeLast();
        }
        entries.addFirst(new Entry(Instant.now(), method, path, exception.getClass().getName(), message));
    }

    public synchronized List<Entry> list() {
        return List.copyOf(entries);
    }

    public record Entry(Instant occurredAt, String method, String path, String type, String message) {
    }
}
