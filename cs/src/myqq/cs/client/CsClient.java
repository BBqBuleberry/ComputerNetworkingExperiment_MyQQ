package myqq.cs.client;

import myqq.cs.shared.LengthFramedIO;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.Values;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Blocking request/response client with one background reader thread for
 * server-pushed events. Call {@link #request} from a SwingWorker or other
 * background thread, never directly on the Swing EDT.
 */
public final class CsClient implements Closeable {
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int REQUEST_TIMEOUT_SECONDS = 15;

    public interface Listener {
        void onEvent(String event, Map<String, Object> data);

        void onDisconnected(String reason);
    }

    /** A business-level error returned by the server (ok=false). */
    public static final class ApiException extends Exception {
        private static final long serialVersionUID = 1L;
        private final String code;

        public ApiException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String getCode() {
            return code;
        }
    }

    private final String host;
    private final int port;
    private final Socket socket;
    private final DataInputStream input;
    private final DataOutputStream output;
    private final Object writeLock = new Object();
    private final Object stateLock = new Object();
    private final Object pendingLock = new Object();
    private final AtomicLong nextRequestId = new AtomicLong(0L);
    private final ConcurrentHashMap<Long, Pending> pending = new ConcurrentHashMap<Long, Pending>();
    private volatile Listener listener;
    private volatile boolean closed;
    private final Thread readerThread;

    public CsClient(String host, int port) throws IOException {
        this(host, port, null);
    }

    public CsClient(String host, int port, Listener listener) throws IOException {
        this.host = host;
        this.port = port;
        this.listener = listener;
        Socket connected = new Socket();
        try {
            connected.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            connected.setTcpNoDelay(true);
            connected.setKeepAlive(true);
        } catch (IOException e) {
            try {
                connected.close();
            } catch (IOException ignored) {
                // Keep the connection failure.
            }
            throw e;
        }
        this.socket = connected;
        this.input = new DataInputStream(new BufferedInputStream(connected.getInputStream()));
        this.output = new DataOutputStream(new BufferedOutputStream(connected.getOutputStream()));
        this.readerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                readLoop();
            }
        }, "myqq-client-reader");
        this.readerThread.setDaemon(true);
        this.readerThread.start();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public boolean isClosed() {
        return closed;
    }

    /**
     * Sends a request and waits for its matching response. Server error
     * responses are thrown as {@link ApiException}.
     */
    public Map<String, Object> request(String action, Map<String, Object> data)
            throws IOException, ApiException, InterruptedException {
        if (closed) {
            throw new IOException("与服务器的连接已断开。");
        }
        long requestId = nextRequestId.incrementAndGet();
        Pending item = new Pending();
        synchronized (pendingLock) {
            if (closed) {
                throw new IOException("与服务器的连接已断开。");
            }
            pending.put(Long.valueOf(requestId), item);
        }
        boolean removed = false;
        try {
            Map<String, Object> frame = new LinkedHashMap<String, Object>();
            frame.put("type", "request");
            frame.put("requestId", requestId);
            frame.put("action", action);
            frame.put("data", data == null ? Collections.emptyMap() : data);
            try {
                synchronized (writeLock) {
                    if (closed) {
                        throw new IOException("与服务器的连接已断开。");
                    }
                    LengthFramedIO.writeFrame(output, frame);
                }
            } catch (IOException e) {
                close();
                throw e;
            }
            boolean arrived;
            try {
                arrived = item.latch.await(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            }
            if (!arrived) {
                close();
                throw new IOException("服务器响应超时（" + REQUEST_TIMEOUT_SECONDS + " 秒），请检查服务端。");
            }
            if (item.failure != null) {
                throw item.failure;
            }
            Map<String, Object> response = item.response;
            if (response == null) {
                throw new IOException("服务器没有返回有效响应。");
            }
            if (!Values.booleanValue(response, "ok", false)) {
                throw new ApiException(Values.string(response, "code", "ERROR"),
                        Values.string(response, "message", "请求失败。"));
            }
            return Values.map(response.get("data"));
        } finally {
            synchronized (pendingLock) {
                removed = pending.remove(Long.valueOf(requestId)) == null;
            }
        }
    }

    public Map<String, Object> request(String action) throws IOException, ApiException, InterruptedException {
        return request(action, Collections.<String, Object>emptyMap());
    }

    private void readLoop() {
        String reason = "与服务器的连接已断开。";
        try {
            while (!closed) {
                Map<String, Object> frame = LengthFramedIO.readFrame(input);
                if (frame == null) {
                    reason = "与服务器的连接已断开（服务端关闭了连接）。";
                    break;
                }
                String type = Values.string(frame, "type", "");
                if ("response".equals(type)) {
                    long id = Values.longValue(frame, "requestId", -1L);
                    Pending item;
                    synchronized (pendingLock) {
                        item = pending.remove(Long.valueOf(id));
                    }
                    if (item != null) {
                        item.response = frame;
                        item.latch.countDown();
                    }
                } else if ("event".equals(type)) {
                    final Listener current = listener;
                    if (current != null) {
                        try {
                            current.onEvent(Values.string(frame, "event", ""),
                                    Values.map(frame.get("data")));
                        } catch (RuntimeException ignored) {
                            // A UI event callback must not stop response dispatching.
                        }
                    }
                }
            }
        } catch (IOException e) {
            String detail = e.getMessage();
            reason = "与服务器的连接已断开" + (detail == null || detail.trim().length() == 0 ? "。" : "：" + detail);
        } catch (RuntimeException e) {
            reason = "读取服务器数据失败：" + e.getMessage();
        } finally {
            boolean notify;
            synchronized (stateLock) {
                notify = !closed;
                closed = true;
            }
            closeSocketQuietly();
            failPending(new IOException(reason));
            if (notify) {
                Listener current = listener;
                if (current != null) {
                    try {
                        current.onDisconnected(reason);
                    } catch (RuntimeException ignored) {
                        // Listener UI can recover independently.
                    }
                }
            }
        }
    }

    private void failPending(IOException failure) {
        for (Long key : new java.util.ArrayList<Long>(pending.keySet())) {
            Pending item = pending.remove(key);
            if (item != null) {
                item.failure = failure;
                item.latch.countDown();
            }
        }
    }

    @Override
    public void close() {
        boolean first;
        synchronized (stateLock) {
            first = !closed;
            closed = true;
        }
        closeSocketQuietly();
        failPending(new IOException("与服务器的连接已关闭。"));
        if (first) {
            readerThread.interrupt();
        }
    }

    private void closeSocketQuietly() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Best effort.
        }
    }

    private static final class Pending {
        private final CountDownLatch latch = new CountDownLatch(1);
        private volatile Map<String, Object> response;
        private volatile IOException failure;
    }
}
