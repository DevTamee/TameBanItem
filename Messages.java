package com.tame.banitem;

import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

final class Messages {

    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final Cooldowns cooldowns = new Cooldowns();
    private ConfigurationSection section;
    private TagResolver prefix = TagResolver.empty();

    void load(ConfigurationSection section) {
        this.section = section;
        this.prefix = Placeholder.parsed("prefix", section == null ? "" : section.getString("prefix", ""));
        cooldowns.clear();
    }

    Component render(String key, TagResolver... resolvers) {
        String raw = section == null ? null : section.getString(key);
        if (raw == null) {
            raw = "<red>Missing message: " + key;
        }
        return miniMessage.deserialize(raw, TagResolver.resolver(prefix, TagResolver.resolver(resolvers)));
    }

    void send(CommandSender sender, String key, TagResolver... resolvers) {
        if (sender != null) {
            sender.sendMessage(render(key, resolvers));
        }
    }

    void actionBar(Player player, String key, TagResolver... resolvers) {
        player.sendActionBar(render(key, resolvers));
    }

    boolean cooledDown(UUID playerId, String key, long gapMillis) {
        return cooldowns.ready(playerId, key, gapMillis, System.currentTimeMillis());
    }

    void forget(UUID playerId) {
        cooldowns.forget(playerId);
    }
}
