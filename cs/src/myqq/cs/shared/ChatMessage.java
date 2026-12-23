package myqq.cs.shared;

import java.util.LinkedHashMap;
import java.util.Map;

/** One persistent chat message, including the extra surrogate Id. */
public final class ChatMessage {
    private final long id;
    private final long fromUserId;
    private final long toUserId;
    private final String fromName;
    private final String toName;
    private final String message;
    private final String messageTime;

    public ChatMessage(long id, long fromUserId, long toUserId, String fromName, String toName,
                       String message, String messageTime) {
        this.id = id;
        this.fromUserId = fromUserId;
        this.toUserId = toUserId;
        this.fromName = fromName == null ? "" : fromName;
        this.toName = toName == null ? "" : toName;
        this.message = message == null ? "" : message;
        this.messageTime = messageTime == null ? "" : messageTime;
    }

    public long getId() {
        return id;
    }

    public long getFromUserId() {
        return fromUserId;
    }

    public long getToUserId() {
        return toUserId;
    }

    public String getFromName() {
        return fromName;
    }

    public String getToName() {
        return toName;
    }

    public String getMessage() {
        return message;
    }

    public String getMessageTime() {
        return messageTime;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("id", id);
        map.put("fromUserId", fromUserId);
        map.put("toUserId", toUserId);
        map.put("fromName", fromName);
        map.put("toName", toName);
        map.put("message", message);
        map.put("messageTime", messageTime);
        return map;
    }

    public static ChatMessage fromMap(Map<String, Object> map) {
        return new ChatMessage(
                Values.longValue(map, "id", 0L),
                Values.longValue(map, "fromUserId", 0L),
                Values.longValue(map, "toUserId", 0L),
                Values.string(map, "fromName", ""),
                Values.string(map, "toName", ""),
                Values.string(map, "message", ""),
                Values.string(map, "messageTime", "")
        );
    }
}
