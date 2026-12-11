package com.tame.banitem;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

final class Trimmer {

    private final TameBanItem plugin;

    Trimmer(TameBanItem plugin) {
        this.plugin = plugin;
    }

    void trim(Player player, PlayerInventory inventory, ItemStack[] contents, int[] totals, int wornSlots,
              Tally tally) {
        List<ItemStack> overflow = new ArrayList<>();
        for (Rule rule : plugin.rules().list()) {
            if (rule.limit < 0) {
                continue;
            }
            int excess = totals[rule.index] - rule.limit;
            if (excess <= 0) {
                continue;
            }
            excess = trimLoose(inventory, contents, rule, excess, wornSlots, tally, overflow);
            if (excess > 0) {
                excess = trimCursor(player, rule, excess, tally, overflow);
            }
            if (excess > 0) {
                trimInside(inventory, contents, rule, excess, tally, overflow);
            }
        }
        if (overflow.isEmpty() || !plugin.settings().dropOverflow()) {
            return;
        }
        World world = player.getWorld();
        Location location = player.getLocation();
        int delay = plugin.settings().dropPickupDelay();
        for (ItemStack stack : overflow) {
            world.dropItem(location, stack, dropped -> dropped.setPickupDelay(delay));
        }
    }

    private int trimLoose(PlayerInventory inventory, ItemStack[] contents, Rule rule, int excess, int wornSlots,
                          Tally tally, List<ItemStack> overflow) {
        Rules rules = plugin.rules();
        for (int order = 0; order < Slots.TRIM_ORDER.length && excess > 0; order++) {
            int slot = Slots.TRIM_ORDER[order];
            if (slot >= contents.length || (wornSlots & Slots.armorBit(slot)) != 0) {
                continue;
            }
            ItemStack item = contents[slot];
            if (item == null || rules.of(item.getType()) != rule) {
                continue;
            }
            int take = Math.min(excess, item.getAmount());
            overflow.add(withAmount(item, take));
            if (take >= item.getAmount()) {
                inventory.setItem(slot, null);
                contents[slot] = null;
            } else {
                ItemStack keep = withAmount(item, item.getAmount() - take);
                inventory.setItem(slot, keep);
                contents[slot] = keep;
            }
            tally.add(rule, item.getType(), take);
            excess -= take;
        }
        return excess;
    }

    private int trimCursor(Player player, Rule rule, int excess, Tally tally, List<ItemStack> overflow) {
        ItemStack held = player.getItemOnCursor();
        if (plugin.rules().of(held) != rule) {
            return excess;
        }
        int take = Math.min(excess, held.getAmount());
        overflow.add(withAmount(held, take));
        tally.add(rule, held.getType(), take);
        player.setItemOnCursor(take >= held.getAmount() ? null : withAmount(held, held.getAmount() - take));
        return excess - take;
    }

    private void trimInside(PlayerInventory inventory, ItemStack[] contents, Rule rule, int excess, Tally tally,
                            List<ItemStack> overflow) {
        Rules rules = plugin.rules();
        for (int order = 0; order < Slots.TRIM_ORDER.length && excess > 0; order++) {
            int slot = Slots.TRIM_ORDER[order];
            if (slot >= contents.length) {
                continue;
            }
            ItemStack container = contents[slot];
            if (container == null || !Contents.isContainer(container.getType())) {
                continue;
            }
            int[] left = {excess};
            boolean changed = Contents.rewrite(container, inner -> {
                if (left[0] <= 0 || rules.of(inner) != rule) {
                    return inner;
                }
                int take = Math.min(left[0], inner.getAmount());
                left[0] -= take;
                overflow.add(withAmount(inner, take));
                tally.add(rule, inner.getType(), take);
                return take >= inner.getAmount() ? null : withAmount(inner, inner.getAmount() - take);
            });
            if (changed) {
                inventory.setItem(slot, container);
            }
            excess = left[0];
        }
    }

    private static ItemStack withAmount(ItemStack stack, int amount) {
        ItemStack copy = stack.clone();
        copy.setAmount(amount);
        return copy;
    }
}
