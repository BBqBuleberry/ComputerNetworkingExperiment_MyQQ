package myqq.p2p;

import myqq.common.Json;

import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.BindException;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One-to-one TCP engine for the P2P version.
 *
 * <p>Both computers run the same code. In AUTO mode the numerically smaller
 * IPv4 address listens and the larger one connects. A newline-delimited JSON
 * frame is used, written through an explicit UTF-8 writer. The TCP connection is
 * full duplex: one reader loop receives, while {@link #send(String)} writes on
 * the calling thread under a write lock.</p>
 */
public final class P2PEngine {
    public enum Role {
        AUTO, LISTEN, CONNECT
    }

    public enum State {
        IDLE, WAITING, CONNECTING, CONNECTED
    }

    public interface Listener {
        void onStateChanged(State state, String message);

        void onConnected(String peerName, Role actualRole);

        void onMessage(Message message);

        default void onError(String message) {
            // Optional callback.
        }
    }

    public static final class Config {
        private final Inet4Address localIp;
        private final Inet4Address peerIp;
        private final int port;
        private final String nickname;
        private final Role role;

        public Config(String localIp, String peerIp, int port, String nickname, Role role) {
            if (nickname == null) {
                throw new IllegalArgumentException("昵称不能为空");
            }
            String name = nickname.trim();
            if (name.length() == 0) {
                throw new IllegalArgumentException("昵称不能为空");
            }
            if (name.length() > 24) {
                throw new IllegalArgumentException("昵称不能超过 24 个字符");
            }
            if (port < 1 || port > 65535) {
                throw new IllegalArgumentException("端口必须在 1～65535 之间");
            }
            if (role == null) {
                throw new IllegalArgumentException("请选择角色");
            }
            this.localIp = NetworkUtil.parseIPv4(localIp);
            this.peerIp = NetworkUtil.parseIPv4(peerIp);
            this.port = port;
            this.nickname = name;
            this.role = role;
        }

        public Inet4Address getLocalIp() {
            return localIp;
        }

        public Inet4Address getPeerIp() {
            return peerIp;
        }

        public int getPort() {
            return port;
        }

        public String getNickname() {
            return nickname;
        }

        public Role getRole() {
            return role;
        }
    }

    public static final class Message {
        private final String from;
        private final String text;
        private final String time;

        Message(String from, String text, String time) {
            this.from = from;
            this.text = text;
            this.time = time;
        }

        public String getFrom() {
            return from;
        }

        public String getText() {
            return text;
        }

        public String getTime() {
            return time;
        }
    }

    public static final int MAX_MESSAGE_CHARS = 2000;
    private static final int MAX_LINE_BYTES = 64 * 1024;
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int HANDSHAKE_TIMEOUT_MS = 5000;
    private static final long RETRY_DELAY_MS = 1000L;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Object lifecycleLock = new Object();
    private final Object writeLock = new Object();
    private volatile Listener listener;
    private volatile boolean running;
    private volatile State state = State.IDLE;
    private volatile Thread worker;
    private volatile ServerSocket serverSocket;
    private volatile Socket socket;
    private volatile Writer writer;
    private volatile String localNickname = "我";
    private volatile String peerName = "";
    private volatile Role actualRole = Role.LISTEN;

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public State getState() {
        return state;
    }

    public String getPeerName() {
        return peerName;
    }

    public Role getActualRole() {
        return actualRole;
    }

    /**
     * Resolves AUTO using unsigned IPv4 comparison. Smaller address listens.
     */
    public static Role resolveRole(Config config) {
        if (config.getRole() != Role.AUTO) {
            return config.getRole();
        }
        int comparison = NetworkUtil.compareIPv4(config.getLocalIp(), config.getPeerIp());
        if (comparison == 0) {
            throw new IllegalArgumentException("本机 IP 与对方 IP 相同，自动模式无法判断角色。"
                    + "同一台电脑演示时请手动选择“本机监听”和“主动连接”。");
        }
        return comparison < 0 ? Role.LISTEN : Role.CONNECT;
    }

    public void start(Config config) {
        if (config == null) {
            throw new IllegalArgumentException("连接配置不能为空");
        }
        final Role effectiveRole = resolveRole(config);
        synchronized (lifecycleLock) {
            if (worker != null) {
                throw new IllegalStateException("当前已有连接任务，请先断开");
            }
            localNickname = config.getNickname();
            actualRole = effectiveRole;
            peerName = "";
            running = true;
            Thread thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    runSession(config, effectiveRole);
                }
            }, "myqq-p2p-session");
            thread.setDaemon(true);
            worker = thread;
            thread.start();
        }
    }

    public void stop() {
        Thread thread;
        synchronized (lifecycleLock) {
            running = false;
            thread = worker;
        }
        closeQuietly(serverSocket);
        closeQuietly(socket);
        if (thread != null) {
            thread.interrupt();
        }
    }

    /**
     * Sends one text message. Returns false if not connected or the write failed.
     * Empty text and text longer than 2000 characters are rejected before sending.
     */
    public boolean send(String text) {
        if (text == null || text.trim().length() == 0) {
            throw new IllegalArgumentException("消息不能为空");
        }
        if (text.length() > MAX_MESSAGE_CHARS) {
            throw new IllegalArgumentException("单条消息不能超过 " + MAX_MESSAGE_CHARS + " 个字符");
        }
        if (state != State.CONNECTED) {
            return false;
        }
        Map<String, Object> frame = new LinkedHashMap<String, Object>();
        frame.put("type", "chat");
        frame.put("from", localNickname);
        frame.put("text", text);
        frame.put("time", LocalDateTime.now().format(TIME_FORMAT));
        try {
            synchronized (writeLock) {
                Writer current = writer;
                if (current == null || state != State.CONNECTED) {
                    return false;
                }
                writeLine(current, frame);
                current.flush();
            }
            return true;
        } catch (IOException e) {
            closeQuietly(socket);
            return false;
        }
    }

    private void runSession(Config config, Role effectiveRole) {
        Socket active = null;
        ServerSocket listenerSocket = null;
        String finalMessage = "已断开连接";
        boolean reportError = false;
        try {
            if (effectiveRole == Role.LISTEN) {
                listenerSocket = new ServerSocket();
                listenerSocket.setReuseAddress(true);
                listenerSocket.bind(new InetSocketAddress(config.getLocalIp(), config.getPort()), 1);
                listenerSocket.setSoTimeout(500);
                serverSocket = listenerSocket;
                changeState(State.WAITING,
                        "正在监听 " + config.getLocalIp().getHostAddress() + ":" + config.getPort() + "，等待对方连接…");
                while (running) {
                    try {
                        active = listenerSocket.accept();
                        break;
                    } catch (SocketTimeoutException ignored) {
                        // Poll the running flag so Stop remains responsive.
                    }
                }
            } else {
                int attempt = 0;
                while (running) {
                    attempt++;
                    changeState(State.CONNECTING, "第 " + attempt + " 次尝试连接 "
                            + config.getPeerIp().getHostAddress() + ":" + config.getPort() + " …");
                    Socket candidate = new Socket();
                    socket = candidate;
                    try {
                        candidate.bind(new InetSocketAddress(config.getLocalIp(), 0));
                        candidate.connect(new InetSocketAddress(config.getPeerIp(), config.getPort()),
                                CONNECT_TIMEOUT_MS);
                        active = candidate;
                        break;
                    } catch (IOException e) {
                        closeQuietly(candidate);
                        socket = null;
                        if (!running) {
                            break;
                        }
                        changeState(State.CONNECTING, "第 " + attempt + " 次连接未成功，"
                                + (RETRY_DELAY_MS / 1000) + " 秒后自动重试（" + shortReason(e) + "）");
                        try {
                            Thread.sleep(RETRY_DELAY_MS);
                        } catch (InterruptedException interrupted) {
                            if (!running) {
                                break;
                            }
                        }
                    }
                }
            }

            if (active == null || !running) {
                if (!running) {
                    finalMessage = "已停止本次连接";
                }
                return;
            }
            socket = active;
            active.setTcpNoDelay(true);
            active.setKeepAlive(true);
            active.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
            InputStream input = new BufferedInputStream(active.getInputStream());

            Map<String, Object> hello = new LinkedHashMap<String, Object>();
            hello.put("type", "hello");
            hello.put("version", 1L);
            hello.put("name", localNickname);
            synchronized (writeLock) {
                writer = new BufferedWriter(new OutputStreamWriter(active.getOutputStream(), StandardCharsets.UTF_8));
                writeLine(writer, hello);
                writer.flush();
            }

            String helloText = readLine(input, MAX_LINE_BYTES);
            if (helloText == null) {
                throw new IOException("对方在握手时关闭了连接");
            }
            Map<String, Object> helloFrame;
            try {
                helloFrame = Json.parseObject(helloText);
            } catch (RuntimeException e) {
                throw new IOException("对方发送的不是有效的 MyQQ 握手数据");
            }
            if (!"hello".equals(helloFrame.get("type")) || !(helloFrame.get("name") instanceof String)) {
                throw new IOException("对方不是 MyQQ P2P 程序，或版本不兼容");
            }
            String name = (String) helloFrame.get("name");
            if (name.trim().length() == 0) {
                name = "对方";
            }
            peerName = name.length() > 24 ? name.substring(0, 24) : name;
            active.setSoTimeout(0);
            changeState(State.CONNECTED, "已与 " + peerName + " 建立 TCP 直连（本机为"
                    + (effectiveRole == Role.LISTEN ? "监听方" : "连接方") + "）");
            fireConnected();

            while (running) {
                String line = readLine(input, MAX_LINE_BYTES);
                if (line == null) {
                    finalMessage = "对方已离开，连接结束";
                    break;
                }
                Map<String, Object> frame;
                try {
                    frame = Json.parseObject(line);
                } catch (RuntimeException e) {
                    throw new IOException("收到无法识别的数据，连接已关闭");
                }
                if ("chat".equals(frame.get("type"))) {
                    Object from = frame.get("from");
                    Object text = frame.get("text");
                    Object time = frame.get("time");
                    if (!(text instanceof String) || ((String) text).length() > MAX_MESSAGE_CHARS) {
                        throw new IOException("对方消息格式不正确或超过长度限制");
                    }
                    String sender = from instanceof String ? (String) from : peerName;
                    String timestamp = time instanceof String ? (String) time : LocalDateTime.now().format(TIME_FORMAT);
                    fireMessage(new Message(sender, (String) text, timestamp));
                }
            }
        } catch (SocketTimeoutException e) {
            if (running) {
                reportError = true;
                finalMessage = "握手超时：对方没有按 MyQQ P2P 协议回应";
            } else {
                finalMessage = "已停止本次连接";
            }
        } catch (BindException e) {
            if (running) {
                reportError = true;
                finalMessage = "无法监听端口 " + config.getPort() + "：端口已被占用或被系统禁止（" + shortReason(e) + "）";
            }
        } catch (IOException e) {
            if (running) {
                reportError = true;
                finalMessage = "连接异常结束：" + shortReason(e);
            } else {
                finalMessage = "已停止本次连接";
            }
        } catch (RuntimeException e) {
            if (running) {
                reportError = true;
                finalMessage = "连接异常结束：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
        } finally {
            running = false;
            closeQuietly(active);
            closeQuietly(listenerSocket);
            closeQuietly(serverSocket);
            socket = null;
            serverSocket = null;
            synchronized (writeLock) {
                writer = null;
            }
            state = State.IDLE;
            synchronized (lifecycleLock) {
                if (worker == Thread.currentThread()) {
                    worker = null;
                }
            }
            if (reportError) {
                Listener current = listener;
                if (current != null) {
                    try {
                        current.onError(finalMessage);
                    } catch (RuntimeException ignored) {
                        // A broken UI callback must not leave engine state inconsistent.
                    }
                }
            }
            fireState(State.IDLE, finalMessage);
        }
    }

    private void changeState(State newState, String message) {
        state = newState;
        fireState(newState, message);
    }

    private void fireState(State newState, String message) {
        Listener current = listener;
        if (current != null) {
            try {
                current.onStateChanged(newState, message);
            } catch (RuntimeException ignored) {
                // UI exceptions must not kill the network worker.
            }
        }
    }

    private void fireConnected() {
        Listener current = listener;
        if (current != null) {
            try {
                current.onConnected(peerName, actualRole);
            } catch (RuntimeException ignored) {
                // Ignore UI callback failures.
            }
        }
    }

    private void fireMessage(Message message) {
        Listener current = listener;
        if (current != null) {
            try {
                current.onMessage(message);
            } catch (RuntimeException ignored) {
                // Ignore UI callback failures.
            }
        }
    }

    private static void writeLine(Writer out, Object value) throws IOException {
        String json = Json.stringify(value);
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_LINE_BYTES) {
            throw new IOException("消息编码后超过单帧上限");
        }
        out.write(json);
        out.write('\n');
    }

    /** Reads up to one LF-terminated UTF-8 line, enforcing a hard byte limit. */
    private static String readLine(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(256);
        while (true) {
            int b = in.read();
            if (b == -1) {
                if (buffer.size() == 0) {
                    return null;
                }
                throw new IOException("对方发送的数据不完整（缺少换行符）");
            }
            if (b == '\n') {
                byte[] bytes = buffer.toByteArray();
                int length = bytes.length;
                if (length > 0 && bytes[length - 1] == '\r') {
                    length--;
                }
                return new String(bytes, 0, length, StandardCharsets.UTF_8);
            }
            if (buffer.size() >= maxBytes) {
                throw new IOException("收到的单帧数据超过 " + maxBytes + " 字节上限");
            }
            buffer.write(b);
        }
    }

    private static String shortReason(Throwable error) {
        String message = error.getMessage();
        if (error instanceof SocketTimeoutException) {
            return "连接超时";
        }
        if (error instanceof ConnectException) {
            return "对方未监听或拒绝连接";
        }
        if (error instanceof BindException) {
            return "端口被占用或无权限";
        }
        if (message == null || message.trim().length() == 0) {
            return error.getClass().getSimpleName();
        }
        return message.length() > 80 ? message.substring(0, 80) + "…" : message;
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
                // Best effort close.
            }
        }
    }
}
