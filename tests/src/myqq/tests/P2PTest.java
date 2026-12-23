package myqq.tests;

import myqq.p2p.NetworkUtil;
import myqq.p2p.P2PEngine;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Tests the real P2P engine over loopback aliases without opening any window. */
final class P2PTest {
    private P2PTest() {
    }

    static void runAll() {
        TestSupport.section("P2P：IPv4 自动分角色与双向 TCP 聊天");
        TestSupport.run("P2P：小 IP 监听、大 IP 连接，按无符号数值比较而非字符串", new TestSupport.TestBody() {
            @Override
            public void run() {
                P2PEngine.Config smaller = new P2PEngine.Config("192.168.1.9", "192.168.1.10", 19090, "甲",
                        P2PEngine.Role.AUTO);
                P2PEngine.Config larger = new P2PEngine.Config("192.168.1.10", "192.168.1.9", 19090, "乙",
                        P2PEngine.Role.AUTO);
                TestSupport.equal(P2PEngine.Role.LISTEN, P2PEngine.resolveRole(smaller), ".9 小于 .10，应监听");
                TestSupport.equal(P2PEngine.Role.CONNECT, P2PEngine.resolveRole(larger), ".10 较大，应连接");
                TestSupport.equal(P2PEngine.Role.CONNECT,
                        P2PEngine.resolveRole(new P2PEngine.Config("192.168.1.9", "192.168.1.10", 19090, "甲",
                                P2PEngine.Role.CONNECT)), "手动角色优先于自动比较");
                try {
                    P2PEngine.resolveRole(new P2PEngine.Config("127.0.0.1", "127.0.0.1", 19090, "甲",
                            P2PEngine.Role.AUTO));
                    throw new AssertionError("相同 IP 的自动模式应提示改用手动角色");
                } catch (IllegalArgumentException expected) {
                    TestSupport.check(expected.getMessage().contains("手动"), "提示应说明改用手动角色");
                }
            }
        });

        TestSupport.run("P2P：非法 IP/端口/昵称/消息长度被本机校验", new TestSupport.TestBody() {
            @Override
            public void run() {
                String[][] badIps = {{"192.168.1", "192.168.2"}, {"256.1.1.1", "300.1.1.1"},
                        {"192.168.1.2.3", "abc"}, {"", "192.168.1"}};
                for (String[] pair : badIps) {
                    try {
                        NetworkUtil.parseIPv4(pair[0]);
                        throw new AssertionError("应拒绝非法 IPv4：" + pair[0]);
                    } catch (IllegalArgumentException expected) {
                        // expected
                    }
                    try {
                        NetworkUtil.parseIPv4(pair[1]);
                        throw new AssertionError("应拒绝非法 IPv4：" + pair[1]);
                    } catch (IllegalArgumentException expected) {
                        // expected
                    }
                }
                int[][] badPorts = {{0}, {65536}, {-1}};
                for (int[] port : badPorts) {
                    try {
                        new P2PEngine.Config("127.0.0.1", "127.0.0.2", port[0], "甲", P2PEngine.Role.AUTO);
                        throw new AssertionError("应拒绝非法端口");
                    } catch (IllegalArgumentException expected) {
                        // expected
                    }
                }
                P2PEngine engine = new P2PEngine();
                try {
                    engine.send("   ");
                    throw new AssertionError("空消息应被拒绝");
                } catch (IllegalArgumentException expected) {
                    // expected
                }
                StringBuilder longText = new StringBuilder();
                for (int i = 0; i < P2PEngine.MAX_MESSAGE_CHARS + 1; i++) {
                    longText.append('字');
                }
                try {
                    engine.send(longText.toString());
                    throw new AssertionError("超长消息应被拒绝");
                } catch (IllegalArgumentException expected) {
                    // expected
                }
                TestSupport.check(!engine.send("未连接时返回 false"), "未连接发送应返回 false");
            }
        });

        TestSupport.run("P2P：连接方先启动并自动重试，两实例通过真实 TCP 全双工互发中文", new TestSupport.TestBody() {
            @Override
            public void run() throws Exception {
                int port = freePort();
                P2PEngine left = new P2PEngine();
                P2PEngine right = new P2PEngine();
                Capture lc = new Capture(1);
                Capture rc = new Capture(1);
                left.setListener(lc);
                right.setListener(rc);

                // 127.0.0.1 < 127.0.0.2: left is listener, right is connector.
                P2PEngine.Config leftConfig = new P2PEngine.Config("127.0.0.1", "127.0.0.2", port, "甲同学",
                        P2PEngine.Role.AUTO);
                P2PEngine.Config rightConfig = new P2PEngine.Config("127.0.0.2", "127.0.0.1", port, "乙同学",
                        P2PEngine.Role.AUTO);
                try {
                    // Start the connector first: it must retry until the listener appears.
                    right.start(rightConfig);
                    TestSupport.check(rc.firstConnecting.await(5, TimeUnit.SECONDS),
                            "连接方应很快进入 CONNECTING 并开始重试");
                    Thread.sleep(1200L);
                    left.start(leftConfig);

                    TestSupport.check(lc.connected.await(12, TimeUnit.SECONDS), "监听方应在超时前建立连接");
                    TestSupport.check(rc.connected.await(12, TimeUnit.SECONDS), "连接方应自动重试成功");
                    TestSupport.equal(P2PEngine.Role.LISTEN, left.getActualRole(), "左端实际角色为监听");
                    TestSupport.equal(P2PEngine.Role.CONNECT, right.getActualRole(), "右端实际角色为连接");
                    TestSupport.equal("乙同学", left.getPeerName(), "监听方收到的对方昵称");
                    TestSupport.equal("甲同学", right.getPeerName(), "连接方收到的对方昵称");

                    String fromLeft = "甲：你好！这是第一行\n第二行带 \"引号\" 和反斜杠 \\，还有表情 😀";
                    String fromRight = "乙：收到！这是反向消息。";
                    TestSupport.check(left.send(fromLeft), "监听方 send 应成功");
                    TestSupport.check(right.send(fromRight), "连接方 send 应成功");
                    P2PEngine.Message toRight = rc.messages.poll(6, TimeUnit.SECONDS);
                    P2PEngine.Message toLeft = lc.messages.poll(6, TimeUnit.SECONDS);
                    TestSupport.check(toRight != null, "连接方应收到监听方消息");
                    TestSupport.equal(fromLeft, toRight.getText(), "监听→连接 消息正文（含换行/引号/表情）");
                    TestSupport.equal("甲同学", toRight.getFrom(), "收到消息的发送者昵称");
                    TestSupport.check(toRight.getTime() != null && toRight.getTime().length() >= 19, "消息带时间");
                    TestSupport.check(toLeft != null, "监听方应收到连接方消息");
                    TestSupport.equal(fromRight, toLeft.getText(), "连接→监听 消息正文");
                    TestSupport.equal("乙同学", toLeft.getFrom(), "反向消息发送者");

                    // Stopping one side must produce EOF/IDLE on the other side.
                    left.stop();
                    TestSupport.check(lc.idle.await(6, TimeUnit.SECONDS), "监听方 stop 后回到 IDLE");
                    TestSupport.check(rc.idle.await(6, TimeUnit.SECONDS), "连接方应检测到对方离开并回到 IDLE");
                    TestSupport.check(rc.errors.isEmpty(), "正常断开不应触发 onError: " + rc.errors);
                } finally {
                    left.stop();
                    right.stop();
                    lc.idle.await(2, TimeUnit.SECONDS);
                    rc.idle.await(2, TimeUnit.SECONDS);
                }
            }
        });

        TestSupport.run("P2P：本机地址枚举至少包含回环，推荐地址可计算", new TestSupport.TestBody() {
            @Override
            public void run() {
                List<String> addresses = NetworkUtil.localIPv4Addresses();
                TestSupport.check(addresses.contains("127.0.0.1"), "本机 IPv4 列表应包含 127.0.0.1 方便单机演示");
                for (String address : addresses) {
                    NetworkUtil.parseIPv4(address);
                }
                String recommended = NetworkUtil.recommendedLocalAddress("127.0.0.1");
                NetworkUtil.parseIPv4(recommended);
                TestSupport.check(recommended.startsWith("127."), "127.0.0.1 的推荐本机地址应为回环地址");
            }
        });
    }

    private static int freePort() throws Exception {
        ServerSocket probe = new ServerSocket();
        try {
            probe.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 1);
            return probe.getLocalPort();
        } finally {
            probe.close();
        }
    }

    private static final class Capture implements P2PEngine.Listener {
        private final CountDownLatch connected;
        private final CountDownLatch idle = new CountDownLatch(1);
        private final CountDownLatch firstConnecting = new CountDownLatch(1);
        private final LinkedBlockingQueue<P2PEngine.Message> messages = new LinkedBlockingQueue<P2PEngine.Message>();
        private final List<String> errors = new CopyOnWriteArrayList<String>();
        private final AtomicInteger connectingCount = new AtomicInteger();

        private Capture(int connectedCount) {
            this.connected = new CountDownLatch(connectedCount);
        }

        @Override
        public void onStateChanged(P2PEngine.State state, String message) {
            if (state == P2PEngine.State.CONNECTING) {
                connectingCount.incrementAndGet();
                firstConnecting.countDown();
            } else if (state == P2PEngine.State.IDLE) {
                idle.countDown();
            }
        }

        @Override
        public void onConnected(String peerName, P2PEngine.Role actualRole) {
            connected.countDown();
        }

        @Override
        public void onMessage(P2PEngine.Message message) {
            messages.add(message);
        }

        @Override
        public void onError(String message) {
            errors.add(message);
        }
    }
}
