package com.tame.banitem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

final class BanCommand implements TabExecutor {

    private static final List<String> SUBCOMMANDS = List.of("list", "check", "ban", "limit", "unban", "worlds", "scan", "toggle", "reload");
    private static final List<String> FLAGS = List.of("exist", "craft", "pickup", "use", "wear");
    private static final List<String> BAN_ARGS = List.of("exist", "craft", "pickup", "use", "wear", "confirm");
    private static final List<String> CONFIRM = List.of("confirm");
    private static final List<String> RULE_KEYS = List.of("ban", "ban-exist", "ban-craft", "ban-pickup", "ban-use", "ban-wear", "limit");
    private static final List<String> LIMIT_HINTS = List.of("-1", "0", "1", "8", "16", "64");
    private static final List<String> ITEM_NAMES = buildItemNames();

    private final TameBanItem plugin;

    BanCommand(TameBanItem plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(TameBanItem.ADMIN)) {
            plugin.messages().send(sender, "no-permission");
            return true;
        }
        if (args.length == 0) {
            plugin.messages().send(sender, "help", Placeholder.unparsed("label", label));
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> list(sender);
            case "check" -> check(sender, args);
            case "ban" -> ban(sender, label, args);
            case "limit" -> limit(sender, label, args);
            case "unban" -> unban(sender, label, args);
            case "worlds" -> worlds(sender, label, args);
            case "scan" -> scan(sender, args);
            case "toggle" -> {
                plugin.setRulesOn(!plugin.rulesOn());
                plugin.messages().send(sender, plugin.rulesOn() ? "toggled-on" : "toggled-off");
            }
            case "reload" -> plugin.reloadAsync(sender);
            default -> plugin.messages().send(sender, "help", Placeholder.unparsed("label", label));
        }
        return true;
    }

    private void list(CommandSender sender) {
        Messages messages = plugin.messages();
        List<Rule> rules = plugin.rules().list();
        if (rules.isEmpty()) {
            messages.send(sender, "list-empty");
            return;
        }
        messages.send(sender, "list-title",
                Placeholder.unparsed("count", String.valueOf(rules.size())),
                Placeholder.unparsed("state", plugin.rulesOn() ? "on" : "off"));
        for (Rule rule : rules) {
            messages.send(sender, "list-row",
                    Placeholder.unparsed("rule", rule.name),
                    Placeholder.unparsed("flags", rule.flags),
                    Placeholder.unparsed("items", rule.summary));
        }
    }

    private void check(CommandSender sender, String[] args) {
        Material material = resolve(sender, args.length > 1 ? args[1] : "hand");
        if (material == null) {
            return;
        }
        Rule rule = plugin.rules().of(material);
        if (rule == null) {
            plugin.messages().send(sender, "check-none", item(material));
            return;
        }
        plugin.messages().send(sender, "check-rule", item(material),
                Placeholder.unparsed("rule", rule.name), Placeholder.unparsed("flags", rule.flags));
    }

    private void ban(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            hint(sender, label, "hint-ban");
            return;
        }
        if (!plugin.canEdit(sender)) {
            return;
        }
        Material material = resolve(sender, args[1]);
        if (material == null) {
            return;
        }
        List<String> flags = new ArrayList<>();
        boolean confirmed = false;
        for (int index = 2; index < args.length; index++) {
            String flag = args[index].toLowerCase(Locale.ROOT);
            if (flag.equals("confirm")) {
                confirmed = true;
                continue;
            }
            if (!FLAGS.contains(flag)) {
                plugin.messages().send(sender, "unknown-flag", Placeholder.unparsed("input", args[index]));
                return;
            }
            flags.add(flag);
        }
        if (flags.isEmpty()) {
            flags.add("exist");
        }
        Rule current = plugin.rules().of(material);
        boolean deletes = flags.contains("exist") && (current == null || !current.banExist);
        if (deletes && !confirmed) {
            askConfirm(sender, label, args, material, "confirm-delete");
            return;
        }
        ConfigurationSection section = editableRule(sender, material);
        if (section == null) {
            return;
        }
        for (String flag : flags) {
            section.set(flag.equals("exist") ? "ban" : "ban-" + flag, true);
        }
        saved(sender, material, section);
    }

    private void askConfirm(CommandSender sender, String label, String[] args, Material material, String key) {
        plugin.messages().send(sender, key, item(material),
                Placeholder.unparsed("command", label + " " + String.join(" ", args)),
                Placeholder.unparsed("action", plugin.settings().dropOverflow()
                        ? "dropped on the ground" : "deleted"));
    }

    private void limit(CommandSender sender, String label, String[] args) {
        if (args.length < 3) {
            hint(sender, label, "hint-limit");
            return;
        }
        if (!plugin.canEdit(sender)) {
            return;
        }
        Material material = resolve(sender, args[1]);
        if (material == null) {
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(args[2]);
        } catch (NumberFormatException exception) {
            amount = -2;
        }
        if (amount < -1) {
            plugin.messages().send(sender, "bad-number", Placeholder.unparsed("input", args[2]));
            return;
        }
        boolean confirmed = args.length > 3 && args[3].equalsIgnoreCase("confirm");
        if (amount == 0 && !confirmed) {
            askConfirm(sender, label, args, material, "confirm-zero");
            return;
        }
        ConfigurationSection section = editableRule(sender, material);
        if (section == null) {
            return;
        }
        section.set("limit", amount < 0 ? null : amount);
        if (!hasAnyOption(section)) {
            String name = section.getName();
            rulesRoot().set(name, null);
            plugin.saveAndApplyRules();
            plugin.messages().send(sender, "unbanned", Placeholder.unparsed("rule", name));
            return;
        }
        saved(sender, material, section);
    }

    private void unban(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            hint(sender, label, "hint-unban");
            return;
        }
        if (!plugin.canEdit(sender)) {
            return;
        }
        String name = findRuleKey(sender, args[1], false);
        if (name == null) {
            return;
        }
        rulesRoot().set(name, null);
        plugin.saveAndApplyRules();
        plugin.messages().send(sender, "unbanned", Placeholder.unparsed("rule", name));
    }

    private void worlds(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            hint(sender, label, "hint-worlds");
            return;
        }
        if (!plugin.canEdit(sender)) {
            return;
        }
        String name = findRuleKey(sender, args[1], true);
        if (name == null) {
            return;
        }
        ConfigurationSection section = rulesRoot().getConfigurationSection(name);
        if (section == null) {
            plugin.messages().send(sender, "unknown-rule", Placeholder.unparsed("input", args[1]));
            return;
        }
        List<String> names = new ArrayList<>();
        for (int index = 2; index < args.length; index++) {
            if (args[index].equalsIgnoreCase("all")) {
                names.clear();
                break;
            }
            World world = Bukkit.getWorld(args[index]);
            names.add(world == null ? args[index] : world.getName());
        }
        section.set("worlds", names.isEmpty() ? null : names);
        plugin.saveAndApplyRules();
        plugin.messages().send(sender, names.isEmpty() ? "worlds-cleared" : "worlds-set",
                Placeholder.unparsed("rule", name), Placeholder.unparsed("worlds", String.join(", ", names)));
    }

    private String findRuleKey(CommandSender sender, String input, boolean allowShared) {
        for (String key : rulesRoot().getKeys(false)) {
            if (key.equalsIgnoreCase(input)) {
                return key;
            }
        }
        Material material = input.equalsIgnoreCase("hand") ? resolve(sender, "hand") : Material.matchMaterial(input);
        if (material == null) {
            if (input.equalsIgnoreCase("hand")) {
                return null;
            }
            plugin.messages().send(sender, "unknown-rule", Placeholder.unparsed("input", input));
            return null;
        }
        Rule rule = plugin.rules().of(material);
        if (rule == null) {
            plugin.messages().send(sender, "unknown-rule", Placeholder.unparsed("input", input));
            return null;
        }
        if (!allowShared && rule.materials.size() > 1) {
            plugin.messages().send(sender, "shared-rule", item(material), Placeholder.unparsed("rule", rule.name));
            return null;
        }
        return rule.name;
    }

    private void scan(CommandSender sender, String[] args) {
        List<Player> targets = new ArrayList<>();
        if (args.length < 2 || args[1].equalsIgnoreCase("all")) {
            targets.addAll(Bukkit.getOnlinePlayers());
        } else {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                plugin.messages().send(sender, "unknown-player", Placeholder.unparsed("input", args[1]));
                return;
            }
            targets.add(target);
        }
        if (plugin.active()) {
            Enforcer enforcer = plugin.enforcer();
            for (Player target : targets) {
                plugin.bypass().refresh(target);
                enforcer.sweep(target);
                enforcer.sweepEnderChest(target);
            }
        }
        plugin.messages().send(sender, "scanned", Placeholder.unparsed("count", String.valueOf(targets.size())));
    }

    private ConfigurationSection editableRule(CommandSender sender, Material material) {
        ConfigurationSection root = rulesRoot();
        Rule existing = plugin.rules().of(material);
        if (existing != null) {
            if (existing.materials.size() > 1) {
                plugin.messages().send(sender, "shared-rule", item(material), Placeholder.unparsed("rule", existing.name));
                return null;
            }
            ConfigurationSection section = root.getConfigurationSection(existing.name);
            if (section != null) {
                return section;
            }
        }
        String name = material.name().toLowerCase(Locale.ROOT);
        ConfigurationSection section = root.getConfigurationSection(name);
        if (section == null) {
            section = root.createSection(name);
        }
        List<String> materials = new ArrayList<>(section.getStringList("materials"));
        if (!materials.contains(material.name())) {
            materials.add(material.name());
            section.set("materials", materials);
        }
        return section;
    }

    private ConfigurationSection rulesRoot() {
        ConfigurationSection root = plugin.rulesFile().getConfigurationSection("rules");
        return root != null ? root : plugin.rulesFile().createSection("rules");
    }

    private static boolean hasAnyOption(ConfigurationSection section) {
        for (String key : RULE_KEYS) {
            Object value = section.get(key);
            if (value instanceof Boolean flag && flag) {
                return true;
            }
            if (value instanceof Number number && number.intValue() >= 0) {
                return true;
            }
        }
        return false;
    }

    private void saved(CommandSender sender, Material material, ConfigurationSection section) {
        plugin.saveAndApplyRules();
        Rule rule = plugin.rules().of(material);
        plugin.messages().send(sender, "saved", item(material),
                Placeholder.unparsed("rule", rule != null ? rule.name : section.getName()),
                Placeholder.unparsed("flags", rule != null ? rule.flags : "not applied, check rules.yml"));
    }

    private Material resolve(CommandSender sender, String input) {
        if (input.equalsIgnoreCase("hand")) {
            if (!(sender instanceof Player player)) {
                plugin.messages().send(sender, "not-player");
                return null;
            }
            Material held = player.getInventory().getItemInMainHand().getType();
            if (held.isAir()) {
                plugin.messages().send(sender, "hand-empty");
                return null;
            }
            return held;
        }
        Material material = Material.matchMaterial(input);
        if (material == null || !Rules.isUsableItem(material)) {
            plugin.messages().send(sender, "unknown-item", Placeholder.unparsed("input", input));
            return null;
        }
        return material;
    }

    private static TagResolver item(Material material) {
        return Placeholder.component("item", Component.translatable(material.translationKey()));
    }

    private void hint(CommandSender sender, String label, String key) {
        plugin.messages().send(sender, key, Placeholder.unparsed("label", label));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(TameBanItem.ADMIN)) {
            return List.of();
        }
        if (args.length == 1) {
            return StringUtil.copyPartialMatches(args[0], SUBCOMMANDS, new ArrayList<>());
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String last = args[args.length - 1];
        if (args.length == 2) {
            switch (sub) {
                case "ban", "limit", "check" -> {
                    return StringUtil.copyPartialMatches(last, ITEM_NAMES, new ArrayList<>());
                }
                case "unban", "worlds" -> {
                    List<String> options = new ArrayList<>();
                    options.add("hand");
                    for (Rule rule : plugin.rules().list()) {
                        options.add(rule.name);
                    }
                    return StringUtil.copyPartialMatches(last, options, new ArrayList<>());
                }
                case "scan" -> {
                    List<String> options = new ArrayList<>();
                    options.add("all");
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        options.add(online.getName());
                    }
                    return StringUtil.copyPartialMatches(last, options, new ArrayList<>());
                }
                default -> {
                    return List.of();
                }
            }
        }
        if (sub.equals("ban")) {
            return StringUtil.copyPartialMatches(last, BAN_ARGS, new ArrayList<>());
        }
        if (sub.equals("worlds")) {
            List<String> options = new ArrayList<>();
            options.add("all");
            for (World world : Bukkit.getWorlds()) {
                options.add(world.getName());
            }
            return StringUtil.copyPartialMatches(last, options, new ArrayList<>());
        }
        if (sub.equals("limit") && args.length == 3) {
            return StringUtil.copyPartialMatches(last, LIMIT_HINTS, new ArrayList<>());
        }
        if (sub.equals("limit") && args.length == 4) {
            return StringUtil.copyPartialMatches(last, CONFIRM, new ArrayList<>());
        }
        return List.of();
    }

    private static List<String> buildItemNames() {
        List<String> names = new ArrayList<>();
        names.add("hand");
        for (Material material : Rules.MATERIALS) {
            if (Rules.isUsableItem(material)) {
                names.add(material.name().toLowerCase(Locale.ROOT));
            }
        }
        return List.copyOf(names);
    }
}
