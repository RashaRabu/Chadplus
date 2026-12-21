package io.github.rasharabu.chadplus;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

final class ChatModeration implements Listener {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Pattern SPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private static final class History {
        final ArrayDeque<Long> messages = new ArrayDeque<>();
        final ArrayDeque<Long> strikes = new ArrayDeque<>();
        String lastMessage;
        long lastSent;
        long retainUntil;
    }

    private final ChadPlus plugin;
    private final StateStore state;
    private final ConcurrentHashMap<UUID, History> histories = new ConcurrentHashMap<>();

    ChatModeration(ChadPlus plugin, StateStore state) {
        this.plugin = plugin;
        this.state = state;
    }

    // Formatters can capture the message in their renderer before Paper delivers it.
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChatMessage(AsyncChatEvent event) {
        Settings settings = plugin.settings();
        Settings.Moderation rules = settings.moderation();
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();

        if (!state.serverChat() && !player.hasPermission("chadplus.chat.bypass")) {
            reject(event, settings, "server-closed");
            return;
        }

        Component original = event.message();
        String raw = PLAIN.serialize(original);
        if (raw.length() > rules.maxLength()) {
            reject(event, settings, "too-long");
            return;
        }
        boolean colored = rules.colors() && raw.indexOf('&') >= 0 && player.hasPermission("chadplus.chat.colors");
        Component parsed = colored ? ChatText.colored(raw) : original;
        String message = colored ? PLAIN.serialize(parsed) : raw;
        if (!player.hasPermission("chadplus.filter.bypass")) {
            ToxicFilter.Result toxic = rules.toxic() == null
                    ? new ToxicFilter.Result(message, false) : rules.toxic().apply(message);
            if (toxic.matched() && rules.punishment() != null && !state.muted(id, now)) {
                recordStrike(player, rules.punishment(), now);
            }
            if (rules.ads() != null && rules.ads().blocks(message)) {
                reject(event, settings, "advertising");
                return;
            }
            if (rules.spam() != null && spam(id, message, rules.spam(), now)) {
                reject(event, settings, "spam");
                return;
            }

            message = toxic.text();
            String corrected = reduceCaps(message, rules.caps());
            if (toxic.matched() || !corrected.equals(message)) {
                parsed = Component.text(corrected);
            }
        }
        if (!original.equals(parsed)) {
            event.message(parsed);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChatAudience(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (state.muted(id, System.currentTimeMillis())) {
            event.viewers().removeIf(viewer -> !player.equals(viewer));
        } else if (state.hasHiddenChat()) {
            event.viewers().removeIf(viewer -> viewer instanceof Player recipient
                    && !id.equals(recipient.getUniqueId()) && state.chatHidden(recipient.getUniqueId()));
        }
    }

    void cleanUp() {
        long now = System.currentTimeMillis();
        histories.forEach((id, history) -> histories.computeIfPresent(id,
                (key, current) -> current.retainUntil <= now ? null : current));
    }

    void reset() {
        histories.clear();
    }

    private void recordStrike(Player player, Settings.Punishment rule, long now) {
        UUID id = player.getUniqueId();
        histories.compute(id, (key, previous) -> {
            History history = previous == null ? new History() : previous;
            if (state.muted(id, now)) {
                return history;
            }
            trim(history.strikes, now - rule.windowMillis());
            history.strikes.addLast(now);
            history.retainUntil = Math.max(history.retainUntil, now + rule.windowMillis());
            if (history.strikes.size() >= rule.strikes()) {
                if (state.autoMute(id, player.getName(), now, rule.minutes(), rule.reason())) {
                    plugin.getLogger().info("Auto-shadowmute: " + player.getName()
                            + " (" + rule.minutes() + " menit)");
                }
                history.strikes.clear();
            }
            return history;
        });
    }

    private boolean spam(UUID id, String message, Settings.Spam rule, long now) {
        String normalized = Normalizer.normalize(message, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        String equivalent = SPACE.matcher(normalized).replaceAll(" ").strip();
        boolean[] rejected = {false};
        histories.compute(id, (key, previous) -> {
            History history = previous == null ? new History() : previous;
            trim(history.messages, now - rule.windowMillis());
            if (history.messages.size() >= rule.maxMessages()
                    || (equivalent.equals(history.lastMessage) && now - history.lastSent < rule.duplicateMillis())) {
                rejected[0] = true;
                return history;
            }
            history.messages.addLast(now);
            history.lastMessage = equivalent;
            history.lastSent = now;
            long ttl = Math.max(rule.windowMillis(), rule.duplicateMillis());
            history.retainUntil = Math.max(history.retainUntil, now + ttl);
            return history;
        });
        return rejected[0];
    }

    private static void trim(ArrayDeque<Long> values, long cutoff) {
        while (!values.isEmpty() && values.getFirst() <= cutoff) {
            values.removeFirst();
        }
    }

    private static String reduceCaps(String text, Settings.Caps rule) {
        if (rule == null) {
            return text;
        }
        int letters = 0;
        int upper = 0;
        for (int offset = 0; offset < text.length();) {
            int value = text.codePointAt(offset);
            offset += Character.charCount(value);
            if (Character.isLowerCase(value) || Character.isUpperCase(value) || Character.isTitleCase(value)) {
                letters++;
                if (!Character.isLowerCase(value)) {
                    upper++;
                }
            }
        }
        return letters >= rule.minLetters() && upper * 100 > rule.maxPercent() * letters
                ? text.toLowerCase(Locale.ROOT) : text;
    }

    private static void reject(AsyncChatEvent event, Settings settings, String message) {
        event.setCancelled(true);
        event.getPlayer().sendMessage(ChatText.message(settings, message, Map.of()));
    }
}
