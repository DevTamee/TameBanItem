package com.tame.banitem;

import org.bukkit.configuration.ConfigurationSection;

record Settings(boolean enabled, int sweepTicks, boolean scanEnderChest, boolean scanContainers,
                boolean scanContainerItems, boolean dropOverflow, int dropPickupDelay, boolean notifyPlayers,
                long notifyCooldownMillis, boolean logRemovals) {

    static Settings read(ConfigurationSection config) {
        return new Settings(
                config.getBoolean("enabled", true),
                Math.max(5, config.getInt("sweep-interval-ticks", 20)),
                config.getBoolean("scan-ender-chest", true),
                config.getBoolean("scan-containers", true),
                config.getBoolean("scan-container-items", true),
                !"DELETE".equalsIgnoreCase(config.getString("limit-overflow", "DROP")),
                Math.max(0, config.getInt("drop-pickup-delay-ticks", 100)),
                config.getBoolean("notify", true),
                Math.max(0L, config.getLong("notify-cooldown-ms", 3000L)),
                config.getBoolean("log-removals", true));
    }
}