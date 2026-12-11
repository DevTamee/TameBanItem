package com.tame.banitem;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class Cooldowns {

    private final Map<UUID, Map<String, Long>> last = new HashMap<>();

    boolean ready(UUID playerId, String key, long gapMillis, long nowMillis) {
        Map<String, Long> keys = last.computeIfAbsent(playerId, id -> new HashMap<>());
        Long previous = keys.get(key);
        if (previous != null && nowMillis - previous < gapMillis) {
            return false;
        }
        keys.put(key, nowMillis);
        return true;
    }

    void forget(UUID playerId) {
        last.remove(playerId);
    }

    void clear() {
        last.clear();
    }
}
