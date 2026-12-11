package com.tame.banitem;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.World;

final class Rule {

    private static final int SUMMARY_SIZE = 6;

    final String name;
    final int index;
    final EnumSet<Material> materials;
    final boolean banCraft;
    final boolean banPickup;
    final boolean banUse;
    final boolean banWear;
    final boolean banExist;
    final int limit;
    final Set<String> worlds;
    final String permission;
    final String flags;
    final String summary;

    Rule(String name, int index, EnumSet<Material> materials, boolean banCraft, boolean banPickup,
         boolean banUse, boolean banWear, boolean banExist, int limit, Set<String> worlds) {
        this.name = name;
        this.index = index;
        this.materials = materials;
        this.banCraft = banCraft;
        this.banPickup = banPickup;
        this.banUse = banUse;
        this.banWear = banWear;
        this.banExist = banExist;
        this.limit = limit;
        this.worlds = worlds;
        this.permission = Bypass.ALL + "." + name.toLowerCase(Locale.ROOT);
        this.flags = describeFlags();
        this.summary = describeMaterials();
    }

    boolean craftBlocked() {
        return banCraft || banExist;
    }

    boolean pickupBlocked() {
        return banPickup || banExist;
    }

    boolean useBlocked() {
        return banUse || banExist;
    }

    boolean needsSweep() {
        return banExist || banWear || limit >= 0;
    }

    boolean appliesIn(World world) {
        return worlds.isEmpty() || worlds.contains(world.getName());
    }

    private String describeFlags() {
        List<String> parts = new ArrayList<>();
        if (banExist) {
            parts.add("exist");
        } else {
            if (banCraft) {
                parts.add("craft");
            }
            if (banPickup) {
                parts.add("pickup");
            }
            if (banUse) {
                parts.add("use");
            }
            if (banWear) {
                parts.add("wear");
            }
        }
        if (limit >= 0) {
            parts.add("limit " + limit);
        }
        if (!worlds.isEmpty()) {
            parts.add("worlds " + String.join(",", worlds));
        }
        return String.join(", ", parts);
    }

    private String describeMaterials() {
        List<String> names = new ArrayList<>();
        for (Material material : materials) {
            if (names.size() == SUMMARY_SIZE) {
                names.add("+" + (materials.size() - SUMMARY_SIZE) + " more");
                break;
            }
            names.add(material.name().toLowerCase(Locale.ROOT));
        }
        return String.join(", ", names);
    }
}
