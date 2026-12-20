package io.github.rasharabu.chadplus;

import java.util.Map;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

final class ChatText {
    private static final LegacyComponentSerializer COLORS = LegacyComponentSerializer.builder()
            .character('&').hexCharacter('#').hexColors().build();
    private static final Pattern VARIABLES = Pattern.compile("\\{([a-z-]+)}");

    private ChatText() {}

    static Component colored(String message) {
        return COLORS.deserialize(message);
    }

    static Component message(Settings settings, String key, Map<String, String> variables) {
        String prefix = settings.messages().getOrDefault("prefix", "");
        String template = settings.messages().getOrDefault(key, "");
        Component result = colored(prefix + template);
        if (variables.isEmpty()) {
            return result;
        }
        return result.replaceText(builder -> builder.match(VARIABLES).replacement((match, original) -> {
            String value = variables.get(match.group(1));
            return original.content(value == null ? match.group() : value);
        }));
    }

    static Component broadcast(String template, int centerWidth) {
        Component result = Component.empty();
        String[] lines = template.split("\\R", -1);
        for (int index = 0; index < lines.length; index++) {
            if (index > 0) {
                result = result.append(Component.newline());
            }
            String line = lines[index];
            if (line.startsWith("[center]")) {
                Component centered = colored(line.substring("[center]".length()).stripLeading());
                int spaces = Math.max(0, (centerWidth - width(centered, false)) / 8);
                result = result.append(Component.text(" ".repeat(spaces))).append(centered);
            } else {
                result = result.append(colored(line));
            }
        }
        return result;
    }

    private static int width(Component component, boolean inheritedBold) {
        boolean bold = switch (component.decoration(TextDecoration.BOLD)) {
            case TRUE -> true;
            case FALSE -> false;
            case NOT_SET -> inheritedBold;
        };
        int width = 0;
        if (component instanceof TextComponent text) {
            String value = text.content();
            for (int offset = 0; offset < value.length();) {
                int character = value.codePointAt(offset);
                offset += Character.charCount(character);
                width += switch (character) {
                    case ' ' -> 4;
                    case '!', '.', ',', ':', ';', 'i', '|', '\'' -> 2;
                    case 'l', '`' -> 3;
                    case 'I', '[', ']', 't', '"' -> 4;
                    case 'f', 'k', '(', ')', '{', '}', '<', '>' -> 5;
                    case '@', '~' -> 7;
                    default -> 6;
                };
                if (bold && character != ' ') {
                    width++;
                }
            }
        }
        for (Component child : component.children()) {
            width += width(child, bold);
        }
        return width;
    }
}
