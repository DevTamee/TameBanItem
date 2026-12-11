package com.tame.banitem;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import org.bukkit.Material;

final class Tally {

    int count;
    Rule rule;
    Material type;
    private Map<Material, Integer> byType;

    void add(Rule rule, Material type, int amount) {
        if (amount <= 0) {
            return;
        }
        count += amount;
        this.rule = rule;
        this.type = type;
        if (byType == null) {
            byType = new EnumMap<>(Material.class);
        }
        byType.merge(type, amount, Integer::sum);
    }

    String summary() {
        StringJoiner joiner = new StringJoiner(", ");
        if (byType != null) {
            byType.forEach((material, amount) -> joiner.add(amount + " " + material.name().toLowerCase(Locale.ROOT)));
        }
        return joiner.toString();
    }
}
