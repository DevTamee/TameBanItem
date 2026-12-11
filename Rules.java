
package com.tame.banitem;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

final class Rules {

    static final Material[] MATERIALS = Material.values();
    static final Rules EMPTY = new Rules(List.of(), new Rule[MATERIALS.length]);

    private static final List<String> MELEE_TAGS = List.of(
            "swords", "axes", "pickaxes", "shovels", "hoes", "spears"
    );

    private static EnumSet<Material> melee;

    private final List<Rule> list;
    private final Rule[] byMaterial;
    private final boolean needsSweep;
    private final boolean anyExist;
    private final boolean anyLimit;
    private final boolean anyWear;

    private Rules(List<Rule> list, Rule[] byMaterial) {
        this.list = list;
        this.byMaterial = byMaterial;

        boolean sweep = false;
        boolean exist = false;
        boolean limited = false;
        boolean wear = false;

        for (Rule rule : list) {
            sweep |= rule.needsSweep();
            exist |= rule.banExist;
            limited |= rule.limit >= 0;
            wear |= rule.banWear;
        }

        this.needsSweep = sweep;
        this.anyExist = exist;
        this.anyLimit = limited;
        this.anyWear = wear;
    }

    List<Rule> list() {
        return list;
    }

    boolean isEmpty() {
        return list.isEmpty();
    }

    boolean needsSweep() {
        return needsSweep;
    }

    boolean anyExist() {
        return anyExist;
    }

    boolean anyLimit() {
        return anyLimit;
    }

    boolean anyWear() {
        return anyWear;
    }

    Rule of(Material material) {
        return byMaterial[material.ordinal()];
    }

    Rule of(ItemStack stack) {
        return stack == null ? null : byMaterial[stack.getType().ordinal()];
    }

    Rule named(String name) {
        for (Rule rule : list) {
            if (rule.name.equalsIgnoreCase(name)) {
                return rule;
            }
        }
        return null;
    }

    static boolean isUsableItem(Material material) {
        return material != null
                && !material.isLegacy()
                && material.isItem()
                && !material.isAir();
    }

    static boolean isMelee(Material material) {
        if (material == null) {
            return false;
        }

        if (melee == null) {
            EnumSet<Material> set = EnumSet.of(
                    Material.MACE,
                    Material.TRIDENT,
                    Material.SHEARS
            );

            for (String name : MELEE_TAGS) {
                Tag<Material> tag = Bukkit.getTag(
                        Tag.REGISTRY_ITEMS,
                        NamespacedKey.minecraft(name),
                        Material.class
                );

                if (tag != null) {
                    set.addAll(tag.getValues());
                }
            }

            melee = set;
        }

        return melee.contains(material);
    }

    private record Draft(
            String name,
            EnumSet<Material> named,
            EnumSet<Material> broad,
            boolean banCraft,
            boolean banPickup,
            boolean banUse,
            boolean banWear,
            boolean banExist,
            int limit,
            Set<String> worlds
    ) {
    }

    static Rules parse(ConfigurationSection section, Consumer<String> warn) {
        if (section == null) {
            return EMPTY;
        }

        List<Draft> drafts = new ArrayList<>();

        for (String key : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(key);

            if (entry == null) {
                warn.accept("rules." + key + " isn't a section, skipped");
                continue;
            }

            EnumSet<Material> named = EnumSet.noneOf(Material.class);
            EnumSet<Material> broad = EnumSet.noneOf(Material.class);

            for (String pattern : entry.getStringList("materials")) {
                expand(key, pattern, named, broad, warn);
            }

            boolean banExist = entry.getBoolean("ban", false)
                    || entry.getBoolean("ban-exist", false);

            boolean banCraft = entry.getBoolean("ban-craft", false);
            boolean banPickup = entry.getBoolean("ban-pickup", false);
            boolean banUse = entry.getBoolean("ban-use", false);
            boolean banWear = entry.getBoolean("ban-wear", false);

            int limit = Math.max(-1, entry.getInt("limit", -1));

            if (!banExist && !banCraft && !banPickup
                    && !banUse && !banWear && limit < 0) {
                warn.accept("rules." + key
                        + " has no ban option and no limit, skipped");
                continue;
            }

            drafts.add(new Draft(
                    key,
                    named,
                    broad,
                    banCraft,
                    banPickup,
                    banUse,
                    banWear,
                    banExist,
                    limit,
                    Set.copyOf(entry.getStringList("worlds"))
            ));
        }

        List<Owners.Claim<Material>> claims = new ArrayList<>(drafts.size());

        for (Draft draft : drafts) {
            claims.add(new Owners.Claim<>(draft.named(), draft.broad()));
        }

        int[] owner = Owners.resolve(
                Material.class,
                claims,
                (material, loser, winner) ->
                        warn.accept(
                                "rules." + drafts.get(loser).name()
                                        + ": " + material
                                        + " is already in '"
                                        + drafts.get(winner).name()
                                        + "', ignored here"
                        )
        );

        Rule[] table = new Rule[MATERIALS.length];
        List<Rule> loaded = new ArrayList<>();

        for (int index = 0; index < drafts.size(); index++) {
            Draft draft = drafts.get(index);

            EnumSet<Material> owned = EnumSet.noneOf(Material.class);

            for (Material material : draft.named()) {
                if (owner[material.ordinal()] == index) {
                    owned.add(material);
                }
            }

            for (Material material : draft.broad()) {
                if (owner[material.ordinal()] == index) {
                    owned.add(material);
                }
            }

            if (owned.isEmpty()) {
                warn.accept("rules." + draft.name()
                        + " matches no items, skipped");
                continue;
            }

            Rule rule = new Rule(
                    draft.name(),
                    loaded.size(),
                    owned,
                    draft.banCraft(),
                    draft.banPickup(),
                    draft.banUse(),
                    draft.banWear(),
                    draft.banExist(),
                    draft.limit(),
                    draft.worlds()
            );

            for (Material material : owned) {
                table[material.ordinal()] = rule;
            }

            loaded.add(rule);
        }

        return new Rules(List.copyOf(loaded), table);
    }

    private static void expand(
            String ruleName,
            String pattern,
            EnumSet<Material> named,
            EnumSet<Material> broad,
            Consumer<String> warn
    ) {
        String text = pattern.trim();

        if (text.isEmpty()) {
            return;
        }

        if (text.charAt(0) == '#') {
            NamespacedKey key = NamespacedKey.fromString(
                    text.substring(1).toLowerCase(Locale.ROOT)
            );

            Tag<Material> tag = key == null
                    ? null
                    : Bukkit.getTag(
                    Tag.REGISTRY_ITEMS,
                    key,
                    Material.class
            );

            if (tag == null) {
                warn.accept("rules." + ruleName
                        + ": unknown item tag " + text);
                return;
            }

            broad.addAll(tag.getValues());
            return;
        }

        if (text.indexOf('*') >= 0) {
            Pattern compiled = Wildcard.compile(text);
            int before = broad.size();

            for (Material material : MATERIALS) {
                if (isUsableItem(material)
                        && compiled.matcher(material.name()).matches()) {
                    broad.add(material);
                }
            }

            if (broad.size() == before) {
                warn.accept("rules." + ruleName
                        + ": " + text + " matches nothing");
            }

            return;
        }

        Material material = Material.matchMaterial(text);

        if (material == null || !isUsableItem(material)) {
            warn.accept("rules." + ruleName
                    + ": unknown item " + text);
            return;
        }

        named.add(material);
    }
}
