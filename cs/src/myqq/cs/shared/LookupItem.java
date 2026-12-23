package myqq.cs.shared;

import java.util.LinkedHashMap;
import java.util.Map;

/** One row of a small lookup table (UserState, Star, BloodType). */
public final class LookupItem {
    private final int id;
    private final String name;

    public LookupItem(int id, String name) {
        this.id = id;
        this.name = name;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("id", id);
        map.put("name", name);
        return map;
    }

    public static LookupItem fromMap(Map<String, Object> map) {
        return new LookupItem(Values.intValue(map, "id", -1), Values.string(map, "name", ""));
    }

    @Override
    public String toString() {
        return name;
    }
}
