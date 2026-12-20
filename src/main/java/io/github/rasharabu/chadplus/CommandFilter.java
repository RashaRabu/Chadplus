package io.github.rasharabu.chadplus;

import java.util.Locale;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;

final class CommandFilter implements Listener {
    private final ChadPlus plugin;

    CommandFilter(ChadPlus plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String input = event.getMessage().strip();
        int end = Settings.labelEnd(input);
        String label = Settings.label(input.substring(0, end));
        if (rules(event.getPlayer()).blocks(label, input.substring(end))) {
            event.setCancelled(true);
            plugin.message(event.getPlayer(), "denied");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSuggestions(PlayerCommandSendEvent event) {
        PlayerRules rules = rules(event.getPlayer());
        event.getCommands().removeIf(label -> rules.blocks(Settings.label(label), null));
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        event.getPlayer().updateCommands();
    }

    private PlayerRules rules(Player player) {
        Settings.Commands commands = plugin.settings().commands();
        Set<String> world = commands.worlds().get(player.getWorld().getName().toLowerCase(Locale.ROOT));
        return new PlayerRules(commands, world, player.hasPermission("chadplus.commands.bypass"),
                player.hasPermission("chadplus.plugins.see"), player.hasPermission("chadplus.admin"));
    }

    private record PlayerRules(Settings.Commands config, Set<String> world, boolean bypass,
                               boolean seePlugins, boolean admin) {
        boolean blocks(String label, String arguments) {
            String root = Settings.root(label);
            Command command = Bukkit.getCommandMap().getCommand(label);
            String name = command == null ? root : Settings.label(command.getName());
            boolean ownCommand = command instanceof PluginCommand pluginCommand
                    && pluginCommand.getPlugin() instanceof ChadPlus;
            boolean hide = config.hide() && !seePlugins;
            if (hide && (label.startsWith("chadplus:") || listed(config.discovery(), label, root, name)
                    || (ownCommand && !admin && !name.equals("chattoggle")))) {
                return true;
            }
            if (bypass) {
                return false;
            }
            if ((world != null && !allowed(world, label, arguments, root, name, command))
                    || listed(config.blocked(), label, root, name)) {
                return true;
            }
            if (admin && ownCommand) {
                return false;
            }
            return config.whitelist() && !allowed(config.allowed(), label, arguments, root, name, command);
        }

        private static boolean listed(Set<String> values, String label, String root, String name) {
            return values.contains(label) || values.contains(root) || values.contains(name);
        }

        private static boolean allowed(Set<String> values, String label, String arguments,
                                       String root, String name, Command command) {
            if (matchesWhitelist(values, label, arguments)) {
                return true;
            }
            // A namespaced variant inherits an allow entry only if it resolves to the same command.
            return command != null
                    && ((values.contains(root) && Bukkit.getCommandMap().getCommand(root) == command)
                    || (values.contains(name) && Bukkit.getCommandMap().getCommand(name) == command));
        }
    }

    static boolean matchesWhitelist(Set<String> values, String label, String arguments) {
        if (values.contains(label)) {
            return true;
        }
        // The command tree only supplies root labels. A scoped entry keeps its root visible.
        return arguments == null ? values.stream().anyMatch(value -> value.startsWith(label + " "))
                : !arguments.isEmpty() && values.contains(label + arguments);
    }
}
