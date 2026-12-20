package io.github.rasharabu.chadplus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModerationTest {
    @Test
    void censorsObfuscatedWordsAndPreservesSurroundingText() {
        var filter = new ToxicFilter(List.of("yatim", "dongo"), List.of("dong"), "*");
        for (String variant : List.of("yatim", "Y@T1M", "ＹＡＴＩＭ", "y...a...t...i...m",
                "y a t i m", "ya\u200Btim", "yááTim", "уatim", "d0ng0")) {
            assertEquals(new ToxicFilter.Result("hai *!", true), filter.apply("hai " + variant + "!"), variant);
        }
        assertEquals("*, *", filter.apply("yatim, dongo").text());
        assertEquals(new ToxicFilter.Result("tolong dong", false), filter.apply("tolong dong"));
        assertEquals(new ToxicFilter.Result("adongoan", false), filter.apply("adongoan"));
    }

    @Test
    void whitelistProtectsOnlyMatchingSpans() {
        var filter = new ToxicFilter(List.of("dongo", "yatim"), List.of("dongo manis"), "*");
        assertEquals("dongo manis, *, *", filter.apply("dongo manis, dongo, yatim").text());
    }

    @Test
    void blocksAdsAndChecksAllowlistedDomainBoundaries() {
        var filter = new AdsFilter(List.of("example.com", "127.0.0.1"), List.of("com", "gg", "net"));
        assertFalse(filter.blocks("Buka https://docs.example.com/help atau 127.0.0.1:25565"));
        assertFalse(filter.blocks("Pakai versi 26.2 hari ini."));
        assertTrue(filter.blocks("join play [dot] server [.] gg:25565"));
        assertTrue(filter.blocks("https://example.com.evil.net"));
        assertTrue(filter.blocks("https://notexample.com"));
        assertTrue(filter.blocks("connect 192.0.2.1:25565"));
        assertTrue(filter.blocks("connect [2001:db8::1]:25565"));
    }

    @Test
    void writesAndRestoresChatPreferencesAndMutes(@TempDir Path directory) throws Exception {
        var logger = Logger.getAnonymousLogger();
        UUID player = UUID.randomUUID();
        var state = new StateStore(directory.toFile(), logger);
        state.toggleChat(player);
        state.serverChat(false);
        state.mute(player, "Alex", 5, "Tes");
        state.save();

        var restored = new StateStore(directory.toFile(), logger);
        assertTrue(restored.chatHidden(player));
        assertFalse(restored.serverChat());
        assertEquals(player, restored.mutedPlayer("alex"));
        assertTrue(restored.muted(player, System.currentTimeMillis()));
        assertFalse(restored.muted(player, System.currentTimeMillis() + 300_001L));
        assertTrue(restored.unmute(player));
        restored.save();
        assertFalse(new StateStore(directory.toFile(), logger).muted(player, System.currentTimeMillis()));
    }

    @Test
    void parsesHexAndCentersOnlyTaggedLines() {
        var plain = PlainTextComponentSerializer.plainText();
        assertEquals(0xF4C15D, ChatText.colored("&#F4C15DHai").color().value());
        assertEquals("   Hai\nBiasa", plain.serialize(ChatText.broadcast("[center]&#F4C15DHai\n&7Biasa", 38)));
    }
}
