package com.tame.banitem;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class TameBanItem extends JavaPlugin {

    static final String ADMIN = "tamebanitem.admin";

    private record Read(YamlConfiguration yaml, String error) {
    }

    private final Messages messages = new Messages();
    private final Bypass bypass = new Bypass();
    private final Set<String> registeredPermissions = new HashSet<>();
    private Enforcer enforcer;
    private ExecutorService fileThread;
    private YamlConfiguration defaults = new YamlConfiguration();
    private YamlConfiguration rulesFile = new YamlConfiguration();
    private Settings settings;
    private Rules rules = Rules.EMPTY;
    private boolean rulesOn;
    private boolean active;
    private boolean rulesBroken;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!rulesPath().toFile().exists()) {
            saveResource("rules.yml", false);
        }
        fileThread = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "TameBanItem-files");
            thread.setDaemon(true);
            return thread;
        });
        defaults = loadDefaults();
        enforcer = new Enforcer(this);

        Read configRead = read(configPath().toFile());
        YamlConfiguration config = new YamlConfiguration();
        if (configRead.error() != null) {
            getLogger().severe("config.yml has an error, using the built-in defaults. Problem: "
                    + configRead.error());
        } else {
            config = configRead.yaml();
        }
        config.setDefaults(defaults);

        Read rulesRead = read(rulesPath().toFile());
        if (rulesRead.error() != null) {
            getLogger().severe("rules.yml has an error and wasn't loaded, so no item rules are active. "
                    + "The file was left as it is. Fix it and run /tbi reload. Problem: " + rulesRead.error());
            apply(config, new YamlConfiguration(), true);
        } else {
            apply(config, rulesRead.yaml(), false);
        }

        getServer().getPluginManager().registerEvents(new ItemListener(this), this);
        PluginCommand command = getCommand("tamebanitem");
        if (command == null) {
            getLogger().severe("tamebanitem is missing from plugin.yml, /tbi won't work");
        } else {
            BanCommand handler = new BanCommand(this);
            command.setExecutor(handler);
            command.setTabCompleter(handler);
        }
    }

    @Override
    public void onDisable() {
        if (enforcer != null) {
            enforcer.stop();
        }
        if (fileThread != null) {
            fileThread.shutdown();
            try {
                if (!fileThread.awaitTermination(5, TimeUnit.SECONDS)) {
                    getLogger().warning("rules.yml save didn't finish in time");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
        PluginManager pluginManager = getServer().getPluginManager();
        for (String permission : registeredPermissions) {
            pluginManager.removePermission(permission);
        }
        registeredPermissions.clear();
    }

    private YamlConfiguration loadDefaults() {
        InputStream stream = getResource("config.yml");
        if (stream == null) {
            return new YamlConfiguration();
        }
        try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        } catch (IOException exception) {
            getLogger().log(Level.WARNING, "Couldn't read the default config", exception);
            return new YamlConfiguration();
        }
    }

    private static Read read(File file) {
        if (!file.exists()) {
            return new Read(new YamlConfiguration(), null);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
            return new Read(yaml, null);
        } catch (IOException | InvalidConfigurationException exception) {
            String text = String.valueOf(exception.getMessage()).replaceAll("\\s+", " ").trim();
            return new Read(null, text.length() > 240 ? text.substring(0, 240) + "..." : text);
        }
    }

    private Path configPath() {
        return getDataFolder().toPath().resolve("config.yml");
    }

    private Path rulesPath() {
        return getDataFolder().toPath().resolve("rules.yml");
    }

    private void apply(YamlConfiguration config, YamlConfiguration loadedRules, boolean broken) {
        settings = Settings.read(config);
        rulesOn = settings.enabled();
        messages.load(config.getConfigurationSection("messages"));
        rulesFile = loadedRules;
        rulesBroken = broken;
        applyRules(true);
    }

    void applyRules(boolean verbose) {
        rules = Rules.parse(rulesFile.getConfigurationSection("rules"),
                verbose ? line -> getLogger().warning(line) : line -> { });
        registerPermissions();
        bypass.reset(rules.list());
        active = rulesOn && !rules.isEmpty();
        enforcer.restart();
        if (verbose) {
            getLogger().info(rules.list().size() + " item rules loaded");
        }
    }

    private void registerPermissions() {
        PluginManager pluginManager = getServer().getPluginManager();
        Set<String> wanted = new HashSet<>();
        for (Rule rule : rules.list()) {
            wanted.add(rule.permission);
        }
        for (Iterator<String> iterator = registeredPermissions.iterator(); iterator.hasNext(); ) {
            String permission = iterator.next();
            if (!wanted.contains(permission)) {
                pluginManager.removePermission(permission);
                iterator.remove();
            }
        }
        for (Rule rule : rules.list()) {
            if (!registeredPermissions.contains(rule.permission) && pluginManager.getPermission(rule.permission) == null) {
                pluginManager.addPermission(new Permission(rule.permission,
                        "Ignore the " + rule.name + " item rule", PermissionDefault.FALSE));
                registeredPermissions.add(rule.permission);
            }
        }
    }

    void reloadAsync(CommandSender sender) {
        File configFile = configPath().toFile();
        File rulesOnDisk = rulesPath().toFile();
        fileThread.execute(() -> {
            Read config = read(configFile);
            Read loadedRules = read(rulesOnDisk);
            if (!isEnabled()) {
                return;
            }
            getServer().getScheduler().runTask(this, () -> finishReload(sender, config, loadedRules));
        });
    }

    private void finishReload(CommandSender sender, Read config, Read loadedRules) {
        if (config.error() != null) {
            reloadFailed(sender, "config.yml", config.error());
            return;
        }
        if (loadedRules.error() != null) {
            reloadFailed(sender, "rules.yml", loadedRules.error());
            return;
        }
        config.yaml().setDefaults(defaults);
        apply(config.yaml(), loadedRules.yaml(), false);
        messages.send(sender, "reloaded", Placeholder.unparsed("count", String.valueOf(rules.list().size())));
    }

    private void reloadFailed(CommandSender sender, String file, String error) {
        getLogger().severe(file + " has an error, nothing was reloaded. Problem: " + error);
        messages.send(sender, "reload-failed", Placeholder.unparsed("file", file),
                Placeholder.unparsed("error", error));
    }

    boolean canEdit(CommandSender sender) {
        if (!rulesBroken) {
            return true;
        }
        messages.send(sender, "rules-broken");
        return false;
    }

    void saveAndApplyRules() {
        String data = rulesFile.saveToString();
        Path target = rulesPath();
        fileThread.execute(() -> write(target, data));
        applyRules(false);
    }

    private void write(Path target, String data) {
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            if (Files.exists(target)) {
                Files.copy(target, target.resolveSibling(target.getFileName() + ".bak"),
                        StandardCopyOption.REPLACE_EXISTING);
            }
            Files.writeString(temporary, data, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            getLogger().log(Level.WARNING, "Couldn't save rules.yml", exception);
        }
    }

    void notice(Player player, String key, Rule rule, Material material, int amount) {
        if (!settings.notifyPlayers() || !messages.cooledDown(player.getUniqueId(), key, settings.notifyCooldownMillis())) {
            return;
        }
        messages.actionBar(player, key,
                Placeholder.unparsed("rule", rule == null ? "-" : rule.name),
                Placeholder.component("item", material == null
                        ? Component.text("items") : Component.translatable(material.translationKey())),
                Placeholder.unparsed("limit", rule == null ? "0" : String.valueOf(rule.limit)),
                Placeholder.unparsed("amount", String.valueOf(amount)));
    }

    void setRulesOn(boolean on) {
        rulesOn = on;
        active = rulesOn && !rules.isEmpty();
        enforcer.restart();
    }

    boolean rulesOn() {
        return rulesOn;
    }

    boolean rulesBroken() {
        return rulesBroken;
    }

    boolean active() {
        return active;
    }

    Settings settings() {
        return settings;
    }

    Rules rules() {
        return rules;
    }

    YamlConfiguration rulesFile() {
        return rulesFile;
    }

    Messages messages() {
        return messages;
    }

    Bypass bypass() {
        return bypass;
    }

    Enforcer enforcer() {
        return enforcer;
    }
}
