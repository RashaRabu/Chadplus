package io.github.rasharabu.chadplus;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

record Settings(
        Commands commands, Moderation moderation, Broadcast broadcast,
        Map<String, String> messages) {

    record Commands(boolean hide, Set<String> discovery, Set<String> blocked,
                    boolean whitelist, Set<String> allowed, Map<String, Set<String>> worlds) {}

    record Moderation(int maxLength, boolean colors, ToxicFilter toxic, Punishment punishment,
                      Spam spam, Caps caps, AdsFilter ads) {}

    record Punishment(int strikes, long windowMillis, int minutes, String reason) {}

    record Spam(int maxMessages, long windowMillis, long duplicateMillis) {}

    record Caps(int minLetters, int maxPercent) {}

    record Broadcast(List<String> messages, long initialDelay, long interval, int centerWidth) {}

    static Settings load(FileConfiguration config, Map<String, List<String>> worldLabels) {
        Map<String, Set<String>> worlds = new HashMap<>();
        worldLabels.forEach((world, labels) -> worlds.put(world, whitelist(labels)));

        Commands commands = new Commands(config.getBoolean("commands.hide-plugin"),
                commands(config.getStringList("commands.discovery-labels")),
                commands(config.getStringList("commands.blocked")),
                config.getBoolean("commands.whitelist-enabled"),
                whitelist(config.getStringList("commands.allowed")), Map.copyOf(worlds));

        ToxicFilter toxic = config.getBoolean("toxic.enabled")
                ? new ToxicFilter(config.getStringList("toxic.blocked"),
                        config.getStringList("toxic.allowed"), config.getString("toxic.replacement", "*"))
                : null;
        Punishment punishment = toxic != null && config.getBoolean("toxic.punishment.enabled")
                ? new Punishment(bounded(config, "toxic.punishment.strikes", 1, 1000),
                        seconds(config, "toxic.punishment.window-seconds", 1),
                        bounded(config, "toxic.punishment.mute-minutes", 1, Integer.MAX_VALUE),
                        config.getString("toxic.punishment.reason", "Spam kata kasar"))
                : null;
        Spam spam = config.getBoolean("spam.enabled")
                ? new Spam(bounded(config, "spam.max-messages", 1, 1000),
                        seconds(config, "spam.window-seconds", 1),
                        seconds(config, "spam.duplicate-seconds", 0))
                : null;
        Caps caps = config.getBoolean("caps.enabled")
                ? new Caps(bounded(config, "caps.min-letters", 1, 4096),
                        bounded(config, "caps.max-percent", 0, 100))
                : null;
        AdsFilter ads = config.getBoolean("advertising.enabled")
                ? new AdsFilter(config.getStringList("advertising.allowed-hosts"),
                        config.getStringList("advertising.domain-suffixes"))
                : null;
        Moderation moderation = new Moderation(bounded(config, "chat.max-length", 1, 4096),
                config.getBoolean("chat.player-colors"), toxic, punishment, spam, caps, ads);
        Broadcast broadcast = new Broadcast(config.getBoolean("broadcast.enabled")
                ? List.copyOf(config.getStringList("broadcast.messages")) : List.of(),
                seconds(config, "broadcast.initial-delay-seconds", 0) / 50,
                seconds(config, "broadcast.interval-seconds", 1) / 50,
                bounded(config, "broadcast.center-width", 1, 640));

        Map<String, String> messages = new HashMap<>();
        ConfigurationSection messageConfig = config.getConfigurationSection("messages");
        if (messageConfig != null) {
            for (String key : messageConfig.getKeys(false)) {
                messages.put(key, messageConfig.getString(key, ""));
            }
        }
        return new Settings(commands, moderation, broadcast, Map.copyOf(messages));
    }

    static String label(String value) {
        String label = value.strip().toLowerCase(Locale.ROOT);
        return label.startsWith("/") ? label.substring(1) : label;
    }

    static String root(String label) {
        return label.substring(label.lastIndexOf(':') + 1);
    }

    static int labelEnd(String input) {
        int end = 0;
        while (end < input.length() && !Character.isWhitespace(input.charAt(end))) {
            end++;
        }
        return end;
    }

    private static Set<String> whitelist(List<String> values) {
        Set<String> entries = new HashSet<>();
        for (String value : values) {
            String input = value.strip();
            int end = labelEnd(input);
            String label = label(input.substring(0, end));
            if (!label.isEmpty()) {
                entries.add(end == input.length() ? label : label + " " + input.substring(end).strip());
            }
        }
        return Set.copyOf(entries);
    }

    private static Set<String> commands(List<String> values) {
        Set<String> labels = new HashSet<>();
        for (String value : values) {
            String label = label(value);
            if (!label.isEmpty()) {
                labels.add(label);
            }
        }
        return Set.copyOf(labels);
    }

    private static long seconds(FileConfiguration config, String path, int min) {
        return 1000L * bounded(config, path, min, Integer.MAX_VALUE);
    }

    private static int bounded(FileConfiguration config, String path, int min, int max) {
        return Math.clamp(config.getInt(path), min, max);
    }
}
