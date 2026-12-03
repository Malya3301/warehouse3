package com.example.warehouse.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Properties;

@Service
@Slf4j
public class BackupControl {
    private static final Duration HEARTBEAT_TIMEOUT = Duration.ofSeconds(30);
    private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu HH:mm:ss")
            .withZone(ZoneId.of("Europe/Moscow"));
    private final Path directory;

    public BackupControl(@Value("${WAREHOUSE_BACKUP_CONTROL_DIR:}") String directory) {
        this.directory = directory.isBlank() ? null : Path.of(directory);
    }

    public record Copy(String filename, long bytes, String time) { }
    public record Status(boolean configured, boolean online, boolean running, boolean queued,
                         String schedule, Copy lastCopy, String failedAt) {
        public boolean canRequest() {
            return online && !queued && !running;
        }
    }

    public Status status() {
        if (directory == null || !Files.isDirectory(directory)) {
            return new Status(false, false, false, false, null, null, null);
        }
        try {
            Properties result = properties("last-result");
            Properties success = properties("last-success");
            Copy lastCopy = success.isEmpty() ? null : new Copy(success.getProperty("file"),
                    Long.parseLong(success.getProperty("bytes").strip()), displayDate(success));
            String failedAt = "FAILED".equals(result.getProperty("state")) ? displayDate(result) : null;
            Path scheduleFile = directory.resolve("schedule");
            return new Status(true, isOnline(), Files.exists(directory.resolve("running")),
                    Files.exists(directory.resolve("request")),
                    Files.exists(scheduleFile) ? Files.readString(scheduleFile).strip() : null, lastCopy, failedAt);
        } catch (IOException | RuntimeException e) {
            log.warn("Не удалось прочитать состояние резервного копирования", e);
            return new Status(true, false, false, false, null, null, null);
        }
    }

    public enum QueueResult { ENQUEUED, ALREADY_PENDING, UNAVAILABLE }

    public QueueResult request() {
        try {
            if (directory == null || !Files.isDirectory(directory)) return QueueResult.UNAVAILABLE;
            Path request = directory.resolve("request");
            if (Files.exists(request) || Files.exists(directory.resolve("running"))) return QueueResult.ALREADY_PENDING;
            if (!isOnline()) return QueueResult.UNAVAILABLE;
            Files.createFile(request);
            return QueueResult.ENQUEUED;
        } catch (FileAlreadyExistsException e) {
            return QueueResult.ALREADY_PENDING;
        } catch (IOException e) {
            log.warn("Не удалось поставить резервную копию в очередь", e);
            return QueueResult.UNAVAILABLE;
        }
    }

    private boolean isOnline() throws IOException {
        Path heartbeat = directory.resolve("heartbeat");
        return Files.exists(heartbeat)
                && Files.getLastModifiedTime(heartbeat).toInstant().isAfter(Instant.now().minus(HEARTBEAT_TIMEOUT));
    }

    private Properties properties(String name) throws IOException {
        var properties = new Properties();
        Path file = directory.resolve(name);
        if (Files.exists(file)) {
            try (var reader = Files.newBufferedReader(file)) {
                properties.load(reader);
            }
        }
        return properties;
    }

    private String displayDate(Properties properties) {
        return DISPLAY_DATE.format(Instant.parse(properties.getProperty("finished")));
    }
}
