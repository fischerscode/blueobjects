package blueobjects.ui;

import blueobjects.protocol.Wire;
import blueobjects.protocol.Wire.Frame;
import javafx.application.Platform;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import java.util.concurrent.*;

final class TraceClient implements AutoCloseable {
    interface Listener {
        void connected();
        void disconnected();
        void frame(Frame frame);
    }
    private final Path root;
    private final Listener listener;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        var thread = new Thread(r, "BlueObjects connection");
        thread.setDaemon(true);
        return thread;
    });
    private final String client = UUID.randomUUID().toString();
    private volatile int delay = 750;
    private volatile boolean showValues;
    private volatile boolean paused;
    private volatile long ack;
    private String gcRequest = "";
    private long seen = -1;
    private Frame latest;
    private volatile boolean closed;
    private volatile Path sessionDir;

    TraceClient(Path project, Listener listener) throws IOException {
        root = Wire.projectDirectory(project);
        this.listener = listener;
        worker.scheduleWithFixedDelay(this::tick, 0, 45, TimeUnit.MILLISECONDS);
    }

    void setDelay(int delay) { this.delay = delay; }
    void setShowValues(boolean show) { showValues = show; }
    void setPaused(boolean value) { paused = value; }

    synchronized String requestGc() {
        if (closed || sessionDir == null || !gcRequest.isEmpty()) return "";
        gcRequest = UUID.randomUUID().toString();
        return gcRequest;
    }
    synchronized void acknowledge(Frame frame) {
        if (latest == frame) ack = Math.max(ack, frame.sequence());
    }

    private synchronized void tick() {
        if (closed) return;
        try {
            Path next = root.resolve(Wire.readSession(root));
            if (!next.equals(sessionDir)) {
                release();
                sessionDir = next;
                seen = -1;
                latest = null;
                ack = 0;
                gcRequest = "";
                Platform.runLater(() -> { if (!closed) listener.connected(); });
            }
            Wire.writeControl(next.resolve("control"),
                new Wire.Control(client, ack, System.currentTimeMillis(), delay, gcRequest, showValues, paused));
            Frame frame;
            try { frame = Wire.readFrame(next.resolve("frame")); }
            catch (IOException e) { return; } // The agent is producing its first frame.
            if (frame.sequence() <= seen) return;
            seen = frame.sequence();
            latest = frame;
            if (frame.gcCompleted().equals(gcRequest)) gcRequest = "";
            Platform.runLater(() -> {
                if (!closed && next.equals(sessionDir)) listener.frame(frame);
            });
        } catch (IOException | RuntimeException e) {
            if (sessionDir != null) {
                release();
                sessionDir = null;
                latest = null;
                gcRequest = "";
                Platform.runLater(() -> { if (!closed) listener.disconnected(); });
            }
        }
    }

    private void release() {
        Path dir = sessionDir;
        if (dir == null) return;
        try {
            Path path = dir.resolve("control");
            if (Wire.readControl(path).client().equals(client)) Files.deleteIfExists(path);
        } catch (IOException ignored) {}
    }

    @Override public synchronized void close() {
        closed = true;
        worker.shutdownNow();
        release();
    }
}
