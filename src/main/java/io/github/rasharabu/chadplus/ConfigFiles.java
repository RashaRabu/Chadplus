package io.github.rasharabu.chadplus;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

final class ConfigFiles {
    private static final int VERSION = 2;
    private static final char LEGACY_SEPARATOR = '/';
    private static final String MAIN = "config.yml";
    private static final List<String> EXAMPLE_WORLDS = List.of("world", "world_nether", "world_the_end");

    // Keys in each physical file map to the paths consumed by Settings.
    // An empty key maps the entire file.
    private static final List<ConfigFile> FEATURES = List.of(
            new ConfigFile("badwords.yml", Map.of("enabled", "toxic.enabled", "replacement", "toxic.replacement",
                    "words", "toxic.blocked", "punishment", "toxic.punishment")),
            new ConfigFile("word-whitelist.yml", Map.of("words", "toxic.allowed")),
            new ConfigFile("command-whitelist.yml", Map.of("enabled", "commands.whitelist-enabled",
                    "allowed", "commands.allowed")),
            new ConfigFile("command-blocklist.yml", Map.of("blocked", "commands.blocked")),
            new ConfigFile("hide-plugin.yml", Map.of("enabled", "commands.hide-plugin",
                    "discovery-labels", "commands.discovery-labels")),
            new ConfigFile("anti-spam.yml", Map.of("", "spam")),
            new ConfigFile("anti-caps.yml", Map.of("", "caps")),
            new ConfigFile("anti-advertising.yml", Map.of("", "advertising")),
            new ConfigFile("broadcast.yml", Map.of("", "broadcast")),
            new ConfigFile("messages.yml", Map.of("", "messages")));

    private record ConfigFile(String name, Map<String, String> paths) {}

    private ConfigFiles() {}

    static Settings load(Path directory) throws IOException, InvalidConfigurationException {
        Path mainFile = directory.resolve(MAIN);
        YamlConfiguration combined = resource(MAIN);
        boolean fresh = Files.notExists(mainFile);
        YamlConfiguration previous = fresh ? combined : read(mainFile, LEGACY_SEPARATOR);
        int version = previous.getInt("config-version", 1);
        if (version > VERSION) {
            throw new InvalidConfigurationException("config.yml memakai config-version yang lebih baru: " + version);
        }
        boolean migrate = version < VERSION;
        if (migrate) {
            Path backup = directory.resolve("config-v1.yml.bak");
            if (Files.notExists(backup)) {
                YamlFiles.write(backup, Files.readString(mainFile));
            }
        }

        copy(previous.get("chat"), combined, "chat");
        for (ConfigFile feature : FEATURES) {
            Path file = directory.resolve(feature.name());
            YamlConfiguration settings = resource(feature.name());
            if (Files.exists(file)) {
                copy(read(file, '.'), settings, "");
            } else {
                if (migrate) {
                    feature.paths().forEach((path, legacy) ->
                            copy(previous.get(legacy.replace('.', LEGACY_SEPARATOR)), settings, path));
                }
                YamlFiles.write(file, settings.saveToString());
            }
            feature.paths().forEach((key, path) ->
                    copy(key.isEmpty() ? settings : settings.get(key), combined, path));
        }

        Path worldDirectory = directory.resolve("worlds");
        Files.createDirectories(worldDirectory);
        Map<String, List<String>> worlds = new HashMap<>();
        Set<String> definedWorlds = new HashSet<>();
        readWorlds(worldDirectory, worlds, definedWorlds);
        if (migrate) {
            migrateWorlds(previous, worldDirectory, worlds, definedWorlds);
        }
        if (fresh || migrate) {
            for (String world : EXAMPLE_WORLDS) {
                if (!definedWorlds.contains(world)) {
                    String file = world + ".yml";
                    Path example = worldDirectory.resolve(file);
                    if (Files.notExists(example)) {
                        YamlFiles.write(example, resource("worlds/" + file).saveToString());
                    }
                }
            }
        }

        Settings settings = Settings.load(combined, worlds);
        if (fresh || migrate) {
            YamlConfiguration main = resource(MAIN);
            copy(combined.get("chat"), main, "chat");
            YamlFiles.write(mainFile, main.saveToString());
        }
        return settings;
    }

    private static void readWorlds(Path directory, Map<String, List<String>> worlds, Set<String> defined)
            throws IOException, InvalidConfigurationException {
        try (var entries = Files.list(directory)) {
            for (Path path : entries.filter(Files::isRegularFile)
                    .filter(file -> file.getFileName().toString().endsWith(".yml")).sorted().toList()) {
                YamlConfiguration config = read(path, '.');
                String file = path.getFileName().toString();
                String world = config.getString("world", file.substring(0, file.length() - 4));
                if (world.isBlank()) {
                    throw new InvalidConfigurationException(path + " harus menentukan nama world");
                }
                if (config.contains("enabled") && !config.isBoolean("enabled")) {
                    throw new InvalidConfigurationException(path + " harus memakai true atau false untuk enabled");
                }
                String key = world.toLowerCase(Locale.ROOT);
                defined.add(key);
                if (config.getBoolean("enabled", true)
                        && worlds.putIfAbsent(key, commands(config.get("allowed"), path.toString())) != null) {
                    throw new InvalidConfigurationException("Lebih dari satu whitelist aktif untuk world " + world);
                }
            }
        }
    }

    private static void migrateWorlds(YamlConfiguration previous, Path directory,
                                      Map<String, List<String>> worlds, Set<String> defined)
            throws IOException, InvalidConfigurationException {
        ConfigurationSection legacy = previous.getConfigurationSection("commands/worlds");
        if (legacy == null) {
            return;
        }
        for (var entry : legacy.getValues(false).entrySet()) {
            String world = entry.getKey();
            String key = world.toLowerCase(Locale.ROOT);
            if (defined.contains(key)) {
                continue;
            }
            List<String> allowed = commands(entry.getValue(), "config.yml commands.worlds." + world);
            String filename = key.replaceAll("[^a-z0-9_.-]", "_");
            filename = filename.substring(0, Math.min(filename.length(), 80));
            Path target = directory.resolve(filename + ".yml");
            for (int suffix = 2; Files.exists(target); suffix++) {
                target = directory.resolve(filename + "-" + suffix + ".yml");
            }
            YamlConfiguration config = new YamlConfiguration();
            config.set("world", world);
            config.set("enabled", true);
            config.set("allowed", allowed);
            YamlFiles.write(target, config.saveToString());
            defined.add(key);
            worlds.put(key, allowed);
        }
    }

    private static List<String> commands(Object value, String source) throws InvalidConfigurationException {
        if (!(value instanceof List<?> list) || list.stream().anyMatch(command -> !(command instanceof String))) {
            throw new InvalidConfigurationException(source + " harus berisi daftar command");
        }
        return list.stream().map(String.class::cast).toList();
    }

    private static YamlConfiguration read(Path path, char separator) throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().pathSeparator(separator);
        try {
            yaml.load(path.toFile());
        } catch (InvalidConfigurationException invalid) {
            throw new InvalidConfigurationException(path + ": " + invalid.getMessage(), invalid);
        }
        return yaml;
    }

    private static YamlConfiguration resource(String name) throws IOException, InvalidConfigurationException {
        try (var input = ConfigFiles.class.getResourceAsStream("/" + name)) {
            if (input == null) {
                throw new IOException(name + " hilang dari JAR");
            }
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(input, StandardCharsets.UTF_8));
            return yaml;
        }
    }

    private static void copy(Object value, ConfigurationSection destination, String path) {
        if (value instanceof ConfigurationSection section) {
            String prefix = path.isEmpty() ? "" : path + ".";
            section.getValues(false).forEach((key, entry) -> copy(entry, destination, prefix + key));
        } else if (value != null) {
            destination.set(path, value);
        }
    }
}
