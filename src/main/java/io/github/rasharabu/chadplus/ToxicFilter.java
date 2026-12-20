package io.github.rasharabu.chadplus;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class ToxicFilter {
    record Result(String text, boolean matched) {}

    private record Letter(int value, int start, int end, boolean startsWord, boolean endsWord) {}

    private static final class Node {
        final Map<Integer, Node> next = new HashMap<>();
        boolean blocked;
        boolean allowed;
    }

    private final Node exact = new Node();
    private final Node repeated = new Node();
    private final String replacement;
    private final boolean enabled;

    ToxicFilter(List<String> blocked, List<String> allowed, String replacement) {
        blocked.forEach(word -> add(word, false));
        enabled = !exact.next.isEmpty();
        allowed.forEach(word -> add(word, true));
        this.replacement = replacement;
    }

    Result apply(String text) {
        if (!enabled) {
            return new Result(text, false);
        }
        List<Letter> letters = letters(text);
        int[] allowedUntil = new int[text.length()];
        int[] blockedUntil = new int[text.length()];
        find(exact, letters, allowedUntil, blockedUntil);
        List<Letter> collapsed = collapse(letters);
        find(repeated, collapsed, allowedUntil, blockedUntil);

        StringBuilder output = null;
        int copied = 0;
        int allowedEnd = 0;
        for (int start = 0; start < text.length(); start++) {
            allowedEnd = Math.max(allowedEnd, allowedUntil[start]);
            int end = blockedUntil[start];
            if (start < copied || end <= allowedEnd || end <= start) {
                continue;
            }
            // Merge overlapping blocked spans, preserving separate words and punctuation.
            for (int overlap = start + 1; overlap < end; overlap++) {
                allowedEnd = Math.max(allowedEnd, allowedUntil[overlap]);
                if (blockedUntil[overlap] > allowedEnd) {
                    end = Math.max(end, blockedUntil[overlap]);
                }
            }
            if (output == null) {
                output = new StringBuilder(text.length());
            }
            output.append(text, copied, start).append(replacement);
            copied = end;
            start = end - 1;
        }
        return output == null ? new Result(text, false)
                : new Result(output.append(text, copied, text.length()).toString(), true);
    }

    private void add(String word, boolean allowed) {
        List<Letter> letters = letters(word);
        if (!letters.isEmpty()) {
            add(exact, letters, allowed);
            add(repeated, collapse(letters), allowed);
        }
    }

    private static void add(Node root, List<Letter> letters, boolean allowed) {
        Node node = root;
        for (Letter letter : letters) {
            node = node.next.computeIfAbsent(letter.value(), ignored -> new Node());
        }
        if (allowed) {
            node.allowed = true;
        } else {
            node.blocked = true;
        }
    }

    private static void find(Node root, List<Letter> letters, int[] allowedUntil, int[] blockedUntil) {
        for (int index = 0; index < letters.size(); index++) {
            Letter first = letters.get(index);
            if (!first.startsWord()) {
                continue;
            }
            Node node = root;
            for (int offset = index; offset < letters.size(); offset++) {
                Letter last = letters.get(offset);
                node = node.next.get(last.value());
                if (node == null) {
                    break;
                }
                if (last.endsWord()) {
                    int start = first.start();
                    if (node.allowed) {
                        allowedUntil[start] = Math.max(allowedUntil[start], last.end());
                    }
                    if (node.blocked) {
                        blockedUntil[start] = Math.max(blockedUntil[start], last.end());
                    }
                }
            }
        }
    }

    private static List<Letter> letters(String text) {
        List<Letter> letters = new ArrayList<>(text.length());
        boolean startsWord = true;
        for (int start = 0; start < text.length();) {
            int original = text.codePointAt(start);
            int end = start + Character.charCount(original);
            if (original < 128) {
                if (Character.isLetterOrDigit(original) || leetSymbol(text, original, end, startsWord)) {
                    letters.add(new Letter(canonical(Character.toLowerCase(original)), start, end, startsWord, false));
                    startsWord = false;
                } else if (!startsWord) {
                    finishWord(letters);
                    startsWord = true;
                }
                start = end;
                continue;
            }
            int category = Character.getType(original);
            if (category == Character.FORMAT || category == Character.NON_SPACING_MARK
                    || category == Character.COMBINING_SPACING_MARK || category == Character.ENCLOSING_MARK) {
                if (!startsWord) {
                    Letter previous = letters.getLast();
                    letters.set(letters.size() - 1,
                            new Letter(previous.value(), previous.start(), end, previous.startsWord(), false));
                }
            } else {
                String simple = Normalizer.normalize(Character.toString(original), Normalizer.Form.NFKD)
                        .toLowerCase(Locale.ROOT);
                for (int value : simple.codePoints().toArray()) {
                    if (Character.isLetterOrDigit(value) || leetSymbol(text, value, end, startsWord)) {
                        letters.add(new Letter(canonical(value), start, end, startsWord, false));
                        startsWord = false;
                    } else if (Character.getType(value) != Character.NON_SPACING_MARK && !startsWord) {
                        finishWord(letters);
                        startsWord = true;
                    }
                }
            }
            start = end;
        }
        if (!startsWord) {
            finishWord(letters);
        }
        return letters;
    }

    private static boolean leetSymbol(String text, int value, int end, boolean startsWord) {
        return (value == '@' || value == '$') && !startsWord && end < text.length()
                && Character.isLetterOrDigit(text.codePointAt(end));
    }

    private static void finishWord(List<Letter> letters) {
        Letter previous = letters.getLast();
        letters.set(letters.size() - 1,
                new Letter(previous.value(), previous.start(), previous.end(), previous.startsWord(), true));
    }

    private static List<Letter> collapse(List<Letter> letters) {
        List<Letter> collapsed = new ArrayList<>(letters.size());
        for (Letter letter : letters) {
            if (!letter.startsWord() && !collapsed.isEmpty() && collapsed.getLast().value() == letter.value()) {
                Letter first = collapsed.getLast();
                collapsed.set(collapsed.size() - 1,
                        new Letter(first.value(), first.start(), letter.end(), first.startsWord(), letter.endsWord()));
            } else {
                collapsed.add(letter);
            }
        }
        return collapsed;
    }

    private static int canonical(int value) {
        return switch (value) {
            case '0', 'о', 'ο' -> 'o';
            case '1', 'і', 'ı' -> 'i';
            case '2' -> 'z';
            case '3', 'е' -> 'e';
            case '4', '@', 'а', 'α' -> 'a';
            case '5', '$', 'ѕ' -> 's';
            case '6', '9' -> 'g';
            case '7', 'т' -> 't';
            case '8', 'в' -> 'b';
            case 'у', 'γ' -> 'y';
            case 'к', 'κ' -> 'k';
            case 'с', 'ϲ' -> 'c';
            case 'р', 'ρ' -> 'p';
            case 'х', 'χ' -> 'x';
            case 'м' -> 'm';
            default -> value;
        };
    }
}
