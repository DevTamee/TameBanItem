package com.tame.banitem;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.bukkit.entity.Player;

final class Bypass {

    static final String ALL = "tamebanitem.bypass";

    private static final long MAX_AGE_NANOS = TimeUnit.SECONDS.toNanos(5);

    private record Entry(boolean[] flags, long createdAt) {
    }

    private final Map<UUID, Entry> cache = new HashMap<>();
    private List<Rule> rules = List.of();

    void reset(List<Rule> rules) {
        this.rules = rules;
        cache.clear();
    }

    boolean[] refresh(Player player) {
        int size = rules.size();
        boolean[] flags = new boolean[size + 1];
        boolean all = player.hasPermission(ALL);
        flags[size] = all;
        for (int index = 0; index < size; index++) {
            flags[index] = all || player.hasPermission(rules.get(index).permission);
        }
        cache.put(player.getUniqueId(), new Entry(flags, System.nanoTime()));
        return flags;
    }

    boolean[] flags(Player player) {
        Entry entry = cache.get(player.getUniqueId());
        if (entry == null || System.nanoTime() - entry.createdAt() > MAX_AGE_NANOS) {
            return refresh(player);
        }
        return entry.flags();
    }

    boolean has(Player player, Rule rule) {
        return flags(player)[rule.index];
    }

    static boolean all(boolean[] flags) {
        return flags[flags.length - 1];
    }

    void forget(UUID playerId) {
        cache.remove(playerId);
    }
}
