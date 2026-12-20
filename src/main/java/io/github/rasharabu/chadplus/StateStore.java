package io.github.rasharabu.chadplus;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

final class StateStore {
    record Mute(String name, long expiresAt, String reason) {}

    private final ConcurrentHashMap<UUID, Mute> mutes = new ConcurrentHashMap<>();
    private final Set<UUID> hiddenChat = ConcurrentHashMap.newKeySet();
    private final AtomicLong changes = new AtomicLong();
    private final File file;
    private final Logger logger;
    private long saved;
    private volatile boolean serverChat = true;

    StateStore(File dataDirectory, Logger logger) throws IOException, InvalidConfigurationException {
        file = new File(dataDirectory, "state.yml");
        this.logger = logger;
        if (!file.isFile()) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);
        serverChat = yaml.getBoolean("server-chat", true);
        for (String id : yaml.getStringList("hidden-chat")) {
            try {
                hiddenChat.add(UUID.fromString(id));
            } catch (IllegalArgumentException invalid) {
                logger.warning("UUID chat toggle tidak valid di state.yml: " + id);
            }
        }

        long now = System.currentTimeMillis();
        ConfigurationSection muted = yaml.getConfigurationSection("mutes");
        if (muted != null) {
            for (String id : muted.getKeys(false)) {
                long expires = muted.getLong(id + ".expires-at");
                if (expires <= now) {
                    changes.incrementAndGet();
                    continue;
                }
                try {
                    mutes.put(UUID.fromString(id), new Mute(muted.getString(id + ".name", id), expires,
                            muted.getString(id + ".reason", "")));
                } catch (IllegalArgumentException invalid) {
                    logger.warning("UUID shadowmute tidak valid di state.yml: " + id);
                }
            }
        }
    }

    boolean serverChat() {
        return serverChat;
    }

    void serverChat(boolean enabled) {
        if (serverChat != enabled) {
            serverChat = enabled;
            changes.incrementAndGet();
        }
    }

    boolean hasHiddenChat() {
        return !hiddenChat.isEmpty();
    }

    boolean chatHidden(UUID id) {
        return hiddenChat.contains(id);
    }

    boolean toggleChat(UUID id) {
        boolean hidden = hiddenChat.add(id);
        if (!hidden) {
            hiddenChat.remove(id);
        }
        changes.incrementAndGet();
        return hidden;
    }

    boolean muted(UUID id, long now) {
        Mute mute = mutes.get(id);
        return mute != null && mute.expiresAt() > now;
    }

    void mute(UUID id, String name, int minutes, String reason) {
        mutes.put(id, new Mute(name, System.currentTimeMillis() + minutes * 60_000L, reason));
        changes.incrementAndGet();
    }

    boolean autoMute(UUID id, String name, long now, int minutes, String reason) {
        Mute next = new Mute(name, now + minutes * 60_000L, reason);
        Mute applied = mutes.compute(id, (key, previous) ->
                previous != null && previous.expiresAt() > now ? previous : next);
        if (applied != next) {
            return false;
        }
        changes.incrementAndGet();
        return true;
    }

    UUID mutedPlayer(String name) {
        long now = System.currentTimeMillis();
        for (var entry : mutes.entrySet()) {
            Mute mute = entry.getValue();
            if (mute.expiresAt() > now && mute.name().toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) {
                return entry.getKey();
            }
        }
        return null;
    }

    boolean unmute(UUID id) {
        Mute removed = mutes.remove(id);
        if (removed == null) {
            return false;
        }
        changes.incrementAndGet();
        return removed.expiresAt() > System.currentTimeMillis();
    }

    synchronized void save() {
        long now = System.currentTimeMillis();
        if (mutes.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now)) {
            changes.incrementAndGet();
        }
        long version = changes.get();
        if (saved == version) {
            return;
        }

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("server-chat", serverChat);
        yaml.set("hidden-chat", hiddenChat.stream().map(UUID::toString).sorted().toList());
        ConfigurationSection muted = yaml.createSection("mutes");
        mutes.forEach((id, mute) -> {
            String key = id.toString();
            muted.set(key + ".name", mute.name());
            muted.set(key + ".expires-at", mute.expiresAt());
            muted.set(key + ".reason", mute.reason());
        });

        Path destination = file.toPath();
        try {
            Files.createDirectories(destination.getParent());
            Path temporary = Files.createTempFile(destination.getParent(), "state-", ".tmp");
            try {
                yaml.save(temporary.toFile());
                try {
                    Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
                }
                saved = version;
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException error) {
            logger.warning("Gagal menyimpan state.yml: " + error.getMessage());
        }
    }
}
