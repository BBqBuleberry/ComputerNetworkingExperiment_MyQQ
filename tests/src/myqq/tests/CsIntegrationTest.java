package myqq.tests;

import myqq.cs.client.CsClient;
import myqq.cs.server.ChatServer;
import myqq.cs.server.Database;
import myqq.cs.server.PasswordHasher;
import myqq.cs.shared.ChatMessage;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;
import myqq.cs.shared.Values;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * End-to-end C/S test with real TCP sockets, real SQLite storage and no GUI.
 * All clients are separate TCP connections; no server method is called directly
 * for the business flow apart from starting/stopping the listener.
 */
final class CsIntegrationTest {
    private static final String ALICE_PW = "Alice#2026";
    private static final String BOB_PW = "Bobby#2026";
    private static final String CHARLIE_PW = "Charlie#2026";
    private static final long ALICE = 1001L;
    private static final long BOB = 1002L;
    private static final long CHARLIE = 1003L;

    private CsIntegrationTest() {
    }

    static void runAll() {
        TestSupport.section("密码与 C/S 端到端流程");
        TestSupport.run("密码：PBKDF2 加盐哈希，正确密码通过、错误/篡改哈希拒绝", new TestSupport.TestBody() {
            @Override
            public void run() {
                PasswordHasher hasher = new PasswordHasher();
                String first = hasher.hash("MyQQ-pass-2026");
                String second = hasher.hash("MyQQ-pass-2026");
                TestSupport.check(first.startsWith("pbkdf2-sha1$120000$"), "哈希格式应带算法与迭代次数");
                TestSupport.check(!first.equals(second), "相同密码两次哈希应因随机盐而不同");
                TestSupport.check(!first.contains("MyQQ-pass-2026"), "哈希文本不能包含原密码");
                TestSupport.check(hasher.verify("MyQQ-pass-2026", first), "正确密码应通过");
                TestSupport.check(hasher.verify("MyQQ-pass-2026", second), "第二个盐也应通过");
                TestSupport.check(!hasher.verify("myqq-pass-2026", first), "密码大小写敏感");
                TestSupport.check(!hasher.verify("MyQQ-pass-2027", first), "错误密码必须拒绝");
                TestSupport.check(!hasher.verify("MyQQ-pass-2026", first.substring(0, first.length() - 2) + "xx"),
                        "哈希被篡改必须拒绝");
                TestSupport.check(!hasher.verify("MyQQ-pass-2026", "not-a-valid-hash"), "格式错误返回 false 而非异常");
            }
        });

        TestSupport.run("C/S：注册→登录→好友→资料→在线/离线聊天→入库→重开数据库全部通过", new TestSupport.TestBody() {
            @Override
            public void run() throws Exception {
                runMainFlow();
            }
        });
    }

    private static void runMainFlow() throws Exception {
        Path tempDir = Files.createTempDirectory("myqq-cs-it-");
        final String dbPath = tempDir.resolve("myqq-test.db").toString();
        Database db = null;
        ChatServer server = null;
        final List<TestClient> clients = new ArrayList<TestClient>();
        try {
            db = Database.sqlite(dbPath, true);
            final List<String> logs = new CopyOnWriteArrayList<String>();
            final AtomicInteger dataChanges = new AtomicInteger();
            int port = freePort();
            server = new ChatServer(db, new ChatServer.Listener() {
                @Override
                public void onLog(String message) {
                    logs.add(message);
                }

                @Override
                public void onStateChanged(boolean running) {
                    // State is exercised by stop() below.
                }

                @Override
                public void onDataChanged() {
                    dataChanges.incrementAndGet();
                }
            });
            server.start("127.0.0.1", port);
            TestSupport.check(server.isRunning(), "服务端应处于运行状态");

            TestClient anon = newClient(port, clients);

            // ---------- lookup metadata and unauthenticated protection ----------
            Map<String, Object> meta = anon.req(Protocol.GET_META);
            TestSupport.equal(3, ((List<?>) meta.get("states")).size(), "UserState 应有 3 条种子");
            TestSupport.equal(12, ((List<?>) meta.get("stars")).size(), "Star 应有 12 星座");
            TestSupport.equal(4, ((List<?>) meta.get("bloodTypes")).size(), "BloodType 应有 4 条种子");
            TestSupport.equal(Protocol.NOT_LOGGED_IN, expectError(anon, Protocol.GET_FRIENDS).getCode(),
                    "未登录不能读取好友列表");
            TestSupport.equal(Protocol.NOT_LOGGED_IN, expectError(anon, Protocol.SEND_MESSAGE, "toUserId", BOB, "message", "x").getCode(),
                    "未登录不能发送消息");

            // ---------- registration validation and three accounts ----------
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(anon, Protocol.REGISTER,
                    "qq", 999L, "password", ALICE_PW, "nickname", "无效号", "sex", "保密", "age", 20).getCode(),
                    "QQ 号必须从 1000 开始");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(anon, Protocol.REGISTER,
                    "qq", 2001L, "password", "123", "nickname", "短密码", "sex", "保密", "age", 20).getCode(),
                    "过短密码应被服务端拒绝");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(anon, Protocol.REGISTER,
                    "qq", 2002L, "password", BOB_PW, "nickname", "坏星座", "sex", "保密", "age", 20, "starId", 999).getCode(),
                    "不存在的 StarId 应被拒绝");
            Map<String, Object> regAlice = anon.req(Protocol.REGISTER,
                    "qq", ALICE, "password", ALICE_PW, "nickname", "爱丽丝", "sex", "女", "age", 20);
            TestSupport.equal(ALICE, Values.longValue(Values.map(regAlice.get("user")), "id", -1), "注册返回 Alice");
            TestSupport.check(!Values.map(regAlice.get("user")).containsKey("password"), "响应不能带密码");
            TestSupport.check(regAlice.get("user") != null, "注册返回用户资料");
            anon.req(Protocol.REGISTER, "qq", BOB, "password", BOB_PW, "nickname", "小博", "sex", "男", "age", 21);
            anon.req(Protocol.REGISTER, "qq", CHARLIE, "password", CHARLIE_PW, "nickname", "查理", "sex", "保密", "age", 19);
            TestSupport.equal(Protocol.ALREADY_EXISTS, expectError(anon, Protocol.REGISTER,
                    "qq", ALICE, "password", "Another#2026", "nickname", "重复", "sex", "保密", "age", 20).getCode(),
                    "重复 QQ 号注册应返回 ALREADY_EXISTS");
            TestSupport.equal(Protocol.NOT_LOGGED_IN, expectError(anon, Protocol.LOGOUT).getCode(),
                    "未登录 logout 应被拒绝");
            anon.close();

            // Verify at the SQLite file level that LoginPwd is not plaintext.
            String storedAlicePassword = singleString(dbPath, "SELECT LoginPwd FROM Users WHERE Id=1001");
            TestSupport.check(storedAlicePassword.startsWith("pbkdf2-sha1$120000$"),
                    "LoginPwd 列应保存 PBKDF2 哈希，而不是明文");
            TestSupport.check(!storedAlicePassword.contains(ALICE_PW), "数据库文件不能出现原始密码");
            TestSupport.equal("3", singleString(dbPath, "SELECT COUNT(*) FROM Users"), "应有 3 个注册用户");
            TestSupport.equal("0", singleString(dbPath, "SELECT COUNT(*) FROM Friends"), "尚未加好友");
            TestSupport.equal("0", singleString(dbPath, "SELECT COUNT(*) FROM Messages"), "尚未发消息");

            // ---------- login errors and online state ----------
            TestClient alice = newClient(port, clients);
            TestSupport.equal(Protocol.INVALID_CREDENTIALS, expectError(alice, Protocol.LOGIN,
                    "qq", ALICE, "password", "Wrong#2026", "state", 1).getCode(), "错误密码不能登录");
            TestSupport.equal(Protocol.INVALID_CREDENTIALS, expectError(alice, Protocol.LOGIN,
                    "qq", 999999L, "password", "whatever", "state", 1).getCode(), "不存在的账号不能登录");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.LOGIN,
                    "qq", ALICE, "password", ALICE_PW, "state", 3).getCode(), "不能选择离线状态登录");
            Map<String, Object> aliceLogin = alice.req(Protocol.LOGIN,
                    "qq", ALICE, "password", ALICE_PW, "state", 1);
            UserInfo aliceInfo = UserInfo.fromMap(Values.map(aliceLogin.get("user")));
            TestSupport.equal("爱丽丝", aliceInfo.getNickname(), "Alice 登录昵称");
            TestSupport.equal("在线", aliceInfo.getDisplayState(), "Alice 状态应为在线");
            TestSupport.equal("127.0.0.1", aliceInfo.getUserIp(), "登录后应记录客户端 IP");
            TestSupport.check(aliceLogin.get("meta") instanceof Map, "登录响应应携带资料下拉选项");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.LOGIN,
                    "qq", ALICE, "password", ALICE_PW, "state", 1).getCode(), "同一连接不能重复登录");
            TestSupport.equal("在线", aliceInfo.getDisplayState(), "Alice 登录后的状态名称");

            TestClient bob = newClient(port, clients);
            Map<String, Object> bobLogin = bob.req(Protocol.LOGIN,
                    "qq", BOB, "password", BOB_PW, "state", 2);
            UserInfo bobInfo = UserInfo.fromMap(Values.map(bobLogin.get("user")));
            TestSupport.equal("忙碌", bobInfo.getDisplayState(), "Bob 选择忙碌登录");
            TestSupport.equal("2", singleString(dbPath, "SELECT UserState FROM Users WHERE Id=1002"), "忙碌状态入库");

            // ---------- search / add friend ----------
            Map<String, Object> byQq = alice.req(Protocol.SEARCH_USERS, "keyword", "1002");
            List<Object> byQqUsers = Values.list(byQq.get("users"));
            TestSupport.equal(1, byQqUsers.size(), "按 QQ 精确查找应返回 Bob 一人");
            TestSupport.equal(BOB, Values.longValue(Values.map(byQqUsers.get(0)), "id", -1), "查找结果 QQ");
            Map<String, Object> byNick = alice.req(Protocol.SEARCH_USERS, "keyword", "小博");
            TestSupport.equal(1, Values.list(byNick.get("users")).size(), "按昵称模糊查找应返回 Bob");
            Map<String, Object> byPartial = alice.req(Protocol.SEARCH_USERS, "keyword", "博");
            TestSupport.equal(1, Values.list(byPartial.get("users")).size(), "按昵称单字包含查找应返回 Bob");
            TestSupport.equal(0, Values.list(alice.req(Protocol.SEARCH_USERS, "keyword", "爱丽丝").get("users")).size(),
                    "查找结果不应包含自己");
            TestSupport.equal(0, Values.list(alice.req(Protocol.SEARCH_USERS, "keyword", "%").get("users")).size(),
                    "LIKE 通配符应按字面字符转义，不返回无关用户");
            TestSupport.equal(0, Values.list(alice.req(Protocol.SEARCH_USERS, "keyword", "不存在的人").get("users")).size(),
                    "无匹配返回空列表");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.SEARCH_USERS, "keyword", "   ").getCode(),
                    "空白关键词应拒绝");

            alice.drainEvents();
            bob.drainEvents();
            Map<String, Object> added = alice.req(Protocol.ADD_FRIEND, "targetId", BOB);
            TestSupport.equal(Boolean.FALSE, added.get("already"), "首次添加应为新好友");
            TestSupport.check(alice.awaitEvent(Protocol.EVENT_FRIENDS_CHANGED, null, 4000) != null,
                    "添加好友后 Alice 应收到好友刷新事件");
            TestSupport.check(bob.awaitEvent(Protocol.EVENT_FRIENDS_CHANGED, null, 4000) != null,
                    "被添加方 Bob 应实时收到好友刷新事件");
            TestSupport.equal(1, friendCount(alice), "Alice 好友数应 1");
            TestSupport.equal(1, friendCount(bob), "Bob 好友数应 1（双向添加）");
            List<Map<String, Object>> bobFriends = Values.mapList(bob.req(Protocol.GET_FRIENDS).get("friends"));
            TestSupport.equal(ALICE, Values.longValue(bobFriends.get(0), "id", -1), "Bob 的好友是 Alice");
            TestSupport.equal("在线", Values.string(bobFriends.get(0), "stateName", ""), "Bob 看到 Alice 在线");
            Map<String, Object> addedAgain = alice.req(Protocol.ADD_FRIEND, "targetId", BOB);
            TestSupport.equal(Boolean.TRUE, addedAgain.get("already"), "重复添加应为 already=true");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.ADD_FRIEND,
                    "targetId", ALICE).getCode(), "不能添加自己为好友");
            TestSupport.equal(Protocol.NOT_FOUND, expectError(alice, Protocol.ADD_FRIEND,
                    "targetId", 999999L).getCode(), "不能添加不存在的账号");
            TestSupport.equal("2", singleString(dbPath, "SELECT COUNT(*) FROM Friends"), "Friends 应有双向两行");

            TestClient charlie = newClient(port, clients);
            charlie.req(Protocol.LOGIN, "qq", CHARLIE, "password", CHARLIE_PW, "state", 1);

            // ---------- profile update and validation ----------
            bob.drainEvents();
            Map<String, Object> updated = alice.req(Protocol.UPDATE_PROFILE,
                    "nickname", "爱丽丝Pro", "faceId", 5, "sex", "女", "age", 21,
                    "name", "张三", "starId", 1, "bloodTypeId", 2);
            UserInfo afterUpdate = UserInfo.fromMap(Values.map(updated.get("user")));
            TestSupport.equal("爱丽丝Pro", afterUpdate.getNickname(), "新昵称");
            TestSupport.equal(5, afterUpdate.getFaceId(), "FaceId 更新");
            TestSupport.equal(21, afterUpdate.getAge(), "年龄更新");
            TestSupport.equal("张三", afterUpdate.getName(), "真实姓名更新");
            TestSupport.equal("白羊座", afterUpdate.getStarName(), "StarId JOIN 名称");
            TestSupport.equal("B 型", afterUpdate.getBloodTypeName(), "BloodTypeId JOIN 名称");
            TestSupport.equal("在线", afterUpdate.getDisplayState(), "改资料不应丢失在线状态");
            TestSupport.check(bob.awaitEvent(Protocol.EVENT_FRIENDS_CHANGED, null, 4000) != null,
                    "资料修改后在线好友应收到刷新事件");
            UserInfo aliceSeenByBob = UserInfo.fromMap(Values.mapList(bob.req(Protocol.GET_FRIENDS).get("friends")).get(0));
            TestSupport.equal("爱丽丝Pro", aliceSeenByBob.getNickname(), "Bob 拉取好友列表看到新昵称");
            TestSupport.equal("白羊座", aliceSeenByBob.getStarName(), "Bob 拉取好友列表看到新星座");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.UPDATE_PROFILE,
                    "nickname", " ", "faceId", 1, "sex", "女", "age", 21, "name", "", "starId", 0, "bloodTypeId", 0).getCode(),
                    "空昵称应拒绝");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.UPDATE_PROFILE,
                    "nickname", "爱丽丝Pro", "faceId", 1, "sex", "外星人", "age", 21, "name", "", "starId", 0, "bloodTypeId", 0).getCode(),
                    "非法性别应拒绝");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.UPDATE_PROFILE,
                    "nickname", "爱丽丝Pro", "faceId", 1, "sex", "女", "age", 130, "name", "", "starId", 0, "bloodTypeId", 0).getCode(),
                    "年龄超过 120 应拒绝");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.UPDATE_PROFILE,
                    "nickname", "爱丽丝Pro", "faceId", 1, "sex", "女", "age", 21, "name", "", "starId", 999, "bloodTypeId", 0).getCode(),
                    "非法 StarId 应拒绝");
            UserInfo unchanged = UserInfo.fromMap(Values.mapList(bob.req(Protocol.GET_FRIENDS).get("friends")).get(0));
            TestSupport.equal("爱丽丝Pro", unchanged.getNickname(), "失败的资料更新不应污染数据");

            // ---------- real-time chat both ways + persistence ----------
            String msg1 = "你好，小博！这是第一条 C/S 消息。\n第二行带\"引号\"、反斜杠\\和表情 😀";
            String msg2 = "收到，爱丽丝！这是反向测试消息。";
            bob.drainEvents();
            Map<String, Object> sendOne = alice.req(Protocol.SEND_MESSAGE,
                    "toUserId", BOB, "message", msg1);
            ChatMessage savedOne = ChatMessage.fromMap(Values.map(sendOne.get("chat")));
            TestSupport.check(savedOne.getId() > 0, "消息入库后应有自增 Id");
            TestSupport.equal(ALICE, savedOne.getFromUserId(), "发送者 Id");
            TestSupport.equal(BOB, savedOne.getToUserId(), "接收者 Id");
            TestSupport.equal("爱丽丝Pro", savedOne.getFromName(), "消息保存发送时昵称");
            TestSupport.equal(msg1, savedOne.getMessage(), "中文/换行/引号/反斜杠/表情完整保存");
            TestSupport.check(savedOne.getMessageTime().length() >= 19, "消息时间应有日期与毫秒");
            TestSupport.equal(Boolean.TRUE, sendOne.get("delivered"), "在线接收方应返回 delivered=true");
            TestSupport.check(savedOne.getFromUserId() != savedOne.getToUserId(), "消息不应发给自己");
            Event toBob = bob.awaitEvent(Protocol.EVENT_CHAT,
                    data -> data.get("id") != null && Values.longValue(data, "id", -1) == savedOne.getId(), 4000);
            TestSupport.check(toBob != null, "Bob 应实时收到聊天推送事件");
            TestSupport.equal(msg1, Values.string(toBob.data, "message", ""), "推送事件内容应与发送一致");

            alice.drainEvents();
            Map<String, Object> sendTwo = bob.req(Protocol.SEND_MESSAGE,
                    "toUserId", ALICE, "message", msg2);
            ChatMessage savedTwo = ChatMessage.fromMap(Values.map(sendTwo.get("chat")));
            TestSupport.equal(Boolean.TRUE, sendTwo.get("delivered"), "反向在线消息 delivered=true");
            Event toAlice = alice.awaitEvent(Protocol.EVENT_CHAT,
                    data -> Values.longValue(data, "id", -1) == savedTwo.getId(), 4000);
            TestSupport.check(toAlice != null, "Alice 应实时收到 Bob 的回复");
            TestSupport.check(savedTwo.getId() > savedOne.getId(), "消息 Id 应递增");

            List<ChatMessage> aliceHistory = history(alice, BOB, 200);
            List<ChatMessage> bobHistory = history(bob, ALICE, 200);
            TestSupport.equal(2, aliceHistory.size(), "Alice 侧历史应有两条");
            TestSupport.equal(2, bobHistory.size(), "Bob 侧历史应有两条");
            TestSupport.equal(msg1, aliceHistory.get(0).getMessage(), "历史按 Id 正序：第一条是 msg1");
            TestSupport.equal(msg2, aliceHistory.get(1).getMessage(), "历史按 Id 正序：第二条是 msg2");
            TestSupport.equal(savedOne.getId(), bobHistory.get(0).getId(), "双方历史 Id 一致");
            TestSupport.equal("2", singleString(dbPath, "SELECT COUNT(*) FROM Messages"), "两条消息已入库");

            Map<String, Object> limitHistory = bob.req(Protocol.GET_HISTORY,
                    "friendId", ALICE, "limit", 1);
            List<Map<String, Object>> limited = Values.mapList(limitHistory.get("messages"));
            TestSupport.equal(1, limited.size(), "limit=1 应只返回最新一条");
            TestSupport.equal(savedTwo.getId(), Values.longValue(limited.get(0), "id", -1), "limit 返回最新消息");

            // ---------- friend/business validation ----------
            TestSupport.equal(Protocol.NOT_FRIEND, expectError(charlie, Protocol.GET_HISTORY,
                    "friendId", ALICE, "limit", 50).getCode(), "非好友不能读取聊天记录");
            TestSupport.equal(Protocol.NOT_FRIEND, expectError(charlie, Protocol.SEND_MESSAGE,
                    "toUserId", ALICE, "message", "陌生人消息").getCode(), "非好友不能发送消息");
            TestSupport.equal(Protocol.NOT_FRIEND, expectError(alice, Protocol.SEND_MESSAGE,
                    "toUserId", CHARLIE, "message", "陌生人消息").getCode(), "Alice 不能给非好友 Charlie 发");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.SEND_MESSAGE,
                    "toUserId", BOB, "message", "   ").getCode(), "空白消息应拒绝");
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.SEND_MESSAGE,
                    "toUserId", ALICE, "message", "发给自己").getCode(), "不能给自己发消息");
            StringBuilder tooLong = new StringBuilder();
            for (int i = 0; i < Protocol.MAX_MESSAGE_CHARS + 1; i++) {
                tooLong.append('字');
            }
            TestSupport.equal(Protocol.BAD_REQUEST, expectError(alice, Protocol.SEND_MESSAGE,
                    "toUserId", BOB, "message", tooLong.toString()).getCode(), "超过 2000 字符的消息应拒绝");
            TestSupport.equal("2", singleString(dbPath, "SELECT COUNT(*) FROM Messages"), "失败发送不能新增记录");

            // Third message for limit verification after a pending refresh event is ignored.
            Map<String, Object> sendThree = alice.req(Protocol.SEND_MESSAGE,
                    "toUserId", BOB, "message", "第三条：用于验证历史记录条数限制。");
            ChatMessage savedThree = ChatMessage.fromMap(Values.map(sendThree.get("chat")));
            bob.awaitEvent(Protocol.EVENT_CHAT,
                    data -> Values.longValue(data, "id", -1) == savedThree.getId(), 4000);
            List<ChatMessage> lastTwo = history(alice, BOB, 2);
            TestSupport.equal(2, lastTwo.size(), "limit=2 返回两条");
            TestSupport.equal(savedTwo.getId(), lastTwo.get(0).getId(), "limit=2 的第一条应为次新消息");
            TestSupport.equal(savedThree.getId(), lastTwo.get(1).getId(), "limit=2 的第二条应为最新消息");

            // ---------- logout -> offline message -> login again -> history ----------
            alice.drainEvents();
            bob.req(Protocol.LOGOUT);
            TestSupport.check(bob.disconnected.await(4, TimeUnit.SECONDS), "logout 后服务端应关闭连接");
            TestSupport.check(alice.awaitEvent(Protocol.EVENT_FRIENDS_CHANGED, null, 4000) != null,
                    "Bob 退出后 Alice 应收到好友状态刷新事件");
            UserInfo bobOffline = findFriend(alice, BOB);
            TestSupport.equal("离线", bobOffline.getDisplayState(), "Bob 退出后状态为离线");
            TestSupport.check(bobOffline.getUserIp() == null || bobOffline.getUserIp().length() == 0,
                    "离线后 UserIp 应清空");
            bob.close();

            String msg4 = "离线留言：小博，你上线后记得查看。";
            Map<String, Object> offlineSend = alice.req(Protocol.SEND_MESSAGE,
                    "toUserId", BOB, "message", msg4);
            ChatMessage savedFour = ChatMessage.fromMap(Values.map(offlineSend.get("chat")));
            TestSupport.equal(Boolean.FALSE, offlineSend.get("delivered"), "离线接收方应返回 delivered=false");
            TestSupport.equal("4", singleString(dbPath, "SELECT COUNT(*) FROM Messages"), "离线消息仍须入库");
            TestSupport.equal(msg4, singleString(dbPath, "SELECT Message FROM Messages WHERE Id=" + savedFour.getId()),
                    "离线消息内容已写入 Messages 表");

            TestClient bob2 = newClient(port, clients);
            alice.drainEvents();
            Map<String, Object> relogin = bob2.req(Protocol.LOGIN,
                    "qq", BOB, "password", BOB_PW, "state", 1);
            UserInfo bobAgain = UserInfo.fromMap(Values.map(relogin.get("user")));
            TestSupport.equal("在线", bobAgain.getDisplayState(), "Bob 重新登录后在线");
            TestSupport.check(alice.awaitEvent(Protocol.EVENT_FRIENDS_CHANGED, null, 4000) != null,
                    "Bob 重新上线后 Alice 应收到刷新事件");
            TestSupport.equal("在线", findFriend(alice, BOB).getDisplayState(), "Alice 列表看到 Bob 重新上线");
            List<ChatMessage> offlineHistory = history(bob2, ALICE, 50);
            TestSupport.equal(4, offlineHistory.size(), "Bob 上线后应取回 4 条历史含离线留言");
            TestSupport.equal(msg4, offlineHistory.get(3).getMessage(), "离线留言位于历史末尾");

            // ---------- duplicate login: old session is kicked, new one stays online ----------
            alice.drainEvents();
            TestClient bob3 = newClient(port, clients);
            Map<String, Object> relogin2 = bob3.req(Protocol.LOGIN,
                    "qq", BOB, "password", BOB_PW, "state", 1);
            TestSupport.equal("在线", UserInfo.fromMap(Values.map(relogin2.get("user"))).getDisplayState(),
                    "同账号新连接登录成功");
            Event kicked = bob2.awaitEvent(Protocol.EVENT_KICKED, null, 4000);
            TestSupport.check(kicked != null, "旧连接应收到 kicked 事件");
            TestSupport.check(bob2.disconnected.await(4, TimeUnit.SECONDS), "旧连接应被服务端断开");
            Thread.sleep(350L);
            TestSupport.equal("在线", findFriend(alice, BOB).getDisplayState(),
                    "旧连接清理不能把新会话误置为离线");
            TestSupport.equal(1, friendCount(bob3), "新会话可正常查询好友，证明会话仍有效");

            String msg5 = "重新登录后发送：双向聊天仍然正常。";
            alice.drainEvents();
            Map<String, Object> fifth = bob3.req(Protocol.SEND_MESSAGE,
                    "toUserId", ALICE, "message", msg5);
            ChatMessage savedFive = ChatMessage.fromMap(Values.map(fifth.get("chat")));
            TestSupport.equal(Boolean.TRUE, fifth.get("delivered"), "新会话发送消息 delivered=true");
            TestSupport.check(alice.awaitEvent(Protocol.EVENT_CHAT,
                    data -> Values.longValue(data, "id", -1) == savedFive.getId(), 4000) != null,
                    "Alice 应收到新会话发来的消息");

            // ---------- abrupt disconnect (no logout request) ----------
            charlie.close();
            waitUntil("异常断线后 Charlie 最终被服务端置为离线", 5000L, new Condition() {
                @Override
                public boolean test() throws Exception {
                    // Search is performed by Bob3, who is still online.
                    List<Map<String, Object>> found = Values.mapList(
                            bob3.req(Protocol.SEARCH_USERS, "keyword", "1003").get("users"));
                    return !found.isEmpty() && "离线".equals(Values.string(found.get(0), "stateName", ""));
                }
            });
            TestSupport.equal("在线", findFriend(alice, BOB).getDisplayState(), "Alice/Bob 会话不受 Charlie 断开影响");

            // ---------- raw database checks + logs + server stop/reopen ----------
            TestSupport.equal("5", singleString(dbPath, "SELECT COUNT(*) FROM Messages"), "最终应有 5 条持久化消息");
            TestSupport.equal("2", singleString(dbPath, "SELECT COUNT(*) FROM Friends"), "Friends 仍是互相两行");
            TestSupport.check(dataChanges.get() > 0, "服务端向界面层发出了数据变更通知");
            TestSupport.check(!logs.isEmpty(), "服务端应产生运行日志");
            for (String log : logs) {
                TestSupport.check(!log.contains(ALICE_PW) && !log.contains(BOB_PW) && !log.contains(CHARLIE_PW),
                        "服务端日志不得泄露密码");
                TestSupport.check(!log.contains(msg1) && !log.contains(msg4), "服务端日志不记录消息正文");
            }
            TestSupport.equal("在线", findFriend(alice, BOB).getDisplayState(), "结束前 Bob3 在线");
            TestSupport.equal(1, friendCount(alice), "Alice 仅有一个好友");
            TestSupport.equal(1, Values.list(alice.req(Protocol.SEARCH_USERS, "keyword", "博").get("users")).size(),
                    "按关键词搜索仍能找到已是好友的 Bob（查找不等于仅限陌生人）");

            for (TestClient c : clients) {
                c.close();
            }
            server.stop();
            TestSupport.check(!server.isRunning(), "stop 后服务端应停止监听");
            server = null;
            db.close();
            db = null;

            Database reopened = Database.sqlite(dbPath, true);
            try {
                UserInfo persisted = reopened.getUser(ALICE);
                TestSupport.equal("爱丽丝Pro", persisted.getNickname(), "重开 SQLite 后资料仍在");
                TestSupport.equal("离线", persisted.getDisplayState(), "服务端启动时应把所有旧在线状态复位为离线");
                List<ChatMessage> recent = reopened.listRecentMessages(100);
                TestSupport.equal(5, recent.size(), "重开数据库后仍能读取 5 条消息");
                TestSupport.equal(savedFive.getId(), recent.get(0).getId(), "服务端记录表新消息在前");
                TestSupport.equal(msg4, reopened.getHistory(BOB, ALICE, 20).get(3).getMessage(),
                        "重开后历史依然保留离线留言");
                TestSupport.equal(0, reopened.listOnlineUsers().size(), "重开后在线表为空");
            } finally {
                reopened.close();
            }
        } finally {
            for (TestClient c : clients) {
                c.close();
            }
            if (server != null) {
                server.stop();
            }
            if (db != null) {
                db.close();
            }
            deleteRecursively(tempDir.toFile());
        }
    }

    private static List<ChatMessage> history(TestClient client, long friendId, int limit) throws Exception {
        Map<String, Object> data = client.req(Protocol.GET_HISTORY, "friendId", friendId, "limit", limit);
        List<ChatMessage> result = new ArrayList<ChatMessage>();
        for (Map<String, Object> map : Values.mapList(data.get("messages"))) {
            result.add(ChatMessage.fromMap(map));
        }
        return result;
    }

    private static int friendCount(TestClient client) throws Exception {
        return Values.list(client.req(Protocol.GET_FRIENDS).get("friends")).size();
    }

    private static UserInfo findFriend(TestClient client, long id) throws Exception {
        for (Map<String, Object> map : Values.mapList(client.req(Protocol.GET_FRIENDS).get("friends"))) {
            if (Values.longValue(map, "id", -1L) == id) {
                return UserInfo.fromMap(map);
            }
        }
        throw new AssertionError("好友列表中没有找到 " + id);
    }

    private static String singleString(String dbPath, String sql) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            if (!rs.next()) {
                throw new AssertionError("查询没有返回行：" + sql);
            }
            return rs.getString(1);
        }
    }

    private static CsClient.ApiException expectError(TestClient client, String action, Object... pairs)
            throws Exception {
        try {
            client.req(action, pairs);
        } catch (CsClient.ApiException expected) {
            return expected;
        } catch (IOException e) {
            throw new AssertionError("期望业务错误 ApiException(" + action + ")，却得到 IO 错误：" + e, e);
        }
        throw new AssertionError("期望业务失败，但请求成功：" + action + " " + Arrays.toString(pairs));
    }

    private static TestClient newClient(int port, List<TestClient> registry) throws IOException {
        TestClient client = new TestClient(port);
        registry.add(client);
        return client;
    }

    private static int freePort() throws Exception {
        ServerSocket probe = new ServerSocket();
        try {
            probe.bind(new InetSocketAddress("127.0.0.1", 0), 1);
            return probe.getLocalPort();
        } finally {
            probe.close();
        }
    }

    private static void waitUntil(String description, long timeoutMs, Condition condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        Throwable last = null;
        while (System.nanoTime() < deadline) {
            try {
                if (condition.test()) {
                    return;
                }
            } catch (Throwable error) {
                last = error;
            }
            Thread.sleep(60L);
        }
        throw new AssertionError("等待超时：" + description + (last == null ? "" : "（最后错误：" + last + "）"), last);
    }

    private interface Condition {
        boolean test() throws Exception;
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (!file.delete()) {
            System.out.println("提示：清理临时文件失败 " + file);
        }
    }

    private static final class Event {
        private final String name;
        private final Map<String, Object> data;

        private Event(String name, Map<String, Object> data) {
            this.name = name;
            this.data = data;
        }
    }

    private static final class TestClient implements Closeable {
        private final CsClient client;
        private final LinkedBlockingQueue<Event> events = new LinkedBlockingQueue<Event>();
        private final CountDownLatch disconnected = new CountDownLatch(1);
        private volatile String disconnectReason;

        private TestClient(int port) throws IOException {
            this.client = new CsClient("127.0.0.1", port, new CsClient.Listener() {
                @Override
                public void onEvent(String event, Map<String, Object> data) {
                    events.add(new Event(event, data));
                }

                @Override
                public void onDisconnected(String reason) {
                    disconnectReason = reason;
                    disconnected.countDown();
                }
            });
        }

        private Map<String, Object> req(String action, Object... pairs) throws Exception {
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            for (int i = 0; i + 1 < pairs.length; i += 2) {
                data.put(String.valueOf(pairs[i]), pairs[i + 1]);
            }
            return client.request(action, data);
        }

        private void drainEvents() {
            events.clear();
        }

        private Event awaitEvent(String name, Predicate<Map<String, Object>> predicate, long timeoutMs)
                throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
            while (true) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    return null;
                }
                Event event = events.poll(remaining, TimeUnit.NANOSECONDS);
                if (event == null) {
                    return null;
                }
                if (name.equals(event.name) && (predicate == null || predicate.test(event.data))) {
                    return event;
                }
            }
        }

        @Override
        public void close() {
            client.close();
        }
    }
}
