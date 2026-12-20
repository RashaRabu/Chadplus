package io.github.rasharabu.chadplus;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class ChadPlus extends JavaPlugin {
    private volatile Settings settings;
    private StateStore state;
    private ChatModeration moderation;
    private BukkitTask broadcastTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            settings = readSettings();
            state = new StateStore(getDataFolder(), getLogger());
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException error) {
            getLogger().log(Level.SEVERE, "ChadPlus gagal memuat config.yml atau state.yml", error);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        moderation = new ChatModeration(this, state);
        getServer().getPluginManager().registerEvents(moderation, this);
        getServer().getPluginManager().registerEvents(new CommandFilter(this), this);
        getServer().getScheduler().runTaskTimerAsynchronously(this, () -> {
            moderation.cleanUp();
            state.save();
        }, 40L, 40L);
        startBroadcast();
    }

    @Override
    public void onDisable() {
        getServer().getScheduler().cancelTasks(this);
        if (state != null) {
            state.save();
        }
    }

    Settings settings() {
        return settings;
    }

    void message(CommandSender receiver, String key) {
        message(receiver, key, Map.of());
    }

    private void message(CommandSender receiver, String key, Map<String, String> variables) {
        receiver.sendMessage(ChatText.message(settings, key, variables));
    }

    private Settings readSettings() throws IOException, InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.load(new File(getDataFolder(), "config.yml"));
        try (var resource = getResource("config.yml")) {
            if (resource == null) {
                throw new IOException("config.yml hilang dari JAR");
            }
            YamlConfiguration defaults = new YamlConfiguration();
            defaults.load(new InputStreamReader(resource, StandardCharsets.UTF_8));
            config.setDefaults(defaults);
            config.options().copyDefaults(true);
        }
        return Settings.load(config);
    }

    private void startBroadcast() {
        if (broadcastTask != null) {
            broadcastTask.cancel();
            broadcastTask = null;
        }
        Settings.Broadcast broadcast = settings.broadcast();
        if (broadcast.messages().isEmpty()) {
            return;
        }
        var messages = broadcast.messages().stream()
                .map(line -> ChatText.broadcast(line, broadcast.centerWidth())).toList();
        broadcastTask = getServer().getScheduler().runTaskTimer(this, new Runnable() {
            private int index;

            @Override
            public void run() {
                var message = messages.get(index);
                getServer().getOnlinePlayers().forEach(player -> player.sendMessage(message));
                index = (index + 1) % messages.size();
            }
        }, broadcast.initialDelay(), broadcast.interval());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return switch (command.getName()) {
            case "chattoggle" -> toggleChat(sender, args);
            case "serverchat" -> serverChat(sender, args);
            case "shadowmute" -> shadowMute(sender, args);
            case "shadowunmute" -> shadowUnmute(sender, args);
            case "chadplus" -> reload(sender, args);
            default -> false;
        };
    }

    private boolean toggleChat(CommandSender sender, String[] args) {
        if (args.length != 0) {
            return false;
        }
        if (sender instanceof Player player) {
            message(player, state.toggleChat(player.getUniqueId()) ? "chat-hidden" : "chat-visible");
        } else {
            message(sender, "players-only");
        }
        return true;
    }

    private boolean serverChat(CommandSender sender, String[] args) {
        if (args.length != 1 || !(args[0].equalsIgnoreCase("on") || args[0].equalsIgnoreCase("off"))) {
            return false;
        }
        boolean enabled = args[0].equalsIgnoreCase("on");
        state.serverChat(enabled);
        message(sender, enabled ? "server-open" : "server-closed");
        return true;
    }

    private boolean shadowMute(CommandSender sender, String[] args) {
        if (args.length < 3) {
            return false;
        }
        int minutes;
        try {
            minutes = Integer.parseInt(args[1]);
        } catch (NumberFormatException invalid) {
            message(sender, "invalid-minutes");
            return true;
        }
        if (minutes <= 0) {
            message(sender, "invalid-minutes");
            return true;
        }
        OfflinePlayer target = knownPlayer(args[0]);
        if (target == null || target.getName() == null) {
            message(sender, "player-missing");
            return true;
        }
        String reason = String.join(" ", List.of(args).subList(2, args.length));
        state.mute(target.getUniqueId(), target.getName(), minutes, reason);
        message(sender, "muted", Map.of("player", target.getName(), "minutes", args[1], "reason", reason));
        return true;
    }

    private boolean shadowUnmute(CommandSender sender, String[] args) {
        if (args.length != 1) {
            return false;
        }
        OfflinePlayer target = knownPlayer(args[0]);
        UUID id = target == null ? state.mutedPlayer(args[0]) : target.getUniqueId();
        boolean removed = id != null && state.unmute(id);
        message(sender, removed ? "unmuted" : "not-muted", Map.of("player", args[0]));
        return true;
    }

    private static OfflinePlayer knownPlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        return online == null ? Bukkit.getOfflinePlayerIfCached(name) : online;
    }

    private boolean reload(CommandSender sender, String[] args) {
        if (args.length != 1 || !args[0].equalsIgnoreCase("reload")) {
            return false;
        }
        try {
            settings = readSettings();
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException error) {
            getLogger().log(Level.WARNING, "Config ChadPlus gagal dimuat ulang", error);
            message(sender, "reload-failed");
            return true;
        }
        moderation.reset();
        startBroadcast();
        getServer().getOnlinePlayers().forEach(Player::updateCommands);
        message(sender, "reloaded");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        String typed = args[0].toLowerCase(Locale.ROOT);
        return switch (command.getName()) {
            case "chadplus" -> "reload".startsWith(typed) ? List.of("reload") : List.of();
            case "serverchat" -> List.of("on", "off").stream().filter(value -> value.startsWith(typed)).toList();
            case "shadowmute", "shadowunmute" -> Bukkit.getOnlinePlayers().stream()
                    .filter(player -> !(sender instanceof Player viewer) || viewer.canSee(player))
                    .map(Player::getName).filter(name -> name.toLowerCase(Locale.ROOT).startsWith(typed))
                    .sorted(String.CASE_INSENSITIVE_ORDER).toList();
            default -> List.of();
        };
    }
}
