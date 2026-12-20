package io.github.rasharabu.chadplus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigFilesTest {
    @TempDir
    Path directory;

    @Test
    void freshInstallCreatesFeatureFilesAndDisabledWorldExamples() throws Exception {
        Settings settings = ConfigFiles.load(directory);
        assertTrue(settings.commands().worlds().isEmpty());
        assertEquals(Set.of("chattoggle"), settings.commands().allowed());
        assertTrue(settings.moderation().toxic().apply("dongo").matched());
        assertFalse(settings.moderation().toxic().apply("dong").matched());
        assertTrue(Files.isRegularFile(directory.resolve("word-whitelist.yml")));
        assertTrue(Files.isRegularFile(directory.resolve("command-whitelist.yml")));
        assertTrue(Files.isRegularFile(directory.resolve("worlds/world.yml")));
        assertTrue(Files.isRegularFile(directory.resolve("worlds/world_nether.yml")));
        assertTrue(Files.isRegularFile(directory.resolve("worlds/world_the_end.yml")));
        assertFalse(Files.exists(directory.resolve("config-v1.yml.bak")));
    }

    @Test
    void migratesLegacySettingsOnceAndPreservesExistingFiles() throws Exception {
        String legacy = """
                commands:
                  hide-plugin: false
                  blocked: [kill]
                  whitelist-enabled: true
                  allowed: [spawn, chattoggle]
                  worlds:
                    Lobby: [spawn]
                    'creative.city': []
                chat:
                  max-length: 120
                toxic:
                  replacement: '###'
                  blocked: [buruk]
                  allowed: [baik]
                  punishment:
                    mute-minutes: 30
                caps:
                  max-percent: 55
                broadcast:
                  enabled: false
                messages:
                  denied: Command diblokir
                """;
        Path main = directory.resolve("config.yml");
        Files.writeString(main, legacy);
        Path state = directory.resolve("state.yml");
        Files.writeString(state, "server-chat: false\n");
        Files.writeString(directory.resolve("anti-caps.yml"), "max-percent: 85\n");
        Settings settings = ConfigFiles.load(directory);

        assertEquals(legacy, Files.readString(directory.resolve("config-v1.yml.bak")));
        assertEquals("server-chat: false\n", Files.readString(state));
        assertFalse(Files.readString(main).contains("toxic:"));
        assertFalse(Files.readString(main).contains("worlds:"));
        assertFalse(settings.commands().hide());
        assertTrue(settings.commands().whitelist());
        assertEquals(Set.of("kill"), settings.commands().blocked());
        assertEquals(Set.of("spawn", "chattoggle"), settings.commands().allowed());
        assertEquals(Set.of("spawn"), settings.commands().worlds().get("lobby"));
        assertEquals(Set.of(), settings.commands().worlds().get("creative.city"));
        assertEquals(120, settings.moderation().maxLength());
        assertEquals(85, settings.moderation().caps().maxPercent());
        assertEquals(30, settings.moderation().punishment().minutes());
        assertEquals("###", settings.moderation().toxic().apply("buruk").text());
        assertTrue(settings.broadcast().messages().isEmpty());
        assertEquals("Command diblokir", settings.messages().get("denied"));

        Files.writeString(directory.resolve("badwords.yml"), "words: [salah]\n");
        Files.delete(directory.resolve("worlds/lobby.yml"));
        Settings reloaded = ConfigFiles.load(directory);
        assertFalse(reloaded.moderation().toxic().apply("buruk").matched());
        assertTrue(reloaded.moderation().toxic().apply("salah").matched());
        assertFalse(reloaded.commands().worlds().containsKey("lobby"));
    }

    @Test
    void worldWhitelistCanAllowOneExactInvocation() throws Exception {
        ConfigFiles.load(directory);
        Files.writeString(directory.resolve("worlds/duels.yml"), "enabled: true\nallowed: ['/duel leave']\n");
        Set<String> rules = ConfigFiles.load(directory).commands().worlds().get("duels");

        assertEquals(Set.of("duel leave"), rules);
        assertTrue(CommandFilter.matchesWhitelist(rules, "duel", " leave"));
        assertTrue(CommandFilter.matchesWhitelist(rules, "duel", null));
        assertFalse(CommandFilter.matchesWhitelist(rules, "duel", ""));
        assertFalse(CommandFilter.matchesWhitelist(rules, "duel", " accept"));
        assertFalse(CommandFilter.matchesWhitelist(rules, "duel", " leave player"));
        assertFalse(CommandFilter.matchesWhitelist(rules, "duel", "  leave"));
        assertFalse(CommandFilter.matchesWhitelist(rules, "duelplugin:duel", " leave"));
        assertFalse(CommandFilter.matchesWhitelist(rules, "spawn", ""));
        assertTrue(CommandFilter.matchesWhitelist(Set.of("duel"), "duel", " accept"));
    }

    @Test
    void reloadsEachWorldFileAndRejectsConflictingActiveRules() throws Exception {
        ConfigFiles.load(directory);
        Files.writeString(directory.resolve("worlds/world.yml"), "enabled: true\nallowed: [spawn]\n");
        Files.writeString(directory.resolve("worlds/world_nether.yml"), "enabled: true\nallowed: []\n");
        Settings reloaded = ConfigFiles.load(directory);
        assertEquals(Set.of("spawn"), reloaded.commands().worlds().get("world"));
        assertEquals(Set.of(), reloaded.commands().worlds().get("world_nether"));

        Files.writeString(directory.resolve("worlds/alias.yml"), "world: WORLD\nallowed: [chattoggle]\n");
        assertThrows(InvalidConfigurationException.class, () -> ConfigFiles.load(directory));
    }
}
