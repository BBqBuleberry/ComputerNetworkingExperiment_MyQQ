package myqq.cs.server;

import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Thread-per-client TCP server. It owns the listening socket and the session
 * registry; each accepted socket is served by a {@link ClientHandler}.
 */
public final class ChatServer {
    public interface Listener {
        void onLog(String message);

        void onStateChanged(boolean running);

        void onDataChanged();
    }

    private static final Listener QUIET_LISTENER = new Listener() {
        @Override
        public void onLog(String message) {
        }

        @Override
        public void onStateChanged(boolean running) {
        }

        @Override
        public void onDataChanged() {
        }
    };

    private final Database database;
    private final Listener listener;
    private final ConcurrentHashMap<Long, ClientHandler> sessions =
            new ConcurrentHashMap<Long, ClientHandler>();
    private volatile boolean running;
    private volatile ServerSocket serverSocket;
    private volatile Thread acceptThread;
    private volatile ExecutorService executor;

    public ChatServer(Database database, Listener listener) {
        if (database == null) {
            throw new IllegalArgumentException("数据库不能为空");
        }
        this.database = database;
        this.listener = listener == null ? QUIET_LISTENER : listener;
    }

    /**
     * Binds the listening socket and starts accepting clients. Must be called
     * once per ChatServer instance; create a new instance after stop().
     */
    public synchronized void start(String bindAddress, int port) throws IOException {
        if (running) {
            throw new IllegalStateException("服务端已经在运行");
        }
        try {
            database.resetAllPresenceOffline();
        } catch (SQLException e) {
            throw new IOException("数据库初始化失败：" + e.getMessage(), e);
        }
        ServerSocket socket = new ServerSocket();
        try {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(bindAddress, port), 50);
        } catch (IOException e) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Preserve bind error.
            }
            throw e;
        }
        this.serverSocket = socket;
        this.running = true;
        this.executor = Executors.newCachedThreadPool(new ThreadFactory() {
            private int counter;

            @Override
            public synchronized Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "myqq-client-" + (++counter));
                thread.setDaemon(true);
                return thread;
            }
        });
        fireLog("服务端已启动，正在监听 " + bindAddress + ":" + socket.getLocalPort());
        fireState(true);
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                acceptLoop();
            }
        }, "myqq-accept");
        thread.setDaemon(true);
        this.acceptThread = thread;
        thread.start();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                socket.setTcpNoDelay(true);
                socket.setKeepAlive(true);
                ClientHandler handler = new ClientHandler(this, database, socket);
                executor.execute(handler);
            } catch (RejectedExecutionException e) {
                if (running) {
                    fireLog("线程池已关闭，停止接收新客户端");
                }
                break;
            } catch (IOException e) {
                if (running) {
                    fireLog("接受连接失败：" + shortReason(e));
                }
                if (serverSocket == null || serverSocket.isClosed()) {
                    break;
                }
            } catch (RuntimeException e) {
                if (running) {
                    fireLog("服务端接受连接异常：" + e.getMessage());
                }
            }
        }
    }

    /** Stops listening, closes all client sockets, and waits briefly for cleanup. */
    public void stop() {
        Thread thread;
        ServerSocket socket;
        ExecutorService pool;
        synchronized (this) {
            if (!running && serverSocket == null) {
                return;
            }
            running = false;
            thread = acceptThread;
            socket = serverSocket;
            pool = executor;
        }
        closeQuietly(socket);
        for (ClientHandler handler : new ArrayList<ClientHandler>(sessions.values())) {
            handler.kick(null);
        }
        if (pool != null) {
            pool.shutdownNow();
            try {
                pool.awaitTermination(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        // Usually empty now. Close any handler that arrived late.
        for (ClientHandler handler : new ArrayList<ClientHandler>(sessions.values())) {
            handler.kick(null);
        }
        sessions.clear();
        fireLog("服务端已停止");
        fireState(false);
    }

    public boolean isRunning() {
        return running;
    }

    ClientHandler registerSession(long userId, ClientHandler handler) {
        return sessions.put(userId, handler);
    }

    boolean unregisterSession(long userId, ClientHandler handler) {
        return sessions.remove(userId, handler);
    }

    boolean isCurrentSession(long userId, ClientHandler handler) {
        return sessions.get(userId) == handler;
    }

    boolean sendEvent(long userId, String event, Map<String, Object> data) {
        ClientHandler handler = sessions.get(userId);
        return handler != null && handler.sendEvent(event, data);
    }

    /**
     * Tells all currently connected friends that a friend's profile/presence or
     * the friend list changed, so their Swing tables can re-query the server.
     */
    void notifyFriendsChanged(long changedUserId) {
        try {
            List<UserInfo> friends = database.getFriends(changedUserId);
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("userId", changedUserId);
            for (UserInfo friend : friends) {
                sendEvent(friend.getId(), Protocol.EVENT_FRIENDS_CHANGED, data);
            }
        } catch (SQLException e) {
            fireLog("通知好友刷新失败：" + e.getMessage());
        }
    }

    void fireLog(String message) {
        try {
            listener.onLog(message);
        } catch (RuntimeException ignored) {
            // A UI logger failure must not break networking.
        }
    }

    void fireDataChanged() {
        try {
            listener.onDataChanged();
        } catch (RuntimeException ignored) {
            // A UI refresh failure must not break networking.
        }
    }

    private void fireState(boolean state) {
        try {
            listener.onStateChanged(state);
        } catch (RuntimeException ignored) {
            // A UI state callback failure must not break networking.
        }
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
                // Best effort.
            }
        }
    }

    private static String shortReason(Throwable e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
