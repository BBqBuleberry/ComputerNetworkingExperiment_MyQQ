package myqq.cs.server;

import myqq.cs.shared.ChatMessage;
import myqq.cs.shared.LookupItem;
import myqq.cs.shared.Meta;
import myqq.cs.shared.Protocol;
import myqq.cs.shared.UserInfo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * JDBC data-access layer for the C/S version.
 *
 * <p>SQLite is the default and tested backend. The same SQL is also written to
 * work with SQL Server after running sqlserver-schema.sql: only timestamp
 * binding/reading differs. One connection is shared, and every public method is
 * synchronized, which keeps a classroom-sized LAN server simple and safe.</p>
 */
public final class Database implements AutoCloseable {
    public static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final String USER_SELECT =
            "SELECT u.Id,u.NickName,u.FaceId,u.Sex,u.Age,u.Name,u.StarId,u.BloodTypeId,"
                    + "u.UserState,u.UserIp,COALESCE(s.Star,'') AS StarName,"
                    + "COALESCE(b.BloodType,'') AS BloodTypeName,COALESCE(us.State,'') AS StateName "
                    + "FROM Users u LEFT JOIN Star s ON s.Id=u.StarId "
                    + "LEFT JOIN BloodType b ON b.Id=u.BloodTypeId "
                    + "LEFT JOIN UserState us ON us.Id=u.UserState ";
    private static final String MESSAGE_SELECT =
            "SELECT m.Id,m.FromUserId,m.ToUserId,f.NickName AS FromName,t.NickName AS ToName,"
                    + "m.Message,m.MessageTime FROM Messages m "
                    + "JOIN Users f ON f.Id=m.FromUserId JOIN Users t ON t.Id=m.ToUserId ";

    private final Connection connection;
    private final boolean sqlite;
    private final PasswordHasher hasher = new PasswordHasher();
    private boolean closed;

    public Database(String url, String driverClass, String user, String password, boolean autoInit)
            throws SQLException {
        if (url == null || url.trim().length() == 0) {
            throw new SQLException("数据库 URL 不能为空");
        }
        this.sqlite = url.startsWith("jdbc:sqlite:");
        try {
            if (driverClass != null && driverClass.trim().length() > 0) {
                Class.forName(driverClass.trim());
            }
        } catch (ClassNotFoundException e) {
            throw new SQLException("找不到 JDBC 驱动 " + driverClass
                    + "。请确认 sqlite-jdbc（或 SQL Server 的 mssql-jdbc）jar 已在类路径中。", e);
        }
        if (sqlite) {
            ensureSqliteDirectory(url);
        }
        this.connection = DriverManager.getConnection(url, user, password);
        try {
            connection.setAutoCommit(true);
            if (sqlite) {
                try (Statement st = connection.createStatement()) {
                    st.execute("PRAGMA foreign_keys=ON");
                    st.execute("PRAGMA busy_timeout=5000");
                }
            }
            if (autoInit) {
                if (sqlite) {
                    runSqliteSchema();
                } else {
                    validateSchema();
                }
            } else {
                validateSchema();
            }
        } catch (SQLException e) {
            try {
                connection.close();
            } catch (SQLException ignored) {
                // Keep the original initialization failure.
            }
            throw e;
        }
    }

    /** Convenience factory for tests and SQLite demos. */
    public static Database sqlite(String path, boolean autoInit) throws SQLException {
        return new Database("jdbc:sqlite:" + path, "org.sqlite.JDBC", null, null, autoInit);
    }

    private static void ensureSqliteDirectory(String url) throws SQLException {
        String path = url.substring("jdbc:sqlite:".length());
        if (path.length() == 0 || ":memory:".equals(path) || path.startsWith("file:")) {
            return;
        }
        File file = new File(path).getAbsoluteFile();
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            try {
                Files.createDirectories(parent.toPath());
            } catch (Exception e) {
                throw new SQLException("无法创建 SQLite 数据目录：" + parent, e);
            }
        }
    }

    private void runSqliteSchema() throws SQLException {
        InputStream input = Database.class.getResourceAsStream("/sql/sqlite-schema.sql");
        if (input == null) {
            throw new SQLException("类路径中缺少 /sql/sqlite-schema.sql；请使用 build.ps1 重新构建");
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) {
                bytes.write(buffer, 0, read);
            }
        } catch (Exception e) {
            throw new SQLException("读取 SQLite 建表脚本失败", e);
        } finally {
            try {
                input.close();
            } catch (Exception ignored) {
                // Ignore close failure after reading.
            }
        }
        String script = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        for (String sql : splitSqlScript(script)) {
            try (Statement st = connection.createStatement()) {
                st.execute(sql);
            } catch (SQLException e) {
                throw new SQLException("初始化 SQLite 表结构失败：" + e.getMessage(), e);
            }
        }
        validateSchema();
    }

    /** Splits a simple script at semicolons outside quotes and line comments. */
    static List<String> splitSqlScript(String script) {
        List<String> statements = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        boolean inQuote = false;
        boolean inLineComment = false;
        for (int i = 0; i < script.length(); i++) {
            char c = script.charAt(i);
            if (inLineComment) {
                if (c == '\n' || c == '\r') {
                    inLineComment = false;
                    current.append(c);
                }
                continue;
            }
            if (!inQuote && c == '-' && i + 1 < script.length() && script.charAt(i + 1) == '-') {
                inLineComment = true;
                i++;
                continue;
            }
            if (c == '\'') {
                if (inQuote && i + 1 < script.length() && script.charAt(i + 1) == '\'') {
                    current.append("''");
                    i++;
                    continue;
                }
                inQuote = !inQuote;
                current.append(c);
            } else if (c == ';' && !inQuote) {
                String sql = current.toString().trim();
                if (sql.length() > 0) {
                    statements.add(sql);
                }
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        String last = current.toString().trim();
        if (last.length() > 0) {
            statements.add(last);
        }
        return statements;
    }

    private void validateSchema() throws SQLException {
        String[] tables = {"UserState", "Star", "BloodType", "Users", "Friends", "Messages"};
        for (String table : tables) {
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
                rs.next();
            } catch (SQLException e) {
                throw new SQLException("数据库缺少表 " + table
                        + "。SQLite 请确认使用自动初始化；SQL Server 请先执行 sql/sqlserver-schema.sql。", e);
            }
        }
    }

    // ------------------------------------------------------------------ users

    public synchronized boolean userExists(long id) throws SQLException {
        return userExistsInternal(id);
    }

    private boolean userExistsInternal(long id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT 1 FROM Users WHERE Id=?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Creates a user. Returns null when the QQ id is already registered.
     */
    public synchronized UserInfo registerUser(long id, String rawPassword, String nickname, int faceId,
                                              String sex, int age, String realName,
                                              Integer starId, Integer bloodTypeId) throws SQLException {
        ensureOpen();
        if (userExistsInternal(id)) {
            return null;
        }
        String passwordHash = hasher.hash(rawPassword);
        String sql = "INSERT INTO Users(Id,LoginPwd,NickName,FaceId,Sex,Age,Name,StarId,BloodTypeId,"
                + "UserState,UserIp) VALUES (?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.setString(2, passwordHash);
            ps.setString(3, nickname);
            ps.setInt(4, faceId);
            ps.setString(5, sex);
            ps.setInt(6, age);
            ps.setString(7, nullIfEmpty(realName));
            setNullableInt(ps, 8, starId);
            setNullableInt(ps, 9, bloodTypeId);
            ps.setInt(10, 3);
            ps.setString(11, null);
            ps.executeUpdate();
        }
        return getUser(id);
    }

    /** Returns the public profile on correct credentials, otherwise null. */
    public synchronized UserInfo authenticate(long id, String rawPassword) throws SQLException {
        ensureOpen();
        String stored;
        try (PreparedStatement ps = connection.prepareStatement("SELECT LoginPwd FROM Users WHERE Id=?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                stored = rs.getString(1);
            }
        }
        if (!hasher.verify(rawPassword, stored)) {
            return null;
        }
        return getUser(id);
    }

    public synchronized UserInfo getUser(long id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(USER_SELECT + "WHERE u.Id=?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapUser(rs) : null;
            }
        }
    }

    public synchronized UserInfo updateProfile(long id, String nickname, int faceId, String sex, int age,
                                               String realName, Integer starId, Integer bloodTypeId)
            throws SQLException {
        ensureOpen();
        String sql = "UPDATE Users SET NickName=?,FaceId=?,Sex=?,Age=?,Name=?,StarId=?,BloodTypeId=? WHERE Id=?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, nickname);
            ps.setInt(2, faceId);
            ps.setString(3, sex);
            ps.setInt(4, age);
            ps.setString(5, nullIfEmpty(realName));
            setNullableInt(ps, 6, starId);
            setNullableInt(ps, 7, bloodTypeId);
            ps.setLong(8, id);
            ps.executeUpdate();
        }
        return getUser(id);
    }

    public synchronized void updatePresence(long id, int state, String ip) throws SQLException {
        ensureOpen();
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE Users SET UserState=?,UserIp=? WHERE Id=?")) {
            ps.setInt(1, state);
            if (ip == null || ip.trim().length() == 0) {
                ps.setNull(2, Types.VARCHAR);
            } else {
                ps.setString(2, ip);
            }
            ps.setLong(3, id);
            ps.executeUpdate();
        }
    }

    public synchronized void setOffline(long id) throws SQLException {
        updatePresence(id, 3, null);
    }

    /** Called when the server starts, clearing sessions left by a previous crash. */
    public synchronized void resetAllPresenceOffline() throws SQLException {
        ensureOpen();
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("UPDATE Users SET UserState=3,UserIp=NULL WHERE UserState<>3 OR UserIp IS NOT NULL");
        }
    }

    public synchronized List<UserInfo> searchUsers(String keyword, long excludeId) throws SQLException {
        List<UserInfo> result = new ArrayList<UserInfo>();
        long exactId = -1L;
        try {
            exactId = Long.parseLong(keyword);
        } catch (NumberFormatException ignored) {
            // Keyword is not a QQ number; nickname/real-name search still applies.
        }
        String escaped = keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        String sql = USER_SELECT + "WHERE u.Id<>? AND (u.Id=? OR u.NickName LIKE ? ESCAPE '\\' "
                + "OR u.Name LIKE ? ESCAPE '\\') ORDER BY u.Id";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, excludeId);
            ps.setLong(2, exactId);
            ps.setString(3, "%" + escaped + "%");
            ps.setString(4, "%" + escaped + "%");
            ps.setMaxRows(Protocol.SEARCH_MAX_ROWS);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapUser(rs));
                }
            }
        }
        return result;
    }

    public synchronized List<UserInfo> listOnlineUsers() throws SQLException {
        List<UserInfo> result = new ArrayList<UserInfo>();
        try (PreparedStatement ps = connection.prepareStatement(
                USER_SELECT + "WHERE u.UserState IN (1,2) ORDER BY u.Id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(mapUser(rs));
            }
        }
        return result;
    }

    public synchronized boolean starExists(int id) throws SQLException {
        return lookupExists("Star", id);
    }

    public synchronized boolean bloodTypeExists(int id) throws SQLException {
        return lookupExists("BloodType", id);
    }

    private boolean lookupExists(String table, int id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement("SELECT 1 FROM " + table + " WHERE Id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public synchronized Meta getMeta() throws SQLException {
        return new Meta(readLookup("UserState", "State"), readLookup("Star", "Star"),
                readLookup("BloodType", "BloodType"));
    }

    private List<LookupItem> readLookup(String table, String nameColumn) throws SQLException {
        List<LookupItem> items = new ArrayList<LookupItem>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT Id," + nameColumn + " FROM " + table + " ORDER BY Id")) {
            while (rs.next()) {
                items.add(new LookupItem(rs.getInt(1), rs.getString(2)));
            }
        }
        return items;
    }

    // ---------------------------------------------------------------- friends

    public synchronized List<UserInfo> getFriends(long userId) throws SQLException {
        List<UserInfo> result = new ArrayList<UserInfo>();
        String sql = USER_SELECT + "WHERE u.Id IN (SELECT FriendId FROM Friends WHERE HostId=?) ORDER BY u.Id";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapUser(rs));
                }
            }
        }
        return result;
    }

    public synchronized boolean areFriends(long first, long second) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT 1 FROM Friends WHERE HostId=? AND FriendId=?")) {
            ps.setLong(1, first);
            ps.setLong(2, second);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Adds a mutual friendship in one transaction (two Friends rows).
     * Returns false if the two users were already friends.
     */
    public synchronized boolean addFriend(long hostId, long friendId) throws SQLException {
        ensureOpen();
        if (areFriends(hostId, friendId)) {
            return false;
        }
        boolean oldAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            String insert = "INSERT INTO Friends(HostId,FriendId) VALUES (?,?)";
            try (PreparedStatement ps = connection.prepareStatement(insert)) {
                ps.setLong(1, hostId);
                ps.setLong(2, friendId);
                ps.executeUpdate();
                ps.setLong(1, friendId);
                ps.setLong(2, hostId);
                ps.executeUpdate();
            }
            connection.commit();
            return true;
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
                // Preserve original failure.
            }
            throw e;
        } finally {
            try {
                connection.setAutoCommit(oldAutoCommit);
            } catch (SQLException ignored) {
                // Connection state is secondary to the original exception.
            }
        }
    }

    // --------------------------------------------------------------- messages

    public synchronized ChatMessage saveMessage(long fromUserId, long toUserId, String message,
                                                LocalDateTime when) throws SQLException {
        ensureOpen();
        String sql = "INSERT INTO Messages(FromUserId,ToUserId,Message,MessageTime) VALUES (?,?,?,?)";
        long id;
        try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, fromUserId);
            ps.setLong(2, toUserId);
            ps.setString(3, message);
            bindTimestamp(ps, 4, when);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("消息已插入但数据库没有返回 Id");
                }
                id = keys.getLong(1);
            }
        }
        return getMessageById(id);
    }

    private ChatMessage getMessageById(long id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(MESSAGE_SELECT + "WHERE m.Id=?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("找不到刚保存的消息 Id=" + id);
                }
                return mapMessage(rs);
            }
        }
    }

    /** Returns the last N messages of a pair in ascending Id/time order. */
    public synchronized List<ChatMessage> getHistory(long userId, long friendId, int limit) throws SQLException {
        List<ChatMessage> result = new ArrayList<ChatMessage>();
        String sql = MESSAGE_SELECT
                + "WHERE (m.FromUserId=? AND m.ToUserId=?) OR (m.FromUserId=? AND m.ToUserId=?) "
                + "ORDER BY m.Id DESC";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, friendId);
            ps.setLong(3, friendId);
            ps.setLong(4, userId);
            ps.setMaxRows(Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapMessage(rs));
                }
            }
        }
        Collections.reverse(result);
        return result;
    }

    /** Server window view: newest messages across all conversations. */
    public synchronized List<ChatMessage> listRecentMessages(int limit) throws SQLException {
        List<ChatMessage> result = new ArrayList<ChatMessage>();
        try (PreparedStatement ps = connection.prepareStatement(MESSAGE_SELECT + "ORDER BY m.Id DESC")) {
            ps.setMaxRows(Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(mapMessage(rs));
                }
            }
        }
        return result;
    }

    // ------------------------------------------------------------------ mapping

    private UserInfo mapUser(ResultSet rs) throws SQLException {
        int star = rs.getInt("StarId");
        Integer starId = rs.wasNull() ? null : Integer.valueOf(star);
        int blood = rs.getInt("BloodTypeId");
        Integer bloodTypeId = rs.wasNull() ? null : Integer.valueOf(blood);
        return new UserInfo(rs.getLong("Id"), rs.getString("NickName"), rs.getInt("FaceId"),
                rs.getString("Sex"), rs.getInt("Age"), rs.getString("Name"), starId, bloodTypeId,
                rs.getInt("UserState"), rs.getString("UserIp"), rs.getString("StarName"),
                rs.getString("BloodTypeName"), rs.getString("StateName"));
    }

    private ChatMessage mapMessage(ResultSet rs) throws SQLException {
        return new ChatMessage(rs.getLong("Id"), rs.getLong("FromUserId"), rs.getLong("ToUserId"),
                rs.getString("FromName"), rs.getString("ToName"), rs.getString("Message"),
                readTimestamp(rs));
    }

    private void bindTimestamp(PreparedStatement ps, int index, LocalDateTime when) throws SQLException {
        if (sqlite) {
            ps.setString(index, TIME_FORMAT.format(when));
        } else {
            ps.setTimestamp(index, Timestamp.valueOf(when));
        }
    }

    private String readTimestamp(ResultSet rs) throws SQLException {
        if (sqlite) {
            return rs.getString("MessageTime");
        }
        Timestamp timestamp = rs.getTimestamp("MessageTime");
        return timestamp == null ? "" : TIME_FORMAT.format(timestamp.toLocalDateTime());
    }

    private static void setNullableInt(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.INTEGER);
        } else {
            ps.setInt(index, value.intValue());
        }
    }

    private static String nullIfEmpty(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.length() == 0 ? null : trimmed;
    }

    private void ensureOpen() throws SQLException {
        if (closed || connection.isClosed()) {
            throw new SQLException("数据库连接已关闭");
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        try {
            connection.close();
        } catch (SQLException ignored) {
            // Nothing useful can be done while closing.
        }
    }
}
