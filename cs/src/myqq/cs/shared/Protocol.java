package myqq.cs.shared;

/** Constants shared by the C/S server and client. */
public final class Protocol {
    private Protocol() {
    }

    public static final int DEFAULT_PORT = 19091;
    /** Hard upper bound for one length-prefixed UTF-8 JSON frame. */
    public static final int MAX_FRAME_BYTES = 64 * 1024;
    /** A chat message may contain at most this many UTF-16 code units. */
    public static final int MAX_MESSAGE_CHARS = 2000;
    public static final int MIN_QQ = 1000;
    public static final int MAX_QQ = 999999999;
    public static final int MAX_NICKNAME_CHARS = 24;
    public static final int MAX_REAL_NAME_CHARS = 24;
    public static final int MIN_PASSWORD_CHARS = 6;
    public static final int MAX_PASSWORD_CHARS = 64;
    public static final int HISTORY_DEFAULT_LIMIT = 200;
    public static final int HISTORY_MAX_LIMIT = 500;
    public static final int SEARCH_MAX_ROWS = 50;
    public static final int RECENT_LOG_ROWS = 200;

    // Request actions
    public static final String REGISTER = "register";
    public static final String LOGIN = "login";
    public static final String LOGOUT = "logout";
    public static final String GET_META = "getMeta";
    public static final String UPDATE_PROFILE = "updateProfile";
    public static final String SEARCH_USERS = "searchUsers";
    public static final String ADD_FRIEND = "addFriend";
    public static final String GET_FRIENDS = "getFriends";
    public static final String GET_HISTORY = "getHistory";
    public static final String SEND_MESSAGE = "sendMessage";

    // Server-pushed events
    public static final String EVENT_CHAT = "chat";
    public static final String EVENT_FRIENDS_CHANGED = "friendsChanged";
    public static final String EVENT_KICKED = "kicked";

    // Response codes
    public static final String OK = "OK";
    public static final String BAD_REQUEST = "BAD_REQUEST";
    public static final String INVALID_CREDENTIALS = "INVALID_CREDENTIALS";
    public static final String ALREADY_EXISTS = "ALREADY_EXISTS";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String NOT_FRIEND = "NOT_FRIEND";
    public static final String NOT_LOGGED_IN = "NOT_LOGGED_IN";
    public static final String SESSION_REPLACED = "SESSION_REPLACED";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";
}
