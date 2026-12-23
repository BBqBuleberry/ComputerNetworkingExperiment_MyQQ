package myqq.cs.server;

import myqq.cs.shared.ChatMessage;
import myqq.cs.shared.LengthFramedIO;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;
import myqq.cs.shared.Values;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One reader thread per TCP client. Requests are length-prefixed JSON frames;
 * responses and asynchronous events are JSON frames written under writeLock.
 */
final class ClientHandler implements Runnable {
    private final ChatServer server;
    private final Database database;
    private final Socket socket;
    private final String remoteIp;
    private final Object writeLock = new Object();
    private volatile long userId = -1L;
    private volatile boolean closed;
    private volatile boolean closeAfterResponse;
    private boolean cleanedUp;
    private InputStream input;
    private OutputStream output;

    ClientHandler(ChatServer server, Database database, Socket socket) {
        this.server = server;
        this.database = database;
        this.socket = socket;
        this.remoteIp = socket.getInetAddress().getHostAddress();
    }

    @Override
    public void run() {
        try {
            input = new BufferedInputStream(socket.getInputStream());
            output = new BufferedOutputStream(socket.getOutputStream());
            while (!closed) {
                Map<String, Object> request;
                try {
                    request = LengthFramedIO.readFrame(input);
                } catch (IOException e) {
                    if (!closed) {
                        server.fireLog("来自 " + remoteIp + " 的连接报文异常：" + shortReason(e));
                    }
                    break;
                }
                if (request == null) {
                    break;
                }
                if (!"request".equals(Values.string(request, "type", ""))) {
                    continue;
                }
                long requestId = Values.longValue(request, "requestId", -1L);
                String action = Values.string(request, "action", "");
                Map<String, Object> data = Values.map(request.get("data"));
                try {
                    dispatch(action, data, requestId);
                } catch (ApiException e) {
                    sendResponse(requestId, false, e.code, e.getMessage(), null);
                } catch (SQLException e) {
                    server.fireLog("数据库操作失败（" + action + "）：" + shortReason(e));
                    sendResponse(requestId, false, Protocol.INTERNAL_ERROR, "服务器数据库操作失败，请查看服务端日志。", null);
                } catch (RuntimeException e) {
                    server.fireLog("处理请求 " + action + " 时发生内部错误：" + e);
                    sendResponse(requestId, false, Protocol.INTERNAL_ERROR, "服务器内部错误，请稍后重试。", null);
                } catch (Exception e) {
                    server.fireLog("处理请求 " + action + " 时发生异常：" + shortReason(e));
                    sendResponse(requestId, false, Protocol.INTERNAL_ERROR, "服务器内部错误，请稍后重试。", null);
                }
                if (closeAfterResponse) {
                    break;
                }
            }
        } catch (IOException e) {
            if (!closed) {
                server.fireLog("客户端 " + remoteIp + " 连接异常：" + shortReason(e));
            }
        } finally {
            cleanup();
        }
    }

    private void dispatch(String action, Map<String, Object> data, long requestId) throws Exception {
        if (Protocol.REGISTER.equals(action)) {
            handleRegister(data, requestId);
        } else if (Protocol.LOGIN.equals(action)) {
            handleLogin(data, requestId);
        } else if (Protocol.GET_META.equals(action)) {
            sendResponse(requestId, true, Protocol.OK, "获取选项成功", database.getMeta().toMap());
        } else {
            requireAuth();
            if (Protocol.LOGOUT.equals(action)) {
                handleLogout(requestId);
            } else if (Protocol.UPDATE_PROFILE.equals(action)) {
                handleUpdateProfile(data, requestId);
            } else if (Protocol.SEARCH_USERS.equals(action)) {
                handleSearchUsers(data, requestId);
            } else if (Protocol.ADD_FRIEND.equals(action)) {
                handleAddFriend(data, requestId);
            } else if (Protocol.GET_FRIENDS.equals(action)) {
                handleGetFriends(requestId);
            } else if (Protocol.GET_HISTORY.equals(action)) {
                handleGetHistory(data, requestId);
            } else if (Protocol.SEND_MESSAGE.equals(action)) {
                handleSendMessage(data, requestId);
            } else {
                throw new ApiException(Protocol.BAD_REQUEST, "未知操作：" + action);
            }
        }
    }

    private void requireAuth() throws ApiException {
        if (userId <= 0) {
            throw new ApiException(Protocol.NOT_LOGGED_IN, "请先登录。");
        }
        if (!server.isCurrentSession(userId, this)) {
            throw new ApiException(Protocol.SESSION_REPLACED, "当前登录状态已失效，请重新登录。");
        }
    }

    // --------------------------------------------------------------- accounts

    private void handleRegister(Map<String, Object> data, long requestId) throws Exception {
        long qq = requireQq(data, "qq");
        String password = Values.string(data, "password", "");
        validatePassword(password);
        String nickname = parseNickname(data);
        String sex = parseSex(data);
        int age = parseAge(data);
        int faceId = parseFaceId(data, (int) (qq % 8) + 1);
        String realName = parseRealName(data);
        Integer starId = parseOptionalLookup(data, "starId", true);
        Integer bloodTypeId = parseOptionalLookup(data, "bloodTypeId", false);

        UserInfo user = database.registerUser(qq, password, nickname, faceId, sex, age, realName,
                starId, bloodTypeId);
        if (user == null) {
            throw new ApiException(Protocol.ALREADY_EXISTS, "该 QQ 号已被注册，请直接登录或换一个号码。");
        }
        server.fireLog("新用户注册：QQ=" + qq + "，昵称=" + nickname + "，来源=" + remoteIp);
        server.fireDataChanged();
        sendResponse(requestId, true, Protocol.OK, "注册成功，请返回登录。",
                dataOf("user", user.toMap()));
    }

    private void handleLogin(Map<String, Object> data, long requestId) throws Exception {
        if (userId > 0) {
            throw new ApiException(Protocol.BAD_REQUEST, "当前连接已经登录，请先退出登录。");
        }
        long qq = requireQq(data, "qq");
        String password = Values.string(data, "password", "");
        int state = Values.intValue(data, "state", 1);
        if (state != 1 && state != 2) {
            throw new ApiException(Protocol.BAD_REQUEST, "登录状态只能选择“在线”或“忙碌”。");
        }
        UserInfo user = database.authenticate(qq, password);
        if (user == null) {
            throw new ApiException(Protocol.INVALID_CREDENTIALS, "QQ 号或密码错误。");
        }

        ClientHandler previous = server.registerSession(qq, this);
        this.userId = qq;
        if (previous != null && previous != this) {
            previous.kick("该账号在其他设备登录，当前连接已下线。");
        }
        database.updatePresence(qq, state, remoteIp);
        UserInfo fresh = database.getUser(qq);
        Map<String, Object> result = dataOf("user", fresh.toMap(), "meta", database.getMeta().toMap());
        sendResponse(requestId, true, Protocol.OK, "登录成功", result);
        server.fireLog("登录成功：QQ=" + qq + "，昵称=" + fresh.getNickname() + "，状态="
                + fresh.getStateName() + "，IP=" + remoteIp);
        server.notifyFriendsChanged(qq);
        server.fireDataChanged();
    }

    private void handleLogout(long requestId) throws Exception {
        long qq = userId;
        closeAfterResponse = true;
        userId = -1L;
        boolean removed = server.unregisterSession(qq, this);
        if (removed) {
            database.setOffline(qq);
            server.fireLog("退出登录：QQ=" + qq);
            server.notifyFriendsChanged(qq);
            server.fireDataChanged();
        }
        sendResponse(requestId, true, Protocol.OK, "已退出登录。", Collections.emptyMap());
    }

    private void handleUpdateProfile(Map<String, Object> data, long requestId) throws Exception {
        String nickname = parseNickname(data);
        String sex = parseSex(data);
        int age = parseAge(data);
        int faceId = parseFaceId(data, 1);
        String realName = parseRealName(data);
        Integer starId = parseOptionalLookup(data, "starId", true);
        Integer bloodTypeId = parseOptionalLookup(data, "bloodTypeId", false);
        UserInfo updated = database.updateProfile(userId, nickname, faceId, sex, age, realName,
                starId, bloodTypeId);
        if (updated == null) {
            throw new ApiException(Protocol.NOT_FOUND, "账号不存在。");
        }
        sendResponse(requestId, true, Protocol.OK, "个人资料已保存。", dataOf("user", updated.toMap()));
        server.fireLog("资料更新：QQ=" + userId + "，昵称=" + nickname);
        server.notifyFriendsChanged(userId);
        server.fireDataChanged();
    }

    // ---------------------------------------------------------------- friends

    private void handleSearchUsers(Map<String, Object> data, long requestId) throws Exception {
        String keyword = Values.string(data, "keyword", "").trim();
        if (keyword.length() == 0) {
            throw new ApiException(Protocol.BAD_REQUEST, "请输入要查找的 QQ 号或昵称关键词。");
        }
        if (keyword.length() > 50) {
            throw new ApiException(Protocol.BAD_REQUEST, "查找关键词不能超过 50 个字符。");
        }
        List<UserInfo> users = database.searchUsers(keyword, userId);
        sendResponse(requestId, true, Protocol.OK,
                users.isEmpty() ? "没有找到匹配的用户。" : "找到 " + users.size() + " 个用户。",
                dataOf("users", toUserMaps(users)));
    }

    private void handleAddFriend(Map<String, Object> data, long requestId) throws Exception {
        long targetId = requireQq(data, "targetId");
        if (targetId == userId) {
            throw new ApiException(Protocol.BAD_REQUEST, "不能把自己添加为好友。");
        }
        UserInfo target = database.getUser(targetId);
        if (target == null) {
            throw new ApiException(Protocol.NOT_FOUND, "要添加的 QQ 号不存在。");
        }
        boolean added = database.addFriend(userId, targetId);
        String message = added ? "已添加 " + target.getNickname() + "（" + targetId + "）为好友，双方立即互为好友。"
                : "对方已经是你的好友。";
        sendResponse(requestId, true, Protocol.OK, message,
                dataOf("already", !added, "friend", target.toMap()));
        if (added) {
            server.fireLog("添加好友：QQ=" + userId + " ↔ QQ=" + targetId);
            server.notifyFriendsChanged(userId);
            server.notifyFriendsChanged(targetId);
            server.fireDataChanged();
        }
    }

    private void handleGetFriends(long requestId) throws Exception {
        List<UserInfo> friends = database.getFriends(userId);
        sendResponse(requestId, true, Protocol.OK, "好友列表已刷新。",
                dataOf("friends", toUserMaps(friends)));
    }

    // --------------------------------------------------------------- messages

    private void handleGetHistory(Map<String, Object> data, long requestId) throws Exception {
        long friendId = requireQq(data, "friendId");
        if (!database.areFriends(userId, friendId)) {
            throw new ApiException(Protocol.NOT_FRIEND, "只能查看与好友的聊天记录。");
        }
        int limit = Values.intValue(data, "limit", Protocol.HISTORY_DEFAULT_LIMIT);
        if (limit <= 0) {
            limit = Protocol.HISTORY_DEFAULT_LIMIT;
        }
        limit = Math.min(limit, Protocol.HISTORY_MAX_LIMIT);
        List<ChatMessage> messages = database.getHistory(userId, friendId, limit);
        sendResponse(requestId, true, Protocol.OK, "聊天记录已加载。",
                dataOf("messages", toMessageMaps(messages)));
    }

    private void handleSendMessage(Map<String, Object> data, long requestId) throws Exception {
        long targetId = requireQq(data, "toUserId");
        if (targetId == userId) {
            throw new ApiException(Protocol.BAD_REQUEST, "不能给自己发送消息。");
        }
        Object rawText = data.get("message");
        if (!(rawText instanceof String)) {
            throw new ApiException(Protocol.BAD_REQUEST, "消息内容不能为空。");
        }
        String text = (String) rawText;
        if (text.trim().length() == 0) {
            throw new ApiException(Protocol.BAD_REQUEST, "消息内容不能为空。");
        }
        if (text.length() > Protocol.MAX_MESSAGE_CHARS) {
            throw new ApiException(Protocol.BAD_REQUEST,
                    "单条消息不能超过 " + Protocol.MAX_MESSAGE_CHARS + " 个字符，当前 " + text.length() + " 个。");
        }
        if (!database.areFriends(userId, targetId)) {
            throw new ApiException(Protocol.NOT_FRIEND, "发送失败：对方不是你的好友。");
        }
        ChatMessage saved = database.saveMessage(userId, targetId, text, LocalDateTime.now());
        boolean delivered = server.sendEvent(targetId, Protocol.EVENT_CHAT, saved.toMap());
        sendResponse(requestId, true, Protocol.OK,
                delivered ? "消息已发送。" : "消息已保存；对方当前离线，上线后可查看。",
                dataOf("chat", saved.toMap(), "delivered", delivered));
        server.fireLog("聊天消息入库：Id=" + saved.getId() + "，" + userId + " → " + targetId
                + "，" + (delivered ? "已转发给在线接收方" : "接收方离线"));
        server.fireDataChanged();
    }

    // --------------------------------------------------------------- validation

    private static long requireQq(Map<String, Object> data, String key) throws ApiException {
        Object raw = data.get(key);
        if (raw == null) {
            throw new ApiException(Protocol.BAD_REQUEST, "缺少 QQ 号。");
        }
        long qq = Values.longValue(data, key, -1L);
        if (qq < Protocol.MIN_QQ || qq > Protocol.MAX_QQ) {
            throw new ApiException(Protocol.BAD_REQUEST,
                    "QQ 号必须是 " + Protocol.MIN_QQ + "～" + Protocol.MAX_QQ + " 之间的整数。");
        }
        return qq;
    }

    private static void validatePassword(String password) throws ApiException {
        if (password.length() < Protocol.MIN_PASSWORD_CHARS || password.length() > Protocol.MAX_PASSWORD_CHARS) {
            throw new ApiException(Protocol.BAD_REQUEST,
                    "密码长度必须在 " + Protocol.MIN_PASSWORD_CHARS + "～" + Protocol.MAX_PASSWORD_CHARS + " 个字符之间。");
        }
    }

    private static String parseNickname(Map<String, Object> data) throws ApiException {
        Object raw = data.get("nickname");
        if (!(raw instanceof String)) {
            throw new ApiException(Protocol.BAD_REQUEST, "昵称不能为空。");
        }
        String value = ((String) raw).trim();
        validateSingleLine(value, "昵称", Protocol.MAX_NICKNAME_CHARS, false);
        return value;
    }

    private static String parseSex(Map<String, Object> data) throws ApiException {
        String sex = Values.string(data, "sex", "保密").trim();
        if (!"男".equals(sex) && !"女".equals(sex) && !"保密".equals(sex)) {
            throw new ApiException(Protocol.BAD_REQUEST, "性别只能选择“男”“女”或“保密”。");
        }
        return sex;
    }

    private static int parseAge(Map<String, Object> data) throws ApiException {
        int age = Values.intValue(data, "age", -1);
        if (age < 0 || age > 120) {
            throw new ApiException(Protocol.BAD_REQUEST, "年龄必须在 0～120 之间。");
        }
        return age;
    }

    private static int parseFaceId(Map<String, Object> data, int defaultFaceId) throws ApiException {
        int faceId = Values.intValue(data, "faceId", defaultFaceId);
        if (faceId < 1 || faceId > 8) {
            throw new ApiException(Protocol.BAD_REQUEST, "头像编号必须在 1～8 之间。");
        }
        return faceId;
    }

    private static String parseRealName(Map<String, Object> data) throws ApiException {
        Object raw = data.get("name");
        if (raw == null) {
            return "";
        }
        if (!(raw instanceof String)) {
            throw new ApiException(Protocol.BAD_REQUEST, "真实姓名格式不正确。");
        }
        String value = ((String) raw).trim();
        validateSingleLine(value, "真实姓名", Protocol.MAX_REAL_NAME_CHARS, true);
        return value;
    }

    private static void validateSingleLine(String value, String label, int maxChars, boolean allowEmpty)
            throws ApiException {
        if (!allowEmpty && value.length() == 0) {
            throw new ApiException(Protocol.BAD_REQUEST, label + "不能为空。");
        }
        int codePoints = value.codePointCount(0, value.length());
        if (codePoints > maxChars) {
            throw new ApiException(Protocol.BAD_REQUEST, label + "不能超过 " + maxChars + " 个字符。");
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isISOControl(c)) {
                throw new ApiException(Protocol.BAD_REQUEST, label + "不能包含换行符或其他控制字符。");
            }
        }
    }

    private Integer parseOptionalLookup(Map<String, Object> data, String key, boolean star)
            throws ApiException, SQLException {
        Object raw = data.get(key);
        if (raw == null || (raw instanceof String && ((String) raw).trim().length() == 0)) {
            return null;
        }
        Integer id = Values.nullableInt(data, key);
        if (id == null) {
            throw new ApiException(Protocol.BAD_REQUEST, (star ? "星座" : "血型") + "选项无效。");
        }
        if (id.intValue() == 0) {
            return null;
        }
        boolean exists = star ? database.starExists(id.intValue()) : database.bloodTypeExists(id.intValue());
        if (!exists) {
            throw new ApiException(Protocol.BAD_REQUEST, (star ? "星座" : "血型") + "选项不存在。");
        }
        return id;
    }

    // ------------------------------------------------------------------ output

    boolean sendEvent(String event, Map<String, Object> data) {
        if (closed) {
            return false;
        }
        Map<String, Object> frame = new LinkedHashMap<String, Object>();
        frame.put("type", "event");
        frame.put("event", event);
        frame.put("data", data == null ? Collections.emptyMap() : data);
        try {
            sendFrame(frame);
            return true;
        } catch (IOException e) {
            closeSocket();
            return false;
        }
    }

    private void sendResponse(long requestId, boolean ok, String code, String message, Object data) {
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("type", "response");
        response.put("requestId", requestId);
        response.put("ok", ok);
        response.put("code", code);
        response.put("message", message);
        response.put("data", data);
        try {
            sendFrame(response);
        } catch (IOException e) {
            closeSocket();
        }
    }

    private void sendFrame(Map<String, Object> frame) throws IOException {
        synchronized (writeLock) {
            if (closed || output == null) {
                throw new IOException("连接已关闭");
            }
            LengthFramedIO.writeFrame(output, frame);
        }
    }

    /** Called by the server for shutdown or by a newer login for the same account. */
    void kick(String message) {
        if (message != null && !closed) {
            sendEvent(Protocol.EVENT_KICKED, dataOf("message", message));
        }
        closeSocket();
    }

    private void closeSocket() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
            // Best effort.
        }
    }

    private void cleanup() {
        if (cleanedUp) {
            return;
        }
        cleanedUp = true;
        closed = true;
        long qq = userId;
        userId = -1L;
        if (qq > 0) {
            boolean removed = server.unregisterSession(qq, this);
            if (removed) {
                try {
                    database.setOffline(qq);
                    server.fireLog("客户端断开：" + remoteIp + "（QQ=" + qq + " 已置为离线）");
                    server.notifyFriendsChanged(qq);
                    server.fireDataChanged();
                } catch (SQLException e) {
                    server.fireLog("连接断开后更新离线状态失败：" + shortReason(e));
                }
            }
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // Best effort.
        }
    }

    // --------------------------------------------------------------- data helpers

    private static Map<String, Object> dataOf(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    private static List<Map<String, Object>> toUserMaps(List<UserInfo> users) {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        for (UserInfo user : users) {
            result.add(user.toMap());
        }
        return result;
    }

    private static List<Map<String, Object>> toMessageMaps(List<ChatMessage> messages) {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        for (ChatMessage message : messages) {
            result.add(message.toMap());
        }
        return result;
    }

    private static String shortReason(Throwable e) {
        String message = e.getMessage();
        if (message == null || message.trim().length() == 0) {
            return e.getClass().getSimpleName();
        }
        return message.length() > 160 ? message.substring(0, 160) + "…" : message;
    }

    private static final class ApiException extends Exception {
        private static final long serialVersionUID = 1L;
        private final String code;

        private ApiException(String code, String message) {
            super(message);
            this.code = code;
        }
    }
}
