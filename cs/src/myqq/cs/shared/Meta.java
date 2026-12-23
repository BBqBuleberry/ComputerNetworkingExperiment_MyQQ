package myqq.cs.shared;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Lookup rows needed by registration/profile UI, delivered with login result. */
public final class Meta {
    private final List<LookupItem> states;
    private final List<LookupItem> stars;
    private final List<LookupItem> bloodTypes;

    public Meta(List<LookupItem> states, List<LookupItem> stars, List<LookupItem> bloodTypes) {
        this.states = states == null ? new ArrayList<LookupItem>() : states;
        this.stars = stars == null ? new ArrayList<LookupItem>() : stars;
        this.bloodTypes = bloodTypes == null ? new ArrayList<LookupItem>() : bloodTypes;
    }

    public List<LookupItem> getStates() {
        return states;
    }

    public List<LookupItem> getStars() {
        return stars;
    }

    public List<LookupItem> getBloodTypes() {
        return bloodTypes;
    }

    public String stateName(int id) {
        for (LookupItem item : states) {
            if (item.getId() == id) {
                return item.getName();
            }
        }
        return "";
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new java.util.LinkedHashMap<String, Object>();
        map.put("states", toMaps(states));
        map.put("stars", toMaps(stars));
        map.put("bloodTypes", toMaps(bloodTypes));
        return map;
    }

    public static Meta fromMap(Map<String, Object> map) {
        return new Meta(items(map.get("states")), items(map.get("stars")), items(map.get("bloodTypes")));
    }

    private static List<LookupItem> items(Object raw) {
        List<LookupItem> result = new ArrayList<LookupItem>();
        for (Map<String, Object> item : Values.mapList(raw)) {
            result.add(LookupItem.fromMap(item));
        }
        return result;
    }

    private static List<Map<String, Object>> toMaps(List<LookupItem> items) {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        for (LookupItem item : items) {
            result.add(item.toMap());
        }
        return result;
    }
}
