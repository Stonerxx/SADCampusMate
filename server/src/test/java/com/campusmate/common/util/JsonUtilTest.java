package com.campusmate.common.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * JSON 列编解码（time_slots / payload）。
 */
class JsonUtilTest {

    private final JsonUtil json = new JsonUtil(new ObjectMapper());

    @Test
    void stringListRoundTrip() {
        String encoded = json.write(List.of("MON_EVENING", "WED_EVENING"));
        assertEquals(List.of("MON_EVENING", "WED_EVENING"), json.readStringList(encoded));
    }

    @Test
    void emptyAndNullHandled() {
        assertEquals(List.of(), json.readStringList(null));
        assertEquals(List.of(), json.readStringList("  "));
        assertEquals(Map.of(), json.readMap(null));
    }

    @Test
    void mapRoundTrip() {
        Map<String, Object> payload = Map.of("teamPostId", 101, "applicationId", 9001);
        assertEquals(payload, json.readMap(json.write(payload)));
    }
}
