package com.tame.banitem;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;

final class Enforcer {

    private static final Player[] NO_PLAYERS = new Player[0];

    private final TameBanItem plugin;
    private final Trimmer trimmer;
    private final Set<UUID> queued = new HashSet<>();
    private BukkitTask task;
    private Player[] cycle = NO_PLAYERS;
    private int cursor;
    private int perTick = 1;
    private int sincePass;

    Enforcer(TameBanItem plugin) {
        this.plugin = plugin;
        this.trimmer = new Trimmer(plugin);
    }

    void restart() {
        stop();
        if (plugin.active() && plugin.rules().needsSweep()) {
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 1L);
        }
    }

    void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        cycle = NO_PLAYERS;
        cursor = 0;
        sincePass = 0;
        queued.clear();
    }

    private void tick() {
        if (sincePass < Integer.MAX_VALUE) {
            sincePass++;
        }
        if (cursor >= cycle.length) {
            int sweepTicks = plugin.settings().sweepTicks();
            if (sincePass < sweepTicks) {
                return;
            }
            Collection<? extends Player> online = Bukkit.getOnlinePlayers();
            if (online.isEmpty()) {
                return;
            }
            cycle = online.toArray(NO_PLAYERS);
            cursor = 0;
            sincePass = 0;
            perTick = Math.max(1, (cycle.length + sweepTicks - 1) / sweepTicks);
        }
        int end = Math.min(cycle.length, cursor + perTick);
        while (cursor < end) {
            Player player = cycle[cursor];
            cycle[cursor] = null;
            cursor++;
            if (player != null && player.isOnline()) {
                sweep(player);
            }
        }
    }

    void sweepSoon(Player player) {
        if (!plugin.active() || !plugin.rules().needsSweep()) {
            return;
        }
        UUID id = player.getUniqueId();
        if (!queued.add(id)) {
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            queued.remove(id);
            Player online = Bukkit.getPlayer(id);
            if (online != null && plugin.active()) {
                sweep(online);
            }
        });
    }

    void checkWornSoon(Player player) {
        UUID id = player.getUniqueId();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Player online = Bukkit.getPlayer(id);
            if (online != null && plugin.active()) {
                checkWorn(online);
            }
        });
    }

    boolean relevant(ItemStack stack) {
        Rules rules = plugin.rules();
        if (stack == null || !rules.needsSweep()) {
            return false;
        }
        Rule rule = rules.of(stack.getType());
        if (rule != null && rule.needsSweep()) {
            return true;
        }
        return Contents.isContainer(stack.getType()) && (rules.anyExist() || rules.anyLimit());
    }

    void sweep(Player player) {
        boolean[] flags = plugin.bypass().flags(player);
        if (Bypass.all(flags)) {
            return;
        }
        Rules rules = plugin.rules();
        World world = player.getWorld();
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getContents();
        boolean strip = plugin.settings().scanContainerItems() && rules.anyExist();
        int[] totals = rules.anyLimit() ? new int[rules.list().size()] : null;
        Tally tally = new Tally();
        int wornSlots = 0;

        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (item == null) {
                continue;
            }
            Material type = item.getType();
            Rule rule = rules.of(type);
            boolean enforced = rule != null && rule.appliesIn(world) && !flags[rule.index];
            if (enforced && rule.banExist) {
                tally.add(rule, type, item.getAmount());
                inventory.setItem(slot, null);
                contents[slot] = null;
                continue;
            }
            if ((strip || totals != null) && Contents.isContainer(type)
                    && Contents.scan(item, rules, world, flags, totals) && strip
                    && Contents.rewrite(item, stripper(rules, world, flags, tally))) {
                inventory.setItem(slot, item);
            }
            if (!enforced) {
                continue;
            }
            if (rule.banWear && slot >= Slots.ARMOR_START && slot < Slots.ARMOR_END) {
                wornSlots |= Slots.armorBit(slot);
            } else if (rule.limit >= 0 && totals != null) {
                totals[rule.index] += item.getAmount();
            }
        }

        ItemStack held = player.getItemOnCursor();
        Rule heldRule = rules.of(held);
        if (banned(heldRule, world, flags)) {
            tally.add(heldRule, held.getType(), held.getAmount());
            player.setItemOnCursor(null);
        } else if (totals != null && heldRule != null && heldRule.limit >= 0 && heldRule.appliesIn(world)
                && !flags[heldRule.index]) {
            totals[heldRule.index] += held.getAmount();
        }

        if (totals != null) {
            trimmer.trim(player, inventory, contents, totals, wornSlots, tally);
        }
        if (wornSlots != 0) {
            unequip(player, inventory, wornSlots);
        }
        report(player, tally, "inventory");
    }

    void checkWorn(Player player) {
        Rules rules = plugin.rules();
        if (!rules.anyWear()) {
            return;
        }
        boolean[] flags = plugin.bypass().flags(player);
        if (Bypass.all(flags)) {
            return;
        }
        World world = player.getWorld();
        PlayerInventory inventory = player.getInventory();
        int wornSlots = 0;
        for (int slot = Slots.ARMOR_START; slot < Slots.ARMOR_END; slot++) {
            Rule rule = rules.of(inventory.getItem(slot));
            if (rule != null && rule.banWear && rule.appliesIn(world) && !flags[rule.index]) {
                wornSlots |= Slots.armorBit(slot);
            }
        }
        if (wornSlots != 0) {
            unequip(player, inventory, wornSlots);
        }
    }

    private void unequip(Player player, PlayerInventory inventory, int wornSlots) {
        Location location = player.getLocation();
        int delay = plugin.settings().dropPickupDelay();
        for (int slot = Slots.ARMOR_START; slot < Slots.ARMOR_END; slot++) {
            if ((wornSlots & Slots.armorBit(slot)) == 0) {
                continue;
            }
            ItemStack current = inventory.getItem(slot);
            if (current == null) {
                continue;
            }
            ItemStack worn = current.clone();
            inventory.setItem(slot, null);
            for (ItemStack leftover : inventory.addItem(worn).values()) {
                player.getWorld().dropItem(location, leftover, dropped -> dropped.setPickupDelay(delay));
            }
            plugin.notice(player, "no-wear", plugin.rules().of(worn.getType()), worn.getType(), worn.getAmount());
        }
    }

    int carried(Player player, Rule target) {
        Rules rules = plugin.rules();
        int total = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null) {
                continue;
            }
            if (rules.of(item.getType()) == target) {
                total += item.getAmount();
            }
            if (Contents.isContainer(item.getType())) {
                total += Contents.count(item, rules, target);
            }
        }
        ItemStack held = player.getItemOnCursor();
        if (rules.of(held) == target) {
            total += held.getAmount();
        }
        return total;
    }

    void sweepEnderChest(Player player) {
        if (!plugin.settings().scanEnderChest() || !plugin.rules().anyExist()) {
            return;
        }
        boolean[] flags = plugin.bypass().flags(player);
        if (Bypass.all(flags)) {
            return;
        }
        Tally tally = new Tally();
        stripInventory(player.getEnderChest(), player.getWorld(), flags, tally);
        report(player, tally, "ender chest");
    }

    void stripInventory(Inventory inventory, World world, boolean[] flags, Tally tally) {
        Rules rules = plugin.rules();
        boolean scanItems = plugin.settings().scanContainerItems();
        ItemStack[] contents = inventory.getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (item == null) {
                continue;
            }
            Rule rule = rules.of(item.getType());
            if (banned(rule, world, flags)) {
                tally.add(rule, item.getType(), item.getAmount());
                inventory.setItem(slot, null);
            } else if (scanItems && Contents.isContainer(item.getType())
                    && Contents.scan(item, rules, world, flags, null)
                    && Contents.rewrite(item, stripper(rules, world, flags, tally))) {
                inventory.setItem(slot, item);
            }
        }
    }

    void report(Player player, Tally tally, String where) {
        if (tally.count <= 0) {
            return;
        }
        plugin.notice(player, "removed", tally.rule, tally.type, tally.count);
        if (plugin.settings().logRemovals()) {
            plugin.getLogger().info(player.getName() + " lost " + tally.summary() + " from " + where);
        }
    }

    static boolean banned(Rule rule, World world, boolean[] flags) {
        return rule != null && rule.banExist && rule.appliesIn(world) && !flags[rule.index];
    }

    private static UnaryOperator<ItemStack> stripper(Rules rules, World world, boolean[] flags, Tally tally) {
        return inner -> {
            Rule rule = rules.of(inner);
            if (!banned(rule, world, flags)) {
                return inner;
            }
            tally.add(rule, inner.getType(), inner.getAmount());
            return null;
        };
    }
}
