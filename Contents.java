package com.tame.banitem;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BundleContents;
import io.papermc.paper.datacomponent.item.ItemContainerContents;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.UnaryOperator;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.ShulkerBox;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;

final class Contents {

    private static final int MAX_DEPTH = 4;
    private static final EnumSet<Material> SHULKERS = EnumSet.noneOf(Material.class);
    private static final EnumSet<Material> BUNDLES = EnumSet.noneOf(Material.class);

    private static boolean useComponents = true;

    static {
        for (Material material : Rules.MATERIALS) {
            if (!Rules.isUsableItem(material)) {
                continue;
            }
            if (material.name().endsWith("SHULKER_BOX")) {
                SHULKERS.add(material);
            } else if (material.name().endsWith("BUNDLE")) {
                BUNDLES.add(material);
            }
        }
    }

    private Contents() {
    }

    static boolean isContainer(Material type) {
        return SHULKERS.contains(type) || BUNDLES.contains(type);
    }

    static List<ItemStack> inner(ItemStack item) {
        boolean shulker = SHULKERS.contains(item.getType());
        if (!shulker && !BUNDLES.contains(item.getType())) {
            return List.of();
        }
        if (useComponents) {
            try {
                return ComponentReader.read(item, shulker);
            } catch (LinkageError error) {
                useComponents = false;
            }
        }
        return readMeta(item);
    }

    private static final class ComponentReader {

        static List<ItemStack> read(ItemStack item, boolean shulker) {
            if (shulker) {
                ItemContainerContents data = item.getData(DataComponentTypes.CONTAINER);
                return data == null ? List.of() : data.contents();
            }
            BundleContents data = item.getData(DataComponentTypes.BUNDLE_CONTENTS);
            return data == null ? List.of() : data.contents();
        }
    }

    private static List<ItemStack> readMeta(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof BundleMeta bundle) {
            return bundle.getItems();
        }
        if (meta instanceof BlockStateMeta blockMeta && blockMeta.getBlockState() instanceof ShulkerBox box) {
            List<ItemStack> items = new ArrayList<>();
            for (ItemStack inner : box.getInventory().getContents()) {
                if (inner != null) {
                    items.add(inner);
                }
            }
            return items;
        }
        return List.of();
    }

    static boolean scan(ItemStack container, Rules rules, World world, boolean[] flags, int[] totals) {
        return scan(container, rules, world, flags, totals, 0);
    }

    private static boolean scan(ItemStack container, Rules rules, World world, boolean[] flags, int[] totals,
                                int depth) {
        boolean found = false;
        for (ItemStack inner : inner(container)) {
            if (inner == null) {
                continue;
            }
            Rule rule = rules.of(inner.getType());
            if (rule != null && rule.appliesIn(world) && !flags[rule.index]) {
                if (rule.banExist) {
                    found = true;
                    continue;
                }
                if (totals != null && rule.limit >= 0) {
                    totals[rule.index] += inner.getAmount();
                }
            }
            if (depth < MAX_DEPTH && isContainer(inner.getType())) {
                found |= scan(inner, rules, world, flags, totals, depth + 1);
            }
        }
        return found;
    }

    static int count(ItemStack container, Rules rules, Rule target) {
        return count(container, rules, target, 0);
    }

    private static int count(ItemStack container, Rules rules, Rule target, int depth) {
        int total = 0;
        for (ItemStack inner : inner(container)) {
            if (inner == null) {
                continue;
            }
            if (rules.of(inner.getType()) == target) {
                total += inner.getAmount();
            }
            if (depth < MAX_DEPTH && isContainer(inner.getType())) {
                total += count(inner, rules, target, depth + 1);
            }
        }
        return total;
    }

    static boolean rewrite(ItemStack item, UnaryOperator<ItemStack> mapper) {
        return rewrite(item, mapper, 0);
    }

    private static boolean rewrite(ItemStack item, UnaryOperator<ItemStack> mapper, int depth) {
        boolean changed = false;
        if (SHULKERS.contains(item.getType())) {
            if (!(item.getItemMeta() instanceof BlockStateMeta blockMeta)
                    || !(blockMeta.getBlockState() instanceof ShulkerBox box)) {
                return false;
            }
            Inventory inside = box.getInventory();
            for (int slot = 0; slot < inside.getSize(); slot++) {
                ItemStack inner = inside.getItem(slot);
                if (inner == null) {
                    continue;
                }
                ItemStack result = visit(inner, mapper, depth);
                if (result != inner) {
                    inside.setItem(slot, result);
                    changed = true;
                }
            }
            if (changed) {
                blockMeta.setBlockState(box);
                item.setItemMeta(blockMeta);
            }
            return changed;
        }
        if (item.getItemMeta() instanceof BundleMeta bundleMeta) {
            List<ItemStack> kept = new ArrayList<>();
            for (ItemStack inner : bundleMeta.getItems()) {
                ItemStack result = visit(inner, mapper, depth);
                if (result != inner) {
                    changed = true;
                }
                if (result != null) {
                    kept.add(result);
                }
            }
            if (changed) {
                bundleMeta.setItems(kept);
                item.setItemMeta(bundleMeta);
            }
            return changed;
        }
        return false;
    }

    private static ItemStack visit(ItemStack inner, UnaryOperator<ItemStack> mapper, int depth) {
        ItemStack result = mapper.apply(inner);
        if (result != inner || depth >= MAX_DEPTH || !isContainer(inner.getType())) {
            return result;
        }
        ItemStack copy = inner.clone();
        return rewrite(copy, mapper, depth + 1) ? copy : inner;
    }
}
