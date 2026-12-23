package myqq.cs.shared;

import java.util.LinkedHashMap;
import java.util.Map;

/** Public user profile; never contains the password hash. */
public final class UserInfo {
    private final long id;
    private final String nickname;
    private final int faceId;
    private final String sex;
    private final int age;
    private final String name;
    private final Integer starId;
    private final Integer bloodTypeId;
    private final int userState;
    private final String userIp;
    private final String starName;
    private final String bloodTypeName;
    private final String stateName;

    public UserInfo(long id, String nickname, int faceId, String sex, int age, String name,
                    Integer starId, Integer bloodTypeId, int userState, String userIp,
                    String starName, String bloodTypeName, String stateName) {
        this.id = id;
        this.nickname = nickname == null ? "" : nickname;
        this.faceId = faceId;
        this.sex = sex == null ? "保密" : sex;
        this.age = age;
        this.name = name == null ? "" : name;
        this.starId = starId;
        this.bloodTypeId = bloodTypeId;
        this.userState = userState;
        this.userIp = userIp;
        this.starName = starName == null ? "" : starName;
        this.bloodTypeName = bloodTypeName == null ? "" : bloodTypeName;
        this.stateName = stateName == null ? "" : stateName;
    }

    public long getId() {
        return id;
    }

    public String getNickname() {
        return nickname;
    }

    public int getFaceId() {
        return faceId;
    }

    public String getSex() {
        return sex;
    }

    public int getAge() {
        return age;
    }

    public String getName() {
        return name;
    }

    public Integer getStarId() {
        return starId;
    }

    public Integer getBloodTypeId() {
        return bloodTypeId;
    }

    public int getUserState() {
        return userState;
    }

    public String getUserIp() {
        return userIp;
    }

    public String getStarName() {
        return starName;
    }

    public String getBloodTypeName() {
        return bloodTypeName;
    }

    public String getStateName() {
        return stateName;
    }

    public boolean isOnline() {
        return userState == 1 || userState == 2;
    }

    public String getDisplayState() {
        return stateName.length() == 0 ? (isOnline() ? "在线" : "离线") : stateName;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("id", id);
        map.put("nickname", nickname);
        map.put("faceId", faceId);
        map.put("sex", sex);
        map.put("age", age);
        map.put("name", name);
        map.put("starId", starId);
        map.put("bloodTypeId", bloodTypeId);
        map.put("starName", starName);
        map.put("bloodTypeName", bloodTypeName);
        map.put("userState", userState);
        map.put("stateName", stateName);
        map.put("userIp", userIp);
        return map;
    }

    public static UserInfo fromMap(Map<String, Object> map) {
        return new UserInfo(
                Values.longValue(map, "id", 0L),
                Values.string(map, "nickname", ""),
                Values.intValue(map, "faceId", 1),
                Values.string(map, "sex", "保密"),
                Values.intValue(map, "age", 0),
                Values.string(map, "name", ""),
                Values.nullableInt(map, "starId"),
                Values.nullableInt(map, "bloodTypeId"),
                Values.intValue(map, "userState", 3),
                Values.string(map, "userIp", null),
                Values.string(map, "starName", ""),
                Values.string(map, "bloodTypeName", ""),
                Values.string(map, "stateName", "")
        );
    }
}
